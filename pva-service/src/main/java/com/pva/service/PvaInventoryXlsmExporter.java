package com.pva.service;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Name;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import java.util.concurrent.TimeUnit;

/**
 * 基于带 VBA 的 xlsm 模板导出；POI 写出的 zip 不含宏，需与模板 zip 合并。
 */
@Service
public class PvaInventoryXlsmExporter {

    private static final String TEMPLATE = "/templates/PVA_InventorySubmit.zip";
    /** 与 scripts/PvaSubmitInventory.bas 中 PVA_MACRO_VERSION 保持一致 */
    public static final String MACRO_VERSION = "submit-v50";
    private static final String DATA_SHEET = "PVA_Inventory";
    private static final String CONFIG_SHEET = "_PVA";
    private static final int ORIG_FIELD_COUNT = 10;
    private static final Set<String> IDENTITY_EXPORT_HEADERS = new LinkedHashSet<String>(
            Arrays.asList("工厂", "物料号", "仓库"));
    private static final Set<String> AUDIT_EXPORT_HEADERS = new LinkedHashSet<String>(
            Arrays.asList("提交人", "LastSubmitUser", "提交时间", "LastSubmitTime",
                    "是否已完成更新", "UpdatedFlag", "已更新"));
    private static final String[][] SUBMIT_LABEL_TO_FIELD = {
            {"工厂", "Plant"},
            {"物料号", "MaterialNo"},
            {"仓库", "StorageLocation"},
            {"项目", "ProjectName"},
            {"物料归属", "MaterialBelong"},
            {"处理建议", "Advice"},
            {"公用/专用", "SharedType"},
            {"备注", "Remark"},
            {"消耗规则", "ConsumeRule"},
            {"消耗原因备注", "ConsumeRemark"}
    };
    private static final String LEGACY_DRAWING =
            "<legacyDrawing r:id=\"rId1\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"/>";

    private final PvaReportService reportService;
    private final PvaViewAllService viewAllService;
    private final String publicApiBase;

    public PvaInventoryXlsmExporter(PvaReportService reportService,
                                    PvaViewAllService viewAllService,
                                    @Value("${pva.public-api-base:http://127.0.0.1:8082/pva-api}") String publicApiBase) {
        this.reportService = reportService;
        this.viewAllService = viewAllService;
        this.publicApiBase = publicApiBase == null ? "" : publicApiBase.trim();
    }

    public byte[] export(String viewer, String versionNo) throws Exception {
        return export(viewer, versionNo, null, true);
    }

    public byte[] export(String viewer, String versionNo, List<Map<String, Object>> preloadedRows) throws Exception {
        return export(viewer, versionNo, preloadedRows, true);
    }

    public byte[] export(String viewer, String versionNo, List<Map<String, Object>> preloadedRows,
                         boolean includeSubmit) throws Exception {
        BuiltWorkbook built = buildDataWorkbook(viewer, versionNo, preloadedRows, includeSubmit);
        if (!includeSubmit) {
            return built.bytes;
        }
        byte[] templateBytes = loadTemplateBytes();
        byte[] merged = mergeIntoTemplate(templateBytes, built.bytes);
        return repairForExcel(merged, built.fieldToCol);
    }

    private static final class BuiltWorkbook {
        final byte[] bytes;
        final Map<String, Integer> fieldToCol;

        BuiltWorkbook(byte[] bytes, Map<String, Integer> fieldToCol) {
            this.bytes = bytes;
            this.fieldToCol = fieldToCol;
        }
    }

    /** 将提交按钮锚定在第 1 行：项目列、消耗原因备注列，各占一列宽。 */
    static byte[] patchSubmitButtonAnchors(byte[] xlsm, Map<String, Integer> fieldToCol) throws IOException {
        Map<String, byte[]> zip = readZip(xlsm);
        int projectCol0 = editableCol0(fieldToCol, "ProjectName", 30);
        int consumeCol0 = editableCol0(fieldToCol, "ConsumeRemark", 36);
        zip.put("xl/drawings/vmlDrawing1.vml",
                buildVmlDrawing(projectCol0, consumeCol0).getBytes(StandardCharsets.UTF_8));
        return writeZip(zip);
    }

    private static int editableCol0(Map<String, Integer> fieldToCol, String field, int fallbackCol1) {
        Integer col = fieldToCol.get(field);
        if (col != null && col.intValue() > 0) {
            return col.intValue() - 1;
        }
        return fallbackCol1 - 1;
    }

    /** Excel VML Anchor：起止列相同 = 只占一列；尽量铺满该列宽度。 */
    private static String singleColumnButtonAnchor(int col0) {
        return col0 + ", 20, 0, 3, " + col0 + ", 1004, 0, 45";
    }

    static String buildVmlDrawing(int projectCol0, int consumeCol0) {
        String anchor1 = singleColumnButtonAnchor(projectCol0);
        String anchor2 = singleColumnButtonAnchor(consumeCol0);
        return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
                + "<xml xmlns:v=\"urn:schemas-microsoft-com:vml\"\n"
                + "     xmlns:o=\"urn:schemas-microsoft-com:office:office\"\n"
                + "     xmlns:x=\"urn:schemas-microsoft-com:office:excel\">\n"
                + "  <o:shapelayout v:ext=\"edit\">\n"
                + "    <o:idmap v:ext=\"edit\" data=\"1\"/>\n"
                + "  </o:shapelayout>\n"
                + "  <v:shapetype id=\"_x0000_t201\" coordsize=\"21600,21600\" o:spt=\"201\""
                + " path=\"m,l,21600r21600,l21600,xe\">\n"
                + "    <v:stroke joinstyle=\"miter\"/>\n"
                + "    <v:path shadowok=\"f\" o:extrusionok=\"f\" strokeok=\"f\" fillok=\"f\""
                + " o:connecttype=\"rect\"/>\n"
                + "    <o:lock v:ext=\"edit\" shapetype=\"t\"/>\n"
                + "  </v:shapetype>\n"
                + "  <v:shape id=\"SubmitBtn\" type=\"#_x0000_t201\"\n"
                + "           style=\"position:absolute;width:72pt;height:22pt;z-index:1\"\n"
                + "           fillcolor=\"#D9E8F7\" strokecolor=\"#2F5597\" o:button=\"t\">\n"
                + "    <v:fill color2=\"black [0]\"/>\n"
                + "    <v:stroke color=\"#2F5597\" weight=\"0.75pt\"/>\n"
                + "    <v:shadow on=\"f\"/>\n"
                + "    <v:textbox inset=\"0.5pt,0.5pt,0.5pt,0.5pt\">\n"
                + "      <div style=\"text-align:center\"><font face=\"Microsoft YaHei\" size=\"240\""
                + " color=\"#1F3864\">提交改动</font></div>\n"
                + "    </v:textbox>\n"
                + "    <x:ClientData ObjectType=\"Button\">\n"
                + "      <x:Anchor>" + anchor1 + "</x:Anchor>\n"
                + "      <x:AutoFill>False</x:AutoFill>\n"
                + "      <x:FmlaMacro>PvaSubmitInventory</x:FmlaMacro>\n"
                + "      <x:TextHAlign>Center</x:TextHAlign>\n"
                + "      <x:TextVAlign>Center</x:TextVAlign>\n"
                + "    </x:ClientData>\n"
                + "  </v:shape>\n"
                + "  <v:shape id=\"SubmitAllBtn\" type=\"#_x0000_t201\"\n"
                + "           style=\"position:absolute;width:68pt;height:22pt;z-index:2\"\n"
                + "           fillcolor=\"#E2F0D9\" strokecolor=\"#548235\" o:button=\"t\">\n"
                + "    <v:fill color2=\"black [0]\"/>\n"
                + "    <v:stroke color=\"#548235\" weight=\"0.75pt\"/>\n"
                + "    <v:shadow on=\"f\"/>\n"
                + "    <v:textbox inset=\"0.5pt,0.5pt,0.5pt,0.5pt\">\n"
                + "      <div style=\"text-align:center\"><font face=\"Microsoft YaHei\" size=\"240\""
                + " color=\"#375623\">全部提交</font></div>\n"
                + "    </v:textbox>\n"
                + "    <x:ClientData ObjectType=\"Button\">\n"
                + "      <x:Anchor>" + anchor2 + "</x:Anchor>\n"
                + "      <x:AutoFill>False</x:AutoFill>\n"
                + "      <x:FmlaMacro>PvaSubmitInventoryAll</x:FmlaMacro>\n"
                + "      <x:TextHAlign>Center</x:TextHAlign>\n"
                + "      <x:TextVAlign>Center</x:TextVAlign>\n"
                + "    </x:ClientData>\n"
                + "  </v:shape>\n"
                + "</xml>\n";
    }

    private static byte[] writeZip(Map<String, byte[]> entries) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(out)) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                zos.putNextEntry(new ZipEntry(entry.getKey()));
                zos.write(entry.getValue());
                zos.closeEntry();
            }
        }
        return out.toByteArray();
    }

    private static final Object STYLE_REPAIR_LOCK = new Object();
    private static final long STYLE_REPAIR_TIMEOUT_SEC = 25L;

    /** openpyxl 刷黄列样式；超时或失败则直接返回 POI 结果，避免导出线程永久卡住。 */
    private static byte[] repairForExcel(byte[] xlsm, Map<String, Integer> fieldToCol) throws IOException {
        Path in = Files.createTempFile("pva-inv-in-", ".xlsm");
        Path styled = Files.createTempFile("pva-inv-styled-", ".xlsm");
        Path styleScript = resolveStyleScript();
        try {
            Files.write(in, xlsm);
            if (styleScript == null) {
                return patchSubmitButtonAnchors(xlsm, fieldToCol);
            }
            String projectCol = String.valueOf(editableCol0(fieldToCol, "ProjectName", 30) + 1);
            String consumeCol = String.valueOf(editableCol0(fieldToCol, "ConsumeRemark", 36) + 1);
            ProcessBuilder style = new ProcessBuilder(
                    "python", styleScript.toString(), in.toString(), styled.toString(),
                    projectCol, consumeCol);
            style.redirectErrorStream(true);
            synchronized (STYLE_REPAIR_LOCK) {
                Process process = style.start();
                boolean done = process.waitFor(STYLE_REPAIR_TIMEOUT_SEC, TimeUnit.SECONDS);
                if (!done) {
                    process.destroyForcibly();
                    return patchSubmitButtonAnchors(xlsm, fieldToCol);
                }
                if (process.exitValue() == 0 && Files.exists(styled) && Files.size(styled) > 0) {
                    return Files.readAllBytes(styled);
                }
            }
            return patchSubmitButtonAnchors(xlsm, fieldToCol);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return patchSubmitButtonAnchors(xlsm, fieldToCol);
        } catch (Exception ex) {
            return patchSubmitButtonAnchors(xlsm, fieldToCol);
        } finally {
            Files.deleteIfExists(in);
            Files.deleteIfExists(styled);
        }
    }

    private static Path resolveStyleScript() {
        Path[] candidates = {
                Path.of("scripts", "apply-inventory-export-styles.py"),
                Path.of("pva-service", "scripts", "apply-inventory-export-styles.py")
        };
        for (Path candidate : candidates) {
            if (Files.isRegularFile(candidate)) {
                return candidate.toAbsolutePath();
            }
        }
        return null;
    }

    private byte[] loadTemplateBytes() throws IOException {
        InputStream templateStream = PvaInventoryXlsmExporter.class.getResourceAsStream(TEMPLATE);
        if (templateStream == null) {
            throw new IllegalStateException("缺少 Excel 模板: " + TEMPLATE
                    + "，请运行 scripts/build-inventory-xlsm-template.py");
        }
        byte[] templateBytes = readAll(templateStream);
        if (!isZip(templateBytes)) {
            throw new IllegalStateException("Excel 模板无效，请运行 scripts/build-inventory-xlsm-template.py 重新生成");
        }
        return templateBytes;
    }

    private BuiltWorkbook buildDataWorkbook(String viewer, String versionNo,
                                            List<Map<String, Object>> preloadedRows,
                                            boolean includeSubmit) throws Exception {
        XSSFWorkbook workbook = new XSSFWorkbook();
        try {
            workbook.createSheet(DATA_SHEET);
            if (includeSubmit) {
                Sheet cfg = workbook.createSheet(CONFIG_SHEET);
                workbook.setSheetHidden(workbook.getSheetIndex(cfg), true);
            }
            Set<String> highlightHeaders = includeSubmit
                    ? PvaInventoryEditService.editableExportHeaders()
                    : new LinkedHashSet<String>();
            reportService.writeInventoryEditExportSheet(
                    workbook, DATA_SHEET, viewer, versionNo,
                    highlightHeaders,
                    PvaInventoryEditService.inventoryEditExportExcludedHeaders(),
                    preloadedRows);
            Map<String, Integer> fieldToCol;
            if (includeSubmit) {
                fieldToCol = addSubmitLinkBanner(workbook, viewer, versionNo);
            } else {
                fieldToCol = new LinkedHashMap<String, Integer>();
            }
            fillConfigSheet(workbook, viewer, versionNo);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            return new BuiltWorkbook(out.toByteArray(), fieldToCol);
        } finally {
            workbook.close();
        }
    }

    /** 以模板 zip 为底，覆盖 POI 生成的数据部件，保留 vba / 按钮。 */
    static byte[] mergeIntoTemplate(byte[] template, byte[] data) throws IOException {
        Map<String, byte[]> tpl = readZip(template);
        Map<String, byte[]> dat = readZip(data);

        LinkedHashSet<String> names = new LinkedHashSet<String>();
        names.addAll(tpl.keySet());
        names.addAll(dat.keySet());

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zos = new ZipOutputStream(out)) {
            for (String name : names) {
                byte[] bytes = resolveEntry(name, tpl, dat);
                if (bytes == null) {
                    continue;
                }
                zos.putNextEntry(new ZipEntry(name));
                zos.write(bytes);
                zos.closeEntry();
            }
        }
        return out.toByteArray();
    }

    private static byte[] resolveEntry(String name, Map<String, byte[]> tpl, Map<String, byte[]> dat) {
        if (keepFromTemplate(name)) {
            return tpl.get(name);
        }
        if ("[Content_Types].xml".equals(name)) {
            return mergeContentTypes(tpl.get(name), dat.get(name));
        }
        if ("xl/_rels/workbook.xml.rels".equals(name)) {
            return mergeWorkbookRels(dat.get(name), tpl.get(name));
        }
        if ("xl/worksheets/sheet1.xml".equals(name) && dat.containsKey(name)) {
            return patchLegacyDrawing(dat.get(name), tpl.get(name));
        }
        if (dat.containsKey(name)) {
            return normalizePart(name, dat.get(name), tpl.get(name));
        }
        return tpl.get(name);
    }

    private static byte[] normalizePart(String name, byte[] data, byte[] template) {
        if (data == null) {
            return template;
        }
        if ("xl/styles.xml".equals(name)) {
            return normalizeStylesXml(data);
        }
        return data;
    }

    private static byte[] normalizeStylesXml(byte[] styles) {
        String s = new String(styles, StandardCharsets.UTF_8);
        if (!s.contains("pivotButton")) {
            s = s.replace(
                    "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>",
                    "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" "
                            + "pivotButton=\"0\" quotePrefix=\"0\" xfId=\"0\"/>");
            s = s.replace(
                    "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/>",
                    "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" "
                            + "pivotButton=\"0\" quotePrefix=\"0\"/>");
        }
        return s.getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] mergeWorkbookRels(byte[] dataRels, byte[] templateRels) {
        if (dataRels == null) {
            return templateRels;
        }
        String data = new String(dataRels, StandardCharsets.UTF_8);
        String merged = data;
        if (!merged.contains("vbaProject.bin")) {
            String nextId = nextRelationshipId(merged);
            merged = merged.replace("</Relationships>",
                    "<Relationship Id=\"" + nextId
                            + "\" Type=\"http://schemas.microsoft.com/office/2006/relationships/vbaProject\""
                            + " Target=\"vbaProject.bin\"/></Relationships>");
        }
        if (templateRels != null && !merged.contains("theme/theme1.xml")) {
            String tpl = new String(templateRels, StandardCharsets.UTF_8);
            if (tpl.contains("theme/theme1.xml")) {
                String nextId = nextRelationshipId(merged);
                merged = merged.replace("</Relationships>",
                        "<Relationship Id=\"" + nextId
                                + "\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme\""
                                + " Target=\"theme/theme1.xml\"/></Relationships>");
            }
        }
        return merged.getBytes(StandardCharsets.UTF_8);
    }

    private static String nextRelationshipId(String relsXml) {
        int max = 0;
        int search = 0;
        while (true) {
            int idIdx = relsXml.indexOf("Id=\"rId", search);
            if (idIdx < 0) {
                break;
            }
            int start = idIdx + 7;
            int end = start;
            while (end < relsXml.length() && Character.isDigit(relsXml.charAt(end))) {
                end++;
            }
            if (end > start) {
                max = Math.max(max, Integer.parseInt(relsXml.substring(start, end)));
            }
            search = end;
        }
        return "rId" + (max + 1);
    }

    private static boolean keepFromTemplate(String name) {
        if (name.contains("vba")) {
            return true;
        }
        if (name.startsWith("xl/drawings/")) {
            return true;
        }
        if (name.contains("vmlDrawing")) {
            return true;
        }
        return "xl/worksheets/_rels/sheet1.xml.rels".equals(name);
    }

    private static byte[] patchLegacyDrawing(byte[] dataSheet, byte[] templateSheet) {
        if (dataSheet == null) {
            return templateSheet;
        }
        String data = new String(dataSheet, StandardCharsets.UTF_8);
        if (data.contains("legacyDrawing")) {
            return dataSheet;
        }
        String tpl = templateSheet == null ? "" : new String(templateSheet, StandardCharsets.UTF_8);
        if (tpl.contains("legacyDrawing")) {
            int start = tpl.indexOf("<legacyDrawing");
            int end = tpl.indexOf("/>", start);
            if (start >= 0 && end > start) {
                String tag = tpl.substring(start, end + 2);
                return data.replace("</worksheet>", tag + "</worksheet>").getBytes(StandardCharsets.UTF_8);
            }
        }
        return data.replace("</worksheet>", LEGACY_DRAWING + "</worksheet>").getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] mergeContentTypes(byte[] template, byte[] data) {
        if (template == null) {
            return data;
        }
        String merged = new String(template, StandardCharsets.UTF_8);
        if (data != null) {
            String d = new String(data, StandardCharsets.UTF_8);
            if (d.contains("sharedStrings.xml") && !merged.contains("sharedStrings.xml")) {
                merged = merged.replace("</Types>",
                        "<Override PartName=\"/xl/sharedStrings.xml\" "
                                + "ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml\"/>"
                                + "</Types>");
            }
        }
        if (!merged.contains("vbaProject.bin")) {
            merged = merged.replace("</Types>",
                    "<Default Extension=\"bin\" ContentType=\"application/vnd.ms-office.vbaProject\"/>"
                            + "<Override PartName=\"/xl/vbaProject.bin\" ContentType=\"application/vnd.ms-office.vbaProject\"/>"
                            + "</Types>");
        }
        return merged.getBytes(StandardCharsets.UTF_8);
    }

    private static Map<String, byte[]> readZip(byte[] bytes) throws IOException {
        Map<String, byte[]> out = new LinkedHashMap<String, byte[]>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                out.put(entry.getName(), readAll(zis));
            }
        }
        return out;
    }

    private static boolean isZip(byte[] bytes) {
        return bytes != null && bytes.length >= 4 && bytes[0] == 0x50 && bytes[1] == 0x4B;
    }

    private static void copyStream(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) >= 0) {
            if (n > 0) {
                out.write(buf, 0, n);
            }
        }
    }

    private static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        copyStream(in, buf);
        return buf.toByteArray();
    }

    private void fillConfigSheet(Workbook workbook, String viewer, String versionNo) {
        Sheet cfg = workbook.getSheet(CONFIG_SHEET);
        if (cfg == null) {
            return;
        }
        String mc = viewer == null ? "" : viewer.trim();
        setCell(cfg, 0, 0, "ApiBase");
        setCell(cfg, 0, 1, publicApiBase);
        setCell(cfg, 1, 0, "Mc");
        setCell(cfg, 1, 1, mc);
        setCell(cfg, 2, 0, "VersionNo");
        setCell(cfg, 2, 1, versionNo == null ? "" : versionNo.trim());
        setCell(cfg, 3, 0, "CanEdit");
        setCell(cfg, 3, 1, viewAllService.canEditMcData(viewer) ? "Y" : "N");
        setCell(cfg, 4, 0, "MacroVersion");
        setCell(cfg, 4, 1, MACRO_VERSION);
        setCell(cfg, 18, 0, "MsgNewRow");
        setCell(cfg, 18, 1, "禁止新增行");
        setCell(cfg, 19, 0, "MsgSourceEdit");
        setCell(cfg, 19, 1, "禁止对源数据进行改动");
    }

    /** 列映射与末行写入 _PVA，宏优先从此读取（比第 1 行 AE 列更可靠）。 */
    private void writeMacroConfig(Workbook workbook, Sheet dataSheet, int lastDataExcelRow, Map<String, Integer> fieldToCol,
                                  int maxDataCol, int origStart0, int origFullStart0, Row headerRow) {
        Sheet cfg = workbook.getSheet(CONFIG_SHEET);
        if (cfg == null) {
            return;
        }
        for (int i = 0; i < SUBMIT_LABEL_TO_FIELD.length; i++) {
            setCell(cfg, 5 + i, 0, "Col_" + SUBMIT_LABEL_TO_FIELD[i][1]);
            Integer col = fieldToCol.get(SUBMIT_LABEL_TO_FIELD[i][1]);
            if (col != null) {
                setCell(cfg, 5 + i, 1, String.valueOf(col.intValue()));
            }
        }
        setCell(cfg, 15, 0, "LastDataRow");
        setCell(cfg, 15, 1, String.valueOf(lastDataExcelRow));
        setCell(cfg, 16, 0, "MaxDataCol");
        setCell(cfg, 16, 1, String.valueOf(maxDataCol));
        setCell(cfg, 17, 0, "OrigFullStart");
        setCell(cfg, 17, 1, String.valueOf(origFullStart0 + 1));
        setCell(cfg, 21, 0, "OrigStart");
        setCell(cfg, 21, 1, String.valueOf(origStart0 + 1));
        setCell(cfg, 22, 0, "ExportedRows");
        setCell(cfg, 22, 1, String.valueOf(countExportedDataRows(dataSheet)));
        setCell(cfg, 18, 0, "MsgNewRow");
        setCell(cfg, 18, 1, "禁止新增行");
        setCell(cfg, 19, 0, "MsgSourceEdit");
        setCell(cfg, 19, 1, "禁止对源数据进行改动");
        if (headerRow != null) {
            Set<String> editableLabels = PvaInventoryEditService.editableExportHeaders();
            int origStart1 = origStart0 + 1;
            StringBuilder frozenCols = new StringBuilder();
            for (Cell headerCell : headerRow) {
                if (headerCell == null) {
                    continue;
                }
                int col1 = headerCell.getColumnIndex() + 1;
                if (col1 >= origStart1) {
                    continue;
                }
                String label = readCellText(headerCell);
                if (label.isEmpty() || editableLabels.contains(label) || IDENTITY_EXPORT_HEADERS.contains(label)
                        || AUDIT_EXPORT_HEADERS.contains(label)) {
                    continue;
                }
                if (frozenCols.length() > 0) {
                    frozenCols.append(',');
                }
                frozenCols.append(col1);
            }
            setCell(cfg, 20, 0, "FrozenCols");
            setCell(cfg, 20, 1, frozenCols.toString());
        }
    }

    private Map<String, Integer> addSubmitLinkBanner(Workbook workbook, String viewer, String versionNo) {
        Sheet sheet = workbook.getSheet(DATA_SHEET);
        if (sheet == null) {
            return new LinkedHashMap<String, Integer>();
        }
        int lastRow = sheet.getLastRowNum();
        if (lastRow >= 0) {
            sheet.shiftRows(0, lastRow, 1, true, false);
        }
        // 第 1 行留给提交按钮（模板 VML 锚点），不设文字、不改数据区格式
        Row banner = sheet.createRow(0);
        banner.setHeightInPoints(34f);

        Map<String, Integer> fieldToCol = writeHiddenDbNameRow(workbook, sheet);
        Row headerRow = sheet.getRow(1);
        if (headerRow == null) {
            defineConfigNames(workbook);
            return fieldToCol;
        }
        String mc = viewer == null ? "" : viewer.trim();
        String version = versionNo == null ? "" : versionNo.trim();
        String canEdit = viewAllService.canEditMcData(viewer) ? "Y" : "N";
        setCell(sheet, 0, 25, publicApiBase);
        setCell(sheet, 0, 26, mc);
        setCell(sheet, 0, 27, version);
        setCell(sheet, 0, 28, canEdit);
        setCell(sheet, 0, 29, MACRO_VERSION);
        int lastDataRow = sheet.getLastRowNum() + 1;
        int maxDataCol = resolveMaxDataCol(sheet, headerRow);
        if (maxDataCol > 0) {
            int origStart0 = maxDataCol;
            int origFullStart0 = origStart0 + ORIG_FIELD_COUNT;
            writeOriginSnapshot(workbook, sheet, fieldToCol, origStart0);
            writeFullOriginSnapshot(workbook, sheet, headerRow, origFullStart0);
            writeMacroConfig(workbook, sheet, lastDataRow, fieldToCol, maxDataCol, origStart0, origFullStart0, headerRow);
        } else {
            writeMacroConfig(workbook, sheet, lastDataRow, fieldToCol, 0, 0, 0, headerRow);
        }
        setCell(sheet, 0, 40, String.valueOf(lastDataRow));
        styleMacroConfigCells(workbook, sheet);
        fixInventoryAutoFilter(sheet);
        defineConfigNames(workbook);
        return fieldToCol;
    }

    /** 第 1 行宏配置：白字白底，不折叠列，宏/命名区域仍可读取。 */
    private void styleMacroConfigCells(Workbook workbook, Sheet sheet) {
        CellStyle style = whiteInvisibleStyle(workbook);
        Row row = sheet.getRow(0);
        if (row == null) {
            return;
        }
        for (int c = 25; c <= 45; c++) {
            Cell cell = row.getCell(c);
            if (cell != null) {
                cell.setCellStyle(style);
            }
        }
    }

    private static CellStyle whiteInvisibleStyle(Workbook workbook) {
        CellStyle style = workbook.createCellStyle();
        Font font = workbook.createFont();
        font.setColor(IndexedColors.WHITE.getIndex());
        style.setFont(font);
        style.setFillForegroundColor(IndexedColors.WHITE.getIndex());
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        return style;
    }

    /** 写表时 AutoFilter 在插入第 1 行前已设好，需改到第 2 行表头。 */
    private void fixInventoryAutoFilter(Sheet sheet) {
        final int headerRowIdx = 1;
        final int dataStartRowIdx = 3;
        if (sheet instanceof XSSFSheet) {
            XSSFSheet xssf = (XSSFSheet) sheet;
            if (xssf.getCTWorksheet().isSetAutoFilter()) {
                xssf.getCTWorksheet().unsetAutoFilter();
            }
        }
        Row headerRow = sheet.getRow(headerRowIdx);
        if (headerRow == null) {
            return;
        }
        int lastCol = -1;
        for (Cell cell : headerRow) {
            if (cell != null) {
                lastCol = Math.max(lastCol, cell.getColumnIndex());
            }
        }
        if (lastCol < 0) {
            return;
        }
        int lastRow = sheet.getLastRowNum();
        if (lastRow < dataStartRowIdx) {
            return;
        }
        sheet.setAutoFilter(new CellRangeAddress(headerRowIdx, lastRow, 0, lastCol));
        sheet.createFreezePane(0, dataStartRowIdx);
    }

    /** 在第 3 行写入英文字段名；列号映射 AE 起 + _PVA；快照列用白字保留不折叠。 */
    private Map<String, Integer> writeHiddenDbNameRow(Workbook workbook, Sheet sheet) {
        Map<String, Integer> fieldToCol = new LinkedHashMap<String, Integer>();
        Row headerRow = sheet.getRow(1);
        if (headerRow == null) {
            sheet.createFreezePane(0, 2);
            return fieldToCol;
        }
        int lastRow = sheet.getLastRowNum();
        if (lastRow >= 2) {
            sheet.shiftRows(2, lastRow, 1, true, false);
        }
        Row dbRow = sheet.createRow(2);
        dbRow.setHeightInPoints(0.75f);
        CellStyle invisible = whiteInvisibleStyle(workbook);

        Map<String, String> labelToField = new LinkedHashMap<String, String>();
        for (String[] pair : SUBMIT_LABEL_TO_FIELD) {
            labelToField.put(pair[0], pair[1]);
        }
        for (Cell headerCell : headerRow) {
            if (headerCell == null) {
                continue;
            }
            String label = readCellText(headerCell);
            String dbField = labelToField.get(label);
            if (dbField != null && !dbField.isEmpty()) {
                int col1 = headerCell.getColumnIndex() + 1;
                setCell(sheet, 2, headerCell.getColumnIndex(), dbField);
                Cell dbCell = sheet.getRow(2).getCell(headerCell.getColumnIndex());
                if (dbCell != null) {
                    dbCell.setCellStyle(invisible);
                }
                fieldToCol.put(dbField, Integer.valueOf(col1));
            }
        }
        for (int i = 0; i < SUBMIT_LABEL_TO_FIELD.length; i++) {
            Integer col = fieldToCol.get(SUBMIT_LABEL_TO_FIELD[i][1]);
            if (col != null) {
                setCell(sheet, 0, 30 + i, String.valueOf(col.intValue()));
            }
        }
        return fieldToCol;
    }

    private static int maxHeaderColumn(Row headerRow) {
        if (headerRow == null) {
            return 0;
        }
        int max = 0;
        for (Cell cell : headerRow) {
            if (cell != null) {
                max = Math.max(max, cell.getColumnIndex() + 1);
            }
        }
        return max;
    }

    /** 快照区必须落在所有数据列之后，避免误把 A 列起算导致左侧可编辑列被隐藏。 */
    private static int resolveMaxDataCol(Sheet sheet, Row headerRow) {
        int max = maxHeaderColumn(headerRow);
        if (max > 0) {
            return max;
        }
        Row refreshed = sheet.getRow(1);
        max = maxHeaderColumn(refreshed);
        if (max > 0) {
            return max;
        }
        if (refreshed == null) {
            return 0;
        }
        short last = refreshed.getLastCellNum();
        return last > 0 ? last : 0;
    }

    /** 黄列快照写在数据列之后，避免覆盖 PDM/MC 等可见列。 */
    private void writeOriginSnapshot(Workbook workbook, Sheet dataSheet, Map<String, Integer> fieldToCol,
                                     int origStart0) {
        CellStyle invisible = whiteInvisibleStyle(workbook);
        int lastRow = dataSheet.getLastRowNum();
        for (int r = 3; r <= lastRow; r++) {
            Row dataRow = dataSheet.getRow(r);
            for (int i = 0; i < SUBMIT_LABEL_TO_FIELD.length; i++) {
                String dbField = SUBMIT_LABEL_TO_FIELD[i][1];
                Integer col = fieldToCol.get(dbField);
                String val = "";
                if (col != null && dataRow != null) {
                    val = readRowCell(dataRow, col.intValue());
                }
                int snapCol = origStart0 + i;
                setCell(dataSheet, r, snapCol, val);
                Cell snap = dataSheet.getRow(r).getCell(snapCol);
                if (snap != null) {
                    snap.setCellStyle(invisible);
                }
            }
        }
    }

    /** 非黄色列快照：紧接黄列快照之后，按源列索引对齐。 */
    private void writeFullOriginSnapshot(Workbook workbook, Sheet dataSheet, Row headerRow, int origFullStart0) {
        if (headerRow == null) {
            return;
        }
        CellStyle invisible = whiteInvisibleStyle(workbook);
        Set<String> editableLabels = PvaInventoryEditService.editableExportHeaders();
        int lastRow = dataSheet.getLastRowNum();
        for (int r = 3; r <= lastRow; r++) {
            Row dataRow = dataSheet.getRow(r);
            for (Cell headerCell : headerRow) {
                if (headerCell == null) {
                    continue;
                }
                String label = readCellText(headerCell);
                if (label.isEmpty() || editableLabels.contains(label) || IDENTITY_EXPORT_HEADERS.contains(label)
                        || AUDIT_EXPORT_HEADERS.contains(label)) {
                    continue;
                }
                int col0 = headerCell.getColumnIndex();
                String val = readRowCell(dataRow, col0 + 1);
                int snapCol = origFullStart0 + col0;
                setCell(dataSheet, r, snapCol, val);
                Cell snap = dataSheet.getRow(r).getCell(snapCol);
                if (snap != null) {
                    snap.setCellStyle(invisible);
                }
            }
        }
    }

    private static int countExportedDataRows(Sheet dataSheet) {
        if (dataSheet == null) {
            return 0;
        }
        Integer materialCol = null;
        Row headerRow = dataSheet.getRow(1);
        if (headerRow != null) {
            for (Cell headerCell : headerRow) {
                if (headerCell == null) {
                    continue;
                }
                String label = readCellText(headerCell);
                if ("物料号".equals(label)) {
                    materialCol = Integer.valueOf(headerCell.getColumnIndex() + 1);
                    break;
                }
            }
        }
        if (materialCol == null) {
            return 0;
        }
        int count = 0;
        int lastRow = dataSheet.getLastRowNum();
        for (int r = 3; r <= lastRow; r++) {
            if (!readRowCell(dataSheet.getRow(r), materialCol.intValue()).isEmpty()) {
                count++;
            }
        }
        return count;
    }

    private static String readRowCell(Row row, int col1Based) {
        if (row == null || col1Based <= 0) {
            return "";
        }
        return readCellText(row.getCell(col1Based - 1));
    }

    private static String readCellText(Cell cell) {
        if (cell == null) {
            return "";
        }
        switch (cell.getCellType()) {
            case STRING:
                return cell.getStringCellValue().trim();
            case NUMERIC:
                double n = cell.getNumericCellValue();
                if (n == Math.floor(n) && !Double.isInfinite(n)) {
                    return String.valueOf((long) n);
                }
                return String.valueOf(n);
            default:
                return cell.toString().trim();
        }
    }

    private void defineConfigNames(Workbook workbook) {
        createName(workbook, "PVA_ApiBase", "PVA_Inventory!$Z$1");
        createName(workbook, "PVA_Mc", "PVA_Inventory!$AA$1");
        createName(workbook, "PVA_VersionNo", "PVA_Inventory!$AB$1");
        createName(workbook, "PVA_CanEdit", "PVA_Inventory!$AC$1");
        createName(workbook, "PVA_FrozenCols", "_PVA!$B$21");
        createName(workbook, "PVA_OrigStart", "_PVA!$B$22");
        createName(workbook, "PVA_OrigFullStart", "_PVA!$B$18");
    }

    private void createName(Workbook workbook, String name, String refersTo) {
        Name defined = workbook.createName();
        defined.setNameName(name);
        defined.setRefersToFormula(refersTo);
    }

    private static void setCell(Sheet sheet, int rowIdx, int colIdx, String value) {
        Row row = sheet.getRow(rowIdx);
        if (row == null) {
            row = sheet.createRow(rowIdx);
        }
        Cell cell = row.getCell(colIdx);
        if (cell == null) {
            cell = row.createCell(colIdx);
        }
        cell.setCellValue(value == null ? "" : value);
    }
}
