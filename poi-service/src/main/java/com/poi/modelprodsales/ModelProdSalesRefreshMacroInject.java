package com.poi.modelprodsales;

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

/**
 * 把刷新、校验、生成产销、提交手改嵌进已经写好的 xlsx。
 * 不写功能区按钮，在 Excel「宏」对话框里按过程名执行。
 * 用单独的 vbaProject-refresh.bin，不换回排序/生成汇总宏。
 * 整包读写条目替换宏工程，避免 ZipFS 原地覆盖弄坏中央目录、宏仍停在旧的四个。
 */
public final class ModelProdSalesRefreshMacroInject {

    private static final String RESOURCE = "/modelprodsales/vbaProject-refresh.bin";
    private static final String RESOURCE_PROD = "/modelprodsales/vbaProject-refresh-prod.bin";
    private static final String VBA_BIN = "xl/vbaProject.bin";
    private static final String CONTENT_TYPES = "[Content_Types].xml";
    private static final String WORKBOOK_RELS = "xl/_rels/workbook.xml.rels";
    private static final String WORKBOOK_XML = "xl/workbook.xml";
    private static final String VBA_REL_TYPE =
            "http://schemas.microsoft.com/office/2006/relationships/vbaProject";
    private static final String XLSX_MAIN =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml";
    private static final String XLSM_MAIN =
            "application/vnd.ms-excel.sheet.macroEnabled.main+xml";
    private static final String VBA_OVERRIDE =
            "<Override PartName=\"/xl/vbaProject.bin\" "
                    + "ContentType=\"application/vnd.ms-office.vbaProject\"/>";
    private static final Pattern REL_ID_PATTERN = Pattern.compile("Id=\"rId(\\d+)\"");

    private ModelProdSalesRefreshMacroInject() {
    }

    /** 页面生成的工作簿：挂上这套宏，文件名改为 xlsm。 */
    public static Named named(byte[] workbook, String fileName) throws IOException {
        Named named = new Named();
        named.bytes = inject(workbook);
        named.fileName = xlsmName(fileName);
        return named;
    }

    public static final class Named {
        public byte[] bytes;
        public String fileName;
    }

    public static byte[] inject(byte[] workbook) throws IOException {
        return inject(workbook, readResource(), ModelProdSalesMacroLinks.currentBase());
    }

    /** bin 单独传，测试不必先编译资源。接口根用当前环境。 */
    public static byte[] inject(byte[] workbook, byte[] vbaBin) throws IOException {
        return inject(workbook, vbaBin, ModelProdSalesMacroLinks.currentBase());
    }

    /** apiBase 是这份表下载时所在环境的接口根，写入名称 MpsApiBase。 */
    public static byte[] inject(byte[] workbook, byte[] vbaBin, String apiBase) throws IOException {
        if (workbook == null || workbook.length < 4
                || workbook[0] != 'P' || workbook[1] != 'K') {
            throw new IllegalArgumentException("不是可嵌入宏的 Excel");
        }
        if (vbaBin == null || vbaBin.length == 0) {
            throw new IllegalStateException("刷新宏工程为空");
        }
        Map<String, byte[]> entries = readZip(workbook);
        if (entries.get(CONTENT_TYPES) == null || entries.get(WORKBOOK_RELS) == null) {
            throw new IllegalArgumentException("这份文件不是可改的工作簿");
        }
        entries.put(VBA_BIN, vbaBin);
        entries.put(CONTENT_TYPES, patchContentTypes(entries.get(CONTENT_TYPES)));
        entries.put(WORKBOOK_RELS, patchWorkbookRels(entries.get(WORKBOOK_RELS)));
        if (entries.get(WORKBOOK_XML) != null) {
            String stamped = ModelProdSalesMacroLinks.normalize(apiBase);
            String rev = ModelProdSalesMacroLinks.revisionOf(
                    ModelProdSalesMacroLinks.sourceFor(stamped));
            String xml = new String(entries.get(WORKBOOK_XML), StandardCharsets.UTF_8);
            xml = patchMacroRev(patchApiBase(patchWorkbookXml(xml), stamped), rev);
            entries.put(WORKBOOK_XML, xml.getBytes(StandardCharsets.UTF_8));
        }
        return writeZip(entries);
    }

    public static String xlsmName(String originalName) {
        String name = originalName == null ? "" : originalName.trim();
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        if (name.isEmpty()) {
            return "产销.xlsm";
        }
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        return base + ".xlsm";
    }

    private static byte[] readResource() throws IOException {
        String path = ModelProdSalesMacroLinks.localEnv() ? RESOURCE : RESOURCE_PROD;
        InputStream in = ModelProdSalesRefreshMacroInject.class.getResourceAsStream(path);
        if (in == null) {
            throw new IllegalStateException(
                    "缺少宏资源 modelprodsales/"
                            + (ModelProdSalesMacroLinks.localEnv()
                            ? "vbaProject-refresh.bin"
                            : "vbaProject-refresh-prod.bin")
                            + "；请先运行 resources/modelprodsales/build-refresh-vba.ps1");
        }
        try {
            return readAll(in);
        } finally {
            in.close();
        }
    }

    private static byte[] patchContentTypes(byte[] existing) {
        String out = new String(existing, StandardCharsets.UTF_8).replace(XLSX_MAIN, XLSM_MAIN);
        if (!out.contains("vbaProject.bin")) {
            int close = out.indexOf("</Types>");
            if (close >= 0) {
                out = out.substring(0, close) + VBA_OVERRIDE + out.substring(close);
            }
        }
        return out.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] patchWorkbookRels(byte[] existing) {
        String xml = new String(existing, StandardCharsets.UTF_8);
        if (xml.contains(VBA_REL_TYPE)) {
            return existing;
        }
        return insertRel(xml, VBA_REL_TYPE, "vbaProject.bin").getBytes(StandardCharsets.UTF_8);
    }

    private static String insertRel(String xml, String type, String target) {
        int close = xml.indexOf("</Relationships>");
        if (close < 0) {
            return xml;
        }
        int nextId = 1;
        Matcher matcher = REL_ID_PATTERN.matcher(xml);
        while (matcher.find()) {
            nextId = Math.max(nextId, Integer.parseInt(matcher.group(1)) + 1);
        }
        String rel = "<Relationship Id=\"rId" + nextId + "\" Type=\"" + type
                + "\" Target=\"" + target + "\"/>";
        return xml.substring(0, close) + rel + xml.substring(close);
    }

    private static String patchWorkbookXml(String xml) {
        if (workbookPrHasCodeName(xml)) {
            return xml;
        }
        if (xml.contains("<workbookPr/>")) {
            return xml.replace("<workbookPr/>", "<workbookPr codeName=\"ThisWorkbook\"/>");
        }
        if (xml.contains("<workbookPr ")) {
            return xml.replace("<workbookPr ", "<workbookPr codeName=\"ThisWorkbook\" ");
        }
        if (xml.contains("<workbookPr>")) {
            return xml.replace("<workbookPr>", "<workbookPr codeName=\"ThisWorkbook\">");
        }
        int start = xml.indexOf("<workbook ");
        if (start < 0) {
            start = xml.indexOf("<workbook>");
        }
        if (start < 0) {
            return xml;
        }
        int end = xml.indexOf('>', start);
        if (end < 0) {
            return xml;
        }
        return xml.substring(0, end + 1)
                + "<workbookPr codeName=\"ThisWorkbook\"/>"
                + xml.substring(end + 1);
    }

    /** 下载时记下这份宏的版本号。和服务器 macro-version 一致才允许执行。 */
    static String patchMacroRev(String xml, String rev) {
        if (xml == null || xml.isEmpty() || rev == null || rev.isEmpty()) {
            return xml;
        }
        String formula = "\"" + escapeDefinedName(rev) + "\"";
        String entry = "<definedName name=\"MpsMacroRev\">" + formula + "</definedName>";
        String out = xml.replaceAll("(?s)<definedName name=\"MpsMacroRev\">.*?</definedName>", "");
        int namesClose = out.indexOf("</definedNames>");
        if (namesClose >= 0) {
            return out.substring(0, namesClose) + entry + out.substring(namesClose);
        }
        int bookClose = out.lastIndexOf("</workbook>");
        if (bookClose < 0) {
            return out;
        }
        return out.substring(0, bookClose) + "<definedNames>" + entry + "</definedNames>" + out.substring(bookClose);
    }

    /** 把下载环境的接口根写进工作簿名称，宏读这个，不写死在源码里。 */
    static String patchApiBase(String xml, String apiBase) {
        if (xml == null || xml.isEmpty()) {
            return xml;
        }
        String formula = "\"" + escapeDefinedName(apiBase) + "\"";
        String entry = "<definedName name=\"MpsApiBase\">" + formula + "</definedName>";
        String out = xml.replaceAll("(?s)<definedName name=\"MpsApiBase\">.*?</definedName>", "");
        int namesClose = out.indexOf("</definedNames>");
        if (namesClose >= 0) {
            return out.substring(0, namesClose) + entry + out.substring(namesClose);
        }
        int bookClose = out.lastIndexOf("</workbook>");
        if (bookClose < 0) {
            return out;
        }
        return out.substring(0, bookClose) + "<definedNames>" + entry + "</definedNames>" + out.substring(bookClose);
    }

    private static String escapeDefinedName(String apiBase) {
        String text = apiBase == null ? "" : apiBase;
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "");
    }

    private static boolean workbookPrHasCodeName(String xml) {
        int at = xml.indexOf("<workbookPr");
        if (at < 0) {
            return false;
        }
        int end = xml.indexOf('>', at);
        if (end < 0) {
            return false;
        }
        return xml.substring(at, end).contains("codeName=");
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
