package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 诊断：瓶颈汇总框线是否写入 xlsx。 */
class BnSummaryBorderInspectTest {

    @Test
    void dumpSummaryBorderStyles() throws Exception {
        byte[] bytes;
        BnTestExport.open();
        try (SXSSFWorkbook wb = new SXSSFWorkbook()) {
            BnExportStyles styles = BnExportStyles.create(wb);
            for (String name : BnSheetNames.rawSheets()) {
                wb.createSheet(name);
            }
            new BnIntegrateExporter(stubJdbc()).export(wb, styles, "tester");
            bytes = BnTestExport.finish(wb, 2);
            wb.dispose();
        } finally {
            BnTestExport.close();
        }
        Path out = Path.of("target", "summary-border-inspect.xlsx");
        Files.write(out, bytes);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            Sheet summary = wb.getSheet(BnSummaryLayout.SHEET);
            int blockEnd = BnSummaryLayout.orderGapAfterRow(BnSummaryLayout.ROW_DATA_START, 1);
            StringBuilder sb = new StringBuilder();
            for (int c = BnSummaryLayout.COL_TYPE; c <= BnSummaryLayout.COL_MODEL_TYPE; c++) {
                Cell top = summary.getRow(BnSummaryLayout.ROW_DATA_START - 1).getCell(c - 1);
                Cell mid = summary.getRow(blockEnd - 1).getCell(c - 1);
                sb.append(String.format("col%d top L=%s R=%s T=%s B=%s | mid L=%s R=%s T=%s B=%s%n",
                        c,
                        top.getCellStyle().getBorderLeft(), top.getCellStyle().getBorderRight(),
                        top.getCellStyle().getBorderTop(), top.getCellStyle().getBorderBottom(),
                        mid.getCellStyle().getBorderLeft(), mid.getCellStyle().getBorderRight(),
                        mid.getCellStyle().getBorderTop(), mid.getCellStyle().getBorderBottom()));
            }
            System.out.println(sb);
            Cell pnTop = summary.getRow(BnSummaryLayout.ROW_DATA_START - 1)
                    .getCell(BnSummaryLayout.COL_PN - 1);
            assertEquals(BorderStyle.THIN, pnTop.getCellStyle().getBorderRight());
        }
    }

    private static JdbcTemplate stubJdbc() {
        return new JdbcTemplate() {
            @Override
            public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
                if (sql.contains("COUNT(1)")) {
                    return requiredType.cast(Integer.valueOf(1));
                }
                return requiredType.cast(Integer.valueOf(0));
            }

            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("BN_ProdPlan") && sql.contains("PeriodLabel")) {
                    return List.of(
                            row("PeriodLabel", "9/1~9/7", "PeriodColNo", 1),
                            row("PeriodLabel", "12月-26", "PeriodColNo", 2)
                    );
                }
                if (sql.contains("DISTINCT ModelName") && sql.contains("BN_ProdPlan")) {
                    return List.of(row("ModelName", "800G OSFP CDGR4+ Gen2"));
                }
                if (sql.contains("FROM dbo.BN_BomList") && sql.contains("GROUP BY ModelName")) {
                    return List.of(row(
                            "ModelName", "800G OSFP CDGR4+ Gen2",
                            "ProcessOrPcba", "504-2661",
                            "MaterialNo", "140-1748",
                            "PartType", "DSP",
                            "Description", "IC test",
                            "ParentPn", "504-2661",
                            "MaterialRev", "1A"
                    ));
                }
                if (sql.contains("BN_MaterialMaster")) {
                    return List.of(row(
                            "MaterialNo", "140-1748",
                            "PurchaseGroupDesc", "1243",
                            "Manufacturer", "Marvell",
                            "DeliveryDays", 20,
                            "ReceiptProcessDays", 3,
                            "AssemblyScrapRate", BigDecimal.valueOf(0.05)
                    ));
                }
                if (sql.contains("BN_RdDemand") && sql.contains("ScrapRate")) {
                    return List.of(row(
                            "ModelName", "800G OSFP CDGR4+ Gen2",
                            "BomMaterialNo", "140-1748",
                            "ScrapRate", "0.05"
                    ));
                }
                if (sql.contains("BN_Inventory")) {
                    return List.of(row(
                            "MaterialNo", "140-1748",
                            "Plant", "1000",
                            "LineSide", "RD",
                            "StockQty", BigDecimal.valueOf(95),
                            "PrPoInReview", BigDecimal.ZERO,
                            "RdOpr", BigDecimal.ZERO,
                            "PoInExecution", BigDecimal.valueOf(197900)
                    ));
                }
                if (sql.contains("BN_ProdPlan") && sql.contains("RowNo")) {
                    return List.of(row(
                            "RowNo", 1,
                            "Factory", "1000",
                            "ModelName", "800G OSFP CDGR4+ Gen2",
                            "ProcessStage", "PCBA"
                    ));
                }
                return List.of();
            }
        };
    }

    private static Map<String, Object> row(Object... kv) {
        Map<String, Object> m = new HashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return m;
    }
}
