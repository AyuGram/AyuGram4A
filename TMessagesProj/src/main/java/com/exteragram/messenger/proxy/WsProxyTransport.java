/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.proxy;

import android.content.SharedPreferences;
import android.os.SystemClock;
import android.text.TextUtils;
import android.util.Base64;

import com.exteragram.messenger.ExteraConfig;
import com.exteragram.messenger.WsProxyMode;
import com.exteragram.messenger.utils.network.RemoteUtils;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.FileLog;
import org.telegram.messenger.MessagesController;
import org.telegram.tgnet.ConnectionsManager;
import org.telegram.utils.proxy.ProxySettings;

import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.IDN;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Pattern;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

public final class WsProxyTransport {

    private static final String WS_GUID = "258EAFA5-E914-47DA-95CA-C5AB0DC85B11";
    private static final String USER_AGENT = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36";
    private static final int CONNECT_TIMEOUT_MS = 3_500;
    private static final int CUSTOM_CONNECT_TIMEOUT_MS = 8_000;
    private static final int TLS_HANDSHAKE_TIMEOUT_MS = 6_000;
    private static final int CUSTOM_TLS_HANDSHAKE_TIMEOUT_MS = 10_000;
    private static final int HANDSHAKE_TIMEOUT_MS = 15_000;
    private static final int FIRST_RESPONSE_TIMEOUT_MS = 6_000;
    private static final int CUSTOM_FIRST_RESPONSE_TIMEOUT_MS = 15_000;
    private static final int KEEPALIVE_READ_TIMEOUT_MS = 45_000;
    private static final int PONG_TIMEOUT_MS = 15_000;
    private static final long FAILED_COOLDOWN_MS = 90_000L;
    private static final long STALL_COOLDOWN_MS = 45_000L;
    private static final long DC_BACKOFF_MS = 15_000L;
    private static final long CUSTOM_FAILED_COOLDOWN_MS = 3_000L;
    private static final long CUSTOM_STALL_COOLDOWN_MS = 3_000L;
    private static final long CUSTOM_DC_BACKOFF_MS = 3_000L;
    private static final long DNS_CACHE_TTL_MS = 5 * 60_000L;
    private static final long DNS_NEGATIVE_CACHE_TTL_MS = 30_000L;
    private static final int FAILED_ENDPOINTS_PRUNE_THRESHOLD = 64;
    private static final long RACE_STAGGER_MS = 200L;
    private static final int MAX_RACE_CANDIDATES = 3;
    private static final int MAX_CLIENTS = 64;
    private static final int MAX_WS_FRAME_SIZE = 16 * 1024 * 1024;
    private static final int BUFFER_SIZE = 32 * 1024;
    private static final Pattern IP_LITERAL_PATTERN = Pattern.compile("^[0-9a-fA-F:.]+$");
    private static final FragmentedTlsConnection.FragmentStrategy[] STRATEGIES = FragmentedTlsConnection.FragmentStrategy.values();

    private static final Object STATIC_LOCK = new Object();
    private static WsProxyTransport instance;
    private static final AtomicReference<FragmentedTlsConnection.FragmentStrategy> activeStrategy =
            new AtomicReference<>(FragmentedTlsConnection.FragmentStrategy.TLS_SPLIT_2_SNI);
    private static final AtomicReference<FragmentedTlsConnection.FragmentStrategy> customActiveStrategy =
            new AtomicReference<>(FragmentedTlsConnection.FragmentStrategy.NONE);
    private static final ConcurrentHashMap<Integer, EndpointCandidate> preferredEndpointByDc = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Long> failedEndpoints = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<Integer, Long> dcAllFailedAt = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, DnsCacheEntry> dnsCache = new ConcurrentHashMap<>();

    private static final AtomicLong totalConnections = new AtomicLong();
    private static final AtomicLong activeConnections = new AtomicLong();
    private static final AtomicLong bytesUp = new AtomicLong();
    private static final AtomicLong bytesDown = new AtomicLong();
    private static final AtomicLong fragmentedHandshakes = new AtomicLong();
    private static final AtomicLong fallbackHandshakes = new AtomicLong();
    private static final AtomicLong stalledConnections = new AtomicLong();
    private static final AtomicLong pingsSent = new AtomicLong();
    private static volatile String lastConnectedHost = "";
    private static volatile String lastConnectedIp = "";
    private static volatile int lastDcId;
    private static volatile String lastError = "";
    private static volatile long lastHandshakeMs;
    private static final CopyOnWriteArrayList<Runnable> stateListeners = new CopyOnWriteArrayList<>();
    private static final AtomicBoolean stateNotifyScheduled = new AtomicBoolean();

    private final ServerSocket serverSocket;
    private final byte[] secretBytes;
    private final String secretHex;
    private final ExecutorService executor;
    private final ExecutorService raceExecutor;
    private final Thread acceptThread;
    private final Set<ActiveConnection> connections = new HashSet<>();
    private final SecureRandom random = new SecureRandom();
    private volatile boolean stopped;

    public static final class LocalEndpoint {
        public final int port;
        public final String secretHex;

        LocalEndpoint(int port, String secretHex) {
            this.port = port;
            this.secretHex = secretHex;
        }
    }

    private static final class EndpointCandidate {
        final InetAddress address;
        final int port;
        final String sniHost;
        final String path;
        final boolean custom;

        EndpointCandidate(InetAddress address, int port, String sniHost, String path, boolean custom) {
            this.address = address;
            this.port = port;
            this.sniHost = sniHost;
            this.path = path;
            this.custom = custom;
        }

        String cooldownKey(int rawDcId) {
            return rawDcId + "|" + address.getHostAddress() + ":" + port + "|" + sniHost;
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) {
                return true;
            }
            if (!(o instanceof EndpointCandidate)) {
                return false;
            }
            EndpointCandidate that = (EndpointCandidate) o;
            return port == that.port
                    && custom == that.custom
                    && Objects.equals(address, that.address)
                    && Objects.equals(sniHost, that.sniHost)
                    && Objects.equals(path, that.path);
        }

        @Override
        public int hashCode() {
            return Objects.hash(address, port, sniHost, path, custom);
        }
    }

    private static final class CustomRelaySpec {
        static final int HOST_PLAIN = 0;
        static final int HOST_WILDCARD = 1;
        static final int HOST_TEMPLATE = 2;

        final String host;
        final int port;
        final String pathAndQuery;
        final int hostMode;

        CustomRelaySpec(String host, int port, String pathAndQuery, int hostMode) {
            this.host = host;
            this.port = port;
            this.pathAndQuery = pathAndQuery;
            this.hostMode = hostMode;
        }
    }

    private static final class CustomRelayTarget {
        final String sniHost;
        final int port;
        final String path;

        CustomRelayTarget(String sniHost, int port, String path) {
            this.sniHost = sniHost;
            this.port = port;
            this.path = path;
        }
    }

    private static final class DnsCacheEntry {
        final List<InetAddress> addresses;
        final long expiresAtMs;

        DnsCacheEntry(List<InetAddress> addresses, long expiresAtMs) {
            this.addresses = addresses;
            this.expiresAtMs = expiresAtMs;
        }
    }

    private static final class UpstreamSession {
        final FragmentedTlsConnection tlsConn;
        final BufferedTlsReader tlsReader;
        final EndpointCandidate endpoint;
        final FragmentedTlsConnection.FragmentStrategy strategy;
        final long handshakeMs;

        UpstreamSession(
                FragmentedTlsConnection tlsConn,
                BufferedTlsReader tlsReader,
                EndpointCandidate endpoint,
                FragmentedTlsConnection.FragmentStrategy strategy,
                long handshakeMs
        ) {
            this.tlsConn = tlsConn;
            this.tlsReader = tlsReader;
            this.endpoint = endpoint;
            this.strategy = strategy;
            this.handshakeMs = handshakeMs;
        }
    }

    private static final class ActiveConnection {
        final int rawDcId;
        final EndpointCandidate endpoint;
        final FragmentedTlsConnection.FragmentStrategy strategy;
        final Socket clientSocket;
        final FragmentedTlsConnection tlsConn;
        final Object wsWriteLock = new Object();
        final AtomicBoolean closed = new AtomicBoolean(false);
        final byte[] controlFrameBuf = new byte[6 + 125];
        volatile long lastActivityAtMs;
        volatile boolean receivedFirstData;
        volatile boolean sentAppData;
        volatile long sentAppDataAtMs;
        volatile boolean awaitingPong;

        ActiveConnection(
                int rawDcId,
                EndpointCandidate endpoint,
                FragmentedTlsConnection.FragmentStrategy strategy,
                Socket clientSocket,
                FragmentedTlsConnection tlsConn
        ) {
            this.rawDcId = rawDcId;
            this.endpoint = endpoint;
            this.strategy = strategy;
            this.clientSocket = clientSocket;
            this.tlsConn = tlsConn;
            this.lastActivityAtMs = SystemClock.elapsedRealtime();
        }
    }

    private static final class BufferedTlsReader {
        private final FragmentedTlsConnection tls;
        private final byte[] buffer = new byte[8192];
        private int pos;
        private int limit;

        BufferedTlsReader(FragmentedTlsConnection tls) {
            this.tls = tls;
        }

        String readHttpHeaders(int maxBytes) throws IOException {
            ByteArrayOutputStream out = new ByteArrayOutputStream(512);
            int matched = 0;
            while (out.size() < maxBytes) {
                if (pos >= limit) {
                    int n = tls.read(buffer, 0, buffer.length);
                    if (n < 0) {
                        throw new EOFException("EOF reading WebSocket upgrade headers");
                    }
                    pos = 0;
                    limit = n;
                }
                while (pos < limit && out.size() < maxBytes) {
                    byte b = buffer[pos++];
                    out.write(b);
                    if (matched == 0 && b == '\r') {
                        matched = 1;
                    } else if (matched == 1 && b == '\n') {
                        matched = 2;
                    } else if (matched == 2 && b == '\r') {
                        matched = 3;
                    } else if (matched == 3 && b == '\n') {
                        return out.toString(StandardCharsets.ISO_8859_1.name());
                    } else {
                        matched = (b == '\r') ? 1 : 0;
                    }
                }
            }
            throw new IOException("WebSocket upgrade headers too large");
        }

        int readByte() throws IOException {
            if (pos < limit) {
                return buffer[pos++] & 0xff;
            }
            int n = tls.read(buffer, 0, buffer.length);
            if (n < 0) {
                throw new EOFException("Unexpected EOF on WebSocket stream");
            }
            pos = 0;
            limit = n;
            return buffer[pos++] & 0xff;
        }

        void readFully(byte[] dst, int off, int len) throws IOException {
            int remaining = len;
            int offset = off;
            while (remaining > 0) {
                if (pos < limit) {
                    int copy = Math.min(remaining, limit - pos);
                    System.arraycopy(buffer, pos, dst, offset, copy);
                    pos += copy;
                    offset += copy;
                    remaining -= copy;
                } else {
                    int n = tls.read(dst, offset, remaining);
                    if (n < 0) {
                        throw new EOFException("Unexpected EOF on WebSocket stream");
                    }
                    offset += n;
                    remaining -= n;
                }
            }
        }
    }

    private WsProxyTransport() throws IOException {
        this.serverSocket = new ServerSocket(0, MAX_CLIENTS, InetAddress.getByName("127.0.0.1"));
        this.secretBytes = new byte[16];
        this.random.nextBytes(this.secretBytes);
        this.secretHex = bytesToHex(this.secretBytes);
        this.executor = new ThreadPoolExecutor(
                0,
                MAX_CLIENTS * 2 + 16,
                60L,
                TimeUnit.SECONDS,
                new SynchronousQueue<>(),
                daemonThreadFactory("WsProxyWorker")
        );
        this.raceExecutor = new ThreadPoolExecutor(
                0,
                16,
                30L,
                TimeUnit.SECONDS,
                new SynchronousQueue<>(),
                daemonThreadFactory("WsProxyRace")
        );
        this.acceptThread = new Thread(this::acceptLoop, "WsProxyAccept");
        this.acceptThread.setDaemon(true);
    }

    private static ThreadFactory daemonThreadFactory(String prefix) {
        AtomicInteger counter = new AtomicInteger(1);
        return r -> {
            Thread t = new Thread(r, prefix + "-" + counter.getAndIncrement());
            t.setDaemon(true);
            return t;
        };
    }

    public static boolean shouldUse() {
        WsProxyMode mode = ExteraConfig.getWsProxyMode();
        if (mode == WsProxyMode.OFF) {
            return false;
        }
        if (ApplicationLoader.isProxyDisabledForNetwork()) {
            return false;
        }
        if (mode == WsProxyMode.ALWAYS) {
            return true;
        }
        return WsProxyAutoController.isAutoEngaged();
    }

    public static boolean isCustomProxyEnabled() {
        if (ApplicationLoader.applicationContext == null) {
            return false;
        }
        SharedPreferences preferences = MessagesController.getGlobalMainSettings();
        if (!preferences.getBoolean("proxy_enabled", false)) {
            return false;
        }
        return ProxySettings.fromSharedPreferences(preferences).isValid();
    }

    public static void addStateListener(Runnable listener) {
        if (listener != null) {
            stateListeners.addIfAbsent(listener);
        }
    }

    public static void removeStateListener(Runnable listener) {
        if (listener != null) {
            stateListeners.remove(listener);
        }
    }

    public static void notifyStateChanged() {
        if (stateListeners.isEmpty()) {
            return;
        }
        if (!stateNotifyScheduled.compareAndSet(false, true)) {
            return;
        }
        AndroidUtilities.runOnUIThread(() -> {
            stateNotifyScheduled.set(false);
            for (Runnable listener : stateListeners) {
                listener.run();
            }
        });
    }

    public static LocalEndpoint startEndpoint() {
        synchronized (STATIC_LOCK) {
            if (instance != null && !instance.stopped && !instance.serverSocket.isClosed()) {
                return new LocalEndpoint(instance.serverSocket.getLocalPort(), instance.secretHex);
            }
            if (instance != null) {
                instance.stopInternal();
                instance = null;
                clearConnectedDisplayState();
                notifyStateChanged();
            }
            try {
                instance = new WsProxyTransport();
                instance.startInternal();
                notifyStateChanged();
                return new LocalEndpoint(instance.serverSocket.getLocalPort(), instance.secretHex);
            } catch (Exception e) {
                lastError = String.valueOf(e);
                FileLog.e(e);
                if (instance != null) {
                    instance.stopInternal();
                    instance = null;
                }
                return null;
            }
        }
    }

    public static int start() {
        LocalEndpoint endpoint = startEndpoint();
        return endpoint != null ? endpoint.port : 0;
    }

    public static void stop() {
        synchronized (STATIC_LOCK) {
            if (instance != null) {
                instance.stopInternal();
                instance = null;
                clearConnectedDisplayState();
                notifyStateChanged();
            }
        }
    }

    public static boolean isRunning() {
        synchronized (STATIC_LOCK) {
            return instance != null && !instance.stopped && !instance.serverSocket.isClosed();
        }
    }

    public static int getLocalPort() {
        synchronized (STATIC_LOCK) {
            if (instance != null && !instance.stopped && !instance.serverSocket.isClosed()) {
                return instance.serverSocket.getLocalPort();
            }
            return 0;
        }
    }

    public static String getSecretHex() {
        synchronized (STATIC_LOCK) {
            return instance != null ? instance.secretHex : "";
        }
    }

    public static void onNetworkChanged() {
        resetCachesAndDropActiveConnections();
    }

    public static void onRelayConfigChanged() {
        resetCachesAndDropActiveConnections();
    }

    private static void resetCachesAndDropActiveConnections() {
        activeStrategy.set(FragmentedTlsConnection.FragmentStrategy.TLS_SPLIT_2_SNI);
        customActiveStrategy.set(FragmentedTlsConnection.FragmentStrategy.NONE);
        preferredEndpointByDc.clear();
        failedEndpoints.clear();
        dcAllFailedAt.clear();
        dnsCache.clear();
        clearConnectedDisplayState();
        WsProxyTransport current;
        synchronized (STATIC_LOCK) {
            current = instance;
        }
        if (current != null && !current.stopped) {
            current.closeAllActiveConnectionsAsync();
        }
        notifyStateChanged();
    }

    private static void clearConnectedDisplayState() {
        lastConnectedHost = "";
        lastConnectedIp = "";
        lastDcId = 0;
        lastHandshakeMs = 0L;
    }

    public static void applyCurrentSettings() {
        if (ApplicationLoader.applicationContext == null) {
            return;
        }
        if (!isCustomProxyEnabled()) {
            ConnectionsManager.setProxySettings(false, null);
        }
    }

    public static boolean isValidCustomRelay(String input) {
        if (input == null) {
            return true;
        }
        String trimmed = input.trim();
        if (trimmed.isEmpty()) {
            return true;
        }
        return parseCustomRelay(trimmed) != null;
    }

    public static String normalizeCustomRelay(String input) {
        if (input == null) {
            return "";
        }
        String trimmed = input.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        CustomRelaySpec spec = parseCustomRelay(trimmed);
        if (spec == null) {
            return "";
        }
        StringBuilder out = new StringBuilder(spec.host);
        if (spec.port != 443) {
            out.append(':').append(spec.port);
        }
        if (!spec.pathAndQuery.isEmpty() && !"/".equals(spec.pathAndQuery)) {
            out.append(spec.pathAndQuery);
        }
        return out.toString();
    }

    private static CustomRelaySpec parseCustomRelay(String input) {
        if (input == null) {
            return null;
        }
        String value = input.trim();
        if (value.isEmpty() || value.length() > 512) {
            return null;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c <= 0x20 || c == 0x7f || c == '#') {
                return null;
            }
        }
        String lower = value.toLowerCase(Locale.US);
        if (lower.startsWith("https://")) {
            value = value.substring(8);
        } else if (lower.startsWith("wss://")) {
            value = value.substring(6);
        } else if (lower.contains("://")) {
            return null;
        }
        int pathStart = value.indexOf('/');
        int queryStart = value.indexOf('?');
        int splitIdx = -1;
        if (pathStart >= 0 && queryStart >= 0) {
            splitIdx = Math.min(pathStart, queryStart);
        } else if (pathStart >= 0) {
            splitIdx = pathStart;
        } else if (queryStart >= 0) {
            splitIdx = queryStart;
        }
        String authority = splitIdx >= 0 ? value.substring(0, splitIdx) : value;
        String pathAndQuery = splitIdx >= 0 ? value.substring(splitIdx) : "";
        for (int i = 0; i < pathAndQuery.length(); i++) {
            char c = pathAndQuery.charAt(i);
            if (c <= 0x20 || c >= 0x7f) {
                return null;
            }
        }
        if (!pathAndQuery.isEmpty() && pathAndQuery.charAt(0) == '?') {
            pathAndQuery = "/" + pathAndQuery;
        }
        if (authority.isEmpty() || authority.indexOf('@') >= 0) {
            return null;
        }
        String host = authority;
        int port = 443;
        int colon = authority.lastIndexOf(':');
        if (colon >= 0) {
            if (authority.indexOf(':') != colon) {
                return null;
            }
            host = authority.substring(0, colon);
            String portStr = authority.substring(colon + 1);
            if (portStr.isEmpty()) {
                return null;
            }
            for (int i = 0; i < portStr.length(); i++) {
                char c = portStr.charAt(i);
                if (c < '0' || c > '9') {
                    return null;
                }
            }
            try {
                port = Integer.parseInt(portStr);
            } catch (NumberFormatException e) {
                return null;
            }
            if (port < 1 || port > 65535) {
                return null;
            }
        }
        if (host.startsWith("*.")) {
            String base = normalizeDomainHost(host.substring(2));
            if (base == null || base.length() + 5 > 253) {
                return null;
            }
            return new CustomRelaySpec("*." + base, port, pathAndQuery, CustomRelaySpec.HOST_WILDCARD);
        }
        if (host.indexOf('{') >= 0 || host.indexOf('}') >= 0) {
            String templateHost = normalizeTemplateHost(host);
            if (templateHost == null) {
                return null;
            }
            return new CustomRelaySpec(templateHost, port, pathAndQuery, CustomRelaySpec.HOST_TEMPLATE);
        }
        String plainHost = normalizeDomainHost(host);
        if (plainHost == null) {
            return null;
        }
        return new CustomRelaySpec(plainHost, port, pathAndQuery, CustomRelaySpec.HOST_PLAIN);
    }

    private static String normalizeDomainHost(String rawHost) {
        if (rawHost == null || rawHost.isEmpty()) {
            return null;
        }
        String host = rawHost;
        if (host.endsWith(".")) {
            host = host.substring(0, host.length() - 1);
        }
        try {
            host = IDN.toASCII(host, IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.US);
        } catch (Exception e) {
            return null;
        }
        for (int i = 0; i < host.length(); i++) {
            char c = host.charAt(i);
            if (c <= 0x20 || c >= 0x7f) {
                return null;
            }
        }
        if (host.isEmpty() || host.length() > 253 || host.indexOf('.') <= 0 || host.indexOf(':') >= 0) {
            return null;
        }
        if (host.matches("[0-9.]+")) {
            return null;
        }
        String[] labels = host.split("\\.", -1);
        for (String label : labels) {
            if (label.isEmpty() || label.length() > 63 || label.startsWith("-") || label.endsWith("-")) {
                return null;
            }
            for (int i = 0; i < label.length(); i++) {
                char c = label.charAt(i);
                if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-')) {
                    return null;
                }
            }
        }
        return host;
    }

    private static String normalizeTemplateHost(String rawHost) {
        if (rawHost == null || rawHost.isEmpty()) {
            return null;
        }
        String host = rawHost;
        if (host.endsWith(".")) {
            host = host.substring(0, host.length() - 1);
        }
        String[] rawLabels = host.split("\\.", -1);
        if (rawLabels.length < 2) {
            return null;
        }
        String last = rawLabels[rawLabels.length - 1];
        if (last.indexOf('{') >= 0 || last.indexOf('}') >= 0) {
            return null;
        }
        StringBuilder normalized = new StringBuilder(host.length());
        boolean hasPlaceholder = false;
        for (int idx = 0; idx < rawLabels.length; idx++) {
            String rawLabel = rawLabels[idx];
            if (rawLabel.isEmpty()) {
                return null;
            }
            String outLabel;
            if (rawLabel.indexOf('{') >= 0 || rawLabel.indexOf('}') >= 0) {
                outLabel = rawLabel.toLowerCase(Locale.US);
                String sample = outLabel.replace("{dc}", "2").replace("{kws}", "kws2-1");
                if (sample.equals(outLabel) || sample.indexOf('{') >= 0 || sample.indexOf('}') >= 0) {
                    return null;
                }
                if (sample.isEmpty() || sample.length() > 63 || sample.startsWith("-") || sample.endsWith("-")) {
                    return null;
                }
                for (int i = 0; i < sample.length(); i++) {
                    char c = sample.charAt(i);
                    if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-')) {
                        return null;
                    }
                }
                hasPlaceholder = true;
            } else {
                try {
                    outLabel = IDN.toASCII(rawLabel, IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.US);
                } catch (Exception e) {
                    return null;
                }
                if (outLabel.isEmpty() || outLabel.length() > 63 || outLabel.startsWith("-") || outLabel.endsWith("-")) {
                    return null;
                }
                for (int i = 0; i < outLabel.length(); i++) {
                    char c = outLabel.charAt(i);
                    if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '-')) {
                        return null;
                    }
                }
            }
            if (idx > 0) {
                normalized.append('.');
            }
            normalized.append(outLabel);
        }
        if (!hasPlaceholder) {
            return null;
        }
        String result = normalized.toString();
        String sampleHost = result.replace("{dc}", "2").replace("{kws}", "kws2-1");
        if (normalizeDomainHost(sampleHost) == null) {
            return null;
        }
        return result;
    }

    public static long getTotalConnections() {
        return totalConnections.get();
    }

    public static long getActiveConnections() {
        return activeConnections.get();
    }

    public static long getBytesUp() {
        return bytesUp.get();
    }

    public static long getBytesDown() {
        return bytesDown.get();
    }

    public static long getFragmentedHandshakes() {
        return fragmentedHandshakes.get();
    }

    public static long getFallbackHandshakes() {
        return fallbackHandshakes.get();
    }

    public static long getStalledConnections() {
        return stalledConnections.get();
    }

    public static long getPingsSent() {
        return pingsSent.get();
    }

    public static String getLastConnectedHost() {
        return lastConnectedHost;
    }

    public static String getLastConnectedIp() {
        return lastConnectedIp;
    }

    public static int getLastDcId() {
        return lastDcId;
    }

    public static String getLastError() {
        return lastError;
    }

    public static long getLastHandshakeMs() {
        return lastHandshakeMs;
    }

    public static String getActiveStrategyName() {
        String customRelay = ExteraConfig.getWsProxyCustomRelay();
        if (!TextUtils.isEmpty(customRelay) && parseCustomRelay(customRelay) != null) {
            return customActiveStrategy.get().name();
        }
        return activeStrategy.get().name();
    }

    public static int getCachedEndpointCount() {
        return preferredEndpointByDc.size();
    }

    public static int getCooldownCount() {
        long now = SystemClock.elapsedRealtime();
        int count = 0;
        for (Long expiry : failedEndpoints.values()) {
            if (expiry != null && expiry > now) {
                count++;
            }
        }
        return count;
    }

    private void startInternal() {
        acceptThread.start();
    }

    private void closeAllActiveConnectionsAsync() {
        List<ActiveConnection> toClose;
        synchronized (connections) {
            if (connections.isEmpty()) {
                return;
            }
            toClose = new ArrayList<>(connections);
        }
        Runnable task = () -> {
            for (ActiveConnection conn : toClose) {
                closeActiveConnection(conn);
            }
        };
        try {
            executor.execute(task);
        } catch (RejectedExecutionException e) {
            task.run();
        }
    }

    private void stopInternal() {
        if (stopped) {
            return;
        }
        stopped = true;
        try {
            serverSocket.close();
        } catch (IOException ignore) {
        }
        List<ActiveConnection> toClose;
        synchronized (connections) {
            toClose = new ArrayList<>(connections);
            connections.clear();
        }
        for (ActiveConnection conn : toClose) {
            closeActiveConnection(conn);
        }
        executor.shutdownNow();
        raceExecutor.shutdownNow();
    }

    private void acceptLoop() {
        while (!stopped) {
            try {
                Socket clientSocket = serverSocket.accept();
                if (stopped) {
                    closeQuietly(clientSocket);
                    return;
                }
                if (clientSocket.getInetAddress() == null || !clientSocket.getInetAddress().isLoopbackAddress()) {
                    closeQuietly(clientSocket);
                    continue;
                }
                try {
                    executor.execute(() -> handleClient(clientSocket));
                } catch (RejectedExecutionException e) {
                    closeQuietly(clientSocket);
                }
            } catch (Exception e) {
                if (!stopped) {
                    lastError = String.valueOf(e);
                    FileLog.e(e);
                }
                return;
            }
        }
    }

    private void handleClient(Socket clientSocket) {
        FragmentedTlsConnection tlsConn = null;
        ActiveConnection active = null;
        try {
            clientSocket.setTcpNoDelay(true);
            clientSocket.setSoTimeout(HANDSHAKE_TIMEOUT_MS);
            InputStream clientIn = clientSocket.getInputStream();
            OutputStream clientOut = clientSocket.getOutputStream();

            byte[] init = readExact(clientIn, 64);

            byte[] clientDecKey = deriveSecretKey(init, 8, false, secretBytes);
            byte[] clientDecIv = slice(init, 40, 16);
            byte[] clientEncKey = deriveSecretKey(init, 55, true, secretBytes);
            byte[] clientEncIv = reversedSlice(init, 23, 16);

            Cipher clientDecCipher = createCtrCipher(Cipher.DECRYPT_MODE, clientDecKey, clientDecIv);
            Cipher clientEncCipher = createCtrCipher(Cipher.ENCRYPT_MODE, clientEncKey, clientEncIv);

            byte[] decrypted = clientDecCipher.update(init);
            if (decrypted == null || decrypted.length != 64 || !isSupportedProtocolTag(decrypted)) {
                closeQuietly(clientSocket);
                return;
            }

            short rawDcId = (short) ((decrypted[60] & 0xff) | ((decrypted[61] & 0xff) << 8));
            boolean isMedia = rawDcId < 0;
            int absDc = Math.abs((int) rawDcId);
            boolean isTest = absDc >= 10000;
            int dcId = isTest ? absDc - 10000 : absDc;
            if (dcId < 1 || dcId > 5) {
                closeQuietly(clientSocket);
                return;
            }

            UpstreamSession session = connectToDc(rawDcId, dcId, isMedia, isTest);
            if (session == null) {
                closeQuietly(clientSocket);
                return;
            }
            tlsConn = session.tlsConn;
            BufferedTlsReader tlsReader = session.tlsReader;

            byte[] wsInit = generatePlainInit(decrypted);
            byte[] wsEncKey = slice(wsInit, 8, 32);
            byte[] wsEncIv = slice(wsInit, 40, 16);
            byte[] wsDecKey = reversedSlice(wsInit, 55, 32);
            byte[] wsDecIv = reversedSlice(wsInit, 23, 16);

            Cipher wsEncCipher = createCtrCipher(Cipher.ENCRYPT_MODE, wsEncKey, wsEncIv);
            Cipher wsDecCipher = createCtrCipher(Cipher.DECRYPT_MODE, wsDecKey, wsDecIv);

            byte[] wsInitEnc = wsEncCipher.update(wsInit);
            System.arraycopy(wsInitEnc, 56, wsInit, 56, 8);

            active = new ActiveConnection(rawDcId, session.endpoint, session.strategy, clientSocket, tlsConn);
            synchronized (connections) {
                if (stopped || connections.size() >= MAX_CLIENTS) {
                    active = null;
                    closeQuietly(clientSocket);
                    tlsConn.close();
                    return;
                }
                connections.add(active);
                totalConnections.incrementAndGet();
                activeConnections.incrementAndGet();
            }

            byte[] uploadBuf = new byte[14 + BUFFER_SIZE];
            byte[] uploadMask = new byte[4];
            System.arraycopy(wsInit, 0, uploadBuf, 14, wsInit.length);
            writeBufferedWsFrame(active, 0x82, uploadBuf, wsInit.length, uploadMask);
            bytesUp.addAndGet(wsInit.length);
            int currentDc = lastDcId;
            boolean shouldUpdateDisplay = TextUtils.isEmpty(lastConnectedHost)
                    || (rawDcId > 0 && currentDc <= 0)
                    || (rawDcId == currentDc);
            if (shouldUpdateDisplay) {
                String prevHost = lastConnectedHost;
                long prevHandshakeMs = lastHandshakeMs;
                lastConnectedHost = session.endpoint.sniHost;
                lastConnectedIp = session.endpoint.address.getHostAddress();
                lastDcId = rawDcId;
                lastHandshakeMs = session.handshakeMs;
                if (!TextUtils.equals(prevHost, lastConnectedHost) || prevHandshakeMs == 0L) {
                    notifyStateChanged();
                }
            }

            clientSocket.setSoTimeout(0);
            tlsConn.setSoTimeout(active.endpoint.custom ? CUSTOM_FIRST_RESPONSE_TIMEOUT_MS : FIRST_RESPONSE_TIMEOUT_MS);

            final ActiveConnection activeRef = active;
            try {
                executor.execute(() -> downloadLoop(activeRef, tlsReader, wsDecCipher, clientEncCipher, clientOut));
            } catch (RejectedExecutionException e) {
                closeActiveConnection(activeRef);
                return;
            }
            uploadLoop(activeRef, clientIn, clientDecCipher, wsEncCipher, uploadBuf, uploadMask);
        } catch (Exception e) {
            if (!stopped) {
                lastError = e.getClass().getSimpleName() + ": " + e.getMessage();
            }
            if (active != null) {
                closeActiveConnection(active);
            } else {
                closeQuietly(clientSocket);
                if (tlsConn != null) {
                    tlsConn.close();
                }
            }
        }
    }

    private void uploadLoop(
            ActiveConnection active,
            InputStream clientIn,
            Cipher clientDecCipher,
            Cipher wsEncCipher,
            byte[] frameBuf,
            byte[] mask
    ) {
        try {
            while (!stopped && !active.closed.get()) {
                int n = clientIn.read(frameBuf, 14, BUFFER_SIZE);
                if (n < 0) {
                    break;
                }
                if (n == 0) {
                    continue;
                }
                int plainLen = clientDecCipher.update(frameBuf, 14, n, frameBuf, 14);
                if (plainLen <= 0) {
                    continue;
                }
                int encLen = wsEncCipher.update(frameBuf, 14, plainLen, frameBuf, 14);
                if (encLen > 0) {
                    writeBufferedWsFrame(active, 0x82, frameBuf, encLen, mask);
                    bytesUp.addAndGet(encLen);
                    if (!active.sentAppData) {
                        active.sentAppDataAtMs = SystemClock.elapsedRealtime();
                        active.sentAppData = true;
                    }
                }
            }
        } catch (Exception e) {
            if (!stopped && !active.closed.get()) {
                lastError = e.getClass().getSimpleName() + ": " + e.getMessage();
            }
        } finally {
            closeActiveConnection(active);
        }
    }

    private void downloadLoop(
            ActiveConnection active,
            BufferedTlsReader tlsReader,
            Cipher wsDecCipher,
            Cipher clientEncCipher,
            OutputStream clientOut
    ) {
        byte[] ext = new byte[8];
        byte[] mask = new byte[4];
        byte[] controlBuf = new byte[125];
        byte[] pingPayload = new byte[4];
        byte[] downloadBuf = new byte[BUFFER_SIZE];
        try {
            while (!stopped && !active.closed.get()) {
                int b0;
                try {
                    b0 = tlsReader.readByte();
                } catch (SocketTimeoutException e) {
                    if (handleReadTimeout(active, pingPayload)) {
                        continue;
                    }
                    break;
                }

                int b1 = tlsReader.readByte();
                int opcode = b0 & 0x0f;
                boolean masked = (b1 & 0x80) != 0;
                long payloadLen = b1 & 0x7f;

                if (payloadLen == 126) {
                    tlsReader.readFully(ext, 0, 2);
                    payloadLen = ((ext[0] & 0xffL) << 8) | (ext[1] & 0xffL);
                } else if (payloadLen == 127) {
                    tlsReader.readFully(ext, 0, 8);
                    if ((ext[0] & 0x80) != 0) {
                        throw new IOException("Invalid WebSocket frame length");
                    }
                    payloadLen = ((ext[0] & 0xffL) << 56)
                            | ((ext[1] & 0xffL) << 48)
                            | ((ext[2] & 0xffL) << 40)
                            | ((ext[3] & 0xffL) << 32)
                            | ((ext[4] & 0xffL) << 24)
                            | ((ext[5] & 0xffL) << 16)
                            | ((ext[6] & 0xffL) << 8)
                            | (ext[7] & 0xffL);
                }
                if (payloadLen < 0 || payloadLen > MAX_WS_FRAME_SIZE) {
                    throw new IOException("Invalid WebSocket frame length: " + payloadLen);
                }
                if (masked) {
                    tlsReader.readFully(mask, 0, 4);
                }

                if (opcode >= 0x08) {
                    if (payloadLen > controlBuf.length) {
                        throw new IOException("Control frame too large: " + payloadLen);
                    }
                    int ctrlLen = (int) payloadLen;
                    if (ctrlLen > 0) {
                        tlsReader.readFully(controlBuf, 0, ctrlLen);
                        if (masked) {
                            for (int i = 0; i < ctrlLen; i++) {
                                controlBuf[i] ^= mask[i & 3];
                            }
                        }
                    }
                    if (opcode == 0x08) {
                        break;
                    } else if (opcode == 0x09) {
                        writeControlFrame(active, 0x8A, controlBuf, ctrlLen);
                    } else if (opcode == 0x0A) {
                        active.awaitingPong = false;
                        active.lastActivityAtMs = SystemClock.elapsedRealtime();
                        int readTimeoutMs = (!active.receivedFirstData && active.sentAppData)
                                ? (active.endpoint.custom ? CUSTOM_FIRST_RESPONSE_TIMEOUT_MS : FIRST_RESPONSE_TIMEOUT_MS)
                                : KEEPALIVE_READ_TIMEOUT_MS;
                        active.tlsConn.setSoTimeout(readTimeoutMs);
                    }
                } else if (opcode == 0x02 || opcode == 0x00) {
                    long remaining = payloadLen;
                    long maskOffset = 0;
                    while (remaining > 0) {
                        int chunk = (int) Math.min(remaining, downloadBuf.length);
                        tlsReader.readFully(downloadBuf, 0, chunk);
                        if (masked) {
                            for (int i = 0; i < chunk; i++) {
                                downloadBuf[i] ^= mask[(int) ((maskOffset + i) & 3)];
                            }
                        }
                        int plainLen = wsDecCipher.update(downloadBuf, 0, chunk, downloadBuf, 0);
                        if (plainLen > 0) {
                            int encLen = clientEncCipher.update(downloadBuf, 0, plainLen, downloadBuf, 0);
                            if (encLen > 0) {
                                clientOut.write(downloadBuf, 0, encLen);
                                bytesDown.addAndGet(encLen);
                            }
                        }
                        remaining -= chunk;
                        maskOffset += chunk;
                    }
                    if (payloadLen > 0) {
                        clientOut.flush();
                        if (!active.receivedFirstData) {
                            active.receivedFirstData = true;
                            active.awaitingPong = false;
                            active.tlsConn.setSoTimeout(KEEPALIVE_READ_TIMEOUT_MS);
                        } else if (active.awaitingPong) {
                            active.awaitingPong = false;
                            active.tlsConn.setSoTimeout(KEEPALIVE_READ_TIMEOUT_MS);
                        }
                    }
                } else {
                    long remaining = payloadLen;
                    while (remaining > 0) {
                        int chunk = (int) Math.min(remaining, downloadBuf.length);
                        tlsReader.readFully(downloadBuf, 0, chunk);
                        remaining -= chunk;
                    }
                }
            }
        } catch (Exception e) {
            if (!stopped && !active.closed.get()) {
                lastError = e.getClass().getSimpleName() + ": " + e.getMessage();
            }
        } finally {
            closeActiveConnection(active);
        }
    }

    private boolean handleReadTimeout(ActiveConnection active, byte[] pingPayload) throws IOException {
        if (stopped || active.closed.get()) {
            return false;
        }
        long now = SystemClock.elapsedRealtime();
        if (!active.receivedFirstData) {
            if (active.sentAppData) {
                int firstResponseTimeoutMs = active.endpoint.custom
                        ? CUSTOM_FIRST_RESPONSE_TIMEOUT_MS
                        : FIRST_RESPONSE_TIMEOUT_MS;
                long elapsed = now - active.sentAppDataAtMs;
                if (elapsed >= firstResponseTimeoutMs) {
                    stalledConnections.incrementAndGet();
                    onEndpointStalled(active.rawDcId, active.endpoint, active.strategy);
                    return false;
                }
                active.tlsConn.setSoTimeout((int) Math.max(1_000L, firstResponseTimeoutMs - elapsed));
                return true;
            }
            long remaining = KEEPALIVE_READ_TIMEOUT_MS - (now - active.lastActivityAtMs);
            if (remaining > 0) {
                active.tlsConn.setSoTimeout((int) Math.max(1_000L, remaining));
                return true;
            }
        }
        if (active.awaitingPong) {
            return false;
        }
        active.awaitingPong = true;
        active.tlsConn.setSoTimeout(PONG_TIMEOUT_MS);
        random.nextBytes(pingPayload);
        writeControlFrame(active, 0x89, pingPayload, pingPayload.length);
        pingsSent.incrementAndGet();
        return true;
    }

    private static void markEndpointFailed(int rawDcId, EndpointCandidate endpoint, long cooldownMs) {
        long now = SystemClock.elapsedRealtime();
        failedEndpoints.put(endpoint.cooldownKey(rawDcId), now + cooldownMs);
        if (failedEndpoints.size() > FAILED_ENDPOINTS_PRUNE_THRESHOLD) {
            failedEndpoints.entrySet().removeIf(e -> e.getValue() == null || e.getValue() <= now);
        }
    }

    private static void onEndpointStalled(
            int rawDcId,
            EndpointCandidate endpoint,
            FragmentedTlsConnection.FragmentStrategy failedStrategy
    ) {
        preferredEndpointByDc.remove(rawDcId, endpoint);
        markEndpointFailed(rawDcId, endpoint, endpoint.custom ? CUSTOM_STALL_COOLDOWN_MS : STALL_COOLDOWN_MS);
        if (endpoint.custom) {
            if (failedStrategy != FragmentedTlsConnection.FragmentStrategy.NONE) {
                int nextOrdinal = (failedStrategy.ordinal() + 1) % STRATEGIES.length;
                customActiveStrategy.compareAndSet(failedStrategy, STRATEGIES[nextOrdinal]);
            }
        } else {
            int nextOrdinal = (failedStrategy.ordinal() + 1) % STRATEGIES.length;
            activeStrategy.compareAndSet(failedStrategy, STRATEGIES[nextOrdinal]);
        }
    }

    private void closeActiveConnection(ActiveConnection active) {
        if (active.closed.compareAndSet(false, true)) {
            activeConnections.decrementAndGet();
            synchronized (connections) {
                connections.remove(active);
            }
            closeQuietly(active.clientSocket);
            active.tlsConn.close();
        }
    }

    private BufferedTlsReader performWebSocketUpgrade(FragmentedTlsConnection tlsConn, String host, int port, String path) throws IOException {
        byte[] keyBytes = new byte[16];
        random.nextBytes(keyBytes);
        String wsKey = Base64.encodeToString(keyBytes, Base64.NO_WRAP);
        String hostHeader = port == 443 ? host : (host + ":" + port);

        String request = "GET " + path + " HTTP/1.1\r\n"
                + "Host: " + hostHeader + "\r\n"
                + "Upgrade: websocket\r\n"
                + "Connection: Upgrade\r\n"
                + "Sec-WebSocket-Key: " + wsKey + "\r\n"
                + "Sec-WebSocket-Version: 13\r\n"
                + "Sec-WebSocket-Protocol: binary\r\n"
                + "Origin: https://web.telegram.org\r\n"
                + "User-Agent: " + USER_AGENT + "\r\n\r\n";

        byte[] reqBytes = request.getBytes(StandardCharsets.US_ASCII);
        tlsConn.setSoTimeout(HANDSHAKE_TIMEOUT_MS);
        tlsConn.write(reqBytes, 0, reqBytes.length);

        BufferedTlsReader reader = new BufferedTlsReader(tlsConn);
        String response = reader.readHttpHeaders(8192);
        String[] lines = response.split("\r\n");
        if (lines.length == 0 || !lines[0].contains(" 101 ")) {
            throw new IOException("WebSocket upgrade failed: " + (lines.length > 0 ? lines[0] : "empty"));
        }

        String acceptHeader = null;
        for (int i = 1; i < lines.length; i++) {
            int colon = lines[i].indexOf(':');
            if (colon > 0) {
                String name = lines[i].substring(0, colon).trim().toLowerCase(Locale.US);
                if ("sec-websocket-accept".equals(name)) {
                    acceptHeader = lines[i].substring(colon + 1).trim();
                    break;
                }
            }
        }
        String expectedAccept;
        try {
            MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
            byte[] digest = sha1.digest((wsKey + WS_GUID).getBytes(StandardCharsets.US_ASCII));
            expectedAccept = Base64.encodeToString(digest, Base64.NO_WRAP);
        } catch (Exception e) {
            throw new IOException("SHA-1 unavailable", e);
        }
        if (!expectedAccept.equals(acceptHeader)) {
            throw new IOException("Invalid Sec-WebSocket-Accept");
        }
        return reader;
    }

    private void writeBufferedWsFrame(
            ActiveConnection active,
            int firstByte,
            byte[] frameBuf,
            int payloadLen,
            byte[] mask
    ) throws IOException {
        random.nextBytes(mask);
        int headerLen;
        if (payloadLen < 126) {
            headerLen = 6;
        } else if (payloadLen <= 0xffff) {
            headerLen = 8;
        } else {
            headerLen = 14;
        }
        int start = 14 - headerLen;
        frameBuf[start] = (byte) firstByte;
        int idx;
        if (payloadLen < 126) {
            frameBuf[start + 1] = (byte) (0x80 | payloadLen);
            idx = start + 2;
        } else if (payloadLen <= 0xffff) {
            frameBuf[start + 1] = (byte) (0x80 | 126);
            frameBuf[start + 2] = (byte) ((payloadLen >> 8) & 0xff);
            frameBuf[start + 3] = (byte) (payloadLen & 0xff);
            idx = start + 4;
        } else {
            frameBuf[start + 1] = (byte) (0x80 | 127);
            long l = payloadLen & 0xffffffffL;
            frameBuf[start + 2] = 0;
            frameBuf[start + 3] = 0;
            frameBuf[start + 4] = 0;
            frameBuf[start + 5] = 0;
            frameBuf[start + 6] = (byte) ((l >> 24) & 0xff);
            frameBuf[start + 7] = (byte) ((l >> 16) & 0xff);
            frameBuf[start + 8] = (byte) ((l >> 8) & 0xff);
            frameBuf[start + 9] = (byte) (l & 0xff);
            idx = start + 10;
        }
        System.arraycopy(mask, 0, frameBuf, idx, 4);
        for (int i = 0; i < payloadLen; i++) {
            frameBuf[14 + i] ^= mask[i & 3];
        }
        synchronized (active.wsWriteLock) {
            active.tlsConn.write(frameBuf, start, headerLen + payloadLen);
        }
    }

    private void writeControlFrame(ActiveConnection active, int firstByte, byte[] payload, int len) throws IOException {
        byte[] mask = new byte[4];
        random.nextBytes(mask);
        synchronized (active.wsWriteLock) {
            byte[] frame = active.controlFrameBuf;
            frame[0] = (byte) firstByte;
            frame[1] = (byte) (0x80 | len);
            System.arraycopy(mask, 0, frame, 2, 4);
            for (int i = 0; i < len; i++) {
                frame[6 + i] = (byte) (payload[i] ^ mask[i & 3]);
            }
            active.tlsConn.write(frame, 0, 6 + len);
        }
    }

    private UpstreamSession connectToDc(int rawDcId, int dcId, boolean isMedia, boolean isTest) {
        if (stopped) {
            return null;
        }
        String kwsHost = "kws" + dcId + (isMedia ? "-1" : "") + ".web.telegram.org";
        String wsPath = isTest ? "/apiws_test" : "/apiws";

        String customRelayRaw = ExteraConfig.getWsProxyCustomRelay();
        CustomRelaySpec customSpec = !TextUtils.isEmpty(customRelayRaw) ? parseCustomRelay(customRelayRaw) : null;

        EndpointCandidate cached = preferredEndpointByDc.get(rawDcId);
        EndpointCandidate triedCached = null;
        boolean attemptedAny = false;
        long now = SystemClock.elapsedRealtime();

        if (customSpec != null) {
            List<CustomRelayTarget> targets = resolveCustomTargets(customSpec, dcId, isMedia, isTest, kwsHost);
            if (cached != null
                    && cached.custom
                    && matchesCustomTarget(cached, targets)
                    && !isOnCooldown(cached, rawDcId, now)) {
                triedCached = cached;
                attemptedAny = true;
                UpstreamSession fast = tryConnectSingle(cached, rawDcId, null);
                if (fast != null) {
                    recordWinner(rawDcId, fast);
                    return fast;
                }
                preferredEndpointByDc.remove(rawDcId, cached);
            }
            if (stopped) {
                return null;
            }
            if (!attemptedAny && isInDcBackoff(rawDcId, now, true)) {
                return null;
            }
            List<EndpointCandidate> dnsCandidates = buildCustomDnsCandidates(targets);
            List<EndpointCandidate> activeDns = filterActiveCandidates(dnsCandidates, triedCached, rawDcId);
            if (!activeDns.isEmpty()) {
                attemptedAny = true;
                UpstreamSession session = connectCandidates(activeDns, rawDcId);
                if (session != null) {
                    return session;
                }
            }
            if (attemptedAny) {
                dcAllFailedAt.put(rawDcId, SystemClock.elapsedRealtime());
                return null;
            }
            List<EndpointCandidate> probeCandidates = new ArrayList<>(dnsCandidates);
            if (triedCached != null) {
                addUniqueCandidate(probeCandidates, triedCached);
            }
            return tryBackoffProbe(probeCandidates, rawDcId, true);
        }

        if (cached != null && !cached.custom && !isOnCooldown(cached, rawDcId, now)) {
            triedCached = cached;
            attemptedAny = true;
            UpstreamSession fast = tryConnectSingle(cached, rawDcId, null);
            if (fast != null) {
                recordWinner(rawDcId, fast);
                return fast;
            }
            preferredEndpointByDc.remove(rawDcId, cached);
        }
        if (stopped) {
            return null;
        }

        String zwsHost = "zws" + dcId + (isMedia ? "-1" : "") + ".web.telegram.org";
        String classicHost = isMedia ? null : getClassicHostForDc(dcId);

        List<EndpointCandidate> staticCandidates = new ArrayList<>();
        for (String remoteIp : getRemoteIpsForDc(dcId)) {
            addLiteralCandidate(staticCandidates, remoteIp, 443, kwsHost, wsPath);
        }
        for (String gwIp : getPreferredGatewayIpsForDc(dcId)) {
            addLiteralCandidate(staticCandidates, gwIp, 443, kwsHost, wsPath);
        }
        String fallbackIp = getFallbackIpForDc(dcId);
        if (fallbackIp != null) {
            addLiteralCandidate(staticCandidates, fallbackIp, 443, kwsHost, wsPath);
        }
        String zwsFallbackIp = getZwsFallbackIpForDc(dcId);
        if (zwsFallbackIp != null) {
            addLiteralCandidate(staticCandidates, zwsFallbackIp, 443, zwsHost, wsPath);
        }
        if (classicHost != null) {
            String classicIp = getClassicFallbackIpForDc(dcId);
            if (classicIp != null) {
                addLiteralCandidate(staticCandidates, classicIp, 443, classicHost, wsPath);
            }
        }

        List<EndpointCandidate> activeStatic = filterActiveCandidates(staticCandidates, triedCached, rawDcId);
        if (!activeStatic.isEmpty()) {
            attemptedAny = true;
            UpstreamSession session = connectCandidates(activeStatic, rawDcId);
            if (session != null) {
                return session;
            }
        }
        if (stopped) {
            return null;
        }
        if (!attemptedAny && isInDcBackoff(rawDcId, now, false)) {
            return null;
        }

        List<EndpointCandidate> dnsCandidates = new ArrayList<>();
        addDnsCandidates(dnsCandidates, kwsHost, 443, kwsHost, wsPath, false);
        addDnsCandidates(dnsCandidates, zwsHost, 443, zwsHost, wsPath, false);
        if (classicHost != null) {
            addDnsCandidates(dnsCandidates, classicHost, 443, classicHost, wsPath, false);
        }

        List<EndpointCandidate> freshDns = new ArrayList<>(dnsCandidates.size());
        for (EndpointCandidate candidate : dnsCandidates) {
            if (!staticCandidates.contains(candidate) && !candidate.equals(triedCached)) {
                freshDns.add(candidate);
            }
        }
        List<EndpointCandidate> activeDns = filterActiveCandidates(freshDns, null, rawDcId);
        if (!activeDns.isEmpty()) {
            attemptedAny = true;
            UpstreamSession session = connectCandidates(activeDns, rawDcId);
            if (session != null) {
                return session;
            }
        }
        if (attemptedAny) {
            dcAllFailedAt.put(rawDcId, SystemClock.elapsedRealtime());
            return null;
        }

        List<EndpointCandidate> all = new ArrayList<>(staticCandidates.size() + dnsCandidates.size() + 1);
        if (triedCached != null) {
            all.add(triedCached);
        }
        for (EndpointCandidate candidate : staticCandidates) {
            addUniqueCandidate(all, candidate);
        }
        for (EndpointCandidate candidate : dnsCandidates) {
            addUniqueCandidate(all, candidate);
        }
        return tryBackoffProbe(all, rawDcId, false);
    }

    private UpstreamSession connectCandidates(List<EndpointCandidate> candidates, int rawDcId) {
        if (candidates.isEmpty() || stopped) {
            return null;
        }
        if (candidates.size() == 1) {
            UpstreamSession single = tryConnectSingle(candidates.get(0), rawDcId, null);
            if (single != null) {
                recordWinner(rawDcId, single);
            }
            return single;
        }

        int raceCount = Math.min(candidates.size(), MAX_RACE_CANDIDATES);
        List<EndpointCandidate> rejected = new ArrayList<>();
        UpstreamSession raced = raceCandidates(candidates, 0, raceCount, rawDcId, rejected);
        if (raced != null) {
            recordWinner(rawDcId, raced);
            return raced;
        }

        for (EndpointCandidate candidate : rejected) {
            if (stopped) {
                return null;
            }
            UpstreamSession fallback = tryConnectSingle(candidate, rawDcId, null);
            if (fallback != null) {
                recordWinner(rawDcId, fallback);
                return fallback;
            }
        }

        for (int i = raceCount; i < candidates.size(); i++) {
            if (stopped) {
                return null;
            }
            UpstreamSession fallback = tryConnectSingle(candidates.get(i), rawDcId, null);
            if (fallback != null) {
                recordWinner(rawDcId, fallback);
                return fallback;
            }
        }
        return null;
    }

    private UpstreamSession raceCandidates(
            List<EndpointCandidate> candidates,
            int offset,
            int count,
            int rawDcId,
            List<EndpointCandidate> rejected
    ) {
        final Object raceLock = new Object();
        final AtomicBoolean raceDone = new AtomicBoolean(false);
        final AtomicReference<UpstreamSession> winner = new AtomicReference<>();
        final AtomicInteger pending = new AtomicInteger(count);

        for (int i = 0; i < count; i++) {
            final EndpointCandidate candidate = candidates.get(offset + i);
            final long delayMs = i * RACE_STAGGER_MS;
            try {
                raceExecutor.execute(() -> {
                    try {
                        if (delayMs > 0) {
                            synchronized (raceLock) {
                                if (stopped || raceDone.get()) {
                                    return;
                                }
                                try {
                                    raceLock.wait(delayMs);
                                } catch (InterruptedException e) {
                                    Thread.currentThread().interrupt();
                                    return;
                                }
                                if (stopped || raceDone.get()) {
                                    return;
                                }
                            }
                        }
                        UpstreamSession session = tryConnectSingle(candidate, rawDcId, raceDone);
                        if (session != null) {
                            boolean accepted = false;
                            synchronized (raceLock) {
                                if (!stopped && !raceDone.get()) {
                                    raceDone.set(true);
                                    winner.set(session);
                                    accepted = true;
                                    raceLock.notifyAll();
                                }
                            }
                            if (!accepted) {
                                session.tlsConn.close();
                            }
                        }
                    } finally {
                        if (pending.decrementAndGet() == 0) {
                            synchronized (raceLock) {
                                raceLock.notifyAll();
                            }
                        }
                    }
                });
            } catch (RejectedExecutionException e) {
                rejected.add(candidate);
                if (pending.decrementAndGet() == 0) {
                    synchronized (raceLock) {
                        raceLock.notifyAll();
                    }
                }
            }
        }

        UpstreamSession result;
        synchronized (raceLock) {
            while (!stopped && !raceDone.get() && pending.get() > 0) {
                try {
                    raceLock.wait(1000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            raceDone.set(true);
            result = winner.get();
            raceLock.notifyAll();
        }
        if (stopped && result != null) {
            result.tlsConn.close();
            return null;
        }
        return result;
    }

    private UpstreamSession tryConnectSingle(EndpointCandidate candidate, int rawDcId, AtomicBoolean cancelled) {
        AtomicReference<FragmentedTlsConnection.FragmentStrategy> strategyRef =
                candidate.custom ? customActiveStrategy : activeStrategy;
        FragmentedTlsConnection.FragmentStrategy start = strategyRef.get();
        int startOrd = start.ordinal();
        int connectTimeoutMs = candidate.custom ? CUSTOM_CONNECT_TIMEOUT_MS : CONNECT_TIMEOUT_MS;
        int tlsHandshakeTimeoutMs = candidate.custom ? CUSTOM_TLS_HANDSHAKE_TIMEOUT_MS : TLS_HANDSHAKE_TIMEOUT_MS;
        IOException lastIoError = null;

        for (int step = 0; step < STRATEGIES.length; step++) {
            if (stopped || (cancelled != null && cancelled.get())) {
                return null;
            }
            FragmentedTlsConnection.FragmentStrategy strategy = STRATEGIES[(startOrd + step) % STRATEGIES.length];
            FragmentedTlsConnection conn = null;
            try {
                long startMs = SystemClock.elapsedRealtime();
                conn = FragmentedTlsConnection.connect(
                        candidate.address,
                        candidate.port,
                        candidate.sniHost,
                        connectTimeoutMs,
                        tlsHandshakeTimeoutMs,
                        strategy
                );
                if (stopped || (cancelled != null && cancelled.get())) {
                    conn.close();
                    return null;
                }
                BufferedTlsReader reader = performWebSocketUpgrade(conn, candidate.sniHost, candidate.port, candidate.path);
                if (stopped || (cancelled != null && cancelled.get())) {
                    conn.close();
                    return null;
                }
                long handshakeMs = Math.max(1L, SystemClock.elapsedRealtime() - startMs);
                strategyRef.set(strategy);
                if (strategy == FragmentedTlsConnection.FragmentStrategy.NONE) {
                    fallbackHandshakes.incrementAndGet();
                } else {
                    fragmentedHandshakes.incrementAndGet();
                }
                return new UpstreamSession(conn, reader, candidate, strategy, handshakeMs);
            } catch (FragmentedTlsConnection.HandshakeException e) {
                lastIoError = e;
                if (conn != null) {
                    conn.close();
                }
            } catch (IOException e) {
                lastIoError = e;
                if (conn != null) {
                    conn.close();
                }
                break;
            }
        }

        if (stopped || (cancelled != null && cancelled.get())) {
            return null;
        }
        markEndpointFailed(rawDcId, candidate, candidate.custom ? CUSTOM_FAILED_COOLDOWN_MS : FAILED_COOLDOWN_MS);
        if (lastIoError != null) {
            lastError = lastIoError.getClass().getSimpleName() + ": " + lastIoError.getMessage();
        }
        return null;
    }

    private static void recordWinner(int rawDcId, UpstreamSession session) {
        preferredEndpointByDc.put(rawDcId, session.endpoint);
        failedEndpoints.remove(session.endpoint.cooldownKey(rawDcId));
        dcAllFailedAt.remove(rawDcId);
    }

    private static boolean isOnCooldown(EndpointCandidate candidate, int rawDcId, long now) {
        String key = candidate.cooldownKey(rawDcId);
        Long expiry = failedEndpoints.get(key);
        if (expiry == null) {
            return false;
        }
        if (expiry <= now) {
            failedEndpoints.remove(key, expiry);
            return false;
        }
        return true;
    }

    private static List<EndpointCandidate> filterActiveCandidates(
            List<EndpointCandidate> candidates,
            EndpointCandidate exclude,
            int rawDcId
    ) {
        List<EndpointCandidate> active = new ArrayList<>(candidates.size());
        if (candidates.isEmpty()) {
            return active;
        }
        long now = SystemClock.elapsedRealtime();
        for (EndpointCandidate candidate : candidates) {
            if (candidate.equals(exclude)) {
                continue;
            }
            if (!isOnCooldown(candidate, rawDcId, now)) {
                active.add(candidate);
            }
        }
        return active;
    }

    private static boolean isInDcBackoff(int rawDcId, long now, boolean custom) {
        Long lastAllFail = dcAllFailedAt.get(rawDcId);
        long backoffMs = custom ? CUSTOM_DC_BACKOFF_MS : DC_BACKOFF_MS;
        return lastAllFail != null && (now - lastAllFail) < backoffMs;
    }

    private UpstreamSession tryBackoffProbe(List<EndpointCandidate> all, int rawDcId, boolean custom) {
        if (all.isEmpty() || stopped) {
            return null;
        }
        long now = SystemClock.elapsedRealtime();
        if (isInDcBackoff(rawDcId, now, custom)) {
            return null;
        }
        dcAllFailedAt.put(rawDcId, now);
        int probeCount = Math.min(2, all.size());
        List<EndpointCandidate> probe = new ArrayList<>(probeCount);
        for (int i = 0; i < probeCount; i++) {
            probe.add(all.get(i));
        }
        return connectCandidates(probe, rawDcId);
    }

    private static List<CustomRelayTarget> resolveCustomTargets(
            CustomRelaySpec spec,
            int dcId,
            boolean isMedia,
            boolean isTest,
            String kwsHost
    ) {
        List<CustomRelayTarget> targets = new ArrayList<>(2);
        String wsPath = isTest ? "/apiws_test" : "/apiws";
        if (spec.hostMode == CustomRelaySpec.HOST_WILDCARD) {
            String resolvedHost = "kws" + dcId + "." + spec.host.substring(2);
            String resolvedPath = buildHostRoutedPath(spec, dcId, isMedia, isTest, kwsHost);
            targets.add(new CustomRelayTarget(resolvedHost, spec.port, resolvedPath));
            return targets;
        }
        if (spec.hostMode == CustomRelaySpec.HOST_TEMPLATE) {
            String kwsLabel = "kws" + dcId + (isMedia ? "-1" : "");
            String resolvedHost = spec.host
                    .replace("{dc}", String.valueOf(dcId))
                    .replace("{kws}", kwsLabel);
            String resolvedPath = buildHostRoutedPath(spec, dcId, isMedia, isTest, kwsHost);
            targets.add(new CustomRelayTarget(resolvedHost, spec.port, resolvedPath));
            return targets;
        }
        String queryPath = buildCustomRelayPath(spec, dcId, isMedia, isTest, kwsHost);
        boolean bareDomain = spec.pathAndQuery.isEmpty() || "/".equals(spec.pathAndQuery);
        boolean tryWildcardSubdomain = bareDomain
                && !spec.host.endsWith(".workers.dev")
                && !spec.host.startsWith("kws")
                && !spec.host.startsWith("zws")
                && spec.host.length() + 5 <= 253;
        if (tryWildcardSubdomain) {
            targets.add(new CustomRelayTarget("kws" + dcId + "." + spec.host, spec.port, wsPath));
        }
        targets.add(new CustomRelayTarget(spec.host, spec.port, queryPath));
        return targets;
    }

    private static boolean matchesCustomTarget(EndpointCandidate cached, List<CustomRelayTarget> targets) {
        for (CustomRelayTarget target : targets) {
            if (cached.sniHost.equals(target.sniHost)
                    && cached.port == target.port
                    && cached.path.equals(target.path)) {
                return true;
            }
        }
        return false;
    }

    private static List<EndpointCandidate> buildCustomDnsCandidates(List<CustomRelayTarget> targets) {
        if (targets.size() == 1) {
            CustomRelayTarget target = targets.get(0);
            List<EndpointCandidate> out = new ArrayList<>();
            addDnsCandidates(out, target.sniHost, target.port, target.sniHost, target.path, true);
            return out;
        }
        List<List<EndpointCandidate>> perTarget = new ArrayList<>(targets.size());
        int maxLen = 0;
        for (CustomRelayTarget target : targets) {
            List<EndpointCandidate> list = new ArrayList<>();
            addDnsCandidates(list, target.sniHost, target.port, target.sniHost, target.path, true);
            perTarget.add(list);
            if (list.size() > maxLen) {
                maxLen = list.size();
            }
        }
        List<EndpointCandidate> out = new ArrayList<>();
        for (int i = 0; i < maxLen; i++) {
            for (List<EndpointCandidate> list : perTarget) {
                if (i < list.size()) {
                    addUniqueCandidate(out, list.get(i));
                }
            }
        }
        return out;
    }

    private static String buildHostRoutedPath(
            CustomRelaySpec spec,
            int dcId,
            boolean isMedia,
            boolean isTest,
            String kwsHost
    ) {
        String wsPathName = isTest ? "apiws_test" : "apiws";
        String template = spec.pathAndQuery;
        if (template.isEmpty() || "/".equals(template)) {
            return "/" + wsPathName;
        }
        String dcIp = getPrimaryIpForDc(dcId);
        String mediaFlag = isMedia ? "1" : "0";
        String resolved = template
                .replace("{host}", kwsHost)
                .replace("{dc}", String.valueOf(dcId))
                .replace("{media}", mediaFlag)
                .replace("{path}", wsPathName)
                .replace("{dst}", dcIp);
        return resolved.startsWith("/") ? resolved : "/" + resolved;
    }

    private static String buildCustomRelayPath(
            CustomRelaySpec spec,
            int dcId,
            boolean isMedia,
            boolean isTest,
            String kwsHost
    ) {
        String wsPathName = isTest ? "apiws_test" : "apiws";
        String dcIp = getPrimaryIpForDc(dcId);
        String mediaFlag = isMedia ? "1" : "0";
        String template = spec.pathAndQuery;
        if (template.contains("{host}")
                || template.contains("{dc}")
                || template.contains("{media}")
                || template.contains("{path}")
                || template.contains("{dst}")) {
            String resolved = template
                    .replace("{host}", kwsHost)
                    .replace("{dc}", String.valueOf(dcId))
                    .replace("{media}", mediaFlag)
                    .replace("{path}", wsPathName)
                    .replace("{dst}", dcIp);
            return resolved.startsWith("/") ? resolved : "/" + resolved;
        }
        String query = "dst=" + dcIp + "&dc=" + dcId + "&media=" + mediaFlag + "&host=" + kwsHost;
        if (template.isEmpty() || "/".equals(template)) {
            return "/" + wsPathName + "?" + query;
        }
        return template + (template.contains("?") ? "&" : "?") + query;
    }

    private static List<String> getRemoteIpsForDc(int dcId) {
        List<String> ips = new ArrayList<>();
        String raw = RemoteUtils.getStringConfigValue(RemoteUtils.WS_PROXY_DC_IPS, "");
        if (TextUtils.isEmpty(raw)) {
            return ips;
        }
        String[] entries = raw.split("[,;\\s]+");
        for (String entry : entries) {
            int colon = entry.indexOf(':');
            if (colon <= 0 || colon >= entry.length() - 1) {
                continue;
            }
            try {
                int parsedDc = Integer.parseInt(entry.substring(0, colon).trim());
                if (parsedDc != dcId) {
                    continue;
                }
                String ip = entry.substring(colon + 1).trim();
                if (!ip.isEmpty() && IP_LITERAL_PATTERN.matcher(ip).matches()) {
                    ips.add(ip);
                }
            } catch (NumberFormatException ignore) {
            }
        }
        return ips;
    }

    private static void addDnsCandidates(
            List<EndpointCandidate> list,
            String lookupHost,
            int port,
            String sniHost,
            String path,
            boolean custom
    ) {
        long now = SystemClock.elapsedRealtime();
        DnsCacheEntry cached = dnsCache.get(lookupHost);
        List<InetAddress> addresses;
        if (cached != null && cached.expiresAtMs > now) {
            addresses = cached.addresses;
        } else {
            List<InetAddress> ipv4 = new ArrayList<>();
            List<InetAddress> ipv6 = new ArrayList<>();
            try {
                InetAddress[] resolved = InetAddress.getAllByName(lookupHost);
                for (InetAddress addr : resolved) {
                    if (addr.isLoopbackAddress() || addr.isAnyLocalAddress() || addr.isLinkLocalAddress()) {
                        continue;
                    }
                    if (addr instanceof Inet4Address) {
                        ipv4.add(addr);
                    } else {
                        ipv6.add(addr);
                    }
                }
            } catch (Exception ignore) {
            }
            addresses = new ArrayList<>(ipv4.size() + ipv6.size());
            addresses.addAll(ipv4);
            addresses.addAll(ipv6);
            long ttl = addresses.isEmpty() ? DNS_NEGATIVE_CACHE_TTL_MS : DNS_CACHE_TTL_MS;
            dnsCache.put(lookupHost, new DnsCacheEntry(addresses.isEmpty() ? Collections.emptyList() : addresses, now + ttl));
        }
        for (InetAddress addr : addresses) {
            addUniqueCandidate(list, new EndpointCandidate(addr, port, sniHost, path, custom));
        }
    }

    private static void addLiteralCandidate(List<EndpointCandidate> list, String ip, int port, String sniHost, String path) {
        if (!IP_LITERAL_PATTERN.matcher(ip).matches()) {
            return;
        }
        try {
            InetAddress addr = InetAddress.getByName(ip);
            if (addr.isLoopbackAddress() || addr.isAnyLocalAddress() || addr.isLinkLocalAddress()) {
                return;
            }
            addUniqueCandidate(list, new EndpointCandidate(addr, port, sniHost, path, false));
        } catch (Exception ignore) {
        }
    }

    private static void addUniqueCandidate(List<EndpointCandidate> list, EndpointCandidate candidate) {
        if (!list.contains(candidate)) {
            list.add(candidate);
        }
    }

    private static String[] getPreferredGatewayIpsForDc(int dcId) {
        switch (dcId) {
            case 2:
            case 4:
                return new String[]{"149.154.167.220"};
            default:
                return new String[0];
        }
    }

    private static String getPrimaryIpForDc(int dcId) {
        switch (dcId) {
            case 2:
            case 4:
                return "149.154.167.220";
            case 1:
            case 3:
                return "149.154.174.100";
            case 5:
            default:
                return "149.154.170.100";
        }
    }

    private static String getFallbackIpForDc(int dcId) {
        switch (dcId) {
            case 1:
            case 3:
                return "149.154.174.100";
            case 2:
            case 4:
                return "149.154.167.99";
            case 5:
                return "149.154.170.100";
            default:
                return null;
        }
    }

    private static String getZwsFallbackIpForDc(int dcId) {
        switch (dcId) {
            case 1:
            case 3:
                return "149.154.174.200";
            case 5:
                return "149.154.170.200";
            default:
                return null;
        }
    }

    private static String getClassicHostForDc(int dcId) {
        switch (dcId) {
            case 1:
                return "pluto.web.telegram.org";
            case 3:
                return "aurora.web.telegram.org";
            case 5:
                return "flora.web.telegram.org";
            default:
                return null;
        }
    }

    private static String getClassicFallbackIpForDc(int dcId) {
        switch (dcId) {
            case 1:
            case 3:
                return "149.154.175.209";
            case 5:
                return "149.154.170.96";
            default:
                return null;
        }
    }

    private byte[] generatePlainInit(byte[] clientDecrypted) {
        byte[] wsInit = new byte[64];
        while (true) {
            random.nextBytes(wsInit);
            int val1 = (wsInit[0] & 0xff)
                    | ((wsInit[1] & 0xff) << 8)
                    | ((wsInit[2] & 0xff) << 16)
                    | ((wsInit[3] & 0xff) << 24);
            int val2 = (wsInit[4] & 0xff)
                    | ((wsInit[5] & 0xff) << 8)
                    | ((wsInit[6] & 0xff) << 16)
                    | ((wsInit[7] & 0xff) << 24);
            if ((wsInit[0] & 0xff) != 0xef
                    && val1 != 0x44414548
                    && val1 != 0x54534f50
                    && val1 != 0x20544547
                    && val1 != 0x4954504f
                    && val1 != 0xeeeeeeee
                    && val1 != 0xdddddddd
                    && val1 != 0x02010316
                    && val2 != 0) {
                break;
            }
        }
        System.arraycopy(clientDecrypted, 56, wsInit, 56, 4);
        wsInit[60] = clientDecrypted[60];
        wsInit[61] = clientDecrypted[61];
        return wsInit;
    }

    private static boolean isSupportedProtocolTag(byte[] decrypted) {
        byte t = decrypted[56];
        return (t == (byte) 0xef || t == (byte) 0xee || t == (byte) 0xdd)
                && decrypted[57] == t
                && decrypted[58] == t
                && decrypted[59] == t;
    }

    private static byte[] deriveSecretKey(byte[] init, int start, boolean reverse, byte[] secret) throws Exception {
        MessageDigest sha256 = MessageDigest.getInstance("SHA-256");
        if (!reverse) {
            sha256.update(init, start, 32);
        } else {
            byte[] buf = new byte[32];
            for (int i = 0; i < 32; i++) {
                buf[i] = init[start - i];
            }
            sha256.update(buf);
        }
        sha256.update(secret, 0, secret.length);
        return sha256.digest();
    }

    private static Cipher createCtrCipher(int mode, byte[] key, byte[] iv) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/CTR/NoPadding");
        cipher.init(mode, new SecretKeySpec(key, "AES"), new IvParameterSpec(iv));
        return cipher;
    }

    private static byte[] slice(byte[] src, int offset, int length) {
        byte[] out = new byte[length];
        System.arraycopy(src, offset, out, 0, length);
        return out;
    }

    private static byte[] reversedSlice(byte[] src, int endInclusive, int length) {
        byte[] out = new byte[length];
        for (int i = 0; i < length; i++) {
            out[i] = src[endInclusive - i];
        }
        return out;
    }

    private static byte[] readExact(InputStream in, int length) throws IOException {
        byte[] buf = new byte[length];
        int offset = 0;
        while (offset < length) {
            int n = in.read(buf, offset, length - offset);
            if (n < 0) {
                throw new EOFException("Unexpected EOF reading MTProto init");
            }
            offset += n;
        }
        return buf;
    }

    private static String bytesToHex(byte[] bytes) {
        char[] digits = "0123456789abcdef".toCharArray();
        char[] out = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            int b = bytes[i] & 0xff;
            out[i * 2] = digits[b >>> 4];
            out[i * 2 + 1] = digits[b & 0x0f];
        }
        return new String(out);
    }

    private static void closeQuietly(Socket socket) {
        if (socket != null) {
            try {
                socket.close();
            } catch (IOException ignore) {
            }
        }
    }
}
