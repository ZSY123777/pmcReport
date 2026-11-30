package com.poi.modelprodsales;

import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackagePart;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbookType;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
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
    private static final String VBA_OVERRIDE =
            "<Override PartName=\"/xl/vbaProject.bin\" "
                    + "ContentType=\"application/vnd.ms-office.vbaProject\"/>";
    private static final String VBA_REL_TYPE =
            "http://schemas.microsoft.com/office/2006/relationships/vbaProject";
    private static final Pattern REL_ID_PATTERN = Pattern.compile("Id=\"rId(\\d+)\"");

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
        if (written == null || written.length == 0 || zipHas(written, VBA_BIN)) {
            return written;
        }
        byte[] bin = readResource();
        Map<String, byte[]> entries = readZip(written);
        entries.put(VBA_BIN, bin);
        entries.put(CONTENT_TYPES, patchContentTypes(entries.get(CONTENT_TYPES)));
        entries.put(WORKBOOK_RELS, patchWorkbookRels(entries.get(WORKBOOK_RELS)));
        return writeZip(entries);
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
