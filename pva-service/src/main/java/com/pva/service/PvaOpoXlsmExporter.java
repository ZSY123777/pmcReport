package com.pva.service;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
public class PvaOpoXlsmExporter {

    public static final String MACRO_VERSION = "submit-opo-v16";
    private static final String TEMPLATE = "/templates/PVA_OpoSubmit.zip";
    private static final String DATA_SHEET = "PVA_Opo";
    private static final String PROJECT_LIST_SHEET = "项目清单";
    private static final String CONFIG_SHEET = "_PVA";
    private static final int HEADER_ROW_IDX = 2;

    private final PvaReportService reportService;
    private final PvaViewAllService viewAllService;
    private final PvaInventoryXlsmExporter inventoryXlsmExporter;
    private final String publicApiBase;

    public PvaOpoXlsmExporter(PvaReportService reportService,
                              PvaViewAllService viewAllService,
                              PvaInventoryXlsmExporter inventoryXlsmExporter,
                              @Value("${pva.public-api-base:http://127.0.0.1:8082/pva-api}") String publicApiBase) {
        this.reportService = reportService;
        this.viewAllService = viewAllService;
        this.inventoryXlsmExporter = inventoryXlsmExporter;
        this.publicApiBase = publicApiBase == null ? "" : publicApiBase.trim();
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
        if (templateBytes == null) {
            return built.bytes;
        }
        try {
            return PvaInventoryXlsmExporter.finishSubmitWorkbookFromTemplate(
                    built.bytes, templateBytes, DATA_SHEET, built.fieldToCol, built.lastDataExcelRow);
        } catch (Exception ex) {
            return built.bytes;
        }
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

    private BuiltWorkbook buildDataWorkbook(String viewer, String versionNo,
                                            List<Map<String, Object>> preloadedRows,
                                            boolean includeSubmit, String fvAuthToken) throws Exception {
        XSSFWorkbook workbook = new XSSFWorkbook();
        try {
            workbook.createSheet(DATA_SHEET);
            int reservedTopRows = includeSubmit ? HEADER_ROW_IDX : 0;
            if (includeSubmit) {
                Sheet cfg = workbook.createSheet(CONFIG_SHEET);
                workbook.setSheetHidden(workbook.getSheetIndex(cfg), true);
            }
            Set<String> highlightHeaders = includeSubmit
                    ? PvaOpoEditService.editableExportHeaders()
                    : new LinkedHashSet<String>();
            reportService.writeOpoEditExportSheet(
                    workbook, DATA_SHEET, viewer, versionNo,
                    highlightHeaders,
                    PvaOpoEditService.opoEditExportExcludedHeaders(),
                    preloadedRows, reservedTopRows);
            workbook.createSheet(PROJECT_LIST_SHEET);
            reportService.writeProjectListReferenceSheet(workbook, PROJECT_LIST_SHEET, versionNo, viewer,
                    java.util.Collections.<String>emptySet(), true);
            Map<String, Integer> fieldToCol = new LinkedHashMap<String, Integer>();
            if (includeSubmit) {
                fillConfigSheet(workbook, viewer, versionNo);
                Sheet dataSheet = workbook.getSheet(DATA_SHEET);
                fieldToCol = inventoryXlsmExporter.mapSubmitFieldsForMaintenanceSheet(
                        dataSheet, OPO_SUBMIT_LABEL_TO_FIELD);
                fieldToCol = inventoryXlsmExporter.prepareMaintenanceSubmitSheet(
                        workbook, DATA_SHEET, viewer, versionNo, MACRO_VERSION, fieldToCol,
                        OPO_MACRO_FIELD_ORDER, fvAuthToken);
            }
            Sheet dataSheet = workbook.getSheet(DATA_SHEET);
            int lastDataExcelRow = dataSheet == null ? 4 : dataSheet.getLastRowNum() + 1;
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            return new BuiltWorkbook(out.toByteArray(), fieldToCol, lastDataExcelRow);
        } finally {
            workbook.close();
        }
    }

    private static final String[] OPO_MACRO_FIELD_ORDER = {
            "CompanyCode", "PurchaseOrder", "ItemNo", "MaterialNo",
            "ProjectName", "CancelFlag", "McRemark", "PurchaseReply",
            "UnusedPad9", "UnusedPad10"
    };

    private static final String[][] OPO_SUBMIT_LABEL_TO_FIELD = {
            {"公司代码", "CompanyCode"},
            {"公司", "CompanyCode"},
            {"归属", "CompanyCode"},
            {"采购订单", "PurchaseOrder"},
            {"行项目号", "ItemNo"},
            {"物料号", "MaterialNo"},
            {"项目", "ProjectName"},
            {"是否取消 (MC选序列)", "CancelFlag"},
            {"是否取消", "CancelFlag"},
            {"备注（MC手动填写备注）", "McRemark"},
            {"备注", "McRemark"},
            {"采购回复", "PurchaseReply"}
    };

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
        setCell(cfg, 4, 0, "CanEditProjectList");
        setCell(cfg, 4, 1, "N");
        setCell(cfg, 5, 0, "MacroVersion");
        setCell(cfg, 5, 1, MACRO_VERSION);
        setCell(cfg, 6, 0, "ProjectListSheet");
        setCell(cfg, 6, 1, PROJECT_LIST_SHEET);
    }

    private static void setCell(Sheet sheet, int rowIdx, int colIdx, String value) {
        Row row = sheet.getRow(rowIdx);
        if (row == null) {
            row = sheet.createRow(rowIdx);
        }
        org.apache.poi.ss.usermodel.Cell cell = row.getCell(colIdx);
        if (cell == null) {
            cell = row.createCell(colIdx);
        }
        cell.setCellValue(value == null ? "" : value);
    }

    private byte[] loadTemplateBytes() throws IOException {
        try (InputStream in = PvaOpoXlsmExporter.class.getResourceAsStream(TEMPLATE)) {
            if (in == null) {
                return null;
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) >= 0) {
                out.write(buf, 0, n);
            }
            return out.toByteArray();
        }
    }
}
