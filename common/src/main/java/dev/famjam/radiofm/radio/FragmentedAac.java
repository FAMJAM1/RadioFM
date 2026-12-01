package dev.famjam.radiofm.radio;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;

/**
 * RU: куски HLS у SoundCloud - части одного fMP4 с AAC. LavaPlayer в HLS понимает только MPEG-TS, а склеенный
 *     fMP4 ломает его декодер, поэтому вынимаем кадры сами и даём им заголовки ADTS, которые он читает
 * US: SoundCloud's HLS pieces are parts of one fMP4 holding AAC. LavaPlayer's HLS understands MPEG-TS only and
 *     glued fMP4 breaks its decoder, so the frames are taken out here and given the ADTS headers it can read
 */
final class FragmentedAac {

    private static final int ADTS_HEADER = 7;
    /** RU: длина кадра в заголовке ADTS занимает 13 бит | US: the frame length in an ADTS header takes 13 bits */
    private static final int MAX_ADTS_FRAME = 0x1FFF;

    private static final int TFHD_BASE_OFFSET = 0x1;
    private static final int TFHD_DESCRIPTION = 0x2;
    private static final int TFHD_DURATION = 0x8;
    private static final int TFHD_SIZE = 0x10;
    private static final int TRUN_DATA_OFFSET = 0x1;
    private static final int TRUN_FIRST_FLAGS = 0x4;
    private static final int TRUN_SAMPLE_DURATION = 0x100;
    private static final int TRUN_SAMPLE_SIZE = 0x200;
    private static final int TRUN_SAMPLE_FLAGS = 0x400;
    private static final int TRUN_SAMPLE_CTO = 0x800;

    record Config(int objectType, int frequencyIndex, int channels, int defaultSampleSize) {
    }

    private FragmentedAac() {
    }

    /** RU: данные с сервера чужие, поэтому любой выход за границы - ошибка трека, а не падение | US: the data is foreign, so any overrun is a track error, not a crash */
    static Config parseInit(byte[] init) throws IOException {
        try {
            ByteBuffer data = ByteBuffer.wrap(init);
            int[] stsd = find(data, 0, init.length, "moov", "trak", "mdia", "minf", "stbl", "stsd");
            // RU: версия и число записей, затем заголовок mp4a и его 28 байт полей звука
            // US: version and entry count, then the mp4a header and its 28 bytes of audio fields
            int entry = stsd[0] + 8;
            int[] esds = find(data, entry + 8 + 28, entry + data.getInt(entry), "esds");
            byte[] config = audioSpecificConfig(data, esds[0] + 4, esds[1]);

            int objectType = (config[0] & 0xFF) >> 3;
            int frequencyIndex = ((config[0] & 0x07) << 1) | ((config[1] & 0xFF) >> 7);
            int channels = (config[1] >> 3) & 0x0F;
            // RU: в профиль ADTS влезают 2 бита, HE-AAC так не записать | US: the ADTS profile holds 2 bits, HE-AAC cannot be written that way
            if (objectType < 1 || objectType > 4 || frequencyIndex > 12 || channels == 0) {
                throw new IOException("Unsupported AAC: type " + objectType + ", frequency " + frequencyIndex + ", channels " + channels);
            }
            int[] trex = findOrNull(data, 0, init.length, "moov", "mvex", "trex");
            int defaultSize = trex == null ? 0 : data.getInt(trex[0] + 16);
            return new Config(objectType, frequencyIndex, channels, defaultSize);
        } catch (RuntimeException e) {
            throw new IOException("Malformed fMP4 header", e);
        }
    }

    static byte[] toAdts(byte[] segment, Config config) throws IOException {
        try {
            ByteBuffer data = ByteBuffer.wrap(segment);
            ByteArrayOutputStream out = new ByteArrayOutputStream(segment.length + segment.length / 32);
            int position = 0;
            while (position + 8 <= segment.length) {
                long size = boxSize(data, position);
                if (type(data, position).equals("moof")) {
                    readFragment(data, position, (int) size, config, out);
                }
                position += (int) size;
            }
            return out.toByteArray();
        } catch (RuntimeException e) {
            throw new IOException("Malformed fMP4 segment", e);
        }
    }

    private static void readFragment(ByteBuffer data, int moof, int moofSize, Config config, ByteArrayOutputStream out) throws IOException {
        int[] traf = find(data, moof + 8, moof + moofSize, "traf");
        long base = moof;
        int defaultSize = config.defaultSampleSize();
        for (int box = traf[0]; box + 8 <= traf[1]; box += (int) boxSize(data, box)) {
            String type = type(data, box);
            if (type.equals("tfhd")) {
                int flags = data.getInt(box + 8) & 0xFFFFFF;
                int field = box + 16;
                if ((flags & TFHD_BASE_OFFSET) != 0) {
                    base = data.getLong(field);
                    field += 8;
                }
                if ((flags & TFHD_DESCRIPTION) != 0) {
                    field += 4;
                }
                if ((flags & TFHD_DURATION) != 0) {
                    field += 4;
                }
                if ((flags & TFHD_SIZE) != 0) {
                    defaultSize = data.getInt(field);
                }
            } else if (type.equals("trun")) {
                writeRun(data, box, base, defaultSize, config, out);
            }
        }
    }

    private static void writeRun(ByteBuffer data, int trun, long base, int defaultSize, Config config, ByteArrayOutputStream out) throws IOException {
        int flags = data.getInt(trun + 8) & 0xFFFFFF;
        int count = data.getInt(trun + 12);
        int field = trun + 16;
        long position = base;
        if ((flags & TRUN_DATA_OFFSET) != 0) {
            position += data.getInt(field);
            field += 4;
        }
        if ((flags & TRUN_FIRST_FLAGS) != 0) {
            field += 4;
        }
        byte[] segment = data.array();
        for (int i = 0; i < count; i++) {
            if ((flags & TRUN_SAMPLE_DURATION) != 0) {
                field += 4;
            }
            int size = defaultSize;
            if ((flags & TRUN_SAMPLE_SIZE) != 0) {
                size = data.getInt(field);
                field += 4;
            }
            if ((flags & TRUN_SAMPLE_FLAGS) != 0) {
                field += 4;
            }
            if ((flags & TRUN_SAMPLE_CTO) != 0) {
                field += 4;
            }
            if (size <= 0 || size + ADTS_HEADER > MAX_ADTS_FRAME || position < 0 || position + size > segment.length) {
                throw new IOException("Bad AAC sample: size " + size + " at " + position);
            }
            writeHeader(out, config, size + ADTS_HEADER);
            out.write(segment, (int) position, size);
            position += size;
        }
    }

    private static void writeHeader(ByteArrayOutputStream out, Config config, int length) {
        out.write(0xFF);
        out.write(0xF1);
        out.write(((config.objectType() - 1) << 6) | (config.frequencyIndex() << 2) | (config.channels() >> 2));
        out.write(((config.channels() & 3) << 6) | (length >> 11));
        out.write((length >> 3) & 0xFF);
        out.write(((length & 7) << 5) | 0x1F);
        out.write(0xFC);
    }

    /** RU: ES_Descriptor (тег 3) -> DecoderConfig (4) -> DecoderSpecificInfo (5) | US: ES_Descriptor (tag 3) -> DecoderConfig (4) -> DecoderSpecificInfo (5) */
    private static byte[] audioSpecificConfig(ByteBuffer data, int start, int end) throws IOException {
        int[] position = {start};
        expectTag(data, position, 3);
        int esFlags = data.get(position[0] + 2) & 0xFF;
        position[0] += 3;
        if ((esFlags & 0x80) != 0) {
            position[0] += 2;
        }
        if ((esFlags & 0x40) != 0) {
            position[0] += 1 + (data.get(position[0]) & 0xFF);
        }
        if ((esFlags & 0x20) != 0) {
            position[0] += 2;
        }
        expectTag(data, position, 4);
        position[0] += 13;
        int length = expectTag(data, position, 5);
        if (length < 2 || position[0] + length > end) {
            throw new IOException("Bad AudioSpecificConfig length " + length);
        }
        byte[] config = new byte[length];
        data.get(position[0], config);
        return config;
    }

    /** @return RU: длина содержимого, позиция уже за заголовком | US: the content length, with the position already past the header */
    private static int expectTag(ByteBuffer data, int[] position, int tag) throws IOException {
        int found = data.get(position[0]++) & 0xFF;
        if (found != tag) {
            throw new IOException("Expected descriptor " + tag + ", found " + found);
        }
        int length = 0;
        for (int i = 0; i < 4; i++) {
            int next = data.get(position[0]++) & 0xFF;
            length = (length << 7) | (next & 0x7F);
            if ((next & 0x80) == 0) {
                break;
            }
        }
        return length;
    }

    private static int[] find(ByteBuffer data, int start, int end, String... path) throws IOException {
        int[] found = findOrNull(data, start, end, path);
        if (found == null) {
            throw new IOException("Box not found: " + String.join("/", path));
        }
        return found;
    }

    /** @return RU: начало содержимого бокса и его конец | US: the start of the box's content and its end */
    private static int[] findOrNull(ByteBuffer data, int start, int end, String... path) {
        int from = start;
        int to = end;
        int[] found = null;
        for (String name : path) {
            found = null;
            for (int box = from; box + 8 <= to; box += (int) boxSize(data, box)) {
                if (type(data, box).equals(name)) {
                    found = new int[]{box + 8, box + (int) boxSize(data, box)};
                    break;
                }
            }
            if (found == null) {
                return null;
            }
            from = found[0];
            to = found[1];
        }
        return found;
    }

    private static long boxSize(ByteBuffer data, int box) {
        long size = data.getInt(box) & 0xFFFFFFFFL;
        // RU: 0 - до конца файла; меньше заголовка зациклило бы разбор | US: 0 runs to the end of the file; less than a header would loop the parser
        if (size == 0) {
            size = data.capacity() - box;
        }
        if (size < 8 || box + size > data.capacity()) {
            throw new IllegalArgumentException("Bad box size " + size + " at " + box);
        }
        return size;
    }

    private static String type(ByteBuffer data, int box) {
        return new String(data.array(), box + 4, 4, java.nio.charset.StandardCharsets.ISO_8859_1);
    }
}
