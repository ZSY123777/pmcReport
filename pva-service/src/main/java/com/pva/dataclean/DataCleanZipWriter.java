package com.pva.dataclean;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.CRC32;
import java.util.zip.Deflater;

/**
 * 最小改动的 zip 重打包器。
 *
 * <p><b>为什么不用 commons-compress</b>：{@code ZipArchiveOutputStream} 会给条目写非法的
 * Zip64 扩展字段，并给 ASCII 文件名打 UTF-8 标志位；Excel 打开时直接判定「文件已损坏」并弹修复。
 * 实测原文件 Excel 能打开，而任何经过它重打的包都打不开。</p>
 *
 * <p><b>策略</b>：未改动的条目，本地头 + 压缩数据<b>逐字节</b>从源包复制（不重压、头不动）；
 * 只有被替换的部件才重新 DEFLATE。中央目录自己写，Zip64 扩展只在对应字段真的溢出时才出现，
 * 且严格按 OOXML/APPNOTE 顺序（原始大小、压缩大小、本地头偏移）。</p>
 */
final class DataCleanZipWriter {

    private static final long MAX32 = 0xFFFFFFFFL;

    private DataCleanZipWriter() {
    }

    private static final class Entry {
        byte[] rawName;
        String name;
        int versionMadeBy;
        int flags;
        int time;
        int date;
        int externalAttr;
        int method;
        long localOffset;
        int localHeaderLength;
        long crc;
        long csize;
        long usize;
    }

    /**
     * @param src      源 xlsx
     * @param dst      输出 xlsx
     * @param replaced 需要替换的部件：部件名 → 未压缩内容文件
     * @param skip     需要丢弃的部件名
     */
    static void rewrite(Path src, Path dst, Map<String, Path> replaced, Set<String> skip)
            throws IOException {
        rewrite(src, dst, replaced, skip, null);
    }

    /**
     * 与 {@link #rewrite} 相同，另外把 {@code added} 里的新部件追加进包
     * （用于往清洗档插入「光学投产汇总变更」而不整本 POI 重写）。
     */
    static void rewrite(Path src, Path dst, Map<String, Path> replaced, Set<String> skip,
                        Map<String, Path> added) throws IOException {
        List<Entry> entries = readCentral(src);
        Files.deleteIfExists(dst);
        try (RandomAccessFile out = new RandomAccessFile(dst.toFile(), "rw");
             RandomAccessFile in = new RandomAccessFile(src.toFile(), "r")) {
            out.setLength(0);
            List<Entry> written = new ArrayList<Entry>();
            List<Long> offsets = new ArrayList<Long>();
            java.util.HashSet<String> seen = new java.util.HashSet<String>();
            for (Entry e : entries) {
                if (skip.contains(e.name)) {
                    continue;
                }
                Path repl = replaced.get(e.name);
                long offset = out.length();
                if (repl != null) {
                    Entry ne = new Entry();
                    ne.rawName = e.rawName;
                    ne.name = e.name;
                    ne.versionMadeBy = e.versionMadeBy;
                    ne.externalAttr = e.externalAttr;
                    ne.time = e.time;
                    ne.date = e.date;
                    ne.method = 8;
                    writeReplaced(out, ne, repl);
                    written.add(ne);
                } else {
                    // 未改动：整段原字节搬运（本地头含 Zip64 扩展也一并保留）
                    // POI 写出的包常用 data descriptor（flag bit 3，本地头尺寸为 0）。
                    // 只拷压缩数据、不带 descriptor 时，必须改写本地头/中央目录，否则 Java/POI 打不开。
                    in.seek(e.localOffset);
                    byte[] head = new byte[e.localHeaderLength];
                    in.readFully(head);
                    if ((e.flags & 0x8) != 0) {
                        e.flags = e.flags & ~0x8;
                        head[6] = (byte) (e.flags & 0xff);
                        head[7] = (byte) ((e.flags >> 8) & 0xff);
                        if (e.csize < MAX32 && e.usize < MAX32) {
                            putInt(head, 14, (int) e.crc);
                            putInt(head, 18, (int) e.csize);
                            putInt(head, 22, (int) e.usize);
                        }
                    }
                    out.write(head);
                    copyRange(in, out, e.csize);
                    written.add(e);
                }
                offsets.add(offset);
                seen.add(e.name);
            }
            if (added != null) {
                for (Map.Entry<String, Path> add : added.entrySet()) {
                    if (add.getKey() == null || add.getValue() == null || seen.contains(add.getKey())) {
                        continue;
                    }
                    Entry ne = new Entry();
                    ne.name = add.getKey();
                    ne.rawName = add.getKey().getBytes(StandardCharsets.UTF_8);
                    ne.versionMadeBy = 20;
                    ne.time = 0;
                    ne.date = 0;
                    ne.method = 8;
                    long offset = out.length();
                    writeReplaced(out, ne, add.getValue());
                    written.add(ne);
                    offsets.add(offset);
                }
            }

            long cdStart = out.length();
            for (int i = 0; i < written.size(); i++) {
                writeCentral(out, written.get(i), offsets.get(i));
            }
            long cdSize = out.length() - cdStart;
            writeEnd(out, written.size(), cdStart, cdSize);
        }
    }

    private static void writeReplaced(RandomAccessFile out, Entry e, Path content) throws IOException {
        Path compressed = Files.createTempFile("dc-deflate-", ".bin");
        long crc;
        long usize = Files.size(content);
        long csize;
        try {
            CRC32 crc32 = new CRC32();
            Deflater deflater = new Deflater(Deflater.BEST_SPEED, true);
            try (InputStream in = Files.newInputStream(content);
                 OutputStream os = new java.io.BufferedOutputStream(
                         Files.newOutputStream(compressed), 262144)) {
                byte[] inBuf = new byte[262144];
                byte[] outBuf = new byte[262144];
                int n;
                while ((n = in.read(inBuf)) > 0) {
                    crc32.update(inBuf, 0, n);
                    deflater.setInput(inBuf, 0, n);
                    while (!deflater.needsInput()) {
                        int p = deflater.deflate(outBuf);
                        if (p > 0) {
                            os.write(outBuf, 0, p);
                        }
                    }
                }
                deflater.finish();
                while (!deflater.finished()) {
                    int p = deflater.deflate(outBuf);
                    if (p > 0) {
                        os.write(outBuf, 0, p);
                    }
                }
            } finally {
                deflater.end();
            }
            crc = crc32.getValue();
            csize = Files.size(compressed);

            e.crc = crc;
            e.csize = csize;
            e.usize = usize;
            boolean zip64 = csize >= MAX32 || usize >= MAX32;
            // PKWare 规范：本地头的 zip64 扩展必须同时含原始 + 压缩两个尺寸（16 字节），
            // 只写溢出的那个会把 Excel 的读取位置错位到文件名 → 整包被秒拒。
            byte[] extra = new byte[0];
            if (zip64) {
                extra = new byte[20];
                putShort(extra, 0, 0x0001);
                putShort(extra, 2, 16);
                putLong(extra, 4, usize);
                putLong(extra, 12, csize);
            }
            byte[] h = new byte[30];
            putInt(h, 0, 0x04034b50);
            putShort(h, 4, zip64 ? 45 : 20);
            putShort(h, 6, 0);
            putShort(h, 8, 8);
            putShort(h, 10, e.time);
            putShort(h, 12, e.date);
            putInt(h, 14, (int) crc);
            putInt(h, 18, zip64 ? (int) MAX32 : (int) csize);
            putInt(h, 22, zip64 ? (int) MAX32 : (int) usize);
            putShort(h, 26, e.rawName.length);
            putShort(h, 28, extra.length);
            out.write(h);
            out.write(e.rawName);
            out.write(extra);
            try (InputStream in = Files.newInputStream(compressed)) {
                byte[] buf = new byte[262144];
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                }
            }
        } finally {
            Files.deleteIfExists(compressed);
        }
    }

    private static void writeCentral(RandomAccessFile out, Entry e, long offset) throws IOException {
        boolean zSize = e.usize >= MAX32 || e.csize >= MAX32;
        boolean zOff = offset >= MAX32;
        boolean zip64 = zSize || zOff;
        byte[] extra = zip64 ? zip64Extra(e.usize, e.csize, zOff ? offset : null) : new byte[0];
        byte[] h = new byte[46];
        putInt(h, 0, 0x02014b50);
        putShort(h, 4, zip64 ? 45 : (e.versionMadeBy == 0 ? 20 : e.versionMadeBy));
        putShort(h, 6, zip64 ? 45 : 20);
        putShort(h, 8, e.flags);
        putShort(h, 10, e.method);
        putShort(h, 12, e.time);
        putShort(h, 14, e.date);
        putInt(h, 16, (int) e.crc);
        putInt(h, 20, e.csize >= MAX32 ? (int) MAX32 : (int) e.csize);
        putInt(h, 24, e.usize >= MAX32 ? (int) MAX32 : (int) e.usize);
        putShort(h, 28, e.rawName.length);
        putShort(h, 30, extra.length);
        putInt(h, 38, e.externalAttr);
        putInt(h, 42, zOff ? (int) MAX32 : (int) offset);
        out.write(h);
        out.write(e.rawName);
        out.write(extra);
    }

    private static void writeEnd(RandomAccessFile out, int count, long cdStart, long cdSize)
            throws IOException {
        if (count >= 0xFFFF || cdStart >= MAX32 || cdSize >= MAX32) {
            long z64 = out.length();
            byte[] z = new byte[56];
            putInt(z, 0, 0x06064b50);
            putLong(z, 4, 44);
            putShort(z, 12, 45);
            putShort(z, 14, 45);
            putLong(z, 24, count);
            putLong(z, 32, count);
            putLong(z, 40, cdSize);
            putLong(z, 48, cdStart);
            out.write(z);
            byte[] loc = new byte[20];
            putInt(loc, 0, 0x07064b50);
            putLong(loc, 8, z64);
            putInt(loc, 16, 1);
            out.write(loc);
            byte[] e = new byte[22];
            putInt(e, 0, 0x06054b50);
            putShort(e, 8, 0xFFFF);
            putShort(e, 10, 0xFFFF);
            putInt(e, 12, (int) MAX32);
            putInt(e, 16, (int) MAX32);
            out.write(e);
        } else {
            byte[] e = new byte[22];
            putInt(e, 0, 0x06054b50);
            putShort(e, 8, count);
            putShort(e, 10, count);
            putInt(e, 12, (int) cdSize);
            putInt(e, 16, (int) cdStart);
            out.write(e);
        }
    }

    /** Zip64 扩展：按「原始大小、压缩大小、本地头偏移」顺序，只写真正溢出的字段。 */
    private static byte[] zip64Extra(long usize, long csize, Long offset) {
        List<Long> vals = new ArrayList<Long>();
        if (usize >= MAX32) {
            vals.add(Long.valueOf(usize));
        }
        if (csize >= MAX32) {
            vals.add(Long.valueOf(csize));
        }
        if (offset != null && offset.longValue() >= MAX32) {
            vals.add(offset);
        }
        byte[] extra = new byte[4 + vals.size() * 8];
        putShort(extra, 0, 0x0001);
        putShort(extra, 2, vals.size() * 8);
        int p = 4;
        for (Long v : vals) {
            putLong(extra, p, v.longValue());
            p += 8;
        }
        return extra;
    }

    // ------------------------------------------------------------ 读源包

    private static List<Entry> readCentral(Path src) throws IOException {
        List<Entry> list = new ArrayList<Entry>();
        try (RandomAccessFile f = new RandomAccessFile(src.toFile(), "r")) {
            long fileLen = f.length();
            int tailLen = (int) Math.min(fileLen, 70000L);
            byte[] tail = new byte[tailLen];
            f.seek(fileLen - tailLen);
            f.readFully(tail);
            int eocd = lastIndex(tail, new byte[]{0x50, 0x4b, 0x05, 0x06});
            if (eocd < 0) {
                throw new IOException("源文件不是有效的 xlsx（找不到 zip 结束记录）");
            }
            int count = u16(tail, eocd + 10);
            long cdSize = u32(tail, eocd + 12);
            long cdOff = u32(tail, eocd + 16);
            if (cdOff == MAX32 || cdSize == MAX32 || count == 0xFFFF) {
                int loc = lastIndex(tail, new byte[]{0x50, 0x4b, 0x06, 0x07});
                if (loc >= 0) {
                    long z64 = u64(tail, loc + 8);
                    byte[] zh = new byte[56];
                    f.seek(z64);
                    f.readFully(zh);
                    count = (int) u64(zh, 32);
                    cdSize = u64(zh, 40);
                    cdOff = u64(zh, 48);
                }
            }
            if (cdSize <= 0 || cdSize > (256L << 20)) {
                throw new IOException("源文件中央目录大小异常：" + cdSize);
            }
            byte[] cd = new byte[(int) cdSize];
            f.seek(cdOff);
            f.readFully(cd);

            int p = 0;
            for (int i = 0; i < count; i++) {
                if (p + 46 > cd.length || u32(cd, p) != 0x02014b50L) {
                    throw new IOException("源文件中央目录损坏");
                }
                Entry e = new Entry();
                e.versionMadeBy = u16(cd, p + 4);
                e.method = u16(cd, p + 10);
                e.time = u16(cd, p + 12);
                e.date = u16(cd, p + 14);
                e.crc = u32(cd, p + 16);
                e.csize = u32(cd, p + 20);
                e.usize = u32(cd, p + 24);
                int nlen = u16(cd, p + 28);
                int elen = u16(cd, p + 30);
                int clen = u16(cd, p + 32);
                e.externalAttr = (int) u32(cd, p + 38);
                e.localOffset = u32(cd, p + 42);
                e.rawName = new byte[nlen];
                System.arraycopy(cd, p + 46, e.rawName, 0, nlen);
                e.name = new String(e.rawName, StandardCharsets.UTF_8);
                if (elen > 0) {
                    byte[] extra = new byte[elen];
                    System.arraycopy(cd, p + 46 + nlen, extra, 0, elen);
                    applyZip64Central(e, extra);
                }
                p += 46 + nlen + elen + clen;

                if (e.name.endsWith("/")) {
                    continue;
                }
                // 本地头长度必须自己算：压缩数据紧跟其后
                f.seek(e.localOffset);
                byte[] h = new byte[30];
                f.readFully(h);
                if (u32(h, 0) != 0x04034b50L) {
                    throw new IOException("本地头损坏：" + e.name);
                }
                e.flags = u16(h, 6);
                int lnlen = u16(h, 26);
                int lelen = u16(h, 28);
                e.localHeaderLength = 30 + lnlen + lelen;
                if (e.csize == MAX32 || e.usize == MAX32) {
                    byte[] extra = new byte[lelen];
                    f.seek(e.localOffset + 30 + lnlen);
                    f.readFully(extra);
                    applyZip64Local(e, extra);
                }
                list.add(e);
            }
        }
        return list;
    }

    /** 中央目录 Zip64 扩展：顺序为 原始大小、压缩大小、本地头偏移。 */
    private static void applyZip64Central(Entry e, byte[] extra) {
        int p = 0;
        while (p + 4 <= extra.length) {
            int id = u16(extra, p);
            int len = u16(extra, p + 2);
            if (id == 0x0001) {
                int q = p + 4;
                int end = q + len;
                if (e.usize == MAX32 && q + 8 <= end) {
                    e.usize = u64(extra, q);
                    q += 8;
                }
                if (e.csize == MAX32 && q + 8 <= end) {
                    e.csize = u64(extra, q);
                    q += 8;
                }
                if (e.localOffset == MAX32 && q + 8 <= end) {
                    e.localOffset = u64(extra, q);
                }
                return;
            }
            p += 4 + len;
        }
    }

    private static void applyZip64Local(Entry e, byte[] extra) {
        int p = 0;
        while (p + 4 <= extra.length) {
            int id = u16(extra, p);
            int len = u16(extra, p + 2);
            if (id == 0x0001) {
                int q = p + 4;
                int end = p + 4 + len;
                if (e.usize == MAX32 && q + 8 <= end) {
                    e.usize = u64(extra, q);
                    q += 8;
                }
                if (e.csize == MAX32 && q + 8 <= end) {
                    e.csize = u64(extra, q);
                }
                return;
            }
            p += 4 + len;
        }
    }

    // ------------------------------------------------------------ 工具

    private static void copyRange(RandomAccessFile in, RandomAccessFile out, long len)
            throws IOException {
        byte[] buf = new byte[262144];
        long left = len;
        while (left > 0) {
            int n = in.read(buf, 0, (int) Math.min(buf.length, left));
            if (n < 0) {
                throw new IOException("源包数据不完整");
            }
            out.write(buf, 0, n);
            left -= n;
        }
    }

    private static int lastIndex(byte[] hay, byte[] needle) {
        outer:
        for (int i = hay.length - needle.length; i >= 0; i--) {
            for (int j = 0; j < needle.length; j++) {
                if (hay[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }

    private static int u16(byte[] b, int off) {
        return (b[off] & 0xFF) | ((b[off + 1] & 0xFF) << 8);
    }

    private static long u32(byte[] b, int off) {
        return (b[off] & 0xFFL) | ((b[off + 1] & 0xFFL) << 8)
                | ((b[off + 2] & 0xFFL) << 16) | ((b[off + 3] & 0xFFL) << 24);
    }

    private static long u64(byte[] b, int off) {
        long v = 0;
        for (int i = 7; i >= 0; i--) {
            v = (v << 8) | (b[off + i] & 0xFFL);
        }
        return v;
    }

    private static void putShort(byte[] b, int off, int v) {
        b[off] = (byte) (v & 0xFF);
        b[off + 1] = (byte) ((v >>> 8) & 0xFF);
    }

    private static void putInt(byte[] b, int off, int v) {
        b[off] = (byte) (v & 0xFF);
        b[off + 1] = (byte) ((v >>> 8) & 0xFF);
        b[off + 2] = (byte) ((v >>> 16) & 0xFF);
        b[off + 3] = (byte) ((v >>> 24) & 0xFF);
    }

    private static void putLong(byte[] b, int off, long v) {
        for (int i = 0; i < 8; i++) {
            b[off + i] = (byte) ((v >>> (8 * i)) & 0xFF);
        }
    }
}
