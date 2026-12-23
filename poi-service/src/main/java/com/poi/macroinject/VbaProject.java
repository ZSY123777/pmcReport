package com.poi.macroinject;

import org.apache.poi.poifs.filesystem.DirectoryEntry;
import org.apache.poi.poifs.filesystem.DocumentEntry;
import org.apache.poi.poifs.filesystem.DocumentInputStream;
import org.apache.poi.poifs.filesystem.Entry;
import org.apache.poi.poifs.filesystem.POIFSFileSystem;
import org.apache.poi.util.IOUtils;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 读写 xl/vbaProject.bin。只动标准模块和类模块，工作簿/工作表模块留在原工程里。
 */
final class VbaProject {

    private static final Pattern PROC_HEADER = Pattern.compile(
            "(?im)^[ \\t]*(?:(Public|Private|Friend)[ \\t]+)?(?:Static[ \\t]+)?"
                    + "(Sub|Function|Property[ \\t]+(?:Get|Let|Set))[ \\t]+([^\\s\\(:]+)");
    private static final Pattern PROC_END = Pattern.compile("(?im)^[ \\t]*End[ \\t]+(Sub|Function|Property)\\b");

    final Map<String, byte[]> root = new LinkedHashMap<String, byte[]>();
    final Map<String, byte[]> vba = new LinkedHashMap<String, byte[]>();
    final List<Module> modules = new ArrayList<Module>();
    byte[] dirPlain;
    int codePage = 1252;

    static boolean looksLikeOle(byte[] bin) {
        return bin != null && bin.length >= 8
                && (bin[0] & 0xFF) == 0xD0 && (bin[1] & 0xFF) == 0xCF
                && (bin[2] & 0xFF) == 0x11 && (bin[3] & 0xFF) == 0xE0;
    }

    static VbaProject read(byte[] bin) {
        if (!looksLikeOle(bin)) {
            throw new IllegalArgumentException("这份文件里的宏无法读取，不能叠加注入");
        }
        VbaProject project = new VbaProject();
        POIFSFileSystem fs = null;
        try {
            fs = new POIFSFileSystem(new ByteArrayInputStream(bin));
            readDocuments(fs.getRoot(), project.root);
            if (!fs.getRoot().hasEntry("VBA")) {
                throw new IllegalArgumentException("这份文件里的宏无法读取，不能叠加注入");
            }
            DirectoryEntry vbaDir = (DirectoryEntry) fs.getRoot().getEntry("VBA");
            readDocuments(vbaDir, project.vba);
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("这份文件里的宏无法读取，不能叠加注入");
        } finally {
            if (fs != null) {
                try {
                    fs.close();
                } catch (Exception ignored) {
                    // ignore
                }
            }
        }
        byte[] dir = project.vba.get("dir");
        if (dir == null) {
            throw new IllegalArgumentException("这份文件里的宏无法读取，不能叠加注入");
        }
        try {
            project.dirPlain = VbaCompression.decompress(dir);
            project.parseDir();
        } catch (RuntimeException e) {
            throw new IllegalArgumentException("这份文件里的宏无法读取，不能叠加注入");
        }
        return project;
    }

    Module find(String name) {
        if (name == null) {
            return null;
        }
        for (Module module : modules) {
            if (module.name.equalsIgnoreCase(name)) {
                return module;
            }
        }
        return null;
    }

    List<String> moduleNames() {
        List<String> names = new ArrayList<String>();
        for (Module module : modules) {
            names.add(module.name);
        }
        return names;
    }

    String sourceOf(Module module) {
        byte[] raw = moduleSourceBytes(module);
        return new String(raw, sourceCharset(raw));
    }

    List<String> publicProcNames(Module module) {
        List<String> names = new ArrayList<String>();
        String source = sourceOf(module);
        Matcher matcher = PROC_HEADER.matcher(source);
        while (matcher.find()) {
            String scope = matcher.group(1);
            if (scope != null && "Private".equalsIgnoreCase(scope)) {
                continue;
            }
            names.add(matcher.group(3));
        }
        return names;
    }

    void replaceModule(Module incoming) {
        Module old = find(incoming.name);
        if (old == null) {
            addModule(incoming);
            return;
        }
        byte[] stream = incoming.streamBytes;
        int offset = incoming.offset;
        if (codePage != incoming.ownerCodePage) {
            byte[] source = incomingSourceBytes(incoming);
            stream = VbaCompression.compress(reencode(source, incoming.ownerCodePage, codePage));
            offset = 0;
        }
        vba.put(old.streamName, stream);
        old.streamBytes = stream;
        old.offset = offset;
        old.document = incoming.document;
        patchOffsetInDir(old.name, offset);
    }

    void addModule(Module incoming) {
        Module copy = new Module();
        copy.name = incoming.name;
        copy.streamName = uniqueStreamName(incoming.streamName);
        copy.offset = incoming.offset;
        copy.document = incoming.document;
        copy.ownerCodePage = codePage;
        byte[] stream = incoming.streamBytes;
        if (codePage != incoming.ownerCodePage) {
            byte[] source = incomingSourceBytes(incoming);
            stream = VbaCompression.compress(reencode(source, incoming.ownerCodePage, codePage));
            copy.offset = 0;
        }
        copy.streamBytes = stream;
        copy.dirRecord = buildProceduralRecord(copy.name, copy.streamName, copy.offset);
        vba.put(copy.streamName, stream);
        modules.add(copy);
        bumpModuleCount();
        insertModuleRecord(copy.dirRecord);
        addProjectLine(copy.name);
        addProjectWm(copy.name);
    }

    boolean stripPublicProcs(Module module, List<String> names) {
        if (module == null || names == null || names.isEmpty()) {
            return false;
        }
        String source = sourceOf(module);
        String stripped = stripPublicProcs(source, names);
        if (stripped.equals(source)) {
            return false;
        }
        writeSource(module, stripped);
        return true;
    }

    byte[] write() {
        try {
            vba.put("dir", VbaCompression.compress(dirPlain));
            POIFSFileSystem fs = new POIFSFileSystem();
            try {
                for (Map.Entry<String, byte[]> entry : root.entrySet()) {
                    fs.getRoot().createDocument(entry.getKey(), new ByteArrayInputStream(entry.getValue()));
                }
                DirectoryEntry vbaDir = fs.getRoot().createDirectory("VBA");
                for (Map.Entry<String, byte[]> entry : vba.entrySet()) {
                    vbaDir.createDocument(entry.getKey(), new ByteArrayInputStream(entry.getValue()));
                }
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                fs.writeFilesystem(bos);
                return bos.toByteArray();
            } finally {
                fs.close();
            }
        } catch (Exception e) {
            throw new IllegalStateException("宏工程写回失败");
        }
    }

    static final class Module {
        String name;
        String streamName;
        int offset;
        boolean document;
        int ownerCodePage;
        byte[] streamBytes;
        byte[] dirRecord;
    }

    private void parseDir() {
        int i = 0;
        byte[] d = dirPlain;
        while (i + 2 <= d.length) {
            int rec = VbaCompression.u16(d, i);
            if (rec == 0x0009) {
                i += 12;
                continue;
            }
            if (rec == 0x0005 || rec == 0x0006 || rec == 0x000C) {
                int size = VbaCompression.i32(d, i + 2);
                i += 6 + size + 2;
                int us = VbaCompression.i32(d, i);
                i += 4 + us;
                continue;
            }
            if (i + 6 > d.length) {
                break;
            }
            int size = VbaCompression.i32(d, i + 2);
            if (rec == 0x0014 && size >= 2) {
                codePage = VbaCompression.u16(d, i + 6);
            }
            i += 6 + size;
            if (rec == 0x0019) {
                Module module = new Module();
                module.name = new String(d, i - size, size, mbcs());
                module.ownerCodePage = codePage;
                while (i + 2 <= d.length) {
                    int sid = VbaCompression.u16(d, i);
                    if (sid == 0x001A || sid == 0x001C) {
                        int ss = VbaCompression.i32(d, i + 2);
                        if (sid == 0x001A) {
                            module.streamName = new String(d, i + 6, ss, mbcs());
                        }
                        i += 6 + ss + 2;
                        int us = VbaCompression.i32(d, i);
                        i += 4 + us;
                        continue;
                    }
                    if (sid == 0x0031) {
                        module.offset = VbaCompression.i32(d, i + 6);
                        i += 10;
                        continue;
                    }
                    if (sid == 0x0047 || sid == 0x001E || sid == 0x002C) {
                        int ss = VbaCompression.i32(d, i + 2);
                        i += 6 + ss;
                        continue;
                    }
                    if (sid == 0x0021 || sid == 0x0022) {
                        module.document = sid == 0x0022;
                        i += 6;
                        continue;
                    }
                    if (sid == 0x0025 || sid == 0x0028) {
                        i += 6;
                        continue;
                    }
                    if (sid == 0x002B) {
                        i += 6;
                        break;
                    }
                    throw new IllegalArgumentException("宏工程目录无法读取");
                }
                if (module.streamName == null) {
                    module.streamName = module.name;
                }
                module.streamBytes = vba.get(module.streamName);
                if (module.streamBytes == null) {
                    throw new IllegalArgumentException("宏工程缺少模块 " + module.name);
                }
                if (module.document) {
                    module.document = isDocumentModule(module);
                }
                int recEnd = i;
                int recStart = findModuleRecordStart(d, recEnd, module.name);
                module.dirRecord = Arrays.copyOfRange(d, recStart, recEnd);
                modules.add(module);
                continue;
            }
            if (rec == 0x0010) {
                break;
            }
        }
    }

    private boolean isDocumentModule(Module module) {
        if (module.name != null && "ThisWorkbook".equalsIgnoreCase(module.name)) {
            return true;
        }
        try {
            String source = sourceOf(module);
            return source.contains("00020819-0000-0000-C000-000000000046")
                    || source.contains("00020820-0000-0000-C000-000000000046");
        } catch (RuntimeException e) {
            return true;
        }
    }

    private int findModuleRecordStart(byte[] d, int recEnd, String name) {
        byte[] nameBytes = name.getBytes(mbcs());
        for (int i = 0; i + 6 + nameBytes.length <= recEnd; i++) {
            if (VbaCompression.u16(d, i) != 0x0019) {
                continue;
            }
            int size = VbaCompression.i32(d, i + 2);
            if (size != nameBytes.length) {
                continue;
            }
            boolean match = true;
            for (int k = 0; k < size; k++) {
                if (d[i + 6 + k] != nameBytes[k]) {
                    match = false;
                    break;
                }
            }
            if (match) {
                return i;
            }
        }
        throw new IllegalArgumentException("宏工程目录无法读取");
    }

    private void patchOffsetInDir(String moduleName, int offset) {
        int i = 0;
        byte[] d = dirPlain;
        while (i + 2 <= d.length) {
            int rec = VbaCompression.u16(d, i);
            if (rec == 0x0009) {
                i += 12;
                continue;
            }
            if (rec == 0x0005 || rec == 0x0006 || rec == 0x000C) {
                int size = VbaCompression.i32(d, i + 2);
                i += 6 + size + 2;
                int us = VbaCompression.i32(d, i);
                i += 4 + us;
                continue;
            }
            int size = VbaCompression.i32(d, i + 2);
            i += 6 + size;
            if (rec == 0x0019) {
                String name = new String(d, i - size, size, mbcs());
                boolean target = name.equalsIgnoreCase(moduleName);
                while (i + 2 <= d.length) {
                    int sid = VbaCompression.u16(d, i);
                    if (sid == 0x001A || sid == 0x001C) {
                        int ss = VbaCompression.i32(d, i + 2);
                        i += 6 + ss + 2;
                        int us = VbaCompression.i32(d, i);
                        i += 4 + us;
                        continue;
                    }
                    if (sid == 0x0031) {
                        if (target) {
                            VbaCompression.write32(d, i + 6, offset);
                        }
                        i += 10;
                        continue;
                    }
                    if (sid == 0x0047 || sid == 0x001E || sid == 0x002C) {
                        int ss = VbaCompression.i32(d, i + 2);
                        i += 6 + ss;
                        continue;
                    }
                    if (sid == 0x0021 || sid == 0x0022 || sid == 0x0025 || sid == 0x0028) {
                        i += 6;
                        continue;
                    }
                    if (sid == 0x002B) {
                        i += 6;
                        break;
                    }
                    throw new IllegalArgumentException("宏工程目录无法读取");
                }
                if (target) {
                    Module module = find(moduleName);
                    if (module != null) {
                        int recEnd = i;
                        int recStart = findModuleRecordStart(d, recEnd, module.name);
                        module.dirRecord = Arrays.copyOfRange(d, recStart, recEnd);
                        module.offset = offset;
                    }
                    return;
                }
                continue;
            }
            if (rec == 0x0010) {
                break;
            }
        }
    }

    private void bumpModuleCount() {
        int i = 0;
        byte[] d = dirPlain;
        while (i + 6 <= d.length) {
            int rec = VbaCompression.u16(d, i);
            if (rec == 0x0009) {
                i += 12;
                continue;
            }
            if (rec == 0x0005 || rec == 0x0006 || rec == 0x000C) {
                int size = VbaCompression.i32(d, i + 2);
                i += 6 + size + 2;
                int us = VbaCompression.i32(d, i);
                i += 4 + us;
                continue;
            }
            int size = VbaCompression.i32(d, i + 2);
            if (rec == 0x000F) {
                int count = VbaCompression.u16(d, i + 6);
                d[i + 6] = (byte) ((count + 1) & 0xFF);
                d[i + 7] = (byte) (((count + 1) >> 8) & 0xFF);
                return;
            }
            i += 6 + size;
        }
        throw new IllegalArgumentException("宏工程目录无法读取");
    }

    private void insertModuleRecord(byte[] record) {
        int term = findDirTerminator(dirPlain);
        byte[] out = new byte[dirPlain.length + record.length];
        System.arraycopy(dirPlain, 0, out, 0, term);
        System.arraycopy(record, 0, out, term, record.length);
        System.arraycopy(dirPlain, term, out, term + record.length, dirPlain.length - term);
        dirPlain = out;
    }

    private int findDirTerminator(byte[] d) {
        int i = 0;
        while (i + 2 <= d.length) {
            int rec = VbaCompression.u16(d, i);
            if (rec == 0x0009) {
                i += 12;
                continue;
            }
            if (rec == 0x0005 || rec == 0x0006 || rec == 0x000C) {
                int size = VbaCompression.i32(d, i + 2);
                i += 6 + size + 2;
                int us = VbaCompression.i32(d, i);
                i += 4 + us;
                continue;
            }
            int size = VbaCompression.i32(d, i + 2);
            if (rec == 0x0010) {
                return i;
            }
            i += 6 + size;
            if (rec == 0x0019) {
                while (i + 2 <= d.length) {
                    int sid = VbaCompression.u16(d, i);
                    if (sid == 0x001A || sid == 0x001C) {
                        int ss = VbaCompression.i32(d, i + 2);
                        i += 6 + ss + 2;
                        int us = VbaCompression.i32(d, i);
                        i += 4 + us;
                        continue;
                    }
                    if (sid == 0x0031 || sid == 0x001E || sid == 0x002C || sid == 0x0047) {
                        int ss = sid == 0x0031 ? 4 : VbaCompression.i32(d, i + 2);
                        if (sid == 0x0031) {
                            i += 10;
                        } else {
                            i += 6 + ss;
                        }
                        continue;
                    }
                    if (sid == 0x0021 || sid == 0x0022 || sid == 0x0025 || sid == 0x0028) {
                        i += 6;
                        continue;
                    }
                    if (sid == 0x002B) {
                        i += 6;
                        break;
                    }
                    throw new IllegalArgumentException("宏工程目录无法读取");
                }
            }
        }
        throw new IllegalArgumentException("宏工程目录无法读取");
    }

    private void addProjectLine(String name) {
        byte[] project = root.get("PROJECT");
        if (project == null) {
            return;
        }
        String text = new String(project, mbcs());
        if (text.toLowerCase(Locale.ROOT).contains(("Module=" + name).toLowerCase(Locale.ROOT))) {
            return;
        }
        String line = "Module=" + name + "\r\n";
        int at = indexOfIgnoreCase(text, "Name=");
        if (at < 0) {
            text = text + line;
        } else {
            text = text.substring(0, at) + line + text.substring(at);
        }
        root.put("PROJECT", text.getBytes(mbcs()));
        String workspace = "[Workspace]";
        int ws = text.indexOf(workspace);
        if (ws >= 0 && !text.contains(name + "=")) {
            // workspace line is optional for Excel to load the module
        }
    }

    private void addProjectWm(String name) {
        byte[] wm = root.get("PROJECTwm");
        if (wm == null) {
            return;
        }
        int end = wm.length;
        if (end >= 2 && wm[end - 1] == 0 && wm[end - 2] == 0) {
            end -= 2;
        }
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        bos.write(wm, 0, end);
        byte[] mbcs = name.getBytes(mbcs());
        bos.write(mbcs, 0, mbcs.length);
        bos.write(0);
        byte[] uni = name.getBytes(StandardCharsets.UTF_16LE);
        bos.write(uni, 0, uni.length);
        bos.write(0);
        bos.write(0);
        bos.write(0);
        bos.write(0);
        root.put("PROJECTwm", bos.toByteArray());
    }

    private void writeSource(Module module, String source) {
        byte[] raw = source.getBytes(sourceCharset(moduleSourceBytes(module)));
        byte[] compressed = VbaCompression.compress(raw);
        module.streamBytes = compressed;
        module.offset = 0;
        vba.put(module.streamName, compressed);
        patchOffsetInDir(module.name, 0);
    }

    private byte[] moduleSourceBytes(Module module) {
        byte[] stream = module.streamBytes;
        if (stream == null || module.offset < 0 || module.offset >= stream.length) {
            throw new IllegalArgumentException("宏工程模块无法读取");
        }
        return VbaCompression.decompress(Arrays.copyOfRange(stream, module.offset, stream.length));
    }

    private static byte[] incomingSourceBytes(Module module) {
        byte[] stream = module.streamBytes;
        return VbaCompression.decompress(Arrays.copyOfRange(stream, module.offset, stream.length));
    }

    private byte[] reencode(byte[] source, int fromPage, int toPage) {
        Charset from = charsetFor(source, fromPage);
        Charset to = charsetFor(source, toPage);
        if (from.equals(to)) {
            return source;
        }
        return new String(source, from).getBytes(to);
    }

    private Charset sourceCharset(byte[] raw) {
        return charsetFor(raw, codePage);
    }

    static Charset charsetFor(byte[] raw, int page) {
        if (raw != null && hasNonAscii(raw) && validGbk(raw) && containsCjk(new String(raw, Charset.forName("GBK")))) {
            return Charset.forName("GBK");
        }
        if (page == 936) {
            return Charset.forName("GBK");
        }
        if (page == 950) {
            return Charset.forName("Big5");
        }
        if (page == 65001) {
            return StandardCharsets.UTF_8;
        }
        try {
            return Charset.forName("windows-" + page);
        } catch (Exception e) {
            return Charset.forName("windows-1252");
        }
    }

    private Charset mbcs() {
        return charsetFor(null, codePage);
    }

    private String uniqueStreamName(String preferred) {
        String base = preferred == null || preferred.trim().isEmpty() ? "Module" : preferred;
        String name = base;
        int n = 1;
        while (vba.containsKey(name)) {
            name = base + n;
            n++;
        }
        return name;
    }

    private byte[] buildProceduralRecord(String moduleName, String streamName, int offset) {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        writeMbcsRecord(bos, 0x0019, moduleName);
        writeUnicodeRecord(bos, 0x0047, moduleName);
        writeMbcsRecord(bos, 0x001A, streamName);
        writeU16(bos, 0x0032);
        writeUnicodePayload(bos, streamName);
        writeMbcsRecord(bos, 0x001C, "");
        writeU16(bos, 0x0048);
        writeI32(bos, 0);
        writeU16(bos, 0x0031);
        writeI32(bos, 4);
        writeI32(bos, offset);
        writeU16(bos, 0x001E);
        writeI32(bos, 4);
        writeI32(bos, 0);
        writeU16(bos, 0x002C);
        writeI32(bos, 2);
        writeU16(bos, 0xFFFF);
        writeU16(bos, 0x0021);
        writeI32(bos, 0);
        writeU16(bos, 0x002B);
        writeI32(bos, 0);
        return bos.toByteArray();
    }

    private void writeMbcsRecord(ByteArrayOutputStream bos, int id, String text) {
        byte[] raw = (text == null ? "" : text).getBytes(mbcs());
        writeU16(bos, id);
        writeI32(bos, raw.length);
        bos.write(raw, 0, raw.length);
    }

    private void writeUnicodeRecord(ByteArrayOutputStream bos, int id, String text) {
        writeU16(bos, id);
        writeUnicodePayload(bos, text);
    }

    private void writeUnicodePayload(ByteArrayOutputStream bos, String text) {
        byte[] raw = (text == null ? "" : text).getBytes(StandardCharsets.UTF_16LE);
        writeI32(bos, raw.length);
        bos.write(raw, 0, raw.length);
    }

    private static void writeU16(ByteArrayOutputStream bos, int value) {
        bos.write(value & 0xFF);
        bos.write((value >> 8) & 0xFF);
    }

    private static void writeI32(ByteArrayOutputStream bos, int value) {
        bos.write(value & 0xFF);
        bos.write((value >> 8) & 0xFF);
        bos.write((value >> 16) & 0xFF);
        bos.write((value >> 24) & 0xFF);
    }

    static String stripPublicProcs(String source, List<String> names) {
        if (source == null || source.isEmpty()) {
            return source;
        }
        String newline = source.contains("\r\n") ? "\r\n" : (source.contains("\n") ? "\n" : "\r");
        String[] lines = source.split("\r\n|\n|\r", -1);
        StringBuilder out = new StringBuilder();
        int i = 0;
        boolean dropped = false;
        while (i < lines.length) {
            String line = lines[i];
            Matcher header = PROC_HEADER.matcher(line);
            boolean drop = false;
            if (header.find()) {
                String scope = header.group(1);
                String proc = header.group(3);
                boolean pub = scope == null || !"Private".equalsIgnoreCase(scope);
                if (pub && containsIgnoreCase(names, proc)) {
                    drop = true;
                }
            }
            if (!drop) {
                if (out.length() > 0) {
                    out.append(newline);
                }
                out.append(line);
                i++;
                continue;
            }
            dropped = true;
            i++;
            while (i < lines.length) {
                String cur = lines[i];
                i++;
                if (PROC_END.matcher(cur).find()) {
                    break;
                }
            }
        }
        if (!dropped) {
            return source;
        }
        return out.toString();
    }

    private static boolean containsIgnoreCase(List<String> names, String value) {
        for (String name : names) {
            if (name != null && name.equalsIgnoreCase(value)) {
                return true;
            }
        }
        return false;
    }

    private static int indexOfIgnoreCase(String text, String needle) {
        return text.toLowerCase(Locale.ROOT).indexOf(needle.toLowerCase(Locale.ROOT));
    }

    private static boolean hasNonAscii(byte[] raw) {
        for (int i = 0; i < raw.length; i++) {
            if ((raw[i] & 0xFF) >= 0x80) {
                return true;
            }
        }
        return false;
    }

    private static boolean validGbk(byte[] raw) {
        try {
            CharsetDecoder decoder = Charset.forName("GBK").newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT);
            decoder.decode(java.nio.ByteBuffer.wrap(raw));
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean containsCjk(String text) {
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch >= 0x4E00 && ch <= 0x9FFF) {
                return true;
            }
        }
        return false;
    }

    private static void readDocuments(DirectoryEntry dir, Map<String, byte[]> out) throws Exception {
        for (Entry entry : dir) {
            if (!entry.isDocumentEntry()) {
                continue;
            }
            DocumentEntry document = (DocumentEntry) entry;
            DocumentInputStream in = new DocumentInputStream(document);
            try {
                out.put(entry.getName(), IOUtils.toByteArray(in));
            } finally {
                in.close();
            }
        }
    }
}
