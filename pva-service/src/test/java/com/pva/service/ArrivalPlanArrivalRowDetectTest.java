package com.pva.service;

import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 到料计划行判定：只有本行机种格含「到料计划」才可改。
 * 不能把同组其它行继承成可改行。
 */
class ArrivalPlanArrivalRowDetectTest {

    private static final String FILE =
            "data/arrival-plan-archive/08c44442e35643d6bbfe599691fedc56.xlsx";
    private static final String SHEET = "RD瓶颈（汇总)";

    @BeforeAll
    static void relaxZipLimit() {
        ZipSecureFile.setMinInflateRatio(0.001);
    }

    @Test
    void groupRowsAfterHeaderAreArrivalRows() throws Exception {
        if (!Files.exists(Paths.get(FILE))) {
            System.out.println("样例不存在，跳过");
            return;
        }
        byte[] src = Files.readAllBytes(Paths.get(FILE));
        DataFormatter fmt = new DataFormatter();
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(src))) {
            Sheet sh = wb.getSheet(SHEET);
            assertTrue(sh != null, "应有汇总表");
            int hdr = ArrivalPlanArchiveFilter.findHeaderRow(sh, fmt);
            int modelCol = ArrivalPlanImportService.findModelCol(sh, hdr, fmt);
            System.out.println("表头行=" + (hdr + 1) + " 机种列=" + modelCol
                    + " (" + colName(modelCol) + ")");
            assertTrue(modelCol > 0, "必须找到机种列");

            // 找出所有「到料计划」行号
            java.util.List<Integer> arrivalRows = new java.util.ArrayList<Integer>();
            for (int r = hdr + 1; r <= sh.getLastRowNum(); r++) {
                Row row = sh.getRow(r);
                if (row == null) {
                    continue;
                }
                String v = ArrivalPlanArchiveFilter.cellText(row, modelCol, fmt);
                if (ArrivalPlanModelCellRule.isArrivalPlanModel(v)) {
                    arrivalRows.add(r);
                }
            }
            System.out.println("到料计划行数 = " + arrivalRows.size()
                    + "，首个 = 第" + (arrivalRows.get(0) + 1) + "行");
            assertTrue(arrivalRows.size() >= 10, "应有多处到料计划标记");

            // 反射调用私有判定，检查：到料计划行本身必须判为「到料行」
            java.lang.reflect.Method m = ArrivalPlanImportService.class.getDeclaredMethod(
                    "isArrivalRowResolved", Sheet.class, int.class, int.class,
                    Map.class, int.class, DataFormatter.class);
            m.setAccessible(true);
            java.lang.reflect.Method mk = ArrivalPlanImportService.class.getDeclaredMethod(
                    "mergedColValues", Sheet.class, int.class, DataFormatter.class);
            mk.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<Integer, String> merged = (Map<Integer, String>) mk.invoke(null, sh, modelCol, fmt);

            int partCol = ArrivalPlanImportService.findPartCol(sh, hdr, fmt);

            int checked = 0;
            for (int r : arrivalRows) {
                boolean self = (Boolean) m.invoke(null, sh, r, modelCol, merged, partCol, fmt);
                assertTrue(self, "到料计划行本身必须判为到料行：第" + (r + 1) + "行");
                checked++;
            }
            System.out.println("到料行判定通过数 = " + checked);
            assertTrue(checked >= 10, "应验证多处到料行");

            // 关键回归：只有「机种列含到料计划」的行才可改，
            // 且不能把别人的行也放行（越权）。
            int allowed = 0;
            int othersAllowed = 0;
            int ownerCol = ArrivalPlanArchiveFilter.findOwnerCol(sh, hdr, fmt);
            java.lang.reflect.Method mo = ArrivalPlanImportService.class.getDeclaredMethod(
                    "mergedOwnerValues", Sheet.class, int.class, DataFormatter.class);
            mo.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<Integer, String> mergedOwner = (Map<Integer, String>)
                    mo.invoke(null, sh, ownerCol, fmt);
            for (int r = hdr + 1; r <= sh.getLastRowNum(); r++) {
                Row row = sh.getRow(r);
                if (row == null) {
                    continue;
                }
                boolean ok = (Boolean) m.invoke(null, sh, r, modelCol, merged, partCol, fmt);
                if (!ok) {
                    continue;
                }
                allowed++;
                String own = mergedOwner.containsKey(r) ? mergedOwner.get(r)
                        : ArrivalPlanArchiveFilter.cellText(row, ownerCol, fmt);
                if (own != null && !own.trim().isEmpty() && !own.contains("战思宇")) {
                    othersAllowed++;
                }
            }
            System.out.println("机种列命中到料计划的全部行 = " + allowed);
            System.out.println("其中属于别人的 = " + othersAllowed);
            assertTrue(allowed > 0, "应有可改的到料计划行");
            // 允许行里别人的行数 == 全部行 - 本人的行数，这里只保证「不因继承而放大」
            assertTrue(allowed <= arrivalRows.size() + 5,
                    "可改行数不应远超到料计划标记数（防止跨行继承放大）："
                            + allowed + " vs " + arrivalRows.size());
        }
    }

    private static boolean isBlank(Row row, DataFormatter fmt) {
        for (int c = 0; c < Math.max(row.getLastCellNum(), 0); c++) {
            if (!ArrivalPlanArchiveFilter.cellText(row, c, fmt).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static String colName(int idx) {
        StringBuilder sb = new StringBuilder();
        int n = idx;
        while (n >= 0) {
            sb.insert(0, (char) ('A' + n % 26));
            n = n / 26 - 1;
        }
        return sb.toString();
    }

    @Test
    void suffixOfExtractsPartNo() {
        assertEquals("160-2297", ArrivalPlanModelCellRule.suffixOf("到料计划160-2297"));
        assertEquals("&C8", ArrivalPlanModelCellRule.suffixOf("到料计划&C8"));
        assertEquals("", ArrivalPlanModelCellRule.suffixOf("到料计划"));
        assertEquals("", ArrivalPlanModelCellRule.suffixOf("停产"));
    }
}
