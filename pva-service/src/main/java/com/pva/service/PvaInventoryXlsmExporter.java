package com.pva.service;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataValidation;
import org.apache.poi.ss.usermodel.DataValidationConstraint;
import org.apache.poi.ss.usermodel.DataValidationHelper;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Name;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellRangeAddressList;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTDataValidations;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.pva.excel.PvaInventoryEditableOptions;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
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
    public static final String MACRO_VERSION = "submit-v83";
    /** _PVA 表 B25：导出时写入登录 token，宏提交时带 X-Budget-Fv-Auth */
    private static final int CFG_FV_AUTH_TOKEN_ROW = 24;
    /** 0-based：第 1 行按钮、第 2 行英文字段名、第 3 行中文表头、第 4 行起数据 */
    private static final int DB_FIELD_ROW_IDX = 1;
    private static final int HEADER_ROW_IDX = 2;
    private static final int DATA_START_ROW_IDX = 3;
    private static final String DATA_SHEET = "PVA_Inventory";
    private static final String PROJECT_LIST_SHEET = "项目清单";
    private static final String CONFIG_SHEET = "_PVA";
    /** 导出快照（宏比对用），与主表同行号；主表加列不影响此表。 */
    private static final String ORIG_SNAP_SHEET = "_PVA_Snap";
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
        return export(viewer, versionNo, preloadedRows, includeSubmit, null);
    }

    public byte[] export(String viewer, String versionNo, List<Map<String, Object>> preloadedRows,
                         boolean includeSubmit, String fvAuthToken) throws Exception {
        BuiltWorkbook built = buildDataWorkbook(viewer, versionNo, preloadedRows, includeSubmit, fvAuthToken);
        if (!includeSubmit) {
            return built.bytes;
        }
        byte[] templateBytes = loadTemplateBytes();
        byte[] merged = mergeIntoTemplate(templateBytes, built.bytes);
        byte[] out = sanitizeXlsmPackage(patchListValidationsInZip(
                repairForExcel(merged, built.fieldToCol), built.fieldToCol, built.lastDataExcelRow));
        assertValidXlsmPackage(out);
        return out;
    }

    private static final class BuiltWorkbook {
        final byte[] bytes;
        final Map<String, Integer> fieldToCol;
        final int lastDataExcelRow;

        BuiltWorkbook(byte[] bytes, Map<String, Integer> fieldToCol, int lastDataExcelRow) {
            this.bytes = bytes;
            this.fieldToCol = fieldToCol;
            this.lastDataExcelRow = lastDataExcelRow;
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

    /** 投产需求计划 PC 导出：单按钮 + 正确宏名（勿用库存 PvaSubmitInventory）。 */
    static byte[] patchPpProdDemandSubmitButton(byte[] xlsm, int projectCol0) throws IOException {
        Map<String, byte[]> zip = readZip(xlsm);
        String anchor = singleColumnButtonAnchor(projectCol0);
        String vml = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
                + "<xml xmlns:v=\"urn:schemas-microsoft-com:vml\"\n"
                + "     xmlns:o=\"urn:schemas-microsoft-com:office:office\"\n"
                + "     xmlns:x=\"urn:schemas-microsoft-com:office:excel\">\n"
                + "  <o:shapelayout v:ext=\"edit\"><o:idmap v:ext=\"edit\" data=\"1\"/></o:shapelayout>\n"
                + "  <v:shapetype id=\"_x0000_t201\" coordsize=\"21600,21600\" o:spt=\"201\""
                + " path=\"m,l,21600r21600,l21600,xe\">\n"
                + "    <v:stroke joinstyle=\"miter\"/>\n"
                + "    <v:path shadowok=\"f\" o:extrusionok=\"f\" strokeok=\"f\" fillok=\"f\" o:connecttype=\"rect\"/>\n"
                + "    <o:lock v:ext=\"edit\" shapetype=\"t\"/>\n"
                + "  </v:shapetype>\n"
                + "  <v:shape id=\"SubmitBtn\" type=\"#_x0000_t201\"\n"
                + "           style=\"position:absolute;width:88pt;height:24pt;z-index:1\"\n"
                + "           fillcolor=\"#D9E8F7\" strokecolor=\"#2F5597\" o:button=\"t\">\n"
                + "    <v:textbox inset=\"0.5pt,0.5pt,0.5pt,0.5pt\">\n"
                + "      <div style=\"text-align:center\"><font face=\"Microsoft YaHei\" size=\"240\""
                + " color=\"#1F3864\">提交改动(JSON)</font></div>\n"
                + "    </v:textbox>\n"
                + "    <x:ClientData ObjectType=\"Button\">\n"
                + "      <x:Anchor>" + anchor + "</x:Anchor>\n"
                + "      <x:AutoFill>False</x:AutoFill>\n"
                + "      <x:FmlaMacro>PvaSubmitProdDemand</x:FmlaMacro>\n"
                + "      <x:TextHAlign>Center</x:TextHAlign>\n"
                + "      <x:TextVAlign>Center</x:TextVAlign>\n"
                + "    </x:ClientData>\n"
                + "  </v:shape>\n"
                + "</xml>\n";
        zip.put("xl/drawings/vmlDrawing1.vml", vml.getBytes(StandardCharsets.UTF_8));
        return writeZip(zip);
    }

    /**
     * 投产 PC 导出：与库存一致在 POI xlsx 上注入模板 VBA + VML 按钮（zip 级，禁止整包 POI save）。
     */
    static byte[] injectPpProdDemandSubmit(byte[] dataXlsx, byte[] vbaProjectBin, int projectCol0)
            throws IOException {
        return injectPpProdDemandSubmit(dataXlsx, vbaProjectBin, projectCol0, null);
    }

    static byte[] injectPpProdDemandSubmit(byte[] dataXlsx, byte[] vbaProjectBin, int projectCol0,
                                           String detailSheetName) throws IOException {
        if (dataXlsx == null || dataXlsx.length == 0) {
            throw new IOException("empty workbook");
        }
        if (vbaProjectBin == null || vbaProjectBin.length == 0) {
            throw new IOException("missing xl/vbaProject.bin");
        }
        Map<String, byte[]> zip = readZip(dataXlsx);
        stripSharedFormulas(zip);
        zip.put("xl/vbaProject.bin", vbaProjectBin);

        String sheetPart = resolveWorksheetPartPath(zip, detailSheetName);
        String sheetRelsPath = worksheetRelsPath(sheetPart);
        String relsXml = relsXmlOrEmpty(zip.get(sheetRelsPath));
        byte[] sheetXml = zip.get(sheetPart);
        String sheetText = sheetXml == null ? "" : new String(sheetXml, StandardCharsets.UTF_8);
        String existingVmlId = legacyDrawingRelId(sheetText);
        String existingVmlPart = existingVmlId == null ? null : vmlPartFromRels(relsXml, existingVmlId);
        if (existingVmlPart != null && zip.containsKey(existingVmlPart)) {
            // 原 VML 是批注，锚在隐藏列和很靠后的行上。整份换成按钮，避免按钮宽度为 0、空行被批注撑开。
            zip.put(existingVmlPart, ppSubmitButtonVml(projectCol0));
            relsXml = relsXml.replaceAll("(?s)<Relationship\\b[^>]*relationships/comments\"[^>]*/>", "");
            zip.put(sheetRelsPath, relsXml.getBytes(StandardCharsets.UTF_8));
        } else {
            String vmlRelId = nextRelationshipId(relsXml);
            relsXml = relsXml.replace("</Relationships>",
                    "<Relationship Id=\"" + vmlRelId
                            + "\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/vmlDrawing\""
                            + " Target=\"../drawings/vmlDrawing1.vml\"/></Relationships>");
            zip.put(sheetRelsPath, relsXml.getBytes(StandardCharsets.UTF_8));
            zip.put("xl/drawings/vmlDrawing1.vml", ppSubmitButtonVml(projectCol0));
            if (sheetXml != null) {
                zip.put(sheetPart, attachLegacyDrawing(sheetXml, vmlRelId));
            }
        }

        zip.put("xl/_rels/workbook.xml.rels",
                mergeWorkbookRels(zip.get("xl/_rels/workbook.xml.rels"), null));

        byte[] ct = zip.get("[Content_Types].xml");
        if (ct != null) {
            zip.put("[Content_Types].xml", ensureMacroContentTypes(ct));
        }

        byte[] merged = writeZip(zip);
        return sanitizeXlsmPackage(merged);
    }

    private static String legacyDrawingRelId(String sheetXml) {
        Matcher matcher = Pattern.compile("<legacyDrawing\\b([^>]*)/?>", Pattern.CASE_INSENSITIVE).matcher(sheetXml);
        if (!matcher.find()) {
            return null;
        }
        String id = attr(matcher.group(1), "r:id");
        return id.isEmpty() ? null : id;
    }

    private static String vmlPartFromRels(String relsXml, String relId) {
        Matcher matcher = Pattern.compile("<Relationship\\b([^>]*)/?>", Pattern.CASE_INSENSITIVE).matcher(relsXml);
        while (matcher.find()) {
            String attrs = matcher.group(1);
            if (!relId.equals(attr(attrs, "Id"))) {
                continue;
            }
            String target = attr(attrs, "Target").replace('\\', '/');
            int slash = target.lastIndexOf('/');
            String file = slash >= 0 ? target.substring(slash + 1) : target;
            if (!file.endsWith(".vml")) {
                return null;
            }
            return "xl/drawings/" + file;
        }
        return null;
    }

    private static byte[] mergeSubmitButtonIntoVml(byte[] vmlBytes, int projectCol0) {
        String vml = new String(vmlBytes, StandardCharsets.UTF_8);
        vml = vml.replaceAll("(?s)<v:shape\\b[^>]*id=\"SubmitBtn\".*?</v:shape>", "");
        if (!vml.contains("id=\"_x0000_t201\"")) {
            int at = vml.indexOf("</xml>");
            if (at < 0) {
                return ppSubmitButtonVml(projectCol0);
            }
            String shapetype = "<v:shapetype id=\"_x0000_t201\" coordsize=\"21600,21600\" o:spt=\"201\""
                    + " path=\"m,l,21600r21600,l21600,xe\">"
                    + "<v:stroke joinstyle=\"miter\"/>"
                    + "<v:path shadowok=\"f\" o:extrusionok=\"f\" strokeok=\"f\" fillok=\"f\" o:connecttype=\"rect\"/>"
                    + "<o:lock v:ext=\"edit\" shapetype=\"t\"/></v:shapetype>";
            vml = vml.substring(0, at) + shapetype + submitButtonShape(projectCol0) + vml.substring(at);
            return vml.getBytes(StandardCharsets.UTF_8);
        }
        int at = vml.lastIndexOf("</xml>");
        if (at < 0) {
            return ppSubmitButtonVml(projectCol0);
        }
        vml = vml.substring(0, at) + submitButtonShape(projectCol0) + vml.substring(at);
        return vml.getBytes(StandardCharsets.UTF_8);
    }

    private static boolean hasSubmitButtonDrawing(Map<String, byte[]> zip) {
        if (zip.containsKey("xl/drawings/vmlDrawing1.vml")) {
            return true;
        }
        for (Map.Entry<String, byte[]> entry : zip.entrySet()) {
            String name = entry.getKey();
            if (name != null && name.contains("vmlDrawing")) {
                String vml = new String(entry.getValue(), StandardCharsets.UTF_8);
                if (vml.contains("PvaSubmitProdDemand") || vml.contains("PvaSubmitInventory")) {
                    return true;
                }
            }
        }
        return false;
    }

    private static byte[] ppSubmitButtonVml(int projectCol0) {
        String vml = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
                + "<xml xmlns:v=\"urn:schemas-microsoft-com:vml\"\n"
                + "     xmlns:o=\"urn:schemas-microsoft-com:office:office\"\n"
                + "     xmlns:x=\"urn:schemas-microsoft-com:office:excel\">\n"
                + "  <o:shapelayout v:ext=\"edit\"><o:idmap v:ext=\"edit\" data=\"1\"/></o:shapelayout>\n"
                + "  <v:shapetype id=\"_x0000_t201\" coordsize=\"21600,21600\" o:spt=\"201\""
                + " path=\"m,l,21600r21600,l21600,xe\">\n"
                + "    <v:stroke joinstyle=\"miter\"/>\n"
                + "    <v:path shadowok=\"f\" o:extrusionok=\"f\" strokeok=\"f\" fillok=\"f\" o:connecttype=\"rect\"/>\n"
                + "    <o:lock v:ext=\"edit\" shapetype=\"t\"/>\n"
                + "  </v:shapetype>\n"
                + submitButtonShape(projectCol0)
                + "</xml>\n";
        return vml.getBytes(StandardCharsets.UTF_8);
    }

    private static String submitButtonShape(int projectCol0) {
        int col = Math.max(projectCol0, 0);
        // A–D 在投产明细里是隐藏列，按钮必须落在可见列上，并跨过冻结的前两行
        String anchor = col + ", 10, 0, 2, " + (col + 4) + ", 10, 1, 160";
        return "  <v:shape id=\"SubmitBtn\" type=\"#_x0000_t201\"\n"
                + "           style=\"position:absolute;width:120pt;height:28pt;z-index:100\"\n"
                + "           fillcolor=\"#D9E8F7\" strokecolor=\"#2F5597\" o:button=\"t\">\n"
                + "    <v:textbox inset=\"0.5pt,0.5pt,0.5pt,0.5pt\">\n"
                + "      <div style=\"text-align:center\"><font face=\"Microsoft YaHei\" size=\"240\""
                + " color=\"#1F3864\">提交改动(JSON)</font></div>\n"
                + "    </v:textbox>\n"
                + "    <x:ClientData ObjectType=\"Button\">\n"
                + "      <x:Anchor>" + anchor + "</x:Anchor>\n"
                + "      <x:AutoFill>False</x:AutoFill>\n"
                + "      <x:FmlaMacro>PvaSubmitProdDemand</x:FmlaMacro>\n"
                + "      <x:TextHAlign>Center</x:TextHAlign>\n"
                + "      <x:TextVAlign>Center</x:TextVAlign>\n"
                + "    </x:ClientData>\n"
                + "  </v:shape>\n";
    }

    /** OPO / 其他维护页：POI 数据 xlsx + 带 VBA 的模板 zip 合并为 xlsm。 */
    public static byte[] finishSubmitWorkbookFromTemplate(byte[] dataXlsx, byte[] templateZip,
                                                          Map<String, Integer> fieldToCol, int lastDataExcelRow)
            throws Exception {
        return finishSubmitWorkbookFromTemplate(dataXlsx, templateZip, (String) null, fieldToCol, lastDataExcelRow);
    }

    /**
     * @param dataSheetName 数据 sheet 名；空则按库存 PVA_Inventory 处理
     */
    public static byte[] finishSubmitWorkbookFromTemplate(byte[] dataXlsx, byte[] templateZip, String dataSheetName,
                                                          Map<String, Integer> fieldToCol, int lastDataExcelRow)
            throws Exception {
        String sheet = dataSheetName == null || dataSheetName.trim().isEmpty() ? DATA_SHEET : dataSheetName.trim();
        byte[] merged = mergeIntoTemplate(templateZip, dataXlsx);
        // 两行表头 + 第 1 行按钮行 → 数据从第 4 行起（与库存一致）
        byte[] out = sanitizeXlsmPackage(patchListValidationsInZip(
                repairForExcel(merged, fieldToCol), sheet, DATA_START_ROW_IDX + 1, fieldToCol, lastDataExcelRow));
        assertValidXlsmPackage(out);
        return out;
    }

    /** 与库存 {@link #mergeIntoTemplate} 相同收尾：自检 + 消毒。 */
    static byte[] finishPpProdDemandSubmitWorkbook(byte[] dataXlsx, byte[] templateZip, int projectCol0,
                                                   String detailSheetName) throws IOException {
        byte[] vba = extractZipEntry(templateZip, "xl/vbaProject.bin");
        if (vba == null || vba.length == 0) {
            throw new IOException("PP submit template missing xl/vbaProject.bin");
        }
        byte[] xlsm = injectPpProdDemandSubmit(dataXlsx, vba, projectCol0, detailSheetName);
        assertValidXlsmPackage(xlsm);
        return xlsm;
    }

    private static byte[] extractZipEntry(byte[] zipBytes, String entryName) throws IOException {
        if (zipBytes == null || zipBytes.length == 0) {
            return null;
        }
        Map<String, byte[]> zip = readZip(zipBytes);
        return zip.get(entryName);
    }

    private static String worksheetRelsPath(String sheetPart) {
        if (sheetPart == null || !sheetPart.startsWith("xl/worksheets/sheet") || !sheetPart.endsWith(".xml")) {
            return "xl/worksheets/_rels/sheet1.xml.rels";
        }
        String base = sheetPart.substring("xl/worksheets/".length(), sheetPart.length() - ".xml".length());
        return "xl/worksheets/_rels/" + base + ".xml.rels";
    }

    /** 按 Sheet 名定位 worksheet 部件（投产明细不一定在 sheet1）。 */
    public static String resolveWorksheetPartPath(Map<String, byte[]> zip, String detailSheetName) {
        byte[] wbBytes = zip.get("xl/workbook.xml");
        byte[] relsBytes = zip.get("xl/_rels/workbook.xml.rels");
        if (wbBytes == null || relsBytes == null) {
            return "xl/worksheets/sheet1.xml";
        }
        String wb = new String(wbBytes, StandardCharsets.UTF_8);
        String rels = new String(relsBytes, StandardCharsets.UTF_8);
        Map<String, String> relIdToTarget = new LinkedHashMap<>();
        Matcher relMatcher = Pattern.compile("<Relationship\\b([^>]*)/?>", Pattern.CASE_INSENSITIVE).matcher(rels);
        while (relMatcher.find()) {
            String attrs = relMatcher.group(1);
            String id = attr(attrs, "Id");
            String target = attr(attrs, "Target");
            if (!id.isEmpty() && !target.isEmpty()) {
                relIdToTarget.put(id, target);
            }
        }
        String hint = detailSheetName == null ? "" : detailSheetName.trim();
        String fallback = null;
        Matcher sheetMatcher = Pattern.compile("<sheet\\b([^>]*)/?>", Pattern.CASE_INSENSITIVE).matcher(wb);
        while (sheetMatcher.find()) {
            String attrs = sheetMatcher.group(1);
            String name = attr(attrs, "name");
            String relId = attr(attrs, "r:id");
            if (name.isEmpty() || relId.isEmpty()) {
                continue;
            }
            String target = relIdToTarget.get(relId);
            if (target == null) {
                continue;
            }
            int slash = target.lastIndexOf('/');
            String file = slash >= 0 ? target.substring(slash + 1) : target;
            if (!file.startsWith("sheet") || !file.endsWith(".xml")) {
                continue;
            }
            String part = "xl/worksheets/" + file;
            if (!hint.isEmpty() && hint.equals(name)) {
                return part;
            }
            if (name.contains("投产明细")) {
                fallback = part;
            }
        }
        if (fallback != null) {
            return fallback;
        }
        return "xl/worksheets/sheet1.xml";
    }

    private static String relsXmlOrEmpty(byte[] rels) {
        if (rels == null || rels.length == 0) {
            return "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                    + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">"
                    + "</Relationships>";
        }
        return new String(rels, StandardCharsets.UTF_8);
    }

    private static String attr(String attrs, String key) {
        Matcher matcher = Pattern.compile("(?:^|\\s)" + Pattern.quote(key) + "=\"([^\"]*)\"",
                Pattern.CASE_INSENSITIVE).matcher(attrs);
        return matcher.find() ? matcher.group(1) : "";
    }

    private static byte[] attachLegacyDrawing(byte[] sheetXml, String relId) {
        if (sheetXml == null) {
            return sheetXml;
        }
        String data = new String(sheetXml, StandardCharsets.UTF_8);
        if (data.contains("legacyDrawing")) {
            return sheetXml;
        }
        String tag = "<legacyDrawing r:id=\"" + relId
                + "\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"/>";
        int insertAt = indexBeforeLaterWorksheetParts(data);
        if (insertAt < 0) {
            insertAt = data.lastIndexOf("</worksheet>");
        }
        if (insertAt < 0) {
            return sheetXml;
        }
        String merged = data.substring(0, insertAt) + tag + data.substring(insertAt);
        return merged.getBytes(StandardCharsets.UTF_8);
    }

    /** POI 写出的共享公式组在改过单元格后不完整，Excel 会删掉并弹出修复。 */
    private static void stripSharedFormulas(Map<String, byte[]> zip) {
        for (Map.Entry<String, byte[]> entry : new ArrayList<>(zip.entrySet())) {
            String name = entry.getKey();
            if (name == null || !name.startsWith("xl/worksheets/sheet") || !name.endsWith(".xml")) {
                continue;
            }
            String xml = new String(entry.getValue(), StandardCharsets.UTF_8);
            if (!xml.contains("t=\"shared\"")) {
                continue;
            }
            String stripped = xml.replaceAll("<f\\b(?=[^>]*t=\"shared\")[^>]*/>", "");
            stripped = stripped.replaceAll("<f\\b(?=[^>]*t=\"shared\")[^>]*>", "<f>");
            stripped = stripped.replace("<f></f>", "").replace("<f/>", "");
            zip.put(name, stripped.getBytes(StandardCharsets.UTF_8));
        }
    }

    /** legacyDrawing 必须在 tableParts / extLst 之前，否则 Excel 打开时丢掉按钮。 */
    private static int indexBeforeLaterWorksheetParts(String data) {
        String[] later = {"<tableParts", "<extLst", "<picture", "<oleObjects", "<controls", "<webPublishItems"};
        int at = -1;
        for (String token : later) {
            int i = data.indexOf(token);
            if (i >= 0 && (at < 0 || i < at)) {
                at = i;
            }
        }
        return at;
    }

    private static byte[] ensureMacroContentTypes(byte[] ctBytes) {
        String merged = new String(ctBytes, StandardCharsets.UTF_8);
        merged = merged.replace(
                "PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"",
                "PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.ms-excel.sheet.macroEnabled.main+xml\"");
        if (!merged.contains("macroEnabled.main+xml")) {
            merged = merged.replaceAll(
                    "(<Override\\s+[^>]*PartName=\"/xl/workbook\\.xml\"[^>]*ContentType=\")"
                            + "application/vnd\\.openxmlformats-officedocument\\.spreadsheetml\\.sheet\\.main\\+xml(\")",
                    "$1application/vnd.ms-excel.sheet.macroEnabled.main+xml$2");
            merged = merged.replaceAll(
                    "(<Override\\s+[^>]*ContentType=\")"
                            + "application/vnd\\.openxmlformats-officedocument\\.spreadsheetml\\.sheet\\.main\\+xml"
                            + "(\"[^>]*PartName=\"/xl/workbook\\.xml\"[^>]*/>)",
                    "$1application/vnd.ms-excel.sheet.macroEnabled.main+xml$2");
        }
        if (!merged.contains("PartName=\"/xl/vbaProject.bin\"")) {
            if (!merged.contains("Extension=\"bin\"")) {
                merged = merged.replace("</Types>", VBA_BIN_DEFAULT + "</Types>");
            }
            merged = merged.replace("</Types>", VBA_BIN_OVERRIDE + "</Types>");
        }
        if (!merged.contains("vmlDrawing1.vml")) {
            if (!merged.contains("Extension=\"vml\"")) {
                merged = merged.replace("</Types>",
                        "<Default Extension=\"vml\" ContentType=\"application/vnd.openxmlformats-officedocument.vmlDrawing\"/>"
                                + "</Types>");
            }
            merged = merged.replace("</Types>",
                    "<Override PartName=\"/xl/drawings/vmlDrawing1.vml\" "
                            + "ContentType=\"application/vnd.openxmlformats-officedocument.vmlDrawing\"/>"
                            + "</Types>");
        }
        merged = dedupeContentTypeDefaults(merged, "bin");
        return merged.getBytes(StandardCharsets.UTF_8);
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

    /**
     * 单测用：改写某个 worksheet 部件的 XML，模拟真实导出里已有的 autoFilter / mergeCells。
     */
    static byte[] replaceWorksheetXmlForTest(byte[] xlsm, String partName,
                                             java.util.function.UnaryOperator<String> transform) throws Exception {
        Map<String, byte[]> zip = readZip(xlsm);
        byte[] part = zip.get(partName);
        if (part == null) {
            throw new IOException("missing zip entry: " + partName);
        }
        zip.put(partName, transform.apply(new String(part, StandardCharsets.UTF_8))
                .getBytes(StandardCharsets.UTF_8));
        return writeZip(zip);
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

    /**
     * 仅 zip 级修补提交按钮锚点。禁止 openpyxl/POI 整包 save（会破坏多 sheet + VBA，Excel 打开后表头/前几列被修复删除）。
     * 黄列样式与下拉在 {@link #buildDataWorkbook} 里由 POI 写入，merge 后保留。
     */
    private static byte[] repairForExcel(byte[] xlsm, Map<String, Integer> fieldToCol) throws IOException {
        return patchSubmitButtonAnchors(xlsm, fieldToCol);
    }

    /** 导出前自检：避免服务器与本地行为不一致时把损坏 xlsm 交给用户。 */
    static void assertValidXlsmPackage(byte[] xlsm) throws IOException {
        if (!isZip(xlsm)) {
            throw new IOException("xlsm export is not a zip package");
        }
        Map<String, byte[]> zip = readZip(xlsm);
        if (!zip.containsKey("xl/vbaProject.bin")) {
            throw new IOException("xlsm export missing xl/vbaProject.bin");
        }
        if (!hasSubmitButtonDrawing(zip)) {
            throw new IOException("xlsm export missing submit button drawing");
        }
        byte[] contentTypes = zip.get("[Content_Types].xml");
        if (contentTypes == null) {
            throw new IOException("xlsm export missing [Content_Types].xml");
        }
        String ct = new String(contentTypes, StandardCharsets.UTF_8);
        int binDefaults = countOccurrences(ct, "Extension=\"bin\"");
        if (binDefaults != 1) {
            throw new IOException("xlsm [Content_Types].xml has " + binDefaults
                    + " Default Extension=bin entries (expected 1)");
        }
        if (!ct.contains("PartName=\"/xl/vbaProject.bin\"")) {
            throw new IOException("xlsm [Content_Types].xml missing /xl/vbaProject.bin override");
        }
        Set<String> overrideParts = new HashSet<String>();
        Matcher overrideMatcher = PART_NAME_ATTR.matcher(ct);
        while (overrideMatcher.find()) {
            String part = overrideMatcher.group(1);
            if (!overrideParts.add(part)) {
                throw new IOException("xlsm [Content_Types].xml duplicate Override PartName: " + part);
            }
        }
        for (String name : zip.keySet()) {
            if (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml")) {
                String part = "/" + name;
                if (!overrideParts.contains(part)) {
                    throw new IOException("xlsm [Content_Types].xml missing worksheet override: " + part);
                }
            }
        }
        if (zip.containsKey("xl/sharedStrings.xml")
                && !overrideParts.contains("/xl/sharedStrings.xml")) {
            throw new IOException("xlsm [Content_Types].xml missing /xl/sharedStrings.xml override");
        }
    }

    /**
     * openpyxl wb.save(keep_vba=True) 常会重复写入 Default Extension=bin 等条目，Excel 打开即弹修复框。
     * 导出链路末尾统一消毒，避免「有时正常、过一会又坏」。
     */
    static byte[] sanitizeXlsmPackage(byte[] xlsm) throws IOException {
        Map<String, byte[]> zip = readZip(xlsm);
        byte[] contentTypes = zip.get("[Content_Types].xml");
        if (contentTypes != null) {
            String sanitized = sanitizeContentTypesXml(new String(contentTypes, StandardCharsets.UTF_8));
            sanitized = ensureMissingOverridesFromZip(zip, sanitized);
            zip.put("[Content_Types].xml", sanitized.getBytes(StandardCharsets.UTF_8));
        }
        return writeZip(zip);
    }

    private static final Pattern CONTENT_TYPE_DEFAULT =
            Pattern.compile("<Default Extension=\"([^\"]+)\"[^>]*/>");
    /** POI 常把 ContentType 写在 PartName 前面，不能假定属性顺序。 */
    private static final Pattern CONTENT_TYPE_OVERRIDE =
            Pattern.compile("<Override\\s+[^>]*/>");
    private static final Pattern PART_NAME_ATTR =
            Pattern.compile("PartName=\"([^\"]+)\"");
    private static final Pattern CONTENT_TYPE_VALUE =
            Pattern.compile("ContentType=\"([^\"]+)\"");
    private static final String WORKSHEET_CONTENT_TYPE =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml";
    private static final String SHARED_STRINGS_CONTENT_TYPE =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml";

    static String sanitizeContentTypesXml(String xml) {
        xml = dedupeAllContentTypeDefaults(xml);
        xml = dedupeAllContentTypeOverrides(xml);
        if (xml.contains("Extension=\"bin\"") && !xml.contains("PartName=\"/xl/vbaProject.bin\"")) {
            xml = xml.replace("</Types>", VBA_BIN_OVERRIDE + "</Types>");
        }
        return dedupeContentTypeDefaults(xml, "bin");
    }

    private static String dedupeAllContentTypeDefaults(String xml) {
        Matcher matcher = CONTENT_TYPE_DEFAULT.matcher(xml);
        StringBuilder out = new StringBuilder();
        Set<String> seen = new LinkedHashSet<String>();
        int lastEnd = 0;
        while (matcher.find()) {
            out.append(xml, lastEnd, matcher.start());
            String extension = matcher.group(1);
            if (!seen.contains(extension)) {
                seen.add(extension);
                out.append(matcher.group(0));
            }
            lastEnd = matcher.end();
        }
        out.append(xml.substring(lastEnd));
        return out.toString();
    }

    private static String dedupeAllContentTypeOverrides(String xml) {
        Matcher matcher = CONTENT_TYPE_OVERRIDE.matcher(xml);
        StringBuilder out = new StringBuilder();
        Set<String> seen = new LinkedHashSet<String>();
        int lastEnd = 0;
        while (matcher.find()) {
            out.append(xml, lastEnd, matcher.start());
            String partName = partNameFromOverrideTag(matcher.group(0));
            if (!partName.isEmpty() && !seen.contains(partName)) {
                seen.add(partName);
                out.append(matcher.group(0));
            }
            lastEnd = matcher.end();
        }
        out.append(xml.substring(lastEnd));
        return out.toString();
    }

    private static String partNameFromOverrideTag(String tag) {
        Matcher matcher = PART_NAME_ATTR.matcher(tag);
        return matcher.find() ? matcher.group(1) : "";
    }

    /** zip 里有的 worksheet / sharedStrings 必须在 [Content_Types].xml 注册，否则 Excel 修复后清空数据。 */
    private static String ensureMissingOverridesFromZip(Map<String, byte[]> zip, String xml) {
        for (String name : zip.keySet()) {
            if (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml")) {
                xml = ensurePartOverride(xml, "/" + name, WORKSHEET_CONTENT_TYPE);
            }
        }
        if (zip.containsKey("xl/sharedStrings.xml")) {
            xml = ensurePartOverride(xml, "/xl/sharedStrings.xml", SHARED_STRINGS_CONTENT_TYPE);
        }
        return xml;
    }

    private static String ensurePartOverride(String xml, String partName, String contentType) {
        if (xml.contains("PartName=\"" + partName + "\"")) {
            return xml;
        }
        return xml.replace("</Types>",
                "<Override PartName=\"" + partName + "\" ContentType=\"" + contentType + "\"/></Types>");
    }

    private static int countOccurrences(String text, String needle) {
        int count = 0;
        int idx = 0;
        while ((idx = text.indexOf(needle, idx)) >= 0) {
            count++;
            idx += needle.length();
        }
        return count;
    }

    private byte[] loadTemplateBytes() throws IOException {
        String[] candidates = new String[]{
                TEMPLATE,
                "/templates/PVA_InventorySubmit.xlsm"
        };
        for (String path : candidates) {
            try (InputStream templateStream = PvaInventoryXlsmExporter.class.getResourceAsStream(path)) {
                if (templateStream == null) {
                    continue;
                }
                byte[] templateBytes = readAll(templateStream);
                if (isZip(templateBytes)) {
                    return templateBytes;
                }
            }
        }
        throw new IllegalStateException("缺少有效 Excel 模板（PVA_InventorySubmit.zip/.xlsm），"
                + "请运行 pva-service/scripts/build-inventory-xlsm-template.py 重新生成");
    }

    private BuiltWorkbook buildDataWorkbook(String viewer, String versionNo,
                                            List<Map<String, Object>> preloadedRows,
                                            boolean includeSubmit, String fvAuthToken) throws Exception {
        XSSFWorkbook workbook = new XSSFWorkbook();
        try {
            Sheet dataSheet = workbook.createSheet(DATA_SHEET);
            int reservedTopRows = 0;
            if (includeSubmit) {
                Row banner = dataSheet.createRow(0);
                banner.setHeightInPoints(34f);
                reservedTopRows = HEADER_ROW_IDX;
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
                    preloadedRows, reservedTopRows);
            workbook.createSheet(PROJECT_LIST_SHEET);
            reportService.writeProjectListReferenceSheet(workbook, PROJECT_LIST_SHEET, versionNo, viewer,
                    java.util.Collections.<String>emptySet(), true);
            Map<String, Integer> fieldToCol;
            if (includeSubmit) {
                fieldToCol = addSubmitLinkBanner(workbook, viewer, versionNo, fvAuthToken);
                // 下拉仅在 merge 后通过 patchListValidationsInZip 注入，禁止 POI 写入（会与 legacyDrawing 顺序冲突）
            } else {
                fieldToCol = new LinkedHashMap<String, Integer>();
            }
            fillConfigSheet(workbook, viewer, versionNo);
            int lastDataExcelRow = dataSheet == null ? DATA_START_ROW_IDX + 1 : dataSheet.getLastRowNum() + 1;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            return new BuiltWorkbook(out.toByteArray(), fieldToCol, lastDataExcelRow);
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

        Map<String, byte[]> merged = new LinkedHashMap<String, byte[]>();
        for (String name : names) {
            byte[] bytes = resolveEntry(name, tpl, dat);
            if (bytes != null) {
                merged.put(name, bytes);
            }
        }
        byte[] contentTypes = merged.get("[Content_Types].xml");
        if (contentTypes != null) {
            String xml = new String(contentTypes, StandardCharsets.UTF_8);
            xml = ensureMissingOverridesFromZip(merged, xml);
            merged.put("[Content_Types].xml", xml.getBytes(StandardCharsets.UTF_8));
        }
        return writeZip(merged);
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

    private static final String VBA_BIN_DEFAULT =
            "<Default Extension=\"bin\" ContentType=\"application/vnd.ms-office.vbaProject\"/>";
    private static final String VBA_BIN_OVERRIDE =
            "<Override PartName=\"/xl/vbaProject.bin\" ContentType=\"application/vnd.ms-office.vbaProject\"/>";

    private static byte[] mergeContentTypes(byte[] template, byte[] data) {
        if (template == null) {
            return data;
        }
        String merged = new String(template, StandardCharsets.UTF_8);
        if (data != null) {
            merged = mergeContentTypeOverrides(merged, new String(data, StandardCharsets.UTF_8));
        }
        // Template uses Default Extension="bin" for vba; never add a second Default bin (Excel repair dialog).
        if (!merged.contains("PartName=\"/xl/vbaProject.bin\"")) {
            if (!merged.contains("Extension=\"bin\"")) {
                merged = merged.replace("</Types>", VBA_BIN_DEFAULT + "</Types>");
            }
            merged = merged.replace("</Types>", VBA_BIN_OVERRIDE + "</Types>");
        }
        merged = dedupeContentTypeDefaults(merged, "bin");
        return merged.getBytes(StandardCharsets.UTF_8);
    }

    /** Excel rejects xlsm when [Content_Types].xml lists the same Default Extension twice. */
    private static String mergeContentTypeOverrides(String templateXml, String dataXml) {
        String merged = templateXml;
        Matcher matcher = CONTENT_TYPE_OVERRIDE.matcher(dataXml);
        while (matcher.find()) {
            String tag = matcher.group(0);
            String part = partNameFromOverrideTag(tag);
            if (part.isEmpty() || part.contains("vbaProject.bin")) {
                continue;
            }
            if (!merged.contains("PartName=\"" + part + "\"")) {
                merged = merged.replace("</Types>", normalizeOverrideTag(part, tag) + "</Types>");
            }
        }
        return merged;
    }

    private static String normalizeOverrideTag(String partName, String tag) {
        Matcher contentMatcher = CONTENT_TYPE_VALUE.matcher(tag);
        if (!contentMatcher.find()) {
            return tag;
        }
        return "<Override PartName=\"" + partName + "\" ContentType=\"" + contentMatcher.group(1) + "\"/>";
    }

    private static String dedupeContentTypeDefaults(String xml, String extension) {
        String needle = "<Default Extension=\"" + extension + "\"";
        int first = xml.indexOf(needle);
        if (first < 0) {
            return xml;
        }
        int search = first + needle.length();
        while (true) {
            int next = xml.indexOf(needle, search);
            if (next < 0) {
                break;
            }
            int end = xml.indexOf("/>", next);
            if (end < 0) {
                break;
            }
            xml = xml.substring(0, next) + xml.substring(end + 2);
            search = next;
        }
        return xml;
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

    private static void applyListValidations(Sheet sheet, Map<String, Integer> fieldToCol, int firstRow0, int lastRow0) {
        if (sheet == null || fieldToCol == null || fieldToCol.isEmpty() || lastRow0 < firstRow0) {
            return;
        }
        DataValidationHelper helper = sheet.getDataValidationHelper();
        for (Map.Entry<String, String[]> entry : PvaInventoryEditableOptions.selectFieldOptions().entrySet()) {
            addListValidation(sheet, helper, fieldToCol.get(entry.getKey()), firstRow0, lastRow0, entry.getValue(),
                    PvaInventoryEditableOptions.selectFieldLabel(entry.getKey()));
        }
    }

    private static void addListValidation(Sheet sheet, DataValidationHelper helper, Integer col1,
                                          int firstRow0, int lastRow0, String[] options, String columnLabel) {
        if (col1 == null || col1.intValue() <= 0) {
            return;
        }
        int col0 = col1.intValue() - 1;
        DataValidationConstraint constraint = helper.createExplicitListConstraint(options);
        CellRangeAddressList regions = new CellRangeAddressList(firstRow0, lastRow0, col0, col0);
        DataValidation validation = helper.createValidation(constraint, regions);
        validation.setShowErrorBox(true);
        validation.setSuppressDropDownArrow(false);
        validation.setErrorStyle(DataValidation.ErrorStyle.STOP);
        String label = columnLabel == null || columnLabel.trim().isEmpty() ? "该列" : columnLabel.trim();
        validation.createErrorBox("只能从下拉选择", "「" + label + "」只能选：" + String.join("、", options));
        sheet.addValidationData(validation);
    }

    /** 仅在 sheet1.xml 注入下拉，禁止 POI/openpyxl 整包 save（会破坏非黄列单元格）。 */
    static byte[] patchListValidationsInZip(byte[] xlsm, Map<String, Integer> fieldToCol, int lastDataExcelRow) {
        return patchListValidationsInZip(xlsm, DATA_SHEET, DATA_START_ROW_IDX + 1, fieldToCol, lastDataExcelRow);
    }

    /**
     * 在指定 Sheet 的黄列区写数据验证（下拉）。只改 worksheet XML，不动其它部件。
     *
     * @param dataSheetName     数据 sheet 名（库存 PVA_Inventory / OPO PVA_Opo）
     * @param firstDataExcelRow 第一条数据的 Excel 行号（1-based）
     */
    static byte[] patchListValidationsInZip(byte[] xlsm, String dataSheetName, int firstDataExcelRow,
                                            Map<String, Integer> fieldToCol, int lastDataExcelRow) {
        if (xlsm == null || xlsm.length == 0 || fieldToCol == null || fieldToCol.isEmpty()) {
            return xlsm;
        }
        int firstExcelRow = Math.max(1, firstDataExcelRow);
        if (lastDataExcelRow < firstExcelRow) {
            return xlsm;
        }
        try {
            Map<String, byte[]> zip = readZip(xlsm);
            String sheetPart = resolveWorksheetPartPath(zip, dataSheetName);
            byte[] sheetBytes = zip.get(sheetPart);
            if (sheetBytes == null) {
                return xlsm;
            }
            String xml = new String(sheetBytes, StandardCharsets.UTF_8);
            xml = xml.replaceAll("<dataValidations[^>]*>[\\s\\S]*?</dataValidations>", "");
            StringBuilder inner = new StringBuilder();
            int count = 0;
            // 页面上用下拉选的黄列，导出后同样给下拉，避免用户手打。
            for (Map.Entry<String, String[]> entry : PvaInventoryEditableOptions.selectFieldOptions().entrySet()) {
                Integer col = fieldToCol.get(entry.getKey());
                if (col == null || col.intValue() <= 0) {
                    continue;
                }
                appendListValidationXml(inner, col.intValue(), firstExcelRow, lastDataExcelRow, entry.getValue(),
                        PvaInventoryEditableOptions.selectFieldLabel(entry.getKey()));
                count++;
            }
            if (count == 0) {
                return xlsm;
            }
            String block = "<dataValidations count=\"" + count + "\">" + inner + "</dataValidations>";
            // OOXML 顺序：autoFilter → dataValidations → pageMargins → legacyDrawing
            xml = insertDataValidations(xml, block);
            zip.put(sheetPart, xml.getBytes(StandardCharsets.UTF_8));
            return writeZip(zip);
        } catch (Exception ex) {
            return xlsm;
        }
    }

    /**
     * 按 OOXML 架构顺序插入 dataValidations：必须在 mergeCells / conditionalFormatting 之后，
     * 在 pageMargins / legacyDrawing 之前。只认第一个出现的「后续元素」，避免插错位置让 Excel 弹修复框。
     */
    private static String insertDataValidations(String xml, String block) {
        String[] after = {
                "<pageMargins", "<pageSetup", "<headerFooter", "<rowBreaks", "<colBreaks",
                "<customProperties", "<cellWatches", "<ignoredErrors", "<smartTags",
                "<drawing", "<legacyDrawing", "<picture", "<oleObjects", "<controls",
                "<webPublishItems", "<tableParts", "<extLst"
        };
        int insertAt = -1;
        for (String token : after) {
            int at = xml.indexOf(token);
            if (at >= 0 && (insertAt < 0 || at < insertAt)) {
                insertAt = at;
            }
        }
        if (insertAt >= 0) {
            return xml.substring(0, insertAt) + block + xml.substring(insertAt);
        }
        int sheetDataEnd = xml.indexOf("</sheetData>");
        if (sheetDataEnd >= 0) {
            int afterSheetData = sheetDataEnd + "</sheetData>".length();
            return xml.substring(0, afterSheetData) + block + xml.substring(afterSheetData);
        }
        return xml.replace("</worksheet>", block + "</worksheet>");
    }

    private static void appendListValidationXml(StringBuilder out, int col1, int firstExcelRow, int lastExcelRow,
                                                String[] options) {
        appendListValidationXml(out, col1, firstExcelRow, lastExcelRow, options, null);
    }

    /**
     * 与页面一致的下拉：只能从选项里选，不能手打。不写输入提示（避免每个单元格都弹提示框）。
     */
    private static void appendListValidationXml(StringBuilder out, int col1, int firstExcelRow, int lastExcelRow,
                                                String[] options, String columnLabel) {
        String col = CellReference.convertNumToColString(col1 - 1);
        StringBuilder formula = new StringBuilder("\"");
        StringBuilder listed = new StringBuilder();
        for (int i = 0; i < options.length; i++) {
            if (i > 0) {
                formula.append(',');
                listed.append('、');
            }
            formula.append(escapeXmlText(options[i]));
            listed.append(options[i]);
        }
        formula.append('"');
        String label = columnLabel == null || columnLabel.trim().isEmpty() ? "该列" : columnLabel.trim();
        out.append("<dataValidation type=\"list\" allowBlank=\"1\" showErrorMessage=\"1\"")
                .append(" showDropDown=\"0\" errorStyle=\"stop\"")
                .append(" errorTitle=\"").append(escapeXmlAttr("只能从下拉选择")).append('"')
                .append(" error=\"").append(escapeXmlAttr("「" + label + "」只能选：" + listed)).append('"')
                .append(" sqref=\"").append(col).append(firstExcelRow).append(':').append(col).append(lastExcelRow)
                .append("\">")
                .append("<formula1>").append(formula).append("</formula1>")
                .append("</dataValidation>");
    }

    private static String escapeXmlText(String text) {
        return text == null ? "" : text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    private static String escapeXmlAttr(String text) {
        return escapeXmlText(text).replace("\"", "&quot;");
    }

    /** @deprecated 整包 POI save 会破坏 xlsm，请用 {@link #patchListValidationsInZip} */
    @Deprecated
    static byte[] patchListValidations(byte[] xlsm, Map<String, Integer> fieldToCol) throws Exception {
        if (xlsm == null || xlsm.length == 0) {
            return xlsm;
        }
        try (OPCPackage pkg = OPCPackage.open(new ByteArrayInputStream(xlsm));
             XSSFWorkbook workbook = new XSSFWorkbook(pkg)) {
            Sheet sheet = workbook.getSheet(DATA_SHEET);
            if (sheet == null) {
                return xlsm;
            }
            Map<String, Integer> cols = resolveFieldToCol(sheet, fieldToCol);
            clearListValidations(sheet);
            applyListValidations(sheet, cols, DATA_START_ROW_IDX, sheet.getLastRowNum());
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            return out.toByteArray();
        } catch (Exception ex) {
            return xlsm;
        }
    }

    private static Map<String, Integer> resolveFieldToCol(Sheet sheet, Map<String, Integer> fieldToCol) {
        Map<String, Integer> out = fieldToCol == null
                ? new LinkedHashMap<String, Integer>()
                : new LinkedHashMap<String, Integer>(fieldToCol);
        Row dbRow = sheet.getRow(DB_FIELD_ROW_IDX);
        if (dbRow == null) {
            return out;
        }
        for (Cell cell : dbRow) {
            if (cell == null) {
                continue;
            }
            String field = readCellText(cell);
            if (!field.isEmpty()) {
                out.put(field, Integer.valueOf(cell.getColumnIndex() + 1));
            }
        }
        return out;
    }

    private static void clearListValidations(Sheet sheet) {
        if (!(sheet instanceof XSSFSheet)) {
            return;
        }
        XSSFSheet xssf = (XSSFSheet) sheet;
        if (xssf.getCTWorksheet().isSetDataValidations()) {
            CTDataValidations validations = xssf.getCTWorksheet().getDataValidations();
            while (validations.sizeOfDataValidationArray() > 0) {
                validations.removeDataValidation(0);
            }
        }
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
        setCell(cfg, 3, 1, viewAllService.canEditInventoryData(viewer) ? "Y" : "N");
        setCell(cfg, 4, 0, "MacroVersion");
        setCell(cfg, 4, 1, MACRO_VERSION);
        setCell(cfg, 5, 0, "CanEditProjectList");
        setCell(cfg, 5, 1, "N");
        setCell(cfg, 6, 0, "ProjectListSheet");
        setCell(cfg, 6, 1, PROJECT_LIST_SHEET);
        setCell(cfg, 7, 0, "ProjectListHeaderRow");
        setCell(cfg, 8, 0, "ProjectListOrigStartCol");
        setCell(cfg, 9, 0, "ProjectListKeyCol");
        setCell(cfg, 18, 0, "MsgNewRow");
        setCell(cfg, 18, 1, "禁止新增行");
        setCell(cfg, 19, 0, "MsgSourceEdit");
        setCell(cfg, 19, 1, "禁止对源数据进行改动");
    }

    private Sheet ensureOriginSnapSheet(Workbook workbook) {
        Sheet snap = workbook.getSheet(ORIG_SNAP_SHEET);
        if (snap == null) {
            snap = workbook.createSheet(ORIG_SNAP_SHEET);
            int idx = workbook.getSheetIndex(snap);
            workbook.setSheetHidden(idx, true);
        }
        return snap;
    }

    /** 列映射与末行写入 _PVA，宏优先从此读取（比第 1 行 AE 列更可靠）。 */
    private void writeMacroConfig(Workbook workbook, Sheet dataSheet, int lastDataExcelRow, Map<String, Integer> fieldToCol,
                                  int maxDataCol, int origStart0, int origFullStart0, Row headerRow) {
        writeMacroConfig(workbook, dataSheet, lastDataExcelRow, fieldToCol, maxDataCol, origStart0, origFullStart0,
                headerRow, null);
    }

    private void writeMacroConfig(Workbook workbook, Sheet dataSheet, int lastDataExcelRow, Map<String, Integer> fieldToCol,
                                  int maxDataCol, int origStart0, int origFullStart0, Row headerRow,
                                  String[] orderedDbFieldsForMacro) {
        Sheet cfg = workbook.getSheet(CONFIG_SHEET);
        if (cfg == null) {
            return;
        }
        if (orderedDbFieldsForMacro != null && orderedDbFieldsForMacro.length > 0) {
            for (int i = 0; i < orderedDbFieldsForMacro.length && i < 10; i++) {
                String dbField = orderedDbFieldsForMacro[i];
                if (dbField == null || dbField.isEmpty()) {
                    continue;
                }
                setCell(cfg, 5 + i, 0, "Col_" + dbField);
                Integer col = fieldToCol.get(dbField);
                if (col != null) {
                    setCell(cfg, 5 + i, 1, String.valueOf(col.intValue()));
                }
            }
        } else {
            for (int i = 0; i < SUBMIT_LABEL_TO_FIELD.length; i++) {
                setCell(cfg, 5 + i, 0, "Col_" + SUBMIT_LABEL_TO_FIELD[i][1]);
                Integer col = fieldToCol.get(SUBMIT_LABEL_TO_FIELD[i][1]);
                if (col != null) {
                    setCell(cfg, 5 + i, 1, String.valueOf(col.intValue()));
                }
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
        setCell(cfg, 23, 0, "OrigSnapSheet");
        setCell(cfg, 23, 1, ORIG_SNAP_SHEET);
        setCell(cfg, 18, 0, "MsgNewRow");
        setCell(cfg, 18, 1, "禁止新增行");
        setCell(cfg, 19, 0, "MsgSourceEdit");
        setCell(cfg, 19, 1, "禁止对源数据进行改动");
        if (headerRow != null) {
            Set<String> editableLabels = PvaInventoryEditService.editableExportHeaders();
            int snapBarrier1 = maxDataCol > 0 ? maxDataCol + 1 : (origStart0 > 0 ? origStart0 + 1 : Integer.MAX_VALUE);
            StringBuilder frozenCols = new StringBuilder();
            for (Cell headerCell : headerRow) {
                if (headerCell == null) {
                    continue;
                }
                int col1 = headerCell.getColumnIndex() + 1;
                if (col1 >= snapBarrier1) {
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

    private void writeFvAuthToken(Sheet cfg, String fvAuthToken) {
        if (cfg == null) {
            return;
        }
        setCell(cfg, CFG_FV_AUTH_TOKEN_ROW, 0, "FvAuthToken");
        setCell(cfg, CFG_FV_AUTH_TOKEN_ROW, 1, fvAuthToken == null ? "" : fvAuthToken.trim());
    }

    private Map<String, Integer> addSubmitLinkBanner(Workbook workbook, String viewer, String versionNo,
                                                     String fvAuthToken) {
        Sheet sheet = workbook.getSheet(DATA_SHEET);
        if (sheet == null) {
            return new LinkedHashMap<String, Integer>();
        }
        // 第 1 行留给提交按钮（模板 VML 锚点），数据已在 buildDataWorkbook 预留顶部行
        Row banner = sheet.getRow(0);
        if (banner == null) {
            banner = sheet.createRow(0);
            banner.setHeightInPoints(34f);
        }

        Map<String, Integer> fieldToCol = writeHiddenDbNameRow(workbook, sheet);
        Row headerRow = sheet.getRow(HEADER_ROW_IDX);
        if (headerRow == null) {
            defineConfigNames(workbook);
            return fieldToCol;
        }
        String mc = viewer == null ? "" : viewer.trim();
        String version = versionNo == null ? "" : versionNo.trim();
        String canEdit = viewAllService.canEditInventoryData(viewer) ? "Y" : "N";
        String canEditProjectList = "N";
        setCell(sheet, 0, 25, publicApiBase);
        setCell(sheet, 0, 26, mc);
        setCell(sheet, 0, 27, version);
        setCell(sheet, 0, 28, canEdit);
        setCell(sheet, 0, 29, MACRO_VERSION);
        int lastDataRow = sheet.getLastRowNum() + 1;
        int maxDataCol = resolveMaxDataCol(sheet, headerRow);
        if (maxDataCol > 0) {
            Sheet snapSheet = ensureOriginSnapSheet(workbook);
            writeOriginSnapshot(workbook, sheet, snapSheet, fieldToCol);
            // 非黄列防篡改由服务端 import 校验；不再为每个可见列写 Full 快照
            writeMacroConfig(workbook, sheet, lastDataRow, fieldToCol, maxDataCol, 0, 0, headerRow);
        } else {
            writeMacroConfig(workbook, sheet, lastDataRow, fieldToCol, 0, 0, 0, headerRow);
        }
        writeFvAuthToken(workbook.getSheet(CONFIG_SHEET), fvAuthToken);
        writeSubmitColumnMapRow(sheet, fieldToCol);
        setCell(sheet, 0, 30, canEditProjectList);
        setCell(sheet, 0, 41, String.valueOf(lastDataRow));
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

    /** 仅隐藏 10 列提交快照（工厂/物料/仓库 + 7 个黄列），供宏对比改动。 */
    private void hideInventoryMetaColumns(Sheet sheet, int origStart0) {
        if (sheet == null || origStart0 <= 0) {
            return;
        }
        int lastSnapCol0 = origStart0 + SUBMIT_LABEL_TO_FIELD.length - 1;
        hideColumnRange(sheet, origStart0, lastSnapCol0);
    }

    /** 项目清单：隐藏列存导出快照，宏只提交黄列相对快照有改动的行/字段。 */
    private static void writeProjectListSubmitSnapshot(Workbook workbook) {
        Sheet pl = workbook.getSheet(PROJECT_LIST_SHEET);
        Sheet cfg = workbook.getSheet(CONFIG_SHEET);
        if (pl == null || cfg == null) {
            return;
        }
        int headerRow0 = findProjectListHeaderRow0(pl);
        if (headerRow0 < 0) {
            return;
        }
        Row header = pl.getRow(headerRow0);
        if (header == null) {
            return;
        }
        int lastCol0 = -1;
        int keyCol0 = -1;
        for (Cell cell : header) {
            if (cell == null) {
                continue;
            }
            String text = projectListHeaderText(cell);
            if (!text.isEmpty()) {
                lastCol0 = Math.max(lastCol0, cell.getColumnIndex());
                if (keyCol0 < 0 && isProjectListKeyHeader(text)) {
                    keyCol0 = cell.getColumnIndex();
                }
            }
        }
        if (lastCol0 < 0 || keyCol0 < 0) {
            return;
        }
        int origStart0 = CellReference.convertColStringToIndex("IE");
        CellStyle snapStyle = whiteInvisibleStyle(workbook);
        int lastRow = pl.getLastRowNum();
        for (int r = headerRow0 + 1; r <= lastRow; r++) {
            Row row = pl.getRow(r);
            if (row == null) {
                continue;
            }
            if (isBlankRowKey(row, header, lastCol0)) {
                continue;
            }
            for (int c = 0; c <= lastCol0; c++) {
                Cell src = row.getCell(c);
                Cell dst = row.getCell(origStart0 + c);
                if (dst == null) {
                    dst = row.createCell(origStart0 + c);
                }
                copyCellValueForSnapshot(src, dst);
                dst.setCellStyle(snapStyle);
            }
        }
        hideColumnRange(pl, origStart0, origStart0 + lastCol0);
        setCell(cfg, 7, 1, String.valueOf(headerRow0 + 1));
        setCell(cfg, 8, 1, String.valueOf(origStart0 + 1));
        setCell(cfg, 9, 1, String.valueOf(keyCol0 + 1));
    }

    private static final DataFormatter PROJECT_LIST_FMT = new DataFormatter();

    private static String projectListHeaderText(Cell cell) {
        if (cell == null) {
            return "";
        }
        String text = PROJECT_LIST_FMT.formatCellValue(cell);
        return text == null ? "" : text.trim();
    }

    private static boolean isProjectListKeyHeader(String h) {
        if (h == null || h.isEmpty()) {
            return false;
        }
        return "代码".equals(h) || "PROJECTCODE".equalsIgnoreCase(h) || "项目代码".equals(h);
    }

    private static int findProjectListHeaderRow0(Sheet sheet) {
        for (int r = 0; r <= Math.min(4, sheet.getLastRowNum()); r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (Cell cell : row) {
                if (cell == null) {
                    continue;
                }
                if (isProjectListKeyHeader(projectListHeaderText(cell))) {
                    return r;
                }
            }
        }
        return -1;
    }

    private static boolean isBlankRowKey(Row row, Row header, int lastCol0) {
        for (int c = 0; c <= lastCol0; c++) {
            Cell h = header.getCell(c);
            if (h == null) {
                continue;
            }
            String t = projectListHeaderText(h);
            if (isProjectListKeyHeader(t)) {
                Cell key = row.getCell(c);
                if (key != null && key.getCellType() != org.apache.poi.ss.usermodel.CellType.BLANK) {
                    String v = key.toString().trim();
                    if (!v.isEmpty()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static void copyCellValueForSnapshot(Cell src, Cell dst) {
        if (src == null) {
            dst.setBlank();
            return;
        }
        switch (src.getCellType()) {
            case STRING:
                dst.setCellValue(src.getStringCellValue());
                break;
            case NUMERIC:
                dst.setCellValue(src.getNumericCellValue());
                break;
            case BOOLEAN:
                dst.setCellValue(src.getBooleanCellValue());
                break;
            case FORMULA:
                try {
                    dst.setCellValue(src.getNumericCellValue());
                } catch (Exception ex) {
                    dst.setCellValue(src.getStringCellValue());
                }
                break;
            default:
                dst.setBlank();
                break;
        }
    }

    private static void hideColumnRange(Sheet sheet, int firstCol0, int lastCol0) {
        if (sheet == null || lastCol0 < firstCol0) {
            return;
        }
        for (int c = firstCol0; c <= lastCol0; c++) {
            try {
                sheet.setColumnHidden(c, true);
            } catch (Exception ignored) {
                /* POI / 列宽极限 */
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

    /** 自动筛选仅覆盖中文表头 + 数据区；英文字段名行在表头上方，避免筛选出现 (空白)。 */
    private void fixInventoryAutoFilter(Sheet sheet) {
        final int headerRowIdx = HEADER_ROW_IDX;
        final int dataStartRowIdx = DATA_START_ROW_IDX;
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

    /** OPO 等维护页：写入第 2 行英文字段名并返回列映射（供宏 JSON 提交）。 */
    public Map<String, Integer> mapSubmitFieldsForMaintenanceSheet(Sheet sheet, String[][] labelToFieldPairs) {
        if (sheet == null) {
            return new LinkedHashMap<String, Integer>();
        }
        Workbook workbook = sheet.getWorkbook();
        Map<String, String> labelToField = new LinkedHashMap<String, String>();
        if (labelToFieldPairs != null) {
            for (String[] pair : labelToFieldPairs) {
                labelToField.put(pair[0], pair[1]);
            }
        }
        return writeHiddenDbNameRow(workbook, sheet, labelToField);
    }

    /** 在中文表头上一行写入英文字段名；列号映射 AE 起 + _PVA；快照列用白字保留不折叠。 */
    private Map<String, Integer> writeHiddenDbNameRow(Workbook workbook, Sheet sheet) {
        Map<String, String> labelToField = new LinkedHashMap<String, String>();
        for (String[] pair : SUBMIT_LABEL_TO_FIELD) {
            labelToField.put(pair[0], pair[1]);
        }
        return writeHiddenDbNameRow(workbook, sheet, labelToField);
    }

    private Map<String, Integer> writeHiddenDbNameRow(Workbook workbook, Sheet sheet,
                                                      Map<String, String> labelToField) {
        Map<String, Integer> fieldToCol = new LinkedHashMap<String, Integer>();
        Row headerRow = sheet.getRow(HEADER_ROW_IDX);
        if (headerRow == null) {
            sheet.createFreezePane(0, HEADER_ROW_IDX);
            return fieldToCol;
        }
        List<int[]> headerCols = new ArrayList<int[]>();
        for (Cell headerCell : headerRow) {
            if (headerCell == null) {
                continue;
            }
            String label = readCellText(headerCell);
            String dbField = labelToField.get(label);
            if (dbField != null && !dbField.isEmpty()) {
                headerCols.add(new int[]{headerCell.getColumnIndex(), headerCell.getColumnIndex() + 1});
            }
        }
        Row dbRow = sheet.getRow(DB_FIELD_ROW_IDX);
        if (dbRow == null) {
            dbRow = sheet.createRow(DB_FIELD_ROW_IDX);
        }
        dbRow.setZeroHeight(true);
        CellStyle invisible = whiteInvisibleStyle(workbook);
        for (int[] headerCol : headerCols) {
            int col0 = headerCol[0];
            int col1 = headerCol[1];
            String label = readCellText(sheet.getRow(HEADER_ROW_IDX).getCell(col0));
            String dbField = labelToField.get(label);
            if (dbField == null || dbField.isEmpty()) {
                continue;
            }
            setCell(sheet, DB_FIELD_ROW_IDX, col0, dbField);
            Cell dbCell = sheet.getRow(DB_FIELD_ROW_IDX).getCell(col0);
            if (dbCell != null) {
                dbCell.setCellStyle(invisible);
            }
            fieldToCol.put(dbField, Integer.valueOf(col1));
        }
        writeSubmitColumnMapRow(sheet, fieldToCol);
        return fieldToCol;
    }

    /** 列映射写在 AF~AO（1-based 32~41），勿占用 AE 的 CanEditProjectList。 */
    private static void writeSubmitColumnMapRow(Sheet sheet, Map<String, Integer> fieldToCol) {
        if (sheet == null || fieldToCol == null) {
            return;
        }
        for (int i = 0; i < SUBMIT_LABEL_TO_FIELD.length; i++) {
            Integer col = fieldToCol.get(SUBMIT_LABEL_TO_FIELD[i][1]);
            if (col != null) {
                setCell(sheet, 0, 31 + i, String.valueOf(col.intValue()));
            }
        }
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
        Row refreshed = sheet.getRow(HEADER_ROW_IDX);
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

    /** 提交比对快照写在隐藏表 _PVA_Snap，列 A 起固定 10 列，与主表同行号。 */
    private void writeOriginSnapshot(Workbook workbook, Sheet dataSheet, Sheet snapSheet,
                                     Map<String, Integer> fieldToCol) {
        int lastRow = dataSheet.getLastRowNum();
        for (int r = DATA_START_ROW_IDX; r <= lastRow; r++) {
            Row dataRow = dataSheet.getRow(r);
            for (int i = 0; i < SUBMIT_LABEL_TO_FIELD.length; i++) {
                String dbField = SUBMIT_LABEL_TO_FIELD[i][1];
                Integer col = fieldToCol.get(dbField);
                String val = "";
                if (col != null && dataRow != null) {
                    val = readRowCell(dataRow, col.intValue());
                }
                setCell(snapSheet, r, i, val);
            }
        }
    }

    private static int countExportedDataRows(Sheet dataSheet) {
        if (dataSheet == null) {
            return 0;
        }
        Integer materialCol = null;
        Row headerRow = dataSheet.getRow(HEADER_ROW_IDX);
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

    /**
     * OPO 等维护页：写入第 1 行 Z~AP 宏配置 + 命名区域（与库存导出一致，供 VBA ConfigVal 读取）。
     */
    public Map<String, Integer> prepareMaintenanceSubmitSheet(Workbook workbook, String dataSheetName,
                                                              String viewer, String versionNo,
                                                              String macroVersion,
                                                              Map<String, Integer> fieldToCol) {
        return prepareMaintenanceSubmitSheet(workbook, dataSheetName, viewer, versionNo, macroVersion,
                fieldToCol, null, null);
    }

    public Map<String, Integer> prepareMaintenanceSubmitSheet(Workbook workbook, String dataSheetName,
                                                              String viewer, String versionNo,
                                                              String macroVersion,
                                                              Map<String, Integer> fieldToCol,
                                                              String[] orderedDbFieldsForMacro) {
        return prepareMaintenanceSubmitSheet(workbook, dataSheetName, viewer, versionNo, macroVersion,
                fieldToCol, orderedDbFieldsForMacro, null);
    }

    public Map<String, Integer> prepareMaintenanceSubmitSheet(Workbook workbook, String dataSheetName,
                                                              String viewer, String versionNo,
                                                              String macroVersion,
                                                              Map<String, Integer> fieldToCol,
                                                              String[] orderedDbFieldsForMacro,
                                                              String fvAuthToken) {
        Sheet sheet = workbook.getSheet(dataSheetName);
        if (sheet == null) {
            return fieldToCol == null ? new LinkedHashMap<String, Integer>() : fieldToCol;
        }
        Row banner = sheet.getRow(0);
        if (banner == null) {
            banner = sheet.createRow(0);
            banner.setHeightInPoints(34f);
        }
        Map<String, Integer> cols = fieldToCol == null ? new LinkedHashMap<String, Integer>() : fieldToCol;
        Row headerRow = sheet.getRow(HEADER_ROW_IDX);
        String mc = viewer == null ? "" : viewer.trim();
        String version = versionNo == null ? "" : versionNo.trim();
        String canEdit = viewAllService.canEditInventoryData(viewer) ? "Y" : "N";
        setCell(sheet, 0, 25, publicApiBase);
        setCell(sheet, 0, 26, mc);
        setCell(sheet, 0, 27, version);
        setCell(sheet, 0, 28, canEdit);
        setCell(sheet, 0, 29, macroVersion == null ? "" : macroVersion.trim());
        setCell(sheet, 0, 30, "N");
        int lastDataRow = sheet.getLastRowNum() + 1;
        setCell(sheet, 0, 41, String.valueOf(lastDataRow));
        if (headerRow != null) {
            if (orderedDbFieldsForMacro != null && orderedDbFieldsForMacro.length > 0) {
                int maxDataCol = resolveMaxDataCol(sheet, headerRow);
                Sheet snapSheet = ensureOriginSnapSheet(workbook);
                writeOriginSnapshotForFields(workbook, sheet, snapSheet, cols, orderedDbFieldsForMacro);
                writeMacroConfig(workbook, sheet, lastDataRow, cols, maxDataCol, 0, 0, headerRow,
                        orderedDbFieldsForMacro);
                writeMaintenanceColumnMapRow(sheet, cols, orderedDbFieldsForMacro);
            } else {
                writeMacroConfig(workbook, sheet, lastDataRow, cols, 0, 0, 0, headerRow);
            }
        }
        writeFvAuthToken(workbook.getSheet(CONFIG_SHEET), fvAuthToken);
        styleMacroConfigCells(workbook, sheet);
        defineConfigNames(workbook, dataSheetName);
        return cols;
    }

    private void writeOriginSnapshotForFields(Workbook workbook, Sheet dataSheet, Sheet snapSheet,
                                              Map<String, Integer> fieldToCol,
                                              String[] orderedDbFields) {
        int lastRow = dataSheet.getLastRowNum();
        for (int r = DATA_START_ROW_IDX; r <= lastRow; r++) {
            Row dataRow = dataSheet.getRow(r);
            for (int i = 0; i < orderedDbFields.length && i < 10; i++) {
                String dbField = orderedDbFields[i];
                if (dbField == null || dbField.isEmpty()) {
                    continue;
                }
                Integer col = fieldToCol.get(dbField);
                String val = "";
                if (col != null && dataRow != null) {
                    val = readRowCell(dataRow, col.intValue());
                }
                setCell(snapSheet, r, i, val);
            }
        }
    }

    private static void writeMaintenanceColumnMapRow(Sheet sheet, Map<String, Integer> fieldToCol,
                                                     String[] orderedDbFields) {
        if (sheet == null || fieldToCol == null || orderedDbFields == null) {
            return;
        }
        for (int i = 0; i < orderedDbFields.length && i < 10; i++) {
            String dbField = orderedDbFields[i];
            if (dbField == null || dbField.isEmpty()) {
                continue;
            }
            Integer col = fieldToCol.get(dbField);
            if (col != null) {
                setCell(sheet, 0, 31 + i, String.valueOf(col.intValue()));
            }
        }
    }

    private void defineConfigNames(Workbook workbook) {
        defineConfigNames(workbook, DATA_SHEET);
    }

    private void defineConfigNames(Workbook workbook, String dataSheetName) {
        String sheet = dataSheetName == null || dataSheetName.isEmpty() ? DATA_SHEET : dataSheetName;
        String q = "'" + sheet.replace("'", "''") + "'";
        createName(workbook, "PVA_ApiBase", q + "!$Z$1");
        createName(workbook, "PVA_Mc", q + "!$AA$1");
        createName(workbook, "PVA_VersionNo", q + "!$AB$1");
        createName(workbook, "PVA_CanEdit", q + "!$AC$1");
        createName(workbook, "PVA_CanEditProjectList", q + "!$AE$1");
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
