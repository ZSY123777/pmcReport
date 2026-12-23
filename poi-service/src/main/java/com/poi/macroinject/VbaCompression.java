package com.poi.macroinject;

import java.io.ByteArrayOutputStream;

/**
 * MS-OVBA 压缩容器。解压按规范还原；压缩用全字面量块，Excel 能打开。
 */
final class VbaCompression {

    private VbaCompression() {
    }

    static byte[] decompress(byte[] in) {
        if (in == null || in.length == 0 || (in[0] & 0xFF) != 0x01) {
            throw new IllegalArgumentException("宏工程压缩数据无法读取");
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int pos = 1;
        while (pos < in.length) {
            if (pos + 2 > in.length) {
                throw new IllegalArgumentException("宏工程压缩数据无法读取");
            }
            int header = u16(in, pos);
            int chunkSize = (header & 0x0FFF) + 3;
            int signature = (header >> 12) & 0x07;
            int flag = (header >> 15) & 0x01;
            if (signature != 0x03) {
                throw new IllegalArgumentException("宏工程压缩数据无法读取");
            }
            int chunkStart = pos;
            int chunkEnd = Math.min(in.length, chunkStart + chunkSize);
            pos = chunkStart + 2;
            if (flag == 0) {
                int n = Math.min(4096, in.length - pos);
                out.write(in, pos, n);
                pos += 4096;
                continue;
            }
            int decompChunkStart = out.size();
            while (pos < chunkEnd) {
                int flags = in[pos++] & 0xFF;
                for (int bit = 0; bit < 8; bit++) {
                    if (pos >= chunkEnd) {
                        break;
                    }
                    if (((flags >> bit) & 1) == 0) {
                        out.write(in[pos++] & 0xFF);
                    } else {
                        if (pos + 2 > in.length) {
                            throw new IllegalArgumentException("宏工程压缩数据无法读取");
                        }
                        int token = u16(in, pos);
                        pos += 2;
                        int difference = out.size() - decompChunkStart;
                        int bitCount = Math.max(4, ceilLog2(difference));
                        int lengthMask = 0xFFFF >> bitCount;
                        int offsetMask = (~lengthMask) & 0xFFFF;
                        int length = (token & lengthMask) + 3;
                        int offset = ((token & offsetMask) >> (16 - bitCount)) + 1;
                        for (int k = 0; k < length; k++) {
                            byte[] buf = out.toByteArray();
                            int src = buf.length - offset;
                            if (src < 0 || src >= buf.length) {
                                throw new IllegalArgumentException("宏工程压缩数据无法读取");
                            }
                            out.write(buf[src] & 0xFF);
                        }
                    }
                }
            }
        }
        return out.toByteArray();
    }

    static byte[] compress(byte[] plain) {
        if (plain == null) {
            plain = new byte[0];
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(0x01);
        int i = 0;
        while (i < plain.length) {
            ByteArrayOutputStream chunk = new ByteArrayOutputStream();
            int chunkStart = i;
            while (i < plain.length) {
                int remaining = 4096 - chunk.size();
                if (remaining < 2) {
                    break;
                }
                int take = Math.min(8, plain.length - i);
                if (1 + take > remaining) {
                    take = remaining - 1;
                }
                if (i - chunkStart + take > 4096) {
                    take = 4096 - (i - chunkStart);
                }
                if (take <= 0) {
                    break;
                }
                chunk.write(0);
                chunk.write(plain, i, take);
                i += take;
            }
            byte[] data = chunk.toByteArray();
            int header = 0xB000 | ((data.length - 1) & 0x0FFF);
            out.write(header & 0xFF);
            out.write((header >> 8) & 0xFF);
            out.write(data, 0, data.length);
        }
        return out.toByteArray();
    }

    private static int ceilLog2(int difference) {
        if (difference <= 1) {
            return 0;
        }
        int bits = 0;
        int value = difference - 1;
        while (value > 0) {
            bits++;
            value >>= 1;
        }
        return bits;
    }

    static int u16(byte[] data, int at) {
        return (data[at] & 0xFF) | ((data[at + 1] & 0xFF) << 8);
    }

    static int i32(byte[] data, int at) {
        return (data[at] & 0xFF)
                | ((data[at + 1] & 0xFF) << 8)
                | ((data[at + 2] & 0xFF) << 16)
                | ((data[at + 3] & 0xFF) << 24);
    }

    static void write32(byte[] data, int at, int value) {
        data[at] = (byte) (value & 0xFF);
        data[at + 1] = (byte) ((value >> 8) & 0xFF);
        data[at + 2] = (byte) ((value >> 16) & 0xFF);
        data[at + 3] = (byte) ((value >> 24) & 0xFF);
    }
}
