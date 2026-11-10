package com.pva.proddemand;

import com.pva.excel.CellValues;
import com.pva.excel.PvaExcelBytes;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * 用已保存的上传文件导入再导出，对照 400G QSFP-DD FR4 Gen4 的 10 月周列和批注。
 */
@SpringBootTest
@Disabled("手工对照：导入 data/pp-upload/admin/202611W1.xlsx 再导出")
class PpFr4Gen4RoundTripTest {

    private static final Path SRC = Path.of("data", "pp-upload", "admin", "202611W1.xlsx");
    private static final String USER = "pp-roundtrip";
    private static final String VERSION = "202611W1";

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private PpUploadTemplateStore templateStore;
    @Autowired
    private PpBundledTemplate bundledTemplate;

    @Test
    @Timeout(value = 20, unit = TimeUnit.MINUTES)
    void importThenExport_fr4Gen4October() throws Exception {
        System.out.println("SOURCE " + SRC.toAbsolutePath());
        dumpSheet(SRC, "SOURCE");

        Map<String, Object> imp;
        try (InputStream in = PvaExcelBytes.openExcelStream(SRC)) {
            imp = new PpProdDemandImporter(jdbcTemplate).importWorkbook(in, USER, VERSION);
        }
        templateStore.save(SRC.toFile(), USER, VERSION);
        System.out.println("IMPORT " + imp);

        List<Map<String, Object>> db = jdbcTemplate.queryForList(
                "SELECT CONVERT(varchar(10), PeriodDate, 23) AS D, PeriodColNo, CAST(QtyValue AS varchar(20)) AS Qty, "
                        + "ISNULL(NoteText,'') AS NoteText FROM dbo.PP_ProdDetail "
                        + "WHERE UploadUser=? AND VersionNo=? AND ProjectName LIKE N'%QSFP-DD FR4 Gen4%' "
                        + "AND Item=N'Plan Input' AND PeriodDate>='2026-10-01' AND PeriodDate<'2026-11-01' "
                        + "AND (QtyValue IS NOT NULL AND QtyValue<>0 OR ISNULL(NoteText,'')<>'') "
                        + "ORDER BY PeriodDate",
                USER, VERSION);
        System.out.println("DB rows=" + db.size());
        for (Map<String, Object> r : db) {
            System.out.println("DB " + r.get("D") + " col=" + r.get("PeriodColNo")
                    + " qty=" + r.get("Qty") + " note=" + r.get("NoteText"));
        }

        byte[] exported = new PpProdDemandExporter(jdbcTemplate, templateStore, bundledTemplate)
                .export(USER, VERSION);
        Path out = Path.of("target", "pp-roundtrip-202611W1.xlsx");
        Files.write(out, exported);
        System.out.println("EXPORT " + out.toAbsolutePath() + " bytes=" + exported.length);
        dumpSheet(out, "EXPORT");
    }

    private static void dumpSheet(Path file, String tag) throws Exception {
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(PvaExcelBytes.loadExcelBytes(file)))) {
            Sheet detail = null;
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                String name = wb.getSheetName(i);
                if (name != null && name.contains("投产明细") && name.contains("填写")) {
                    detail = wb.getSheetAt(i);
                    break;
                }
            }
            if (detail == null) {
                System.out.println(tag + " missing detail sheet");
                return;
            }
            Row header = detail.getRow(2);
            PpSheetLayout layout = PpSheetLayout.forYieldOrDetailHeader(header);
            List<PpPeriodHeader> weeks = PpPeriodHeader.listImportWeeks(detail, 3, layout.itemCol + 1);
            List<PpPeriodHeader> oct = new ArrayList<>();
            for (PpPeriodHeader ph : weeks) {
                if (ph.periodDate != null && ph.periodDate.getYear() == 2026 && ph.periodDate.getMonthValue() == 10) {
                    oct.add(ph);
                }
            }
            int hits = 0;
            for (int r = 3; r <= detail.getLastRowNum(); r++) {
                Row row = detail.getRow(r);
                if (row == null) {
                    continue;
                }
                String name = CellValues.rawCellText(row.getCell(layout.projectNameCol));
                String item = CellValues.rawCellText(row.getCell(layout.itemCol));
                if (name == null || !name.contains("QSFP-DD FR4 Gen4") || item == null || !item.contains("Plan Input")) {
                    continue;
                }
                hits++;
                String pc = CellValues.rawCellText(row.getCell(layout.pcCol));
                System.out.println(tag + " row=" + (r + 1) + " pc=" + pc + " item=" + item);
                for (PpPeriodHeader ph : oct) {
                    Cell cell = row.getCell(ph.colNo - 1);
                    String shown = cell == null ? "" : CellValues.displayCellText(cell);
                    String note = PpDetailNotes.textOf(cell);
                    if ((shown == null || shown.isBlank() || "-".equals(shown.trim())) && note.isEmpty()) {
                        continue;
                    }
                    System.out.println(tag + "  " + ph.periodDate + " col=" + ph.colNo
                            + " shown=[" + shown + "] note=[" + note + "]");
                }
            }
            System.out.println(tag + " hits=" + hits + " octWeeks=" + oct.stream().map(h -> String.valueOf(h.periodDate)).toList());
        }
    }
}
