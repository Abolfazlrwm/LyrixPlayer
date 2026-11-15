package com.ahmadrezagh671.lyrixplayer.lyrics;

import androidx.annotation.Nullable;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Locale;

/**
 * Reads lyrics stored INSIDE an audio file's tags. No libraries, only the bytes we need:
 * <ul>
 *   <li><b>MP3</b>  (ID3v2.2 / 2.3 / 2.4): USLT (plain or LRC text), SYLT (synced), TXXX "LYRICS"</li>
 *   <li><b>FLAC</b> and <b>OGG / Opus</b>: Vorbis comment LYRICS / UNSYNCEDLYRICS / SYNCEDLYRICS</li>
 *   <li><b>M4A / MP4 / AAC</b>: the iTunes "©lyr" atom</li>
 * </ul>
 * The format is detected from the first bytes, not from the file extension.
 * The result is raw text; {@link LrcParser} turns it into lines (plain, or synced if it has [mm:ss.xx]).
 */
public final class EmbeddedLyricsReader {

    /** Random access to the bytes of a file. */
    public interface ByteSource {
        long length() throws IOException;

        /** Reads up to len bytes at pos. Returns the number read, or -1 at the end of the file. */
        int read(long pos, byte[] dst, int off, int len) throws IOException;
    }

    private static final int MAX_BLOCK = 32 * 1024 * 1024; // tags with huge cover art are fine, but not absurd
    /** Lyrics are text: a frame bigger than this is not lyrics. */
    private static final int MAX_LYRICS_FRAME = 2 * 1024 * 1024;
    /** Biggest ID3 tag with tag-level unsynchronisation we load into memory. */
    private static final int MAX_UNSYNC_TAG = 4 * 1024 * 1024;

    private EmbeddedLyricsReader() {
    }

    /** @return raw lyrics text, or null if the file has none (or isn't a supported format). */
    @Nullable
    public static String read(ByteSource src) throws IOException {
        try {
            return readUnsafe(src);
        } catch (OutOfMemoryError e) {
            // a huge tag on a phone with little free memory: no embedded lyrics, but no crash
            throw new IOException("Tags are too big to read", e);
        }
    }

    @Nullable
    private static String readUnsafe(ByteSource src) throws IOException {
        byte[] head = readBytes(src, 0, 12);
        if (head.length < 8) {
            return null;
        }
        String text = null;
        if (head.length >= 10 && head[0] == 'I' && head[1] == 'D' && head[2] == '3') {
            text = readId3(src, head);
        } else if (head[0] == 'f' && head[1] == 'L' && head[2] == 'a' && head[3] == 'C') {
            text = readFlac(src);
        } else if (head[0] == 'O' && head[1] == 'g' && head[2] == 'g' && head[3] == 'S') {
            text = readOgg(src);
        } else if (head[4] == 'f' && head[5] == 't' && head[6] == 'y' && head[7] == 'p') {
            text = readMp4(src);
        }
        return clean(text);
    }

    // MP3 : ID3v2
    @Nullable
    private static String readId3(ByteSource src, byte[] head) throws IOException {
        int major = head[3] & 0xFF;
        int flags = head[5] & 0xFF;
        int size = syncSafe(head, 6);
        if (major < 2 || major > 4 || size <= 0 || size > MAX_BLOCK) {
            return null;
        }

        // The tag can hold megabytes of cover art. Read it frame by frame and only load the few
        // frames we want (lyrics), instead of the whole tag. (Tag-level unsynchronisation is rare;
        // it needs the whole tag in memory, so that case has a smaller limit.)
        ByteSource tag;
        long tagLength;
        if ((flags & 0x80) != 0) {
            if (size > MAX_UNSYNC_TAG) {
                return null;
            }
            byte[] bytes = undoUnsynchronisation(readBytes(src, 10, size));
            tag = new ArraySource(bytes);
            tagLength = bytes.length;
        } else {
            tag = new SubSource(src, 10);
            tagLength = size;
        }

        long pos = 0;
        if (major >= 3 && (flags & 0x40) != 0 && tagLength >= 4) { // extended header
            byte[] ext = readBytes(tag, 0, 4);
            if (ext.length < 4) {
                return null;
            }
            long extSize = major == 3 ? 4L + int32(ext, 0) : syncSafe(ext, 0);
            if (extSize < 0 || extSize > tagLength) {
                return null;
            }
            pos = extSize;
        }

        int idLen = major == 2 ? 3 : 4;
        int headerLen = major == 2 ? 6 : 10;

        String uslt = null;
        String sylt = null;
        String txxx = null;

        while (pos + headerLen <= tagLength) {
            byte[] fh = readBytes(tag, pos, headerLen);
            if (fh.length < headerLen || fh[0] == 0) {
                break; // padding: no more frames
            }
            String id = new String(fh, 0, idLen, StandardCharsets.ISO_8859_1);

            int frameSize;
            int formatFlags = 0;
            if (major == 2) {
                frameSize = ((fh[3] & 0xFF) << 16) | ((fh[4] & 0xFF) << 8) | (fh[5] & 0xFF);
            } else if (major == 3) {
                frameSize = int32(fh, 4);
                formatFlags = fh[9] & 0xFF;
            } else {
                frameSize = syncSafe(fh, 4);
                formatFlags = fh[9] & 0xFF;
            }

            long start = pos + headerLen;
            if (frameSize < 0 || start + frameSize > tagLength) {
                break; // damaged tag
            }
            pos = start + frameSize;

            boolean wanted = id.equals("USLT") || id.equals("ULT")
                    || id.equals("SYLT") || id.equals("SLT")
                    || id.equals("TXXX") || id.equals("TXX");
            if (!wanted || frameSize > MAX_LYRICS_FRAME) {
                continue; // cover art and everything else is skipped without being read
            }

            byte[] body = readBytes(tag, start, frameSize);

            // per-frame flags
            if (major == 3) {
                if ((formatFlags & 0xC0) != 0) continue;            // compressed / encrypted
                if ((formatFlags & 0x20) != 0 && body.length > 1) body = Arrays.copyOfRange(body, 1, body.length);
            } else if (major == 4) {
                if ((formatFlags & 0x0C) != 0) continue;            // compressed / encrypted
                if ((formatFlags & 0x40) != 0 && body.length > 1) body = Arrays.copyOfRange(body, 1, body.length);
                if ((formatFlags & 0x01) != 0 && body.length > 4) body = Arrays.copyOfRange(body, 4, body.length);
                if ((formatFlags & 0x02) != 0) body = undoUnsynchronisation(body);
            }

            switch (id) {
                case "USLT":
                case "ULT":
                    if (isEmpty(uslt)) uslt = parseUslt(body);
                    break;
                case "SYLT":
                case "SLT":
                    if (isEmpty(sylt)) sylt = parseSylt(body);
                    break;
                default:
                    if (isEmpty(txxx)) txxx = parseTxxxLyrics(body);
                    break;
            }
        }

        // time-synced first, then plain
        if (!isEmpty(sylt)) return sylt;
        if (!isEmpty(uslt)) return uslt;
        return txxx;
    }

    /** USLT: encoding(1) language(3) descriptor(terminated) text */
    @Nullable
    private static String parseUslt(byte[] body) {
        if (body.length < 5) return null;
        int enc = body[0] & 0xFF;
        int textStart = afterTerminator(body, 4, enc);
        return decode(body, textStart, body.length, enc);
    }

    /** TXXX: encoding(1) description(terminated) value. Only used when the description says "lyrics". */
    @Nullable
    private static String parseTxxxLyrics(byte[] body) {
        if (body.length < 2) return null;
        int enc = body[0] & 0xFF;
        int terminator = indexOfTerminator(body, 1, enc);
        if (terminator < 0) return null;
        String description = decode(body, 1, terminator, enc);
        if (description == null) return null;
        String d = description.trim().toUpperCase(Locale.ROOT);
        if (!(d.equals("LYRICS") || d.equals("UNSYNCEDLYRICS") || d.equals("UNSYNCED LYRICS")
                || d.equals("SYNCEDLYRICS") || d.equals("SYNCED LYRICS"))) {
            return null;
        }
        return decode(body, terminator + terminatorLength(enc), body.length, enc);
    }

    /**
     * SYLT: encoding(1) language(3) timestampFormat(1) contentType(1) descriptor(terminated)
     * then repeated: text(terminated) timestamp(4 bytes). Only millisecond timestamps are supported
     * (the other format counts MPEG frames, which can't be converted without reading the audio).
     * Converted to LRC text.
     */
    @Nullable
    private static String parseSylt(byte[] body) {
        if (body.length < 7) return null;
        int enc = body[0] & 0xFF;
        int timestampFormat = body[4] & 0xFF;
        if (timestampFormat != 2) return null;

        int pos = afterTerminator(body, 6, enc);
        StringBuilder lrc = new StringBuilder();
        while (pos < body.length) {
            int terminator = indexOfTerminator(body, pos, enc);
            if (terminator < 0) break;
            int next = terminator + terminatorLength(enc);
            if (next + 4 > body.length) break;

            String text = decode(body, pos, terminator, enc);
            long ms = int32(body, next) & 0xFFFFFFFFL;
            pos = next + 4;

            text = text == null ? "" : text.replace("\r", "").replace("\n", " ").trim();
            lrc.append('[')
                    .append(String.format(Locale.ROOT, "%02d:%02d.%02d",
                            ms / 60000, (ms / 1000) % 60, (ms % 1000) / 10))
                    .append(']').append(text).append('\n');
        }
        return lrc.length() == 0 ? null : lrc.toString();
    }

    // FLAC
    @Nullable
    private static String readFlac(ByteSource src) throws IOException {
        long pos = 4;
        while (true) {
            byte[] header = readBytes(src, pos, 4);
            if (header.length < 4) return null;
            boolean last = (header[0] & 0x80) != 0;
            int type = header[0] & 0x7F;
            int length = ((header[1] & 0xFF) << 16) | ((header[2] & 0xFF) << 8) | (header[3] & 0xFF);
            pos += 4;

            if (type == 4) { // VORBIS_COMMENT
                if (length > MAX_BLOCK) return null;
                return parseVorbisComments(readBytes(src, pos, length), 0);
            }
            if (last) return null;
            pos += length;
        }
    }

    // OGG (Vorbis / Opus)
    @Nullable
    private static String readOgg(ByteSource src) throws IOException {
        long pos = 0;
        long fileLength = src.length();
        ByteArrayOutputStream packet = new ByteArrayOutputStream();
        int packetIndex = 0;

        while (pos + 27 <= fileLength) {
            byte[] page = readBytes(src, pos, 27);
            if (page.length < 27 || page[0] != 'O' || page[1] != 'g' || page[2] != 'g' || page[3] != 'S') {
                return null;
            }
            int segments = page[26] & 0xFF;
            byte[] table = readBytes(src, pos + 27, segments);
            if (table.length < segments) return null;

            int dataLength = 0;
            for (byte b : table) dataLength += (b & 0xFF);
            byte[] data = readBytes(src, pos + 27 + segments, dataLength);
            pos += 27 + segments + dataLength;

            int offset = 0;
            for (byte b : table) {
                int lacing = b & 0xFF;
                if (offset + lacing > data.length) return null;
                packet.write(data, offset, lacing);
                offset += lacing;
                if (packet.size() > MAX_BLOCK) return null;

                if (lacing < 255) { // packet finished
                    if (packetIndex == 1) { // 0 = identification header, 1 = comment header
                        byte[] comment = packet.toByteArray();
                        if (startsWith(comment, "OpusTags")) return parseVorbisComments(comment, 8);
                        if (comment.length > 7 && comment[0] == 3 && startsWith(comment, 1, "vorbis")) {
                            return parseVorbisComments(comment, 7);
                        }
                        return null;
                    }
                    packet.reset();
                    packetIndex++;
                }
            }
        }
        return null;
    }

    // Vorbis comments (FLAC, OGG, Opus): little-endian lengths, "KEY=value" in UTF-8
    @Nullable
    private static String parseVorbisComments(byte[] d, int off) {
        try {
            int pos = off;
            long vendorLength = le32(d, pos);
            pos += 4 + (int) vendorLength;
            long count = le32(d, pos);
            pos += 4;

            String synced = null;
            String lyrics = null;
            String unsynced = null;

            for (long i = 0; i < count && pos + 4 <= d.length; i++) {
                long length = le32(d, pos);
                pos += 4;
                if (length < 0 || pos + length > d.length) break;
                String entry = new String(d, pos, (int) length, StandardCharsets.UTF_8);
                pos += (int) length;

                int eq = entry.indexOf('=');
                if (eq <= 0) continue;
                String key = entry.substring(0, eq).toUpperCase(Locale.ROOT);
                String value = entry.substring(eq + 1);
                if (value.trim().isEmpty()) continue;

                switch (key) {
                    case "SYNCEDLYRICS":
                        if (synced == null) synced = value;
                        break;
                    case "LYRICS":
                        if (lyrics == null) lyrics = value;
                        break;
                    case "UNSYNCEDLYRICS":
                    case "UNSYNCED LYRICS":
                        if (unsynced == null) unsynced = value;
                        break;
                    default:
                        break;
                }
            }
            if (synced != null) return synced;
            return lyrics != null ? lyrics : unsynced;
        } catch (RuntimeException e) { // out-of-range on damaged data
            return null;
        }
    }

    // MP4 / M4A : moov > udta > meta > ilst > ©lyr > data
    @Nullable
    private static String readMp4(ByteSource src) throws IOException {
        long pos = 0;
        long fileLength = src.length();

        while (pos + 8 <= fileLength) {
            byte[] h = readBytes(src, pos, 16);
            if (h.length < 8) return null;
            long size = int32(h, 0) & 0xFFFFFFFFL;
            String type = new String(h, 4, 4, StandardCharsets.ISO_8859_1);
            int headerLength = 8;
            if (size == 1 && h.length >= 16) { // 64-bit size
                size = ((long) int32(h, 8) << 32) | (int32(h, 12) & 0xFFFFFFFFL);
                headerLength = 16;
            } else if (size == 0) { // extends to the end of the file
                size = fileLength - pos;
            }
            if (size < headerLength) return null;

            if (type.equals("moov")) {
                long bodyLength = size - headerLength;
                if (bodyLength > MAX_BLOCK) return null;
                byte[] moov = readBytes(src, pos + headerLength, (int) bodyLength);
                return lyricsFromMoov(moov);
            }
            pos += size;
        }
        return null;
    }

    @Nullable
    private static String lyricsFromMoov(byte[] moov) {
        int[] udta = findBox(moov, 0, moov.length, "udta");
        if (udta == null) return null;
        int[] meta = findBox(moov, udta[0], udta[1], "meta");
        if (meta == null) return null;
        int[] ilst = findBox(moov, meta[0] + 4, meta[1], "ilst"); // 'meta' has 4 bytes of version/flags
        if (ilst == null) return null;
        int[] lyr = findBox(moov, ilst[0], ilst[1], "\u00A9lyr");
        if (lyr == null) return null;
        int[] data = findBox(moov, lyr[0], lyr[1], "data");
        if (data == null || data[1] - data[0] <= 8) return null;
        // 'data' starts with 4 bytes type + 4 bytes locale
        return new String(moov, data[0] + 8, data[1] - data[0] - 8, StandardCharsets.UTF_8);
    }

    /** @return {bodyStart, bodyEnd} of the first child box with this type inside [start, end), or null. */
    @Nullable
    private static int[] findBox(byte[] d, int start, int end, String type) {
        int pos = start;
        while (pos + 8 <= end) {
            long size = int32(d, pos) & 0xFFFFFFFFL;
            String t = new String(d, pos + 4, 4, StandardCharsets.ISO_8859_1);
            int headerLength = 8;
            if (size == 1 && pos + 16 <= end) {
                size = ((long) int32(d, pos + 8) << 32) | (int32(d, pos + 12) & 0xFFFFFFFFL);
                headerLength = 16;
            } else if (size == 0) {
                size = end - pos;
            }
            if (size < headerLength || pos + size > end) return null;
            if (t.equals(type)) {
                return new int[]{pos + headerLength, (int) (pos + size)};
            }
            pos += (int) size;
        }
        return null;
    }

    /** A part of another source: position 0 here is {@code offset} there. */
    private static final class SubSource implements ByteSource {
        private final ByteSource base;
        private final long offset;

        SubSource(ByteSource base, long offset) {
            this.base = base;
            this.offset = offset;
        }

        @Override
        public long length() throws IOException {
            return Math.max(0, base.length() - offset);
        }

        @Override
        public int read(long pos, byte[] dst, int off, int len) throws IOException {
            return base.read(offset + pos, dst, off, len);
        }
    }

    /** Bytes already in memory. */
    private static final class ArraySource implements ByteSource {
        private final byte[] data;

        ArraySource(byte[] data) {
            this.data = data;
        }

        @Override
        public long length() {
            return data.length;
        }

        @Override
        public int read(long pos, byte[] dst, int off, int len) {
            if (pos >= data.length) {
                return -1;
            }
            int count = (int) Math.min(len, data.length - pos);
            System.arraycopy(data, (int) pos, dst, off, count);
            return count;
        }
    }

    private static byte[] readBytes(ByteSource src, long pos, int length) throws IOException {
        if (length <= 0) return new byte[0];
        byte[] buffer = new byte[length];
        int total = 0;
        while (total < length) {
            int read = src.read(pos + total, buffer, total, length - total);
            if (read <= 0) break;
            total += read;
        }
        return total == length ? buffer : Arrays.copyOf(buffer, total);
    }

    private static int syncSafe(byte[] d, int off) {
        if (off + 4 > d.length) return -1;
        return ((d[off] & 0x7F) << 21) | ((d[off + 1] & 0x7F) << 14)
                | ((d[off + 2] & 0x7F) << 7) | (d[off + 3] & 0x7F);
    }

    private static int int32(byte[] d, int off) {
        if (off + 4 > d.length) return -1;
        return ((d[off] & 0xFF) << 24) | ((d[off + 1] & 0xFF) << 16)
                | ((d[off + 2] & 0xFF) << 8) | (d[off + 3] & 0xFF);
    }

    private static long le32(byte[] d, int off) {
        return (d[off] & 0xFFL) | ((d[off + 1] & 0xFFL) << 8)
                | ((d[off + 2] & 0xFFL) << 16) | ((d[off + 3] & 0xFFL) << 24);
    }

    /** ID3 unsynchronisation: every 0xFF 0x00 was written for 0xFF. */
    private static byte[] undoUnsynchronisation(byte[] data) {
        ByteArrayOutputStream out = new ByteArrayOutputStream(data.length);
        for (int i = 0; i < data.length; i++) {
            out.write(data[i]);
            if ((data[i] & 0xFF) == 0xFF && i + 1 < data.length && data[i + 1] == 0) {
                i++; // drop the inserted 0x00
            }
        }
        return out.toByteArray();
    }

    private static boolean isTwoByte(int enc) {
        return enc == 1 || enc == 2;
    }

    private static int terminatorLength(int enc) {
        return isTwoByte(enc) ? 2 : 1;
    }

    /** Index of the string terminator at or after [from], or -1. UTF-16 terminators are 2 aligned zero bytes. */
    private static int indexOfTerminator(byte[] d, int from, int enc) {
        if (isTwoByte(enc)) {
            for (int i = from; i + 1 < d.length; i += 2) {
                if (d[i] == 0 && d[i + 1] == 0) return i;
            }
            return -1;
        }
        for (int i = from; i < d.length; i++) {
            if (d[i] == 0) return i;
        }
        return -1;
    }

    private static int afterTerminator(byte[] d, int from, int enc) {
        int t = indexOfTerminator(d, from, enc);
        return t < 0 ? d.length : t + terminatorLength(enc);
    }

    @Nullable
    private static String decode(byte[] d, int start, int end, int enc) {
        if (start >= end || start < 0 || end > d.length) return null;
        Charset charset;
        switch (enc) {
            case 0: charset = StandardCharsets.ISO_8859_1; break;
            case 1: charset = StandardCharsets.UTF_16; break;   // honours the byte order mark
            case 2: charset = StandardCharsets.UTF_16BE; break;
            default: charset = StandardCharsets.UTF_8; break;
        }
        return new String(d, start, end - start, charset);
    }

    private static boolean startsWith(byte[] d, String prefix) {
        return startsWith(d, 0, prefix);
    }

    private static boolean startsWith(byte[] d, int off, String prefix) {
        if (d.length < off + prefix.length()) return false;
        for (int i = 0; i < prefix.length(); i++) {
            if (d[off + i] != (byte) prefix.charAt(i)) return false;
        }
        return true;
    }

    private static boolean isEmpty(@Nullable String s) {
        return s == null || s.trim().isEmpty();
    }

    @Nullable
    private static String clean(@Nullable String text) {
        if (text == null) return null;
        text = text.replace("\u0000", "").replace("\r\n", "\n").replace('\r', '\n').trim();
        return text.isEmpty() ? null : text;
    }
}
