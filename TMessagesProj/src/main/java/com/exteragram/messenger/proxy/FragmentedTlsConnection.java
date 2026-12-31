/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.proxy;

import java.io.Closeable;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.NoSuchAlgorithmException;
import java.security.cert.CertificateException;
import java.util.Collections;

import javax.net.ssl.SNIHostName;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLEngine;
import javax.net.ssl.SSLEngineResult;
import javax.net.ssl.SSLParameters;
import javax.net.ssl.SSLPeerUnverifiedException;
import javax.net.ssl.SSLSession;

public final class FragmentedTlsConnection implements Closeable {

    public enum FragmentStrategy {
        TLS_SPLIT_2_SNI,
        TLS_SPLIT_3_SNI,
        TCP_SPLIT_SNI,
        NONE
    }

    public static final class HandshakeException extends IOException {
        public HandshakeException(Throwable cause) {
            super(cause);
        }
    }

    private static final ByteBuffer EMPTY_BUFFER = ByteBuffer.allocate(0);
    private static final int HANDSHAKE_TIMEOUT_MS = 6_000;

    private final Socket rawSocket;
    private final InputStream rawIn;
    private final OutputStream rawOut;
    private final SSLEngine engine;
    private final InetAddress remoteAddress;
    private final FragmentStrategy strategy;

    private final Object engineLock = new Object();
    private final Object readLock = new Object();
    private final Object writeLock = new Object();

    private ByteBuffer myNetData;
    private ByteBuffer peerNetData;
    private ByteBuffer peerAppData;
    private byte[] writeScratch;
    private volatile boolean closed;

    private FragmentedTlsConnection(Socket rawSocket, SSLEngine engine, InetAddress remoteAddress, FragmentStrategy strategy) throws IOException {
        this.rawSocket = rawSocket;
        this.rawIn = rawSocket.getInputStream();
        this.rawOut = rawSocket.getOutputStream();
        this.engine = engine;
        this.remoteAddress = remoteAddress;
        this.strategy = strategy;
        SSLSession session = engine.getSession();
        int netSize = Math.max(16_384, session.getPacketBufferSize());
        int appSize = Math.max(16_384, session.getApplicationBufferSize());
        this.myNetData = ByteBuffer.allocate(netSize);
        this.peerNetData = ByteBuffer.allocate(netSize);
        this.peerNetData.limit(0);
        this.peerAppData = ByteBuffer.allocate(appSize);
        this.peerAppData.limit(0);
        this.writeScratch = new byte[Math.max(18_432, netSize)];
    }

    public static FragmentedTlsConnection connect(
            InetAddress address,
            int port,
            String sniHost,
            int connectTimeoutMs,
            FragmentStrategy strategy
    ) throws IOException {
        return connect(address, port, sniHost, connectTimeoutMs, HANDSHAKE_TIMEOUT_MS, strategy);
    }

    public static FragmentedTlsConnection connect(
            InetAddress address,
            int port,
            String sniHost,
            int connectTimeoutMs,
            int handshakeTimeoutMs,
            FragmentStrategy strategy
    ) throws IOException {
        FragmentStrategy effectiveStrategy = strategy != null ? strategy : FragmentStrategy.TLS_SPLIT_2_SNI;
        int effectiveHandshakeTimeoutMs = handshakeTimeoutMs > 0 ? handshakeTimeoutMs : HANDSHAKE_TIMEOUT_MS;
        Socket socket = new Socket();
        boolean success = false;
        try {
            socket.setTcpNoDelay(true);
            socket.connect(new InetSocketAddress(address, port), connectTimeoutMs);
            socket.setSoTimeout(effectiveHandshakeTimeoutMs);

            SSLEngine engine;
            try {
                engine = SSLContext.getDefault().createSSLEngine(sniHost, port);
            } catch (NoSuchAlgorithmException e) {
                throw new IOException("TLS context unavailable", e);
            }
            engine.setUseClientMode(true);
            SSLParameters params = engine.getSSLParameters();
            params.setEndpointIdentificationAlgorithm("HTTPS");
            params.setServerNames(Collections.singletonList(new SNIHostName(sniHost)));
            engine.setSSLParameters(params);

            FragmentedTlsConnection connection = new FragmentedTlsConnection(socket, engine, address, effectiveStrategy);
            try {
                connection.doHandshake(sniHost, effectiveStrategy);
            } catch (IOException e) {
                if (isCertificateFailure(e)) {
                    throw e;
                }
                throw new HandshakeException(e);
            }
            socket.setSoTimeout(0);
            success = true;
            return connection;
        } finally {
            if (!success) {
                try {
                    socket.close();
                } catch (IOException ignore) {
                }
            }
        }
    }

    private static boolean isCertificateFailure(Throwable error) {
        Throwable cur = error;
        int depth = 0;
        while (cur != null && depth++ < 8) {
            if (cur instanceof SSLPeerUnverifiedException || cur instanceof CertificateException) {
                return true;
            }
            cur = cur.getCause();
        }
        return false;
    }

    public InetAddress getRemoteAddress() {
        return remoteAddress;
    }

    public FragmentStrategy getStrategy() {
        return strategy;
    }

    public void setSoTimeout(int timeoutMs) throws IOException {
        rawSocket.setSoTimeout(timeoutMs);
    }

    private void doHandshake(String sniHost, FragmentStrategy activeStrategy) throws IOException {
        engine.beginHandshake();
        boolean firstWrap = true;
        SSLEngineResult.HandshakeStatus status = engine.getHandshakeStatus();

        while (status != SSLEngineResult.HandshakeStatus.FINISHED
                && status != SSLEngineResult.HandshakeStatus.NOT_HANDSHAKING) {
            if (closed) {
                throw new EOFException("TLS connection closed");
            }
            switch (status) {
                case NEED_TASK:
                    runDelegatedTasks();
                    status = engine.getHandshakeStatus();
                    break;

                case NEED_WRAP:
                    byte[] wrapped = wrapHandshakeRecord();
                    if (wrapped.length > 0) {
                        if (firstWrap) {
                            firstWrap = false;
                            writeClientHello(rawOut, wrapped, sniHost, activeStrategy);
                        } else {
                            rawOut.write(wrapped);
                            rawOut.flush();
                        }
                    }
                    status = engine.getHandshakeStatus();
                    break;

                case NEED_UNWRAP:
                    SSLEngineResult unwrapResult = unwrapOneStep();
                    if (unwrapResult == null) {
                        if (!readMoreNetData()) {
                            throw new EOFException("Unexpected EOF during TLS handshake");
                        }
                    } else if (unwrapResult.getStatus() == SSLEngineResult.Status.BUFFER_UNDERFLOW) {
                        if (!readMoreNetData()) {
                            throw new EOFException("Unexpected EOF during TLS handshake");
                        }
                    } else if (unwrapResult.getStatus() == SSLEngineResult.Status.BUFFER_OVERFLOW) {
                        growPeerAppData();
                    } else if (unwrapResult.getStatus() == SSLEngineResult.Status.CLOSED) {
                        throw new EOFException("TLS connection closed during handshake");
                    }
                    status = engine.getHandshakeStatus();
                    break;

                default:
                    throw new IOException("Unexpected TLS handshake status: " + status);
            }
        }
    }

    private byte[] wrapHandshakeRecord() throws IOException {
        while (true) {
            myNetData.clear();
            SSLEngineResult res = engine.wrap(EMPTY_BUFFER, myNetData);
            if (res.getStatus() == SSLEngineResult.Status.BUFFER_OVERFLOW) {
                int newCap = Math.max(myNetData.capacity() * 2, engine.getSession().getPacketBufferSize());
                myNetData = ByteBuffer.allocate(newCap);
                continue;
            }
            if (res.getStatus() == SSLEngineResult.Status.CLOSED) {
                throw new EOFException("TLS closed during wrap");
            }
            myNetData.flip();
            byte[] out = new byte[myNetData.remaining()];
            myNetData.get(out);
            return out;
        }
    }

    private SSLEngineResult unwrapOneStep() throws IOException {
        if (!peerNetData.hasRemaining()) {
            return null;
        }
        peerAppData.compact();
        try {
            return engine.unwrap(peerNetData, peerAppData);
        } finally {
            peerAppData.flip();
        }
    }

    private boolean readMoreNetData() throws IOException {
        peerNetData.compact();
        if (!peerNetData.hasRemaining()) {
            int newCap = Math.max(peerNetData.capacity() * 2, engine.getSession().getPacketBufferSize() + 4096);
            ByteBuffer grown = ByteBuffer.allocate(newCap);
            peerNetData.flip();
            grown.put(peerNetData);
            peerNetData = grown;
        }
        int n;
        try {
            n = rawIn.read(peerNetData.array(), peerNetData.position(), peerNetData.remaining());
        } catch (IOException e) {
            peerNetData.flip();
            throw e;
        }
        if (n < 0) {
            peerNetData.flip();
            return false;
        }
        peerNetData.position(peerNetData.position() + n);
        peerNetData.flip();
        return true;
    }

    private void growPeerAppData() {
        int newCap = Math.max(peerAppData.capacity() * 2, engine.getSession().getApplicationBufferSize() + peerAppData.remaining());
        ByteBuffer grown = ByteBuffer.allocate(newCap);
        grown.put(peerAppData);
        grown.flip();
        peerAppData = grown;
    }

    private void runDelegatedTasks() {
        Runnable task;
        while ((task = engine.getDelegatedTask()) != null) {
            task.run();
        }
    }

    private static void writeClientHello(
            OutputStream out,
            byte[] record,
            String sniHost,
            FragmentStrategy strategy
    ) throws IOException {
        if (strategy == FragmentStrategy.NONE || record.length < 5 || (record[0] & 0xff) != 0x16) {
            out.write(record);
            out.flush();
            return;
        }
        int recLen = ((record[3] & 0xff) << 8) | (record[4] & 0xff);
        if (recLen + 5 != record.length || recLen <= 10) {
            out.write(record);
            out.flush();
            return;
        }

        byte[] sniBytes = sniHost.getBytes(StandardCharsets.US_ASCII);
        int sniOffset = indexOf(record, 5, sniBytes);
        int splitPayloadPos = sniOffset >= 5 ? (sniOffset - 5) + (sniBytes.length / 2) : recLen / 2;
        if (splitPayloadPos < 1 || splitPayloadPos >= recLen) {
            splitPayloadPos = recLen / 2;
        }

        if (strategy == FragmentStrategy.TCP_SPLIT_SNI) {
            int splitRaw = 5 + splitPayloadPos;
            out.write(record, 0, splitRaw);
            out.flush();
            sleepQuietly(2);
            out.write(record, splitRaw, record.length - splitRaw);
            out.flush();
            return;
        }

        if (strategy == FragmentStrategy.TLS_SPLIT_3_SNI && splitPayloadPos > 1) {
            writeTlsHandshakeSlice(out, record[1], record[2], record, 5, 1);
            sleepQuietly(1);
            writeTlsHandshakeSlice(out, record[1], record[2], record, 6, splitPayloadPos - 1);
            sleepQuietly(1);
            writeTlsHandshakeSlice(out, record[1], record[2], record, 5 + splitPayloadPos, recLen - splitPayloadPos);
            return;
        }

        writeTlsHandshakeSlice(out, record[1], record[2], record, 5, splitPayloadPos);
        sleepQuietly(2);
        writeTlsHandshakeSlice(out, record[1], record[2], record, 5 + splitPayloadPos, recLen - splitPayloadPos);
    }

    private static void writeTlsHandshakeSlice(
            OutputStream out,
            byte verMajor,
            byte verMinor,
            byte[] src,
            int offset,
            int length
    ) throws IOException {
        byte[] slice = new byte[5 + length];
        slice[0] = 0x16;
        slice[1] = verMajor;
        slice[2] = verMinor;
        slice[3] = (byte) ((length >> 8) & 0xff);
        slice[4] = (byte) (length & 0xff);
        System.arraycopy(src, offset, slice, 5, length);
        out.write(slice);
        out.flush();
    }

    private static void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static int indexOf(byte[] haystack, int start, byte[] needle) {
        if (needle.length == 0 || haystack.length - start < needle.length) {
            return -1;
        }
        int limit = haystack.length - needle.length;
        outer:
        for (int i = start; i <= limit; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }

    public void write(byte[] data, int off, int len) throws IOException {
        if (len <= 0) {
            return;
        }
        if (closed) {
            throw new IOException("TLS connection closed");
        }
        synchronized (writeLock) {
            ByteBuffer src = ByteBuffer.wrap(data, off, len);
            while (src.hasRemaining()) {
                int outLen;
                synchronized (engineLock) {
                    if (closed) {
                        throw new IOException("TLS connection closed");
                    }
                    myNetData.clear();
                    SSLEngineResult res = engine.wrap(src, myNetData);
                    if (res.getStatus() == SSLEngineResult.Status.BUFFER_OVERFLOW) {
                        int newCap = Math.max(myNetData.capacity() * 2, engine.getSession().getPacketBufferSize());
                        myNetData = ByteBuffer.allocate(newCap);
                        continue;
                    }
                    if (res.getStatus() == SSLEngineResult.Status.CLOSED) {
                        throw new IOException("TLS connection closed");
                    }
                    if (res.getHandshakeStatus() == SSLEngineResult.HandshakeStatus.NEED_TASK) {
                        runDelegatedTasks();
                    }
                    myNetData.flip();
                    outLen = myNetData.remaining();
                    if (outLen == 0 && res.bytesConsumed() == 0) {
                        if (res.getHandshakeStatus() == SSLEngineResult.HandshakeStatus.NEED_TASK) {
                            continue;
                        }
                        throw new IOException("TLS wrap made no progress: " + res.getStatus() + "/" + res.getHandshakeStatus());
                    }
                    if (outLen > 0) {
                        if (writeScratch.length < outLen) {
                            writeScratch = new byte[Math.max(outLen, writeScratch.length * 2)];
                        }
                        myNetData.get(writeScratch, 0, outLen);
                    }
                }
                if (outLen > 0) {
                    rawOut.write(writeScratch, 0, outLen);
                }
            }
            rawOut.flush();
        }
    }

    public int read(byte[] dst, int off, int len) throws IOException {
        if (len == 0) {
            return 0;
        }
        synchronized (readLock) {
            if (peerAppData.hasRemaining()) {
                int count = Math.min(len, peerAppData.remaining());
                peerAppData.get(dst, off, count);
                return count;
            }
            while (true) {
                boolean needNetworkRead = false;
                boolean sawClosed = false;
                boolean needWrap = false;
                int copied = 0;

                synchronized (engineLock) {
                    if (peerAppData.hasRemaining()) {
                        copied = Math.min(len, peerAppData.remaining());
                        peerAppData.get(dst, off, copied);
                    } else if (!peerNetData.hasRemaining()) {
                        if (closed) {
                            return -1;
                        }
                        needNetworkRead = true;
                    } else {
                        SSLEngineResult res = unwrapOneStep();
                        if (res == null) {
                            needNetworkRead = true;
                        } else {
                            if (res.getHandshakeStatus() == SSLEngineResult.HandshakeStatus.NEED_TASK) {
                                runDelegatedTasks();
                            }
                            if (engine.getHandshakeStatus() == SSLEngineResult.HandshakeStatus.NEED_WRAP) {
                                needWrap = true;
                            }
                            SSLEngineResult.Status st = res.getStatus();
                            if (st == SSLEngineResult.Status.BUFFER_OVERFLOW) {
                                growPeerAppData();
                            } else if (st == SSLEngineResult.Status.BUFFER_UNDERFLOW) {
                                needNetworkRead = true;
                            } else if (st == SSLEngineResult.Status.CLOSED) {
                                sawClosed = true;
                            }
                        }
                        if (peerAppData.hasRemaining()) {
                            copied = Math.min(len, peerAppData.remaining());
                            peerAppData.get(dst, off, copied);
                        }
                    }
                }

                if (needWrap) {
                    flushPendingHandshakeWraps(sawClosed);
                }

                if (copied > 0) {
                    return copied;
                }

                if (sawClosed) {
                    return -1;
                }

                if (needNetworkRead) {
                    if (!readMoreNetData()) {
                        return -1;
                    }
                }
            }
        }
    }

    private void flushPendingHandshakeWraps(boolean ignoreCloseErrors) throws IOException {
        synchronized (writeLock) {
            while (true) {
                byte[] wrapped;
                synchronized (engineLock) {
                    if (closed) {
                        return;
                    }
                    if (engine.getHandshakeStatus() == SSLEngineResult.HandshakeStatus.NEED_TASK) {
                        runDelegatedTasks();
                    }
                    if (engine.getHandshakeStatus() != SSLEngineResult.HandshakeStatus.NEED_WRAP) {
                        return;
                    }
                    try {
                        wrapped = wrapHandshakeRecord();
                    } catch (IOException e) {
                        if (ignoreCloseErrors) {
                            return;
                        }
                        throw e;
                    }
                }
                if (wrapped.length > 0) {
                    try {
                        rawOut.write(wrapped);
                        rawOut.flush();
                    } catch (IOException e) {
                        if (ignoreCloseErrors) {
                            return;
                        }
                        throw e;
                    }
                } else {
                    return;
                }
            }
        }
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        try {
            synchronized (engineLock) {
                engine.closeOutbound();
            }
        } catch (Throwable ignore) {
        }
        try {
            rawSocket.close();
        } catch (IOException ignore) {
        }
    }
}
