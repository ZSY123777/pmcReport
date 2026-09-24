package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 对 admin 真实导出校验分机种 A 列风险（需本机 8082 + 已导入瓶颈数据）。
 */
class BnModelRiskMaterialVerifyTest {

    private static final Map<String, String> EXPECTED = Map.of(
            "100-0024", "潜在风险监控",
            "100-0038", "潜在风险监控",
            "100-0062", "潜在风险监控",
            "100-0086", "高风险预警"
    );

    @Test
    void modelSheetRiskMatchesBusinessRulesForReferencePns() throws Exception {
        Path export = downloadAdminExport();
        Map<String, String> risks = readModelSheetRisks(export);
        Assumptions.assumeTrue(!risks.isEmpty(), "export has no model-sheet risks");

        StringBuilder diag = new StringBuilder("model-sheet risks: ").append(risks);
        for (Map.Entry<String, String> e : EXPECTED.entrySet()) {
            String pn = e.getKey();
            Assumptions.assumeTrue(risks.containsKey(pn), "PN not in export: " + pn + " " + diag);
            assertEquals(e.getValue(), risks.get(pn), () -> pn + " " + diag);
        }
    }

    private static Path downloadAdminExport() throws Exception {
        Path path = Path.of("target", "bn-admin-export-verify.xlsx");
        Files.createDirectories(path.getParent());
        URI uri = URI.create("http://127.0.0.1:8082/pva-api/bottleneck-detail/export?mc=admin");
        try (InputStream in = uri.toURL().openStream()) {
            Files.write(path, in.readAllBytes());
        } catch (Exception ex) {
            Assumptions.assumeTrue(false, "download admin export failed (is pva-service on 8082?): " + ex.getMessage());
        }
        Assumptions.assumeTrue(Files.size(path) > 1_000_000L, "export file too small");
        return path;
    }

    static Map<String, String> readModelSheetRisks(Path xlsx) throws Exception {
        Map<String, String> out = new LinkedHashMap<>();
        DataFormatter fmt = new DataFormatter();
        try (Workbook wb = WorkbookFactory.create(xlsx.toFile())) {
            for (int s = 0; s < wb.getNumberOfSheets(); s++) {
                Sheet sheet = wb.getSheetAt(s);
                if (BnOutLayout.SUMMARY_SHEET.equals(sheet.getSheetName())) {
                    continue;
                }
                for (int r = BnOutLayout.ROW_DATA_START; r <= sheet.getLastRowNum() + 1; r++) {
                    Row row = sheet.getRow(r - 1);
                    if (row == null) {
                        continue;
                    }
                    if ((r - BnOutLayout.ROW_DATA_START) % BnOutLayout.BLOCK_SIZE != 1) {
                        continue;
                    }
                    String pn = cellText(row, BnOutLayout.COL_PN, fmt);
                    String risk = cellText(row, BnOutLayout.COL_RISK, fmt);
                    if (pn.isEmpty() || risk.isEmpty()) {
                        continue;
                    }
                    out.putIfAbsent(pn, risk);
                }
            }
        }
        return out;
    }

    private static String cellText(Row row, int layoutCol, DataFormatter fmt) {
        Cell cell = row.getCell(layoutCol - 1);
        if (cell == null) {
            return "";
        }
        return fmt.formatCellValue(cell).trim();
    }
}
