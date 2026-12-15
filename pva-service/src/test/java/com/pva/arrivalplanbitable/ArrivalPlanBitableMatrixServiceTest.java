package com.pva.arrivalplanbitable;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 月汇总列：值为该月 4 个周段之和（直接算值，不写公式）。
 */
class ArrivalPlanBitableMatrixServiceTest {

    @Test
    void monthSummaryEqualsSumOfThatMonthWeeks() {
        ArrivalPlanBitableStore store = mock(ArrivalPlanBitableStore.class);
        when(store.lastSync()).thenReturn(new LinkedHashMap<>());

        YearMonth firstMonth = YearMonth.from(LocalDate.now(ZoneId.of("Asia/Shanghai")));
        List<ArrivalPlanBitableStore.ArrivalPlanBitableRow> rows = new ArrayList<>();
        long[] qtys = {100, 200, 300, 400};
        int[] days = {3, 10, 18, 25};
        for (int i = 0; i < days.length; i++) {
            LocalDate d = firstMonth.atDay(days[i]);
            rows.add(new ArrivalPlanBitableStore.ArrivalPlanBitableRow(
                    "rec" + i,
                    "PN1",
                    firstMonth.getYear(),
                    ArrivalPlanBitablePeriods.periodLabelForArrivalDate(d, firstMonth.getYear()),
                    BigDecimal.valueOf(qtys[i])));
        }
        when(store.loadAll()).thenReturn(rows);

        ArrivalPlanBitableMatrixService service = new ArrivalPlanBitableMatrixService(store);
        Map<String, Object> matrix = service.buildMatrix();

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> periods = (List<Map<String, Object>>) matrix.get("periods");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> matrixRows = (List<Map<String, Object>>) matrix.get("rows");
        assertEquals(1, matrixRows.size());

        String monthKey = ArrivalPlanBitablePeriods.monthSummaryKey(firstMonth.getYear(), firstMonth.getMonthValue());
        @SuppressWarnings("unchecked")
        Map<String, Object> values = (Map<String, Object>) matrixRows.get(0).get("values");
        assertNotNull(values.get(monthKey));

        BigDecimal weekTotal = BigDecimal.ZERO;
        int monthCols = 0;
        for (Map<String, Object> p : periods) {
            if ("month".equals(String.valueOf(p.get("kind")))) {
                monthCols++;
                continue;
            }
            String label = String.valueOf(p.get("displayLabel"));
            if (label.startsWith(firstMonth.getMonthValue() + "/")) {
                Object v = values.get(String.valueOf(p.get("key")));
                weekTotal = weekTotal.add(v == null ? BigDecimal.ZERO : (BigDecimal) v);
            }
        }
        assertEquals(ArrivalPlanBitablePeriods.FIXED_MONTH_COUNT, monthCols);
        assertEquals(0, BigDecimal.valueOf(1000).compareTo(weekTotal));
        assertEquals(0, BigDecimal.valueOf(1000).compareTo((BigDecimal) values.get(monthKey)));
    }

    /** 导出的 Excel：月汇总列必须是数值、全表无公式。 */
    @Test
    void exportedXlsxHasMonthSummaryAsPlainNumbersWithoutFormula() throws Exception {
        ArrivalPlanBitableStore store = mock(ArrivalPlanBitableStore.class);
        when(store.lastSync()).thenReturn(new LinkedHashMap<>());
        when(store.successfulSyncCountToday()).thenReturn(0);

        YearMonth firstMonth = YearMonth.from(LocalDate.now(ZoneId.of("Asia/Shanghai")));
        List<ArrivalPlanBitableStore.ArrivalPlanBitableRow> rows = new ArrayList<>();
        rows.add(row("PN1", firstMonth, 3, 100));
        rows.add(row("PN1", firstMonth, 10, 200));
        rows.add(row("PN1", firstMonth, 18, 300));
        rows.add(row("PN1", firstMonth, 25, 400));
        when(store.loadAll()).thenReturn(rows);

        ArrivalPlanBitableMatrixService service = new ArrivalPlanBitableMatrixService(store);
        Map<String, Object> matrix = service.buildMatrix();
        byte[] xlsx = service.exportXlsx();

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> periods = (List<Map<String, Object>>) matrix.get("periods");
        int monthSummaryCol = -1;
        for (Map<String, Object> p : periods) {
            if ("month".equals(String.valueOf(p.get("kind")))
                    && firstMonth.getYear() == ((Number) p.get("year")).intValue()
                    && firstMonth.getMonthValue() == ((Number) p.get("month")).intValue()) {
                monthSummaryCol = 2 + ((Number) p.get("colNo")).intValue() - 1;
                break;
            }
        }
        assertTrue(monthSummaryCol > 0, "矩阵应包含首月汇总列");

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            Sheet sheet = wb.getSheet(ArrivalPlanBitableExportLayout.SHEET_NAME);
            assertNotNull(sheet);
            Row headerRow = sheet.getRow(1);
            Cell hc = headerRow.getCell(monthSummaryCol);
            assertNotNull(hc);
            assertEquals(CellType.NUMERIC, hc.getCellType(), "月汇总表头应为日期序列号，不能是 Jan-27 纯文本");
            assertEquals(firstMonth.atDay(1),
                    DateUtil.getLocalDateTime(hc.getNumericCellValue()).toLocalDate());
            assertTrue(DateUtil.isCellDateFormatted(hc), "月汇总表头须带日期数字格式");

            Row data = sheet.getRow(2);
            Cell summary = data.getCell(monthSummaryCol);
            assertEquals(CellType.NUMERIC, summary.getCellType());
            assertEquals(1000d, summary.getNumericCellValue(), 0.001);

            // 全表不得出现公式
            for (Row r : sheet) {
                for (Cell c : r) {
                    assertNotEquals(CellType.FORMULA, c.getCellType(), "不应写入公式: " + c.getAddress());
                }
            }
        }
    }

    private static ArrivalPlanBitableStore.ArrivalPlanBitableRow row(
            String pn, YearMonth ym, int day, long qty) {
        return new ArrivalPlanBitableStore.ArrivalPlanBitableRow(
                "", pn, ym.getYear(),
                ArrivalPlanBitablePeriods.periodLabelForArrivalDate(ym.atDay(day), ym.getYear()),
                BigDecimal.valueOf(qty));
    }
}
