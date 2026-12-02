package com.poi.modelprodsales;

import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackagePart;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbookType;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** 把「按映射排序整组数据」和「生成汇总」嵌进工作簿，并把类型改成 xlsm。 */
public final class ModelProdSalesMacroSupport {

    private static final String RESOURCE = "/modelprodsales/vbaProject.bin";
    private static final String VBA_BIN = "xl/vbaProject.bin";
    private static final String CONTENT_TYPES = "[Content_Types].xml";
    private static final String WORKBOOK_RELS = "xl/_rels/workbook.xml.rels";
    private static final String WORKBOOK_XML = "xl/workbook.xml";
    private static final String VBA_OVERRIDE =
            "<Override PartName=\"/xl/vbaProject.bin\" "
                    + "ContentType=\"application/vnd.ms-office.vbaProject\"/>";
    private static final String VBA_REL_TYPE =
            "http://schemas.microsoft.com/office/2006/relationships/vbaProject";
    private static final String XLSX_MAIN =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml";
    private static final String XLSM_MAIN =
            "application/vnd.ms-excel.sheet.macroEnabled.main+xml";
    private static final Pattern REL_ID_PATTERN = Pattern.compile("Id=\"rId(\\d+)\"");
    private static final Pattern VBA_OVERRIDE_TAG = Pattern.compile(
            "<Override[^>]*vbaProject\\.bin[^>]*/>");
    private static final Pattern VBA_DEFAULT_TAG = Pattern.compile(
            "<Default[^>]*vnd\\.ms-office\\.vbaProject[^>]*/>");
    private static final Pattern VBA_REL_TAG = Pattern.compile(
            "<Relationship[^>]*relationships/vbaProject[^>]*/>");
    private static final Pattern CODE_NAME_ATTR = Pattern.compile("\\s+codeName=\"[^\"]*\"");
    private static final Pattern XLM_ATTR = Pattern.compile("\\s+xlm=\"1\"");
    private static final Pattern XLPM_DEFINED_NAME = Pattern.compile(
            "<definedName\\b[^>]*name=\"_xlpm\\.[^\"]*\"[^>]*>.*?</definedName>",
            Pattern.DOTALL);

    private ModelProdSalesMacroSupport() {
    }

    public static void attach(XSSFWorkbook wb) throws IOException {
        if (wb == null) {
            return;
        }
        // setWorkbookType(XLSM) 会让 isMacroEnabled 立刻变成 true，不能用它判断宏是否已经写入。
        boolean already = packageHasVba(wb);
        wb.setWorkbookType(XSSFWorkbookType.XLSM);
        if (already) {
            return;
        }
        InputStream in = ModelProdSalesMacroSupport.class.getResourceAsStream(RESOURCE);
        if (in == null) {
            throw new IllegalStateException("缺少排序宏资源 modelprodsales/vbaProject.bin");
        }
        try {
            wb.setVBAProject(in);
        } catch (IOException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IOException("写入排序宏失败", ex);
        } finally {
            in.close();
        }
    }

    /**
     * POI 的 {@code write} 会丢掉 {@code xl/vbaProject.bin}。
     * 写出后的字节里如果没有这份宏，从资源补回去，并补上内容类型和关系。
     */
    public static byte[] ensureProject(byte[] written) throws IOException {
        if (written == null || written.length == 0) {
            return written;
        }
        byte[] bin = readResource();
        Map<String, byte[]> entries = readZip(written);
        // 源文件里可能还留着旧宏。每次都换成当前这份，避免 429 的旧宏被原样带出去。
        entries.put(VBA_BIN, bin);
        entries.put(CONTENT_TYPES, patchContentTypes(entries.get(CONTENT_TYPES)));
        entries.put(WORKBOOK_RELS, patchWorkbookRels(entries.get(WORKBOOK_RELS)));
        return writeZip(entries);
    }

    /**
     * 去掉宏，改成普通 xlsx 包。终表拆分先这样落盘，避免补宏后 Excel 报损坏。
     * 只改包内相关条目，不整包重压；整包 ZipOutputStream 重写会把真实终表弄到 Excel 打不开。
     */
    public static byte[] stripProject(byte[] written) throws IOException {
        if (written == null || written.length == 0) {
            return written;
        }
        if (written.length < 4 || written[0] != 'P' || written[1] != 'K') {
            return written;
        }
        Path temp = Files.createTempFile("mps-strip-", ".xlsx");
        FileSystem fs = null;
        try {
            Files.write(temp, written);
            Map<String, String> env = new HashMap<String, String>();
            fs = FileSystems.newFileSystem(URI.create("jar:" + temp.toUri()), env);
            deleteIfPresent(fs, VBA_BIN);
            deleteMatching(fs, "vbaproject");
            deleteMatching(fs, "customui");
            patchXml(fs, CONTENT_TYPES, true);
            patchXml(fs, WORKBOOK_RELS, true);
            patchXml(fs, WORKBOOK_XML, true);
            patchXml(fs, "_rels/.rels", true);
            Path sheets = fs.getPath("xl", "worksheets");
            if (Files.isDirectory(sheets)) {
                Iterator<Path> it = Files.list(sheets).iterator();
                while (it.hasNext()) {
                    Path sheet = it.next();
                    if (sheet.getFileName() != null
                            && sheet.getFileName().toString().endsWith(".xml")) {
                        patchXml(fs, sheet.toString().replace('\\', '/').replaceFirst("^/", ""),
                                false);
                    }
                }
            }
            fs.close();
            fs = null;
            return Files.readAllBytes(temp);
        } finally {
            if (fs != null) {
                try {
                    fs.close();
                } catch (IOException ignored) {
                    // ignore
                }
            }
            try {
                Files.deleteIfExists(temp);
            } catch (IOException ignored) {
                // ignore
            }
        }
    }

    private static void deleteIfPresent(FileSystem fs, String entry) throws IOException {
        Path path = fs.getPath(entry.startsWith("/") ? entry : ("/" + entry));
        Files.deleteIfExists(path);
    }

    private static void deleteMatching(FileSystem fs, String needle) throws IOException {
        Iterator<Path> roots = fs.getRootDirectories().iterator();
        while (roots.hasNext()) {
            deleteMatchingUnder(roots.next(), needle.toLowerCase(Locale.ROOT));
        }
    }

    private static void deleteMatchingUnder(Path dir, String needle) throws IOException {
        if (!Files.isDirectory(dir)) {
            return;
        }
        Iterator<Path> it = Files.walk(dir).iterator();
        java.util.List<Path> victims = new java.util.ArrayList<Path>();
        while (it.hasNext()) {
            Path path = it.next();
            if (Files.isDirectory(path)) {
                continue;
            }
            String name = path.toString().replace('\\', '/').toLowerCase(Locale.ROOT);
            if (name.contains(needle)) {
                victims.add(path);
            }
        }
        for (int i = 0; i < victims.size(); i++) {
            Files.deleteIfExists(victims.get(i));
        }
    }

    private static void patchXml(FileSystem fs, String entry, boolean workbookLevel)
            throws IOException {
        String normalized = entry.startsWith("/") ? entry : ("/" + entry);
        Path path = fs.getPath(normalized);
        if (!Files.exists(path)) {
            return;
        }
        byte[] existing = Files.readAllBytes(path);
        byte[] next;
        if (CONTENT_TYPES.equals(entry) || ("/" + CONTENT_TYPES).equals(normalized)) {
            next = stripContentTypes(existing);
        } else if (WORKBOOK_RELS.equals(entry) || normalized.endsWith("/workbook.xml.rels")) {
            next = stripWorkbookRels(existing);
        } else if (WORKBOOK_XML.equals(entry) || normalized.endsWith("/workbook.xml")) {
            next = stripWorkbookMacroMarkers(existing);
        } else if (normalized.endsWith("/_rels/.rels")) {
            next = stripCustomUiRels(existing);
        } else if (workbookLevel) {
            next = existing;
        } else {
            next = stripCodeNames(existing);
        }
        if (next != null && next != existing) {
            Files.write(path, next, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
        }
    }

    private static byte[] stripContentTypes(byte[] existing) {
        String xml = existing == null ? "" : new String(existing, StandardCharsets.UTF_8);
        xml = xml.replace(XLSM_MAIN, XLSX_MAIN);
        xml = VBA_OVERRIDE_TAG.matcher(xml).replaceAll("");
        // POI/Excel 会留下 Extension="bin" 的 Default；xlsx 里留着会提示「未启用宏但包含启用宏的内容」
        xml = VBA_DEFAULT_TAG.matcher(xml).replaceAll("");
        xml = xml.replaceAll("<Override[^>]*customUI[^>]*/>", "");
        xml = xml.replaceAll("<Override[^>]*vbaProject[^>]*/>", "");
        return xml.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] stripWorkbookRels(byte[] existing) {
        String xml = existing == null ? "" : new String(existing, StandardCharsets.UTF_8);
        xml = VBA_REL_TAG.matcher(xml).replaceAll("");
        return xml.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] stripCustomUiRels(byte[] existing) {
        String xml = existing == null ? "" : new String(existing, StandardCharsets.UTF_8);
        xml = xml.replaceAll("<Relationship[^>]*customUI[^>]*/>", "");
        return xml.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] stripCodeNames(byte[] existing) {
        if (existing == null || existing.length == 0) {
            return existing;
        }
        String xml = new String(existing, StandardCharsets.UTF_8);
        xml = CODE_NAME_ATTR.matcher(xml).replaceAll("");
        return xml.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] stripWorkbookMacroMarkers(byte[] existing) {
        if (existing == null || existing.length == 0) {
            return existing;
        }
        String xml = new String(existing, StandardCharsets.UTF_8);
        xml = CODE_NAME_ATTR.matcher(xml).replaceAll("");
        // LET/LAMBDA 参数名常带 xlm="1"。xlsx 里留着，Excel 会报「未启用宏但包含启用宏的内容」。
        // 只去掉 xlm 标记，保留定义名本身，避免整段删名后公式区异常。
        xml = XLM_ATTR.matcher(xml).replaceAll("");
        return xml.getBytes(StandardCharsets.UTF_8);
    }

    private static boolean packageHasVba(XSSFWorkbook wb) {
        try {
            OPCPackage pkg = wb.getPackage();
            if (pkg == null) {
                return false;
            }
            for (PackagePart part : pkg.getParts()) {
                if (part.getPartName() != null
                        && part.getPartName().getName().endsWith("/vbaProject.bin")) {
                    return true;
                }
            }
        } catch (Exception ignored) {
            return false;
        }
        return false;
    }

    private static byte[] readResource() throws IOException {
        InputStream in = ModelProdSalesMacroSupport.class.getResourceAsStream(RESOURCE);
        if (in == null) {
            throw new IllegalStateException("缺少排序宏资源 modelprodsales/vbaProject.bin");
        }
        try {
            return readAll(in);
        } finally {
            in.close();
        }
    }

    private static byte[] patchContentTypes(byte[] existing) {
        String xml = existing == null ? "" : new String(existing, StandardCharsets.UTF_8);
        if (xml.contains("vbaProject.bin")) {
            return existing;
        }
        int close = xml.indexOf("</Types>");
        if (close < 0) {
            return existing;
        }
        return (xml.substring(0, close) + VBA_OVERRIDE + xml.substring(close))
                .getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] patchWorkbookRels(byte[] existing) {
        String xml = existing == null ? "" : new String(existing, StandardCharsets.UTF_8);
        if (xml.contains(VBA_REL_TYPE)) {
            return existing;
        }
        int close = xml.indexOf("</Relationships>");
        if (close < 0) {
            return existing;
        }
        int nextId = 1;
        Matcher matcher = REL_ID_PATTERN.matcher(xml);
        while (matcher.find()) {
            nextId = Math.max(nextId, Integer.parseInt(matcher.group(1)) + 1);
        }
        String rel = "<Relationship Id=\"rId" + nextId + "\" Type=\"" + VBA_REL_TYPE
                + "\" Target=\"vbaProject.bin\"/>";
        return (xml.substring(0, close) + rel + xml.substring(close)).getBytes(StandardCharsets.UTF_8);
    }

    private static boolean zipHas(byte[] zip, String name) throws IOException {
        ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zip));
        try {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (name.equals(entry.getName())) {
                    return true;
                }
            }
        } finally {
            zis.close();
        }
        return false;
    }

    private static Map<String, byte[]> readZip(byte[] zip) throws IOException {
        Map<String, byte[]> map = new LinkedHashMap<String, byte[]>();
        ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zip));
        try {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (!entry.isDirectory()) {
                    map.put(entry.getName(), readAll(zis));
                }
            }
        } finally {
            zis.close();
        }
        return map;
    }

    private static byte[] writeZip(Map<String, byte[]> entries) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        ZipOutputStream zos = new ZipOutputStream(bos);
        try {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                zos.putNextEntry(new ZipEntry(entry.getKey()));
                if (entry.getValue() != null) {
                    zos.write(entry.getValue());
                }
                zos.closeEntry();
            }
        } finally {
            zos.close();
        }
        return bos.toByteArray();
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) >= 0) {
            if (n > 0) {
                bos.write(buf, 0, n);
            }
        }
        return bos.toByteArray();
    }
}
