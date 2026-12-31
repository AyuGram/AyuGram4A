/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.fonts;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class FontFile {

    public static final int MAX_SIZE = 48 * 1024 * 1024;
    private static final int MAX_READ_TABLES = 256;
    private static final int MAX_AXIS_TABLE_SIZE = 2 * 1024 * 1024;

    public static final int ERROR_INVALID = 0;
    public static final int ERROR_WEB_FONT = 1;
    public static final int ERROR_COLLECTION = 2;
    public static final int ERROR_TOO_LARGE = 3;
    public static final int ERROR_UNSUPPORTED = 4;

    private static final int TAG_TRUETYPE = 0x00010000;
    private static final int TAG_TRUE = 0x74727565;
    private static final int TAG_OTTO = 0x4F54544F;
    private static final int TAG_WOFF = 0x774F4646;
    private static final int TAG_WOFF2 = 0x774F4632;
    private static final int TAG_TTCF = 0x74746366;
    private static final int TAG_HEAD = 0x68656164;
    private static final int TAG_HHEA = 0x68686561;
    private static final int TAG_OS2 = 0x4F532F32;
    private static final int TAG_NAME = 0x6E616D65;
    private static final int TAG_POST = 0x706F7374;
    private static final int TAG_FVAR = 0x66766172;
    private static final int TAG_MVAR = 0x4D564152;
    private static final int TAG_CMAP = 0x636D6170;

    private static final int MVAR_HASC = 0x68617363;
    private static final int MVAR_HDSC = 0x68647363;
    private static final int MVAR_HLGP = 0x686C6770;
    private static final int MVAR_UNUSED = 0x20202020;

    private static final float ROBOTO_ASCENT = 1900f / 2048f;
    private static final float ROBOTO_DESCENT = 500f / 2048f;
    private static final float ROBOTO_TOP = 2163f / 2048f;
    private static final float ROBOTO_BOTTOM = 555f / 2048f;

    private static final int NAME_FAMILY = 1;
    private static final int NAME_SUBFAMILY = 2;
    private static final int NAME_TYPOGRAPHIC_FAMILY = 16;
    private static final int NAME_TYPOGRAPHIC_SUBFAMILY = 17;

    public static final String AXIS_WEIGHT = "wght";
    public static final String AXIS_ITALIC = "ital";
    public static final String AXIS_SLANT = "slnt";

    public static final class Axis {
        public final String tag;
        public final String name;
        public final float min;
        public final float def;
        public final float max;
        public final boolean hidden;

        public Axis(String tag, String name, float min, float def, float max, boolean hidden) {
            this.tag = tag;
            this.name = name;
            this.min = min;
            this.def = def;
            this.max = max;
            this.hidden = hidden;
        }
    }

    public final String family;
    public final String style;
    public final int weight;
    public final boolean italic;
    public final int unitsPerEm;
    public final boolean hasWeightAxis;
    public final int minWeight;
    public final int maxWeight;
    public final boolean hasItalicAxis;
    public final boolean hasSlantAxis;
    public final float minSlant;
    public final List<Axis> axes;

    private final byte[] data;
    private final int[] tableTags;
    private final int[] tableOffsets;
    private final int[] tableLengths;

    private FontFile(byte[] data) throws InvalidFontException {
        this.data = data;
        if (data.length < 12) {
            throw new InvalidFontException(ERROR_INVALID);
        }
        final int version = int32(0);
        if (version == TAG_WOFF || version == TAG_WOFF2) {
            throw new InvalidFontException(ERROR_WEB_FONT);
        }
        if (version == TAG_TTCF) {
            throw new InvalidFontException(ERROR_COLLECTION);
        }
        if (version != TAG_TRUETYPE && version != TAG_TRUE && version != TAG_OTTO) {
            throw new InvalidFontException(ERROR_INVALID);
        }
        final int count = uint16(4);
        if (count == 0 || 12 + count * 16 > data.length) {
            throw new InvalidFontException(ERROR_INVALID);
        }
        tableTags = new int[count];
        tableOffsets = new int[count];
        tableLengths = new int[count];
        for (int i = 0; i < count; i++) {
            final int record = 12 + i * 16;
            tableTags[i] = int32(record);
            tableOffsets[i] = int32(record + 8);
            tableLengths[i] = int32(record + 12);
            if (tableOffsets[i] < 0 || tableLengths[i] < 0 || (long) tableOffsets[i] + tableLengths[i] > data.length) {
                throw new InvalidFontException(ERROR_INVALID);
            }
        }

        final int head = table(TAG_HEAD, 54);
        final int hhea = table(TAG_HHEA, 10);
        if (head < 0 || hhea < 0) {
            throw new InvalidFontException(ERROR_INVALID);
        }
        unitsPerEm = uint16(head + 18);
        if (unitsPerEm < 16 || unitsPerEm > 16384) {
            throw new InvalidFontException(ERROR_INVALID);
        }

        final int os2 = table(TAG_OS2, 64);
        final int post = table(TAG_POST, 8);
        final int macStyle = uint16(head + 44);
        int fontWeight = os2 >= 0 ? uint16(os2 + 4) : ((macStyle & 1) != 0 ? 700 : 400);
        if (fontWeight >= 1 && fontWeight <= 9) {
            fontWeight *= 100;
        }
        boolean fontItalic = (macStyle & 2) != 0;
        if (os2 >= 0 && (uint16(os2 + 62) & 1) != 0) {
            fontItalic = true;
        }
        if (post >= 0 && int32(post + 4) != 0) {
            fontItalic = true;
        }

        boolean weightAxis = false, italicAxis = false, slantAxis = false;
        int weightFrom = fontWeight, weightTo = fontWeight;
        float slantFrom = 0;
        final int fvar = table(TAG_FVAR, 16);
        final int nameTable = table(TAG_NAME, 6);
        final int nameLength = nameTable >= 0 ? tableLength(TAG_NAME) : 0;
        final List<Axis> parsedAxes = fvar >= 0
                ? parseAxes(data, fvar, tableLength(TAG_FVAR), data, nameTable, nameLength)
                : Collections.emptyList();
        for (int i = 0; i < parsedAxes.size(); i++) {
            final Axis axis = parsedAxes.get(i);
            if (AXIS_WEIGHT.equals(axis.tag)) {
                weightAxis = true;
                weightFrom = Math.round(axis.min);
                weightTo = Math.round(axis.max);
                fontWeight = Math.round(axis.def);
            } else if (AXIS_ITALIC.equals(axis.tag)) {
                italicAxis = true;
            } else if (AXIS_SLANT.equals(axis.tag) && axis.min < 0) {
                slantAxis = true;
                slantFrom = axis.min;
            }
        }
        weight = Math.max(1, Math.min(1000, fontWeight));
        italic = fontItalic;
        hasWeightAxis = weightAxis;
        minWeight = weightFrom;
        maxWeight = weightTo;
        hasItalicAxis = italicAxis;
        hasSlantAxis = slantAxis;
        minSlant = slantFrom;
        axes = parsedAxes;

        String familyName = name(NAME_TYPOGRAPHIC_FAMILY);
        if (familyName == null) {
            familyName = name(NAME_FAMILY);
        }
        String styleName = name(NAME_TYPOGRAPHIC_SUBFAMILY);
        if (styleName == null) {
            styleName = name(NAME_SUBFAMILY);
        }
        family = familyName;
        style = styleName;
    }

    public static FontFile parse(byte[] data) throws InvalidFontException {
        return new FontFile(data);
    }

    public static List<Axis> readAxes(File file) {
        if (file == null || !file.isFile()) {
            return Collections.emptyList();
        }
        try (RandomAccessFile raf = new RandomAccessFile(file, "r")) {
            final long fileLength = raf.length();
            if (fileLength < 12) {
                return Collections.emptyList();
            }
            final byte[] header = new byte[12];
            raf.readFully(header);
            final int version = int32(header, 0);
            if (version != TAG_TRUETYPE && version != TAG_TRUE && version != TAG_OTTO) {
                return Collections.emptyList();
            }
            final int count = uint16(header, 4);
            if (count == 0 || count > MAX_READ_TABLES || 12L + count * 16L > fileLength) {
                return Collections.emptyList();
            }
            final byte[] directory = new byte[count * 16];
            raf.readFully(directory);
            int fvarOff = -1, fvarLen = 0, nameOff = -1, nameLen = 0;
            for (int i = 0; i < count; i++) {
                final int record = i * 16;
                final int tag = int32(directory, record);
                final int off = int32(directory, record + 8);
                final int len = int32(directory, record + 12);
                if (off < 0 || len < 0 || (long) off + len > fileLength) {
                    continue;
                }
                if (tag == TAG_FVAR) {
                    fvarOff = off;
                    fvarLen = len;
                } else if (tag == TAG_NAME) {
                    nameOff = off;
                    nameLen = len;
                }
            }
            if (fvarOff < 0 || fvarLen < 16 || fvarLen > MAX_AXIS_TABLE_SIZE) {
                return Collections.emptyList();
            }
            final byte[] fvarBytes = new byte[fvarLen];
            raf.seek(fvarOff);
            raf.readFully(fvarBytes);
            byte[] nameBytes = null;
            if (nameOff >= 0 && nameLen >= 6 && nameLen <= MAX_AXIS_TABLE_SIZE) {
                nameBytes = new byte[nameLen];
                raf.seek(nameOff);
                raf.readFully(nameBytes);
            }
            return parseAxes(fvarBytes, 0, fvarLen, nameBytes, 0, nameBytes != null ? nameLen : 0);
        } catch (IOException e) {
            return Collections.emptyList();
        }
    }

    public boolean hasOtherAxes() {
        for (int i = 0; i < axes.size(); i++) {
            final Axis axis = axes.get(i);
            if (!axis.hidden && !AXIS_WEIGHT.equals(axis.tag) && !AXIS_ITALIC.equals(axis.tag) && !AXIS_SLANT.equals(axis.tag)) {
                return true;
            }
        }
        return false;
    }

    public boolean isVariable() {
        return hasWeightAxis || hasItalicAxis || hasSlantAxis || hasOtherAxes();
    }

    public byte[] normalized() {
        final byte[] out = data.clone();
        final int ascent = Math.round(ROBOTO_ASCENT * unitsPerEm);
        final int descent = Math.round(ROBOTO_DESCENT * unitsPerEm);

        final int hhea = table(TAG_HHEA, 10);
        putInt16(out, hhea + 4, ascent);
        putInt16(out, hhea + 6, -descent);
        putInt16(out, hhea + 8, 0);

        final int os2 = table(TAG_OS2, 78);
        if (os2 >= 0) {
            putInt16(out, os2 + 68, ascent);
            putInt16(out, os2 + 70, -descent);
            putInt16(out, os2 + 72, 0);
            putInt16(out, os2 + 74, ascent);
            putInt16(out, os2 + 76, descent);
        }

        final int head = table(TAG_HEAD, 54);
        putInt16(out, head + 38, -Math.round(ROBOTO_BOTTOM * unitsPerEm));
        putInt16(out, head + 42, Math.round(ROBOTO_TOP * unitsPerEm));

        final int mvar = table(TAG_MVAR, 12);
        if (mvar >= 0) {
            final int recordSize = uint16(mvar + 6);
            final int recordCount = uint16(mvar + 8);
            final int mvarEnd = mvar + tableLength(TAG_MVAR);
            for (int i = 0; i < recordCount && recordSize >= 8; i++) {
                final int record = mvar + 12 + i * recordSize;
                if (record + 8 > mvarEnd) {
                    break;
                }
                final int tag = int32(record);
                if (tag == MVAR_HASC || tag == MVAR_HDSC || tag == MVAR_HLGP) {
                    putInt32(out, record, MVAR_UNUSED);
                }
            }
        }

        putInt32(out, head + 8, 0);
        for (int i = 0; i < tableTags.length; i++) {
            final int tag = tableTags[i];
            if (tag == TAG_HEAD || tag == TAG_HHEA || tag == TAG_OS2 || tag == TAG_MVAR) {
                putInt32(out, 12 + i * 16 + 4, checksum(out, tableOffsets[i], tableLengths[i]));
            }
        }
        putInt32(out, head + 8, 0xB1B0AFBA - checksum(out, 0, out.length));
        return out;
    }

    public boolean supports(String text) {
        final int subtable = cmapSubtable();
        if (subtable < 0) {
            return false;
        }
        try {
            for (int i = 0; i < text.length(); ) {
                final int codePoint = text.codePointAt(i);
                if (!hasGlyph(subtable, codePoint)) {
                    return false;
                }
                i += Character.charCount(codePoint);
            }
            return true;
        } catch (ArrayIndexOutOfBoundsException e) {
            return false;
        }
    }

    private int cmapSubtable() {
        final int cmap = table(TAG_CMAP, 4);
        if (cmap < 0) {
            return -1;
        }
        final int end = cmap + tableLength(TAG_CMAP);
        final int count = uint16(cmap + 2);
        int best = -1;
        int bestScore = 0;
        for (int i = 0; i < count; i++) {
            final int record = cmap + 4 + i * 8;
            if (record + 8 > end) {
                break;
            }
            final int platform = uint16(record);
            final int encoding = uint16(record + 2);
            final int offset = cmap + int32(record + 4);
            if (offset < cmap || offset + 16 > end) {
                continue;
            }
            final int format = uint16(offset);
            final int score;
            if (format == 12 && (platform == 3 && encoding == 10 || platform == 0)) {
                score = 3;
            } else if (format == 4 && platform == 3 && encoding == 1) {
                score = 2;
            } else if (format == 4 && platform == 0) {
                score = 1;
            } else {
                continue;
            }
            if (score > bestScore) {
                best = offset;
                bestScore = score;
            }
        }
        return best;
    }

    private boolean hasGlyph(int subtable, int codePoint) {
        if (uint16(subtable) == 12) {
            final int groups = int32(subtable + 12);
            for (int i = 0; i < groups; i++) {
                final int group = subtable + 16 + i * 12;
                final int start = int32(group);
                final int end = int32(group + 4);
                if (codePoint >= start && codePoint <= end) {
                    return int32(group + 8) + (codePoint - start) != 0;
                }
            }
            return false;
        }
        if (codePoint > 0xFFFF) {
            return false;
        }
        final int segments = uint16(subtable + 6) / 2;
        final int ends = subtable + 14;
        final int starts = ends + segments * 2 + 2;
        final int deltas = starts + segments * 2;
        final int rangeOffsets = deltas + segments * 2;
        for (int i = 0; i < segments; i++) {
            if (uint16(ends + i * 2) < codePoint) {
                continue;
            }
            final int start = uint16(starts + i * 2);
            if (start > codePoint) {
                return false;
            }
            final int delta = uint16(deltas + i * 2);
            final int rangeOffset = uint16(rangeOffsets + i * 2);
            if (rangeOffset == 0) {
                return ((codePoint + delta) & 0xFFFF) != 0;
            }
            return uint16(rangeOffsets + i * 2 + rangeOffset + (codePoint - start) * 2) != 0;
        }
        return false;
    }

    private int table(int tag, int minLength) {
        for (int i = 0; i < tableTags.length; i++) {
            if (tableTags[i] == tag) {
                return tableLengths[i] >= minLength ? tableOffsets[i] : -1;
            }
        }
        return -1;
    }

    private int tableLength(int tag) {
        for (int i = 0; i < tableTags.length; i++) {
            if (tableTags[i] == tag) {
                return tableLengths[i];
            }
        }
        return 0;
    }

    private String name(int nameId) {
        final int table = table(TAG_NAME, 6);
        if (table < 0) {
            return null;
        }
        return readName(data, table, tableLength(TAG_NAME), nameId);
    }

    private static List<Axis> parseAxes(byte[] fvarData, int fvar, int fvarLen, byte[] nameData, int nameTable, int nameLen) {
        if (fvarLen < 16) {
            return Collections.emptyList();
        }
        final int axesOffset = fvar + uint16(fvarData, fvar + 4);
        final int axisCount = uint16(fvarData, fvar + 8);
        final int axisSize = uint16(fvarData, fvar + 10);
        final int fvarEnd = fvar + fvarLen;
        if (axisCount == 0 || axisSize < 20) {
            return Collections.emptyList();
        }
        final ArrayList<Axis> result = new ArrayList<>(Math.min(axisCount, 16));
        for (int i = 0; i < axisCount; i++) {
            final long axisOffset = axesOffset + (long) i * axisSize;
            if (axisOffset < fvar || axisOffset + 20 > fvarEnd) {
                break;
            }
            final int axis = (int) axisOffset;
            final int tag = int32(fvarData, axis);
            if (!isValidAxisTag(tag)) {
                continue;
            }
            final float min = int32(fvarData, axis + 4) / 65536f;
            final float def = int32(fvarData, axis + 8) / 65536f;
            final float max = int32(fvarData, axis + 12) / 65536f;
            final int flags = uint16(fvarData, axis + 16);
            final int nameId = uint16(fvarData, axis + 18);
            if (max <= min) {
                continue;
            }
            final String tagStr = tagString(tag);
            boolean duplicate = false;
            for (int j = 0; j < result.size(); j++) {
                if (tagStr.equals(result.get(j).tag)) {
                    duplicate = true;
                    break;
                }
            }
            if (duplicate) {
                continue;
            }
            final String axisName = nameData != null && nameTable >= 0 && nameLen >= 6
                    ? readName(nameData, nameTable, nameLen, nameId)
                    : null;
            result.add(new Axis(tagStr, axisName, min, def, max, (flags & 1) != 0));
        }
        return result.isEmpty() ? Collections.emptyList() : Collections.unmodifiableList(result);
    }

    private static boolean isValidAxisTag(int tag) {
        for (int shift = 24; shift >= 0; shift -= 8) {
            final int b = (tag >>> shift) & 0xFF;
            if (b < 0x20 || b > 0x7E || b == '\'' || b == ',') {
                return false;
            }
            if (shift == 24 && b == 0x20) {
                return false;
            }
        }
        return true;
    }

    private static String tagString(int tag) {
        return new String(new char[]{
                (char) (tag >>> 24 & 0xFF),
                (char) (tag >>> 16 & 0xFF),
                (char) (tag >>> 8 & 0xFF),
                (char) (tag & 0xFF)
        });
    }

    private static String readName(byte[] bytes, int table, int tableLen, int nameId) {
        if (table < 0 || tableLen < 6) {
            return null;
        }
        final int end = table + tableLen;
        final int count = uint16(bytes, table + 2);
        final int strings = table + uint16(bytes, table + 4);
        String best = null;
        int bestScore = 0;
        for (int i = 0; i < count; i++) {
            final int record = table + 6 + i * 12;
            if (record + 12 > end) {
                break;
            }
            if (uint16(bytes, record + 6) != nameId) {
                continue;
            }
            final int platform = uint16(bytes, record);
            final int encoding = uint16(bytes, record + 2);
            final int language = uint16(bytes, record + 4);
            final int length = uint16(bytes, record + 8);
            final int offset = strings + uint16(bytes, record + 10);
            if (length == 0 || offset < strings || offset + length > end) {
                continue;
            }
            final Charset charset;
            final int score;
            if (platform == 3 && (encoding == 1 || encoding == 10 || encoding == 0)) {
                charset = StandardCharsets.UTF_16BE;
                score = language == 0x409 ? 4 : 3;
            } else if (platform == 0) {
                charset = StandardCharsets.UTF_16BE;
                score = 2;
            } else if (platform == 1 && encoding == 0) {
                charset = StandardCharsets.ISO_8859_1;
                score = 1;
            } else {
                continue;
            }
            if (score > bestScore) {
                final String value = new String(bytes, offset, length, charset).trim();
                if (!value.isEmpty()) {
                    best = value;
                    bestScore = score;
                }
            }
        }
        return best;
    }

    private int uint16(int offset) {
        return uint16(data, offset);
    }

    private int int32(int offset) {
        return int32(data, offset);
    }

    private static int uint16(byte[] bytes, int offset) {
        return (bytes[offset] & 0xFF) << 8 | (bytes[offset + 1] & 0xFF);
    }

    private static int int32(byte[] bytes, int offset) {
        return (bytes[offset] & 0xFF) << 24 | (bytes[offset + 1] & 0xFF) << 16 | (bytes[offset + 2] & 0xFF) << 8 | (bytes[offset + 3] & 0xFF);
    }

    private static void putInt16(byte[] out, int offset, int value) {
        out[offset] = (byte) (value >> 8);
        out[offset + 1] = (byte) value;
    }

    private static void putInt32(byte[] out, int offset, int value) {
        out[offset] = (byte) (value >> 24);
        out[offset + 1] = (byte) (value >> 16);
        out[offset + 2] = (byte) (value >> 8);
        out[offset + 3] = (byte) value;
    }

    private static int checksum(byte[] bytes, int offset, int length) {
        int sum = 0;
        final int end = offset + length;
        for (int i = offset; i < end; i += 4) {
            int word = 0;
            for (int b = 0; b < 4; b++) {
                word = word << 8 | (i + b < end ? bytes[i + b] & 0xFF : 0);
            }
            sum += word;
        }
        return sum;
    }

    public static final class InvalidFontException extends Exception {

        public final int reason;

        public InvalidFontException(int reason) {
            this.reason = reason;
        }
    }
}
