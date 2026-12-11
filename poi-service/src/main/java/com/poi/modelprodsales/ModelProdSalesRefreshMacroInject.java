package com.poi.modelprodsales;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 把刷新、校验、生成产销、提交手改嵌进已经写好的 xlsx。
 * 不写功能区按钮，在 Excel「宏」对话框里按过程名执行。
 * 用单独的 vbaProject-refresh.bin，不换回排序/生成汇总宏。
 * 在原包上补条目，不整包重压。
 */
public final class ModelProdSalesRefreshMacroInject {

    private static final String RESOURCE = "/modelprodsales/vbaProject-refresh.bin";
    private static final String VBA_BIN = "/xl/vbaProject.bin";
    private static final String CONTENT_TYPES = "/[Content_Types].xml";
    private static final String WORKBOOK_RELS = "/xl/_rels/workbook.xml.rels";
    private static final String WORKBOOK_XML = "/xl/workbook.xml";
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
        Path temp = Files.createTempFile("mps-refresh-", ".xlsx");
        FileSystem fs = null;
        try {
            Files.write(temp, workbook);
            Map<String, String> env = new HashMap<String, String>();
            fs = FileSystems.newFileSystem(URI.create("jar:" + temp.toUri()), env);
            Files.write(fs.getPath(VBA_BIN), vbaBin);
            patchText(fs, CONTENT_TYPES, ModelProdSalesRefreshMacroInject::patchContentTypes);
            patchText(fs, WORKBOOK_RELS, ModelProdSalesRefreshMacroInject::patchWorkbookRels);
            if (Files.exists(fs.getPath(WORKBOOK_XML))) {
                final String stamped = ModelProdSalesMacroLinks.normalize(apiBase);
                final String rev = ModelProdSalesMacroLinks.revisionOf(
                        ModelProdSalesMacroLinks.sourceFor(stamped));
                patchText(fs, WORKBOOK_XML, xml -> patchMacroRev(
                        patchApiBase(patchWorkbookXml(xml), stamped), rev));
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
        InputStream in = ModelProdSalesRefreshMacroInject.class.getResourceAsStream(RESOURCE);
        if (in == null) {
            throw new IllegalStateException(
                    "缺少宏资源 modelprodsales/vbaProject-refresh.bin；"
                            + "请先运行 resources/modelprodsales/build-refresh-vba.ps1");
        }
        try {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) >= 0) {
                if (n > 0) {
                    bos.write(buf, 0, n);
                }
            }
            if (bos.size() == 0) {
                throw new IllegalStateException("刷新宏工程为空");
            }
            return bos.toByteArray();
        } finally {
            in.close();
        }
    }

    private interface TextPatch {
        String apply(String xml);
    }

    private static void patchText(FileSystem fs, String entry, TextPatch patch) throws IOException {
        Path path = fs.getPath(entry);
        if (!Files.exists(path)) {
            return;
        }
        String xml = new String(Files.readAllBytes(path), StandardCharsets.UTF_8);
        byte[] next = patch.apply(xml).getBytes(StandardCharsets.UTF_8);
        Files.write(path, next);
    }

    private static String patchContentTypes(String xml) {
        String out = xml.replace(XLSX_MAIN, XLSM_MAIN);
        if (!out.contains("vbaProject.bin")) {
            int close = out.indexOf("</Types>");
            if (close >= 0) {
                out = out.substring(0, close) + VBA_OVERRIDE + out.substring(close);
            }
        }
        return out;
    }

    private static String patchWorkbookRels(String xml) {
        if (xml.contains(VBA_REL_TYPE)) {
            return xml;
        }
        return insertRel(xml, VBA_REL_TYPE, "vbaProject.bin");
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
}
