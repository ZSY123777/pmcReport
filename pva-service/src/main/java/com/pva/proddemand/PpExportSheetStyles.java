package com.pva.proddemand;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.RegionUtil;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCols;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTRow;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTWorksheet;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 导出样式：不沿用上传表的底色和条件格式。
 * 投产明细、Beta 按 Item 浅色分色；良率白底。总结和透视不调用。
 */
final class PpExportSheetStyles {

    private static final Color PLAN_INPUT = new Color(249, 232, 217);
    private static final Color REAL_INPUT = Color.WHITE;
    private static final Color PLAN_OUTPUT = new Color(198, 239, 206);
    private static final Color REAL_OUTPUT = new Color(189, 215, 238);
    private static final Color OTHER_ITEM = new Color(245, 247, 250);
    private static final Color HEADER_FILL = new Color(207, 226, 243);
    /** 当年月汇总 + 年 Total 表头（与模版 Y26 total 区一致）。 */
    private static final Color ROLLUP_BASE_YEAR_HEADER_FILL = new Color(217, 234, 211);
    /** 次年月汇总 + 年 Total 表头（与模版 Jan-27 区一致）。 */
    private static final Color ROLLUP_NEXT_YEAR_HEADER_FILL = new Color(252, 228, 214);
    private static final Color PLAIN_FILL = Color.WHITE;

    private PpExportSheetStyles() {
    }

    static void applyDetailSheet(Sheet sheet, PpSheetLayout layout, int headerRow1, int dataStart1, int dataEnd1,
                                 int lastCol1) {
        applyDetailSheet(sheet, layout, headerRow1, dataStart1, dataEnd1, lastCol1, null);
    }

    /** 与上传表一致：显示成整数（含 0 显示为 -），格子里仍是 8.5、110.925 这类实际数。 */
    /** 负数量红色字体（与 Excel [Red] 区段一致）。 */
    static final String QTY_INTEGER_DISPLAY_FORMAT = "_ * #,##0_ ;_ * [Red]-#,##0_ ;_ * \"-\"??_ ;_ @_ ";

    /** 公式格写入后仍保持数量列「显示为整数、值为原小数」的 Excel 格式。 */
    static void applyPeriodQtyIntegerFormat(Sheet sheet, PpSheetLayout layout, int dataStart1, int dataEnd1) {
        applyPeriodQtyIntegerFormat(sheet, layout, dataStart1, dataEnd1, -1);
    }

    /** @param lastCol1 数量列扫描到哪列为止（-1 按旧的 +200 兜底）；周列实际 ~110，比全扫 260 列省大半时间。 */
    static void applyPeriodQtyIntegerFormat(Sheet sheet, PpSheetLayout layout, int dataStart1, int dataEnd1,
                                            int lastCol1) {
        if (sheet == null || layout == null || dataEnd1 < dataStart1) {
            return;
        }
        Workbook wb = sheet.getWorkbook();
        short intQtyFmt = wb.createDataFormat().getFormat(QTY_INTEGER_DISPLAY_FORMAT);
        int periodStart0 = layout.itemCol + 1;
        int colEnd = lastCol1 > 0 ? Math.min(lastCol1, periodStart0 + 200)
                : Math.min(260, periodStart0 + 200);
        Map<Short, CellStyle> byFmt = new HashMap<>();
        for (int r = dataStart1; r <= dataEnd1; r++) {
            Row row = sheet.getRow(r - 1);
            if (row == null) {
                continue;
            }
            for (int c = periodStart0; c < colEnd; c++) {
                Cell cell = row.getCell(c);
                if (cell == null) {
                    continue;
                }
                CellType type = cell.getCellType();
                if (type == CellType.FORMULA) {
                    type = cell.getCachedFormulaResultType();
                }
                if (type != CellType.NUMERIC) {
                    continue;
                }
                if (org.apache.poi.ss.usermodel.DateUtil.isCellDateFormatted(cell)) {
                    continue;
                }
                short oldFmt = cell.getCellStyle() == null ? 0 : cell.getCellStyle().getDataFormat();
                if (oldFmt == intQtyFmt) {
                    continue;
                }
                short styleIdx = cell.getCellStyle() == null ? -1 : cell.getCellStyle().getIndex();
                CellStyle styled = byFmt.get(styleIdx);
                if (styled == null) {
                    styled = wb.createCellStyle();
                    if (cell.getCellStyle() != null) {
                        styled.cloneStyleFrom(cell.getCellStyle());
                    }
                    styled.setDataFormat(intQtyFmt);
                    byFmt.put(styleIdx, styled);
                }
                cell.setCellStyle(styled);
            }
        }
    }

    static void applyDetailSheet(Sheet sheet, PpSheetLayout layout, int headerRow1, int dataStart1, int dataEnd1,
                                int lastCol1, String versionNo) {
        applyDetailSheet(sheet, layout, headerRow1, dataStart1, dataEnd1, lastCol1, versionNo, false);
    }

    /** @param personalWeeksOnly 个人导出：周列网格线样式；月/年 rollup 与汇总导出一致。 */
    static void applyDetailSheet(Sheet sheet, PpSheetLayout layout, int headerRow1, int dataStart1, int dataEnd1,
                                int lastCol1, String versionNo, boolean personalWeeksOnly) {
        if (sheet == null || layout == null || dataEnd1 < dataStart1) {
            return;
        }
        clearConditionalFormatting(sheet);
        expandFully(sheet);
        int c0 = Math.max(0, layout.joinColStart);
        int c1 = Math.max(lastCol1, c0 + 1);
        mergeDetailMonthHeader(sheet, headerRow1);
        scrubDetailRollupRow2(sheet, headerRow1, c1);
        if (versionNo != null && !versionNo.isBlank()) {
            applyDetailRollupHeaderLabels(sheet, headerRow1, versionNo, c1);
            c1 = capDetailExportLastCol1(sheet, headerRow1, versionNo, c1);
        }
        paintByItem(sheet, layout, headerRow1, dataStart1, dataEnd1, c0, c1);
        formatDetailWeekDates(sheet, layout, headerRow1, versionNo);
        if (personalWeeksOnly) {
            applyPersonalWeekCellGrid(sheet, layout, headerRow1, dataStart1, dataEnd1);
            // 页面上制程周期是每行独立的格子（细线四边），不按项目组合并画外框。
            thinCycleColumnBorders(sheet, layout, dataStart1, dataEnd1);
        } else {
            frameGroups(sheet, layout, dataStart1, dataEnd1, c0, c1);
        }
        finishDetailMetaBorderCleanup(sheet, layout, dataStart1, dataEnd1);
        if (versionNo != null && !versionNo.isBlank()) {
            // 个人导出：月/年 Total 由 writePersonalWeekAndRollups 按周列确定性写，
            // 不走表头猜列的 writeYearTotalFormulas（它会把 SUM 写进周列）。
            if (!personalWeeksOnly) {
                writeYearTotalFormulas(sheet, headerRow1, dataStart1, dataEnd1, versionNo);
            }
            scrubDetailColumnsAfterRollup(sheet, headerRow1, dataStart1, dataEnd1, versionNo);
            hideDetailTemplateTailAfterRollup(sheet, headerRow1, dataEnd1);
            applyDetailRollupBandStyle(sheet, layout, headerRow1, dataStart1, dataEnd1, versionNo);
        }
        ensureDetailDataBottomEdge(sheet, dataEnd1, c0, c1);
        applyMetaAutoFilter(sheet, layout, headerRow1 - 1, dataEnd1 - 1);
    }

    /** 个人导出：最后一周右侧的月 Total / 年 Total 列清掉表头与数据。 */
    static void scrubDetailColumnsAfterWeekEnd(Sheet sheet, int headerRow1, int dataStart1, int dataEnd1,
                                             int lastWeekCol0) {
        if (sheet == null || lastWeekCol0 < 0) {
            return;
        }
        clearAndHideColumnsFrom(sheet, lastWeekCol0 + 1, dataEnd1);
    }

    /**
     * 个人导出：去掉 Item/AVG 之后的非周列（含 2026 Total、月汇总）及最后一周右侧残留底色。
     * 保留 _PpRowNo/_PpVersion/_PpExportStamp 隐藏列。
     */
    static void scrubPersonalNonWeekColumns(Sheet sheet, int headerRow1, int dataStart1, int dataEnd1,
                                            int itemOrAvgCol0) {
        if (sheet == null) {
            return;
        }
        Row header = sheet.getRow(headerRow1 - 1);
        if (header == null) {
            return;
        }
        int lastWeek0 = lastWeekHeaderCol0(sheet, headerRow1);
        short last = header.getLastCellNum();
        int scanEnd = Math.max(last, lastWeek0 >= 0 ? lastWeek0 + 24 : itemOrAvgCol0 + 24);
        for (int c = Math.max(0, itemOrAvgCol0 + 1); c < scanEnd && c < 280; c++) {
            String label = cellText(header, c).trim();
            if (isPersonalKeepColumn(label)) {
                continue;
            }
            Cell head = header.getCell(c);
            PpPeriodHeader ph = PpPeriodHeader.parse(head, c + 1);
            boolean week = ph != null && PpPeriodHeader.KIND_WEEK.equals(ph.kind);
            if (week && (lastWeek0 < 0 || c <= lastWeek0)) {
                continue;
            }
            boolean afterLastWeek = lastWeek0 >= 0 && c > lastWeek0;
            boolean nonWeekPeriod = ph != null && !PpPeriodHeader.KIND_WEEK.equals(ph.kind);
            boolean totalOrMonth = label.toLowerCase(Locale.ROOT).contains("total")
                    || PpFixedPeriodLayout.monthIndexFromBandLabel(label) > 0
                    || BARE_MONTH.matcher(label).matches();
            if (afterLastWeek || nonWeekPeriod || totalOrMonth || (label.isEmpty() && afterLastWeek)) {
                clearAndHideColumn(sheet, c, dataEnd1);
            }
        }
    }

    private static boolean isPersonalKeepColumn(String label) {
        if (label == null || label.isEmpty()) {
            return false;
        }
        if ("AVG".equalsIgnoreCase(label)) {
            return true;
        }
        return PpPlanScope.HIDDEN_ROW_NO.equals(label)
                || PpPlanScope.HIDDEN_VERSION.equals(label)
                || PpPlanScope.HIDDEN_STAMP.equals(label);
    }

    private static void clearAndHideColumnsFrom(Sheet sheet, int fromCol0, int dataEnd1) {
        Row header = sheet.getRow(PpPlanSheetRows.HEADER_ROW_0);
        int stop = header == null ? fromCol0 + 24 : Math.min(279, Math.max(header.getLastCellNum() + 2, fromCol0 + 24));
        for (int c = fromCol0; c <= stop; c++) {
            String label = header == null ? "" : cellText(header, c).trim();
            if (isPersonalKeepColumn(label)) {
                continue;
            }
            clearAndHideColumn(sheet, c, dataEnd1);
        }
    }

    private static void clearAndHideColumn(Sheet sheet, int col0, int dataEnd1) {
        int lastRow0 = Math.max(dataEnd1 - 1, 2);
        for (int r0 = 0; r0 <= lastRow0; r0++) {
            Row row = sheet.getRow(r0);
            if (row == null) {
                continue;
            }
            Cell cell = row.getCell(col0);
            if (cell != null) {
                row.removeCell(cell);
            }
        }
        sheet.setColumnHidden(col0, true);
        sheet.setColumnWidth(col0, 0);
    }

    /** 个人导出：制程周期列每行独立细线（与页面一致，不做组合并外框）。 */
    private static void thinCycleColumnBorders(Sheet sheet, PpSheetLayout layout, int dataStart1, int dataEnd1) {
        int col = layout.processSubCol;
        if (sheet == null || col < 0) {
            return;
        }
        Workbook wb = sheet.getWorkbook();
        Map<String, CellStyle> cache = new HashMap<>();
        for (int r = dataStart1; r <= dataEnd1; r++) {
            Row row = sheet.getRow(r - 1);
            if (row == null) {
                row = sheet.createRow(r - 1);
            }
            Cell cell = row.getCell(col);
            if (cell == null) {
                cell = row.createCell(col);
            }
            int src = cell.getCellStyle() == null ? -1 : cell.getCellStyle().getIndex();
            String key = src + ":cycle";
            CellStyle styled = cache.get(key);
            if (styled == null) {
                XSSFCellStyle neu = (XSSFCellStyle) wb.createCellStyle();
                if (cell.getCellStyle() != null) {
                    neu.cloneStyleFrom(cell.getCellStyle());
                }
                thinBorder(neu);
                styled = neu;
                cache.put(key, styled);
            }
            cell.setCellStyle(styled);
        }
    }

    /** 周列后 rollup 区：当年 12 月 + Total + 次年 12 月 + Total（共 26 列，不含周后空白间隔列）。 */
    private static final int DETAIL_ROLLUP_BLOCK_COLS = 26;

    /** 周列后第一个 rollup 表头列（0-based）；跳过周列右侧空白间隔。 */
    static int detailRollupStartCol0(Sheet sheet, int headerRow1) {
        int lastWeek = lastWeekHeaderCol0(sheet, headerRow1);
        if (lastWeek < 0) {
            return -1;
        }
        Row header = sheet.getRow(headerRow1 - 1);
        int c = lastWeek + 1;
        int skipped = 0;
        while (header != null && c < 280 && skipped < 4) {
            String label = cellText(header, c).trim();
            PpPeriodHeader ph = PpPeriodHeader.parse(header.getCell(c), c + 1);
            if (ph != null && PpPeriodHeader.KIND_WEEK.equals(ph.kind)) {
                break;
            }
            if (!label.isEmpty()) {
                break;
            }
            c++;
            skipped++;
        }
        return c;
    }

    /** 第二个年度 Total 列（0-based）。 */
    static int detailRollupEndCol0(Sheet sheet, int headerRow1) {
        int start = detailRollupStartCol0(sheet, headerRow1);
        return start < 0 ? -1 : start + DETAIL_ROLLUP_BLOCK_COLS - 1;
    }

    /** 投产明细有效最后一列（1-based exclusive）：含双年 rollup，不含模版尾部残留。 */
    static int capDetailExportLastCol1(Sheet sheet, int headerRow1, String versionNo, int fallbackLastCol1) {
        if (sheet == null || versionNo == null || versionNo.isBlank()) {
            return fallbackLastCol1;
        }
        int rollupEnd0 = detailRollupEndCol0(sheet, headerRow1);
        if (rollupEnd0 < 0) {
            return fallbackLastCol1;
        }
        return Math.min(fallbackLastCol1, rollupEnd0 + 1);
    }

    /** 第二个年度 Total 右侧模版残留列：清表头与数据，避免误写 SUM（如 157）。 */
    static void scrubDetailColumnsAfterRollup(Sheet sheet, int headerRow1, int dataStart1, int dataEnd1,
                                              String versionNo) {
        if (sheet == null || versionNo == null || versionNo.isBlank()) {
            return;
        }
        int rollupEnd0 = detailRollupEndCol0(sheet, headerRow1);
        if (rollupEnd0 < 0) {
            return;
        }
        int from = rollupEnd0 + 1;
        int lastRow0 = Math.max(dataEnd1 - 1, headerRow1 - 1);
        for (int r0 = 0; r0 <= lastRow0; r0++) {
            Row row = sheet.getRow(r0);
            if (row == null) {
                continue;
            }
            short last = row.getLastCellNum();
            for (int c = from; c < last && c < 280; c++) {
                Cell cell = row.getCell(c);
                if (cell != null) {
                    cell.setBlank();
                }
            }
        }
    }

    /**
     * rollup 之后、{@link PpPlanScope#HIDDEN_ROW_NO} 之前：模版残留列无业务用途，导出时物理删列。
     * 三列元数据（RowNo/Version/Stamp）仍保留并隐藏，供个人 Excel 回导认行。
     */
    static void hideDetailTemplateTailAfterRollup(Sheet sheet, int headerRow1, int dataEnd1) {
        if (sheet == null) {
            return;
        }
        int rollupEnd0 = detailRollupEndCol0(sheet, headerRow1);
        if (rollupEnd0 < 0) {
            return;
        }
        Row header = sheet.getRow(headerRow1 - 1);
        if (header == null) {
            return;
        }
        int metaStart0 = findHiddenMetaStartCol0(header, rollupEnd0);
        int removeFrom = rollupEnd0 + 1;
        if (metaStart0 > removeFrom) {
            removeColumnRange0(sheet, removeFrom, metaStart0 - removeFrom);
            header = sheet.getRow(headerRow1 - 1);
        } else if (metaStart0 < 0) {
            int scanEnd = Math.min(279, Math.max(header.getLastCellNum() + 4, removeFrom + 32));
            for (int c = removeFrom; c < scanEnd; c++) {
                String label = cellText(header, c).trim();
                if (isPersonalKeepColumn(label)) {
                    break;
                }
                clearAndHideColumn(sheet, c, dataEnd1);
            }
            return;
        }
        if (header == null) {
            return;
        }
        int meta0 = findHiddenMetaStartCol0(header, rollupEnd0);
        if (meta0 < 0) {
            meta0 = removeFrom;
        }
        for (int i = 0; i < 3; i++) {
            String label = cellText(header, meta0 + i).trim();
            if (!isPersonalKeepColumn(label)) {
                break;
            }
            sheet.setColumnHidden(meta0 + i, true);
        }
    }

    private static int findHiddenMetaStartCol0(Row header, int rollupEnd0) {
        int scanEnd = Math.min(279, rollupEnd0 + 48);
        for (int c = rollupEnd0 + 1; c <= scanEnd; c++) {
            if (PpPlanScope.HIDDEN_ROW_NO.equals(cellText(header, c).trim())) {
                return c;
            }
        }
        return -1;
    }

    /** 删除连续列 [fromCol0, fromCol0+count)，并左移右侧整表。 */
    /**
     * 个人导出：物理删掉 A~D「联结列」（页面不展示），表头从 A 列开始。
     * 依据 PC 表头所在列定位要删的列数，删完列宽/合并/公式整体左移。
     */
    static void removeJoinColumns(Sheet sheet) {
        if (!(sheet instanceof XSSFSheet)) {
            return;
        }
        Row header = sheet.getRow(PpPlanSheetRows.HEADER_ROW_0);
        if (header == null) {
            return;
        }
        int pcCol0 = -1;
        short last = header.getLastCellNum();
        for (int c = 0; c < Math.min(last, 20); c++) {
            if ("PC".equalsIgnoreCase(cellText(header, c).trim())) {
                pcCol0 = c;
                break;
            }
        }
        if (pcCol0 <= 0) {
            return;
        }
        removeColumnRange0(sheet, 0, pcCol0);
        // 删掉的列常带 hidden 属性，左移后会把 A 列也标成隐藏，这里统一放开前 16 列。
        for (int c = 0; c < 16; c++) {
            sheet.setColumnHidden(c, false);
        }
    }

    private static void removeColumnRange0(Sheet sheet, int fromCol0, int count) {
        if (count <= 0 || fromCol0 < 0) {
            return;
        }
        if (!(sheet instanceof XSSFSheet)) {
            int dataEnd1 = Math.max(sheet.getLastRowNum() + 1, 3);
            for (int i = 0; i < count; i++) {
                clearAndHideColumn(sheet, fromCol0, dataEnd1);
            }
            return;
        }
        int lastRow0 = sheet.getLastRowNum();
        for (int r0 = 0; r0 <= lastRow0; r0++) {
            Row row = sheet.getRow(r0);
            if (row == null) {
                continue;
            }
            for (int c = fromCol0; c < fromCol0 + count; c++) {
                Cell cell = row.getCell(c);
                if (cell != null) {
                    row.removeCell(cell);
                }
            }
        }
        XSSFSheet xssf = (XSSFSheet) sheet;
        int lastCol0 = maxUsedColumn0(sheet);
        int shiftStart = fromCol0 + count;
        if (shiftStart <= lastCol0) {
            xssf.shiftColumns(shiftStart, lastCol0, -count);
        }
    }

    private static int maxUsedColumn0(Sheet sheet) {
        int max = 0;
        for (Row row : sheet) {
            if (row == null) {
                continue;
            }
            short n = row.getLastCellNum();
            if (n > max) {
                max = n;
            }
        }
        return Math.max(0, max - 1);
    }

    static int detailYearTotalCol0(Sheet sheet, int headerRow1) {
        Row header = sheet == null ? null : sheet.getRow(headerRow1 - 1);
        int lastWeek = lastWeekHeaderCol0(sheet, headerRow1);
        if (header == null || lastWeek < 0) {
            return -1;
        }
        int found = -1;
        for (int c = lastWeek + 1; c < 280; c++) {
            String label = cellText(header, c).trim();
            if (label.isEmpty()) {
                continue;
            }
            if (label.toLowerCase(Locale.ROOT).contains("total")) {
                found = c;
                break;
            }
        }
        return found;
    }

    /**
     * 竖向合并元数据列：左上角去掉内部底边；从属格复用同一 CellStyle（禁止每格 createCellStyle）。
     */
    static void finishDetailMetaBorderCleanup(Sheet sheet, PpSheetLayout layout, int dataStart1, int dataEnd1) {
        if (sheet == null || layout == null || dataEnd1 < dataStart1) {
            return;
        }
        Map<String, CellStyle> borderCache = new HashMap<>();
        int dataStart0 = dataStart1 - 1;
        int dataEnd0 = dataEnd1 - 1;
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            CellRangeAddress rg = sheet.getMergedRegion(i);
            if (rg == null || rg.getFirstRow() < dataStart0 || rg.getLastRow() > dataEnd0) {
                continue;
            }
            if (rg.getFirstColumn() != rg.getLastColumn() || !metaMergeColumn(layout, rg.getFirstColumn())) {
                continue;
            }
            if (rg.getLastRow() <= rg.getFirstRow()) {
                continue;
            }
            CellStyle mergedStyle = styleClearingBorders(sheet, rg.getFirstRow(), rg.getFirstColumn(), 0, 2,
                    borderCache);
            for (int r = rg.getFirstRow() + 1; r <= rg.getLastRow(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                Cell slave = row.getCell(rg.getFirstColumn());
                if (slave == null || mergedStyle == null) {
                    continue;
                }
                if (r == rg.getLastRow() && r == dataEnd0) {
                    styleClearingBorders(sheet, r, rg.getFirstColumn(), 2, 0, borderCache);
                } else {
                    slave.setCellStyle(mergedStyle);
                }
            }
        }
    }

    /** 汇总/个人导出：数据区最后一行补粗底边（合并列从属格会清掉底边）。 */
    private static void ensureDetailDataBottomEdge(Sheet sheet, int dataEnd1, int colStart0, int colEndExclusive) {
        if (sheet == null || dataEnd1 <= 0) {
            return;
        }
        int colEnd = Math.min(colEndExclusive, 260);
        Row row = sheet.getRow(dataEnd1 - 1);
        if (row == null) {
            return;
        }
        Workbook wb = sheet.getWorkbook();
        Map<String, CellStyle> cache = new HashMap<>();
        for (int c = colStart0; c < colEnd; c++) {
            Cell cell = row.getCell(c);
            if (cell == null) {
                cell = row.createCell(c);
            }
            int src = cell.getCellStyle() == null ? 0 : cell.getCellStyle().getIndex();
            String key = src + ":botMed";
            CellStyle styled = cache.get(key);
            if (styled == null) {
                XSSFCellStyle neu = (XSSFCellStyle) wb.createCellStyle();
                if (cell.getCellStyle() != null) {
                    neu.cloneStyleFrom(cell.getCellStyle());
                }
                neu.setBorderBottom(BorderStyle.MEDIUM);
                styled = neu;
                cache.put(key, styled);
            }
            cell.setCellStyle(styled);
        }
    }

    /** 投产明细 / 良率周列表头日期格式（当年 yyyy/m/d，次年 m/d）。 */
    static void applyWeekHeaderDateFormats(Sheet sheet, PpSheetLayout layout, int headerRow1, String versionNo) {
        formatDetailWeekDates(sheet, layout, headerRow1, versionNo);
    }

    /** 投产明细第 headerRow1 行周日期：当年 yyyy/m/d，次年 m/d。模版里可能是裸序列号，这里套格式。 */
    private static void formatDetailWeekDates(Sheet sheet, PpSheetLayout layout, int headerRow1, String versionNo) {
        if (sheet == null || layout == null) {
            return;
        }
        Row row = sheet.getRow(headerRow1 - 1);
        if (row == null) {
            return;
        }
        int baseYear = versionNo == null ? java.time.LocalDate.now().getYear()
                : PpVersionPeriodLayout.fromVersion(versionNo).baseYear;
        Workbook wb = sheet.getWorkbook();
        short fullFmt = wb.createDataFormat().getFormat("yyyy/m/d");
        short shortFmt = wb.createDataFormat().getFormat("m/d");
        Map<Short, CellStyle> cache = new HashMap<>();
        int from = layout.itemCol + 1;
        short last = row.getLastCellNum();
        for (int c = from; c < last && c < 260; c++) {
            Cell cell = row.getCell(c);
            if (cell == null || cell.getCellType() != CellType.NUMERIC) {
                continue;
            }
            double v = cell.getNumericCellValue();
            if (v < 20000 || v > 80000) {
                continue;
            }
            java.time.LocalDate d = java.time.LocalDate.of(1899, 12, 30).plusDays((long) v);
            short wantFmt = d.getYear() == baseYear ? fullFmt : shortFmt;
            int idx = cell.getCellStyle() == null ? -1 : cell.getCellStyle().getIndex();
            CellStyle styled = cache.get(wantFmt);
            if (styled == null) {
                XSSFCellStyle neu = (XSSFCellStyle) wb.createCellStyle();
                if (cell.getCellStyle() != null) {
                    neu.cloneStyleFrom(cell.getCellStyle());
                }
                neu.setDataFormat(wantFmt);
                styled = neu;
                cache.put(wantFmt, styled);
            }
            cell.setCellStyle(styled);
        }
    }

    static void applyBetaSheet(Sheet sheet, PpSheetLayout layout, int headerRow1, int dataStart1, int dataEnd1,
                               int lastCol1) {
        if (sheet == null || dataEnd1 < dataStart1) {
            return;
        }
        clearConditionalFormatting(sheet);
        flattenFormulas(sheet, -1, layout == null ? 0 : Math.max(0, layout.itemCol));
        int c1 = Math.max(lastCol1, 1);
        paintByItem(sheet, layout, headerRow1, dataStart1, dataEnd1, 0, c1);
        if (layout != null) {
            outlineProcessCycle(sheet, layout, dataStart1, dataEnd1);
        }
        writeYearTotalFormulas(sheet, headerRow1, dataStart1, dataEnd1);
        applyMetaAutoFilter(sheet, layout, headerRow1 - 1, dataEnd1 - 1);
    }

    static void applyBetaSheet(Sheet sheet, int headerRow1, int dataStart1, int dataEnd1, int lastCol1) {
        applyBetaSheet(sheet, null, headerRow1, dataStart1, dataEnd1, lastCol1);
    }

    static void applyYieldSheet(Sheet sheet, int headerRow1, int dataStart1, int dataEnd1, int lastCol1) {
        applyYieldSheet(sheet, headerRow1, dataStart1, dataEnd1, lastCol1, null, false);
    }

    static void applyYieldSheet(Sheet sheet, int headerRow1, int dataStart1, int dataEnd1, int lastCol1,
                                java.time.LocalDate weekFoldFrom) {
        applyYieldSheet(sheet, headerRow1, dataStart1, dataEnd1, lastCol1, weekFoldFrom, false);
    }

    /** @param personalWeeksOnly 个人导出：不含月/年 Total 列（仅周列 + AVG）。 */
    static void applyYieldSheet(Sheet sheet, int headerRow1, int dataStart1, int dataEnd1, int lastCol1,
                                java.time.LocalDate weekFoldFrom, boolean personalWeeksOnly) {
        if (sheet == null || dataEnd1 < dataStart1) {
            return;
        }
        clearConditionalFormatting(sheet);
        expandFully(sheet);
        int avgCol0 = findHeaderCol(sheet, headerRow1, "AVG");
        flattenFormulas(sheet, avgCol0);
        int c1 = Math.max(lastCol1, 1);
        if (PpPlanSheetRows.hasLegacyMonthBandRow(headerRow1)) {
            formatYieldMonthSerials(sheet);
            mergeYieldMonthBands(sheet, headerRow1);
        }
        paintFlat(sheet, headerRow1, 1, dataEnd1, 0, c1);
        writeYieldAvgFormulas(sheet, headerRow1, dataStart1, dataEnd1, personalWeeksOnly ? c1 - 1 : -1);
        applyYieldPercentFormat(sheet, headerRow1, dataStart1, dataEnd1, avgCol0);
        if (!personalWeeksOnly && PpPlanSheetRows.hasLegacyMonthBandRow(headerRow1)) {
            finishYieldMonthBandStyle(sheet);
        }
        widenNarrowColumns(sheet, c1);
        relaxRowHeights(sheet, headerRow1, dataEnd1);
        if (PpPlanSheetRows.hasLegacyMonthBandRow(headerRow1)) {
            ensureMerge(sheet, 0, 1, 4, 13);
        }
        ensureDetailDataBottomEdge(sheet, dataEnd1, 0, c1);
        applyYieldAutoFilter(sheet, headerRow1, dataEnd1 - 1);
        if (personalWeeksOnly) {
            int keepCol0 = avgCol0 >= 0 ? avgCol0 : findHeaderCol(sheet, headerRow1, "Item");
            scrubPersonalNonWeekColumns(sheet, headerRow1, dataStart1, dataEnd1, keepCol0);
            // 页面良率一格一值、没有合并：清掉数据区残留的横向合并（如 BH2:BK2 月份带）。
            for (int i = sheet.getNumMergedRegions() - 1; i >= 0; i--) {
                org.apache.poi.ss.util.CellRangeAddress rg = sheet.getMergedRegion(i);
                if (rg == null) {
                    continue;
                }
                if (rg.getFirstRow() >= dataStart1 - 1 && rg.getFirstColumn() != rg.getLastColumn()) {
                    sheet.removeMergedRegion(i);
                }
            }
        }
        // 周列折叠只在 PpExportWeekOutline（写出后的 XML）做一次，避免和 POI groupColumn 叠成乱大纲。
    }

    /**
     * 个人明细：周列直接写页面算好的值（保证与页面一致），月/年 Total 按周列范围确定性求和。
     * 不再用表头文字猜月/年列，避免公式写到周列里。
     */
    static void writePersonalWeekAndRollups(Sheet sheet, int headerRow1, int dataStart1, int dataEnd1,
                                            java.util.List<Integer> weekCols, int rollupStart0,
                                            java.util.Map<Integer, java.util.Map<Integer, String>> valuesByExcelRow) {
        if (sheet == null || weekCols == null || weekCols.isEmpty() || dataEnd1 < dataStart1) {
            return;
        }
        for (int r = dataStart1; r <= dataEnd1; r++) {
            Row row = sheet.getRow(r - 1);
            if (row == null) {
                row = sheet.createRow(r - 1);
            }
            java.util.Map<Integer, String> cells = valuesByExcelRow.get(r);
            for (int col1 : weekCols) {
                Cell cell = row.getCell(col1 - 1);
                if (cell == null) {
                    cell = row.createCell(col1 - 1);
                }
                String v = cells == null ? null : cells.get(col1);
                // 有值优先：已有数值/文本就保留，不被后写的公式或联动值覆盖（与页面一致）。
                if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.FORMULA) {
                    continue;
                }
                if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC) {
                    continue;
                }
                if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.STRING
                        && !cell.getStringCellValue().trim().isEmpty()) {
                    continue;
                }
                if (v == null || v.trim().isEmpty() || "-".equals(v.trim())) {
                    cell.setBlank();
                    continue;
                }
                try {
                    cell.setCellValue(Double.parseDouble(v.trim().replace(",", "")));
                } catch (NumberFormatException ex) {
                    cell.setCellValue(v.trim());
                }
            }
            if (rollupStart0 < 0) {
                continue;
            }
            // 周列之前的「2026 Total」（L 列）：当年全部周列求和
            int prefixTotalCol0 = findYearTotalBeforeWeeks(sheet, headerRow1);
            int baseCount0 = weekCols.size() > 48 ? weekCols.size() - 48 : weekCols.size();
            if (prefixTotalCol0 >= 0 && baseCount0 > 0) {
                setSumFormula(row, prefixTotalCol0, weekCols.subList(0, baseCount0), r);
                // 补缓存值：当年周列之和，打开即见数
                double sum = 0;
                boolean any = false;
                for (int i = 0; i < baseCount0; i++) {
                    Cell wc = row.getCell(weekCols.get(i) - 1);
                    if (wc == null) {
                        continue;
                    }
                    try {
                        if (wc.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC) {
                            sum += wc.getNumericCellValue();
                            any = true;
                        } else if (wc.getCellType() == org.apache.poi.ss.usermodel.CellType.FORMULA
                                && wc.getCachedFormulaResultType()
                                == org.apache.poi.ss.usermodel.CellType.NUMERIC) {
                            sum += wc.getNumericCellValue();
                            any = true;
                        }
                    } catch (RuntimeException ignored) {
                        // 跳过异常格
                    }
                }
                Cell totalCell = row.getCell(prefixTotalCol0);
                if (any && totalCell instanceof org.apache.poi.xssf.usermodel.XSSFCell) {
                    try {
                        ((org.apache.poi.xssf.usermodel.XSSFCell) totalCell).getCTCell()
                                .setV(String.valueOf(sum));
                    } catch (RuntimeException ignored) {
                        // 缓存失败不影响公式
                    }
                }
            }
            // 前 48 周为当年，其后为次年；月 = 每 4 周，年 Total = 12 个月之和
            int baseCount = baseCount0;
            for (int m = 0; m < 12; m++) {
                int from = m * 4;
                if (from >= baseCount) {
                    break;
                }
                int to = Math.min(from + 4, baseCount);
                setSumFormula(row, rollupStart0 + m, weekCols.subList(from, to), r);
                int from2 = 48 + m * 4;
                if (from2 + 4 <= weekCols.size()) {
                    setSumFormula(row, rollupStart0 + 13 + m, weekCols.subList(from2, from2 + 4), r);
                }
            }
            setSumFormula(row, rollupStart0 + 12, weekCols.subList(0, baseCount), r);
            if (weekCols.size() > 48) {
                setSumFormula(row, rollupStart0 + 25, weekCols.subList(48, weekCols.size()), r);
            }
        }
    }

    /** 周列之前的年 Total 列（如 L 列的「2026 Total」，0-based）；没有返回 -1。 */
    static int findYearTotalBeforeWeeks(Sheet sheet, int headerRow1) {
        Row header = sheet.getRow(headerRow1 - 1);
        if (header == null) {
            return -1;
        }
        int limit = Math.min(header.getLastCellNum(), 40);
        for (int c = 0; c < limit; c++) {
            String label = cellText(header, c).trim();
            if (label.toLowerCase(Locale.ROOT).contains("total")) {
                return c;
            }
        }
        return -1;
    }

    private static void setSumFormula(Row row, int col0, java.util.List<Integer> sumCols1, int row1) {
        if (sumCols1 == null || sumCols1.isEmpty()) {
            return;
        }
        Cell cell = row.getCell(col0);
        if (cell == null) {
            cell = row.createCell(col0);
        }
        String a = org.apache.poi.ss.util.CellReference.convertNumToColString(sumCols1.get(0) - 1);
        String b = org.apache.poi.ss.util.CellReference
                .convertNumToColString(sumCols1.get(sumCols1.size() - 1) - 1);
        cell.setCellFormula("SUM(" + a + row1 + ":" + b + row1 + ")");
    }

    /**
     * AVG = 全部周列算术平均（公式，提交导入跳过公式格）。汇总/个人导出统一写盘，不沿用模版范围。
     *
     * @param lastWeekCol0Cap 个人导出时截到最后一周（0-based）；&lt;0 表示表头识别到的全部周列。
     */
    static void writeYieldAvgFormulas(Sheet sheet, int headerRow1, int dataStart1, int dataEnd1, int lastWeekCol0Cap) {
        if (sheet == null || dataEnd1 < dataStart1) {
            return;
        }
        int avgCol0 = findHeaderCol(sheet, headerRow1, "AVG");
        if (avgCol0 < 0) {
            return;
        }
        int firstWeek0 = weekStartCol0(sheet, headerRow1);
        int lastWeek0 = lastWeekHeaderCol0(sheet, headerRow1);
        if (lastWeekCol0Cap >= 0) {
            lastWeek0 = Math.min(lastWeek0, lastWeekCol0Cap);
        }
        if (lastWeek0 < firstWeek0) {
            return;
        }
        String colA = org.apache.poi.ss.util.CellReference.convertNumToColString(firstWeek0);
        String colB = org.apache.poi.ss.util.CellReference.convertNumToColString(lastWeek0);
        for (int r = dataStart1; r <= dataEnd1; r++) {
            Row row = sheet.getRow(r - 1);
            if (row == null) {
                row = sheet.createRow(r - 1);
            }
            Cell cell = row.getCell(avgCol0);
            if (cell == null) {
                cell = row.createCell(avgCol0);
            }
            cell.setCellFormula("IFERROR(AVERAGE(" + colA + r + ":" + colB + r + "),\"\")");
        }
    }

    /** 去掉良率第 2 行里残留的 1～9 序号。月份带上的日期序列改回日期格式，避免显示成 46266。 */
    static void scrubYieldRow2IndexCells(Sheet sheet, int fromCol0) {
        if (!PpPlanSheetRows.hasLegacyMonthBandRow(PpPlanSheetRows.HEADER_ROW_1)) {
            return;
        }
        formatYieldMonthSerials(sheet);
        Row row = sheet.getRow(1);
        if (row == null) {
            return;
        }
        short last = row.getLastCellNum();
        for (int c = Math.max(0, fromCol0); c < last; c++) {
            Cell cell = row.getCell(c);
            if (cell == null || cell.getCellType() != CellType.STRING) {
                continue;
            }
            String t = cell.getStringCellValue() == null ? "" : cell.getStringCellValue().trim();
            if (t.matches("[1-9]")) {
                cell.setBlank();
            }
        }
    }

    private static void formatYieldMonthSerials(Sheet sheet) {
        Row row = sheet.getRow(1);
        if (row == null) {
            return;
        }
        Workbook wb = sheet.getWorkbook();
        short dateFmt = wb.createDataFormat().getFormat("yyyy/m/d");
        Map<Integer, CellStyle> cache = new HashMap<>();
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            Cell cell = row.getCell(c);
            if (cell == null || cell.getCellType() != CellType.NUMERIC) {
                continue;
            }
            double v = cell.getNumericCellValue();
            if (v < 20000 || v > 80000) {
                continue;
            }
            int idx = cell.getCellStyle() == null ? -1 : cell.getCellStyle().getIndex();
            CellStyle styled = cache.get(idx);
            if (styled == null) {
                XSSFCellStyle neu = (XSSFCellStyle) wb.createCellStyle();
                if (cell.getCellStyle() != null) {
                    neu.cloneStyleFrom(cell.getCellStyle());
                }
                neu.setDataFormat(dateFmt);
                thinBorder(neu);
                styled = neu;
                cache.put(idx, styled);
            }
            cell.setCellStyle(styled);
            int width = sheet.getColumnWidth(c);
            if (width < 12 * 256) {
                sheet.setColumnWidth(c, 12 * 256);
            }
        }
    }

    /** 取消行/列分组与隐藏，打开时不要停在折叠状态。 */
    static void expandFully(Sheet sheet) {
        if (!(sheet instanceof XSSFSheet)) {
            return;
        }
        XSSFSheet xs = (XSSFSheet) sheet;
        CTWorksheet ct = xs.getCTWorksheet();
        int first = sheet.getFirstRowNum();
        int last = sheet.getLastRowNum();
        for (int r = first; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (!(row instanceof XSSFRow)) {
                continue;
            }
            row.setZeroHeight(false);
            CTRow ctr = ((XSSFRow) row).getCTRow();
            if (ctr.isSetHidden()) {
                ctr.unsetHidden();
            }
            if (ctr.isSetCollapsed()) {
                ctr.unsetCollapsed();
            }
            if (ctr.isSetOutlineLevel()) {
                ctr.unsetOutlineLevel();
            }
        }
        if (ct.sizeOfColsArray() > 0) {
            for (CTCols cols : ct.getColsList()) {
                for (CTCol col : cols.getColList()) {
                    if (col.isSetOutlineLevel()) {
                        col.setOutlineLevel((short) 0);
                    }
                    if (col.isSetHidden()) {
                        col.setHidden(false);
                    }
                    if (col.isSetCollapsed()) {
                        col.setCollapsed(false);
                    }
                }
            }
        }
        if (ct.isSetSheetPr() && ct.getSheetPr().isSetOutlinePr()) {
            ct.getSheetPr().unsetOutlinePr();
        }
        if (ct.isSetAutoFilter()) {
            org.openxmlformats.schemas.spreadsheetml.x2006.main.CTAutoFilter filter = ct.getAutoFilter();
            while (filter.sizeOfFilterColumnArray() > 0) {
                filter.removeFilterColumn(0);
            }
        }
    }

    private static void widenNarrowColumns(Sheet sheet, int lastCol1) {
        int end = Math.min(lastCol1, 220);
        for (int c = 0; c < end; c++) {
            int width = sheet.getColumnWidth(c);
            if (width > 0 && width < 9 * 256) {
                sheet.setColumnWidth(c, 11 * 256);
            }
        }
    }

    private static void relaxRowHeights(Sheet sheet, int headerRow1, int dataEnd1) {
        for (int r = 1; r <= Math.min(headerRow1, 3); r++) {
            Row row = sheet.getRow(r - 1);
            if (row != null && row.getHeightInPoints() < 18f) {
                row.setHeightInPoints(20f);
            }
        }
        int end = Math.min(dataEnd1, headerRow1 + 4000);
        for (int r = headerRow1 + 1; r <= end; r++) {
            Row row = sheet.getRow(r - 1);
            if (row != null && row.getHeightInPoints() > 0 && row.getHeightInPoints() < 14f) {
                row.setHeightInPoints(16f);
            }
        }
    }

    private static void paintByItem(Sheet sheet, PpSheetLayout layout, int headerRow1, int dataStart1, int dataEnd1,
                                    int colStart0, int colEndExclusive) {
        Workbook wb = sheet.getWorkbook();
        Map<String, CellStyle> cache = new HashMap<>();
        short intQtyFmt = wb.createDataFormat().getFormat(QTY_INTEGER_DISPLAY_FORMAT);
        int itemCol0 = layout == null ? findHeaderCol(sheet, headerRow1, "Item") : layout.itemCol;
        int periodStart0 = layout != null ? layout.itemCol + 1 : (itemCol0 >= 0 ? itemCol0 + 1 : colStart0);
        int colEnd = Math.min(colEndExclusive, 260);
        int rollupStart0 = detailRollupStartCol0(sheet, headerRow1);
        int rollupEnd0 = detailRollupEndCol0(sheet, headerRow1);
        int rollupNextStart0 = rollupStart0 >= 0 ? rollupStart0 + 13 : -1;
        for (int r = 1; r <= dataEnd1; r++) {
            Row row = sheet.getRow(r - 1);
            if (row == null) {
                row = sheet.createRow(r - 1);
            }
            if (r < headerRow1) {
                continue;
            }
            boolean header = r == headerRow1;
            if (!header && r < dataStart1) {
                continue;
            }
            String itemBand = itemKey(cellText(row, itemCol0));
            Color itemColor = itemFill(cellText(row, itemCol0));
            for (int c = colStart0; c < colEnd; c++) {
                Cell cell = row.getCell(c);
                if (cell == null) {
                    if (!header && !(r >= dataStart1 && c >= periodStart0)) {
                        continue;
                    }
                    cell = row.createCell(c);
                }
                boolean tintRow = !header && itemCol0 >= 0 && c >= itemCol0;
                Color fill = header ? HEADER_FILL : (tintRow ? itemColor : PLAIN_FILL);
                if (header && rollupStart0 >= 0 && c >= rollupStart0 && c <= rollupEnd0) {
                    fill = c >= rollupNextStart0 ? ROLLUP_NEXT_YEAR_HEADER_FILL : ROLLUP_BASE_YEAR_HEADER_FILL;
                }
                String band = header ? "H" : (tintRow ? itemBand : "W");
                short fmt = cell.getCellStyle() == null ? 0 : cell.getCellStyle().getDataFormat();
                boolean qtyCell = !header && r >= dataStart1 && c >= periodStart0;
                if (qtyCell) {
                    fmt = intQtyFmt;
                    if (cell.getCellType() == CellType.NUMERIC
                            && org.apache.poi.ss.usermodel.DateUtil.isCellDateFormatted(cell)) {
                        cell.setCellValue(cell.getNumericCellValue());
                    }
                } else if (!header && isDateFormat(wb, fmt)) {
                    fmt = intQtyFmt;
                }
                String fillTag = fill.getRed() + "," + fill.getGreen() + "," + fill.getBlue();
                String key = band + ":" + (header ? "B" : "N") + ":" + fillTag + ":" + fmt;
                CellStyle styled = cache.get(key);
                if (styled == null) {
                    styled = filledStyle(wb, fill, fmt, header);
                    cache.put(key, styled);
                }
                cell.setCellStyle(styled);
            }
        }
    }

    /**
     * 个人填写：可编辑周列用四边细线网格，不用汇总导出的组框（避免只显示「圆圈」式外框）。
     */
    private static void applyPersonalWeekCellGrid(Sheet sheet, PpSheetLayout layout, int headerRow1, int dataStart1,
                                                  int dataEnd1) {
        if (sheet == null || layout == null || dataEnd1 < dataStart1) {
            return;
        }
        java.time.LocalDate openFrom = PpWeekWindow.editableFrom(PpWeekWindow.today());
        Row header = sheet.getRow(headerRow1 - 1);
        if (header == null) {
            return;
        }
        Workbook wb = sheet.getWorkbook();
        Map<Integer, CellStyle> cache = new HashMap<>();
        int weekStart0 = layout.itemCol + 1;
        short last = header.getLastCellNum();
        for (int r = dataStart1; r <= dataEnd1; r++) {
            Row row = sheet.getRow(r - 1);
            if (row == null) {
                continue;
            }
            for (int c = weekStart0; c < last && c < 260; c++) {
                java.time.LocalDate d = weekDateOf(header.getCell(c), c + 1);
                if (d == null || d.isBefore(openFrom)) {
                    continue;
                }
                Cell cell = row.getCell(c);
                if (cell == null) {
                    continue;
                }
                int src = cell.getCellStyle() == null ? -1 : cell.getCellStyle().getIndex();
                CellStyle styled = cache.get(src);
                if (styled == null) {
                    XSSFCellStyle neu = (XSSFCellStyle) wb.createCellStyle();
                    if (cell.getCellStyle() != null) {
                        neu.cloneStyleFrom(cell.getCellStyle());
                    }
                    thinBorder(neu);
                    styled = neu;
                    cache.put(src, styled);
                }
                cell.setCellStyle(styled);
            }
        }
    }

    /** 同一项目+线别+制程为一组：四边加粗。制程周期列去掉组内横线，只留外框。 */
    private static void frameGroups(Sheet sheet, PpSheetLayout layout, int dataStart1, int dataEnd1,
                                    int colStart0, int colEndExclusive) {
        if (layout == null) {
            return;
        }
        Workbook wb = sheet.getWorkbook();
        Map<String, CellStyle> cache = new HashMap<>();
        int colEnd = Math.min(colEndExclusive, 260);
        int row = dataStart1;
        while (row <= dataEnd1) {
            String key = cycleBoxKey(sheet, layout, row, dataStart1);
            int end = row;
            if (!key.isEmpty()) {
                while (end < dataEnd1 && key.equals(cycleBoxKey(sheet, layout, end + 1, dataStart1))) {
                    end++;
                }
            }
            paintGroupFrame(sheet, wb, cache, layout, row, Math.max(end, row), colStart0, colEnd);
            row = end + 1;
        }
    }

    private static void paintGroupFrame(Sheet sheet, Workbook wb, Map<String, CellStyle> cache, PpSheetLayout layout,
                                        int rowStart1, int rowEnd1, int colStart0, int colEnd) {
        int cycleCol = layout.processSubCol;
        for (int r = rowStart1; r <= rowEnd1; r++) {
            Row row = sheet.getRow(r - 1);
            if (row == null) {
                continue;
            }
            for (int c = colStart0; c < colEnd; c++) {
                boolean edgeTop = r == rowStart1;
                boolean edgeBottom = r == rowEnd1;
                boolean edgeLeft = c == colStart0;
                boolean edgeRight = c == colEnd - 1;
                boolean cycle = c == cycleCol;
                boolean metaCol = metaMergeColumn(layout, c);
                if (!edgeTop && !edgeBottom && !edgeLeft && !edgeRight && !cycle && !metaCol) {
                    continue;
                }
                Cell cell = row.getCell(c);
                if (cell == null) {
                    cell = row.createCell(c);
                }
                boolean noInnerH = cycle || metaCol;
                BorderStyle top = edgeTop ? BorderStyle.MEDIUM : (noInnerH ? BorderStyle.NONE : BorderStyle.THIN);
                BorderStyle bottom = edgeBottom ? BorderStyle.MEDIUM : (noInnerH ? BorderStyle.NONE : BorderStyle.THIN);
                BorderStyle left = edgeLeft ? BorderStyle.MEDIUM : BorderStyle.THIN;
                BorderStyle right = edgeRight ? BorderStyle.MEDIUM : BorderStyle.THIN;
                int src = cell.getCellStyle() == null ? 0 : cell.getCellStyle().getIndex();
                String key = src + ":" + top + bottom + left + right;
                CellStyle styled = cache.get(key);
                if (styled == null) {
                    XSSFCellStyle neu = (XSSFCellStyle) wb.createCellStyle();
                    if (cell.getCellStyle() != null) {
                        neu.cloneStyleFrom(cell.getCellStyle());
                    }
                    neu.setBorderTop(top);
                    neu.setBorderBottom(bottom);
                    neu.setBorderLeft(left);
                    neu.setBorderRight(right);
                    styled = neu;
                    cache.put(key, styled);
                }
                cell.setCellStyle(styled);
            }
        }
    }

    private static boolean metaMergeColumn(PpSheetLayout layout, int col0) {
        return col0 >= layout.metaMergeColStart0() && col0 <= layout.metaMergeColEnd0();
    }

    /** clearMask：1=top 2=bottom 4=left 8=right → BorderStyle.NONE */
    private static CellStyle styleClearingBorders(Sheet sheet, int row0, int col0, int setMask, int clearMask,
                                                  Map<String, CellStyle> cache) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            return null;
        }
        Cell cell = row.getCell(col0);
        if (cell == null) {
            return null;
        }
        int src = cell.getCellStyle() == null ? -1 : cell.getCellStyle().getIndex();
        String key = src + ":" + setMask + ":" + clearMask;
        CellStyle styled = cache.get(key);
        if (styled != null) {
            cell.setCellStyle(styled);
            return styled;
        }
        Workbook wb = sheet.getWorkbook();
        XSSFCellStyle neu = (XSSFCellStyle) wb.createCellStyle();
        if (cell.getCellStyle() != null) {
            neu.cloneStyleFrom(cell.getCellStyle());
        }
        applyBorderMask(neu, setMask, clearMask);
        cache.put(key, neu);
        cell.setCellStyle(neu);
        return neu;
    }

    private static void applyBorderMask(XSSFCellStyle style, int setMask, int clearMask) {
        if ((clearMask & 1) != 0) {
            style.setBorderTop(BorderStyle.NONE);
        } else if ((setMask & 1) != 0) {
            style.setBorderTop(BorderStyle.THIN);
        }
        if ((clearMask & 2) != 0) {
            style.setBorderBottom(BorderStyle.NONE);
        } else if ((setMask & 2) != 0) {
            style.setBorderBottom(BorderStyle.THIN);
        }
        if ((clearMask & 4) != 0) {
            style.setBorderLeft(BorderStyle.NONE);
        } else if ((setMask & 4) != 0) {
            style.setBorderLeft(BorderStyle.THIN);
        }
        if ((clearMask & 8) != 0) {
            style.setBorderRight(BorderStyle.NONE);
        } else if ((setMask & 8) != 0) {
            style.setBorderRight(BorderStyle.THIN);
        }
    }

    /** 制程周期不合并：同一制程块只留外框，去掉中间横线。 */
    private static void outlineProcessCycle(Sheet sheet, PpSheetLayout layout, int dataStart1, int dataEnd1) {
        int col = layout.processSubCol;
        if (col < 0) {
            return;
        }
        int row = dataStart1;
        while (row <= dataEnd1) {
            String key = cycleBoxKey(sheet, layout, row);
            int end = row;
            while (end < dataEnd1 && !key.isEmpty() && key.equals(cycleBoxKey(sheet, layout, end + 1))) {
                end++;
            }
            if (!key.isEmpty() && end > row) {
                boxColumn(sheet, row, end, col);
            }
            row = end + 1;
        }
    }

    private static String cycleBoxKey(Sheet sheet, PpSheetLayout layout, int row1) {
        return cycleBoxKey(sheet, layout, row1, 1);
    }

    /** 合并后项目名、制程只写在首行，往上找到最近的非空值再分组。 */
    private static String cycleBoxKey(Sheet sheet, PpSheetLayout layout, int row1, int dataStart1) {
        String project = carriedText(sheet, layout.projectNameCol, row1, dataStart1);
        String process = carriedText(sheet, layout.processStageCol, row1, dataStart1);
        if (project.isEmpty() || process.isEmpty()) {
            return "";
        }
        return project + '\u0001' + carriedText(sheet, layout.projectCodeCol, row1, dataStart1) + '\u0001'
                + carriedText(sheet, layout.lineTypeCol, row1, dataStart1) + '\u0001' + process
                + '\u0001' + carriedText(sheet, layout.batchQtyCol, row1, dataStart1);
    }

    private static String carriedText(Sheet sheet, int col0, int row1, int dataStart1) {
        if (col0 < 0) {
            return "";
        }
        int from = Math.max(1, dataStart1);
        for (int r = row1; r >= from; r--) {
            String text = cellText(sheet.getRow(r - 1), col0);
            if (!text.isEmpty()) {
                return text;
            }
        }
        return "";
    }

    private static void boxColumn(Sheet sheet, int rowStart1, int rowEnd1, int col0) {
        Workbook wb = sheet.getWorkbook();
        Map<String, CellStyle> cache = new HashMap<>();
        for (int r = rowStart1; r <= rowEnd1; r++) {
            Row row = sheet.getRow(r - 1);
            if (row == null) {
                row = sheet.createRow(r - 1);
            }
            Cell cell = row.getCell(col0);
            if (cell == null) {
                cell = row.createCell(col0);
            }
            int src = cell.getCellStyle() == null ? -1 : cell.getCellStyle().getIndex();
            char band;
            if (rowStart1 == rowEnd1) {
                band = 'S';
            } else if (r == rowStart1) {
                band = 'T';
            } else if (r == rowEnd1) {
                band = 'B';
            } else {
                band = 'M';
            }
            String key = src + ":box:" + band;
            CellStyle style = cache.get(key);
            if (style == null) {
                XSSFCellStyle neu = (XSSFCellStyle) wb.createCellStyle();
                if (cell.getCellStyle() != null) {
                    neu.cloneStyleFrom(cell.getCellStyle());
                }
                neu.setBorderLeft(BorderStyle.THIN);
                neu.setBorderRight(BorderStyle.THIN);
                neu.setBorderTop(band == 'T' || band == 'S' ? BorderStyle.THIN : BorderStyle.NONE);
                neu.setBorderBottom(band == 'B' || band == 'S' ? BorderStyle.THIN : BorderStyle.NONE);
                style = neu;
                cache.put(key, style);
            }
            cell.setCellStyle(style);
        }
    }

    /** 合并块（优先级等）补上四边框线，避免合并后中间行看起来没有格子。 */
    private static void reinforceMergedBorders(Sheet sheet) {
        int n = sheet.getNumMergedRegions();
        for (int i = 0; i < n; i++) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region == null || region.getNumberOfCells() <= 1) {
                continue;
            }
            RegionUtil.setBorderTop(BorderStyle.THIN, region, sheet);
            RegionUtil.setBorderBottom(BorderStyle.THIN, region, sheet);
            RegionUtil.setBorderLeft(BorderStyle.THIN, region, sheet);
            RegionUtil.setBorderRight(BorderStyle.THIN, region, sheet);
        }
    }

    private static String itemKey(String item) {
        String t = item == null ? "" : item.trim().toLowerCase();
        if (t.contains("plan") && t.contains("input")) {
            return "PI";
        }
        if (t.contains("real") && t.contains("input")) {
            return "RI";
        }
        if (t.contains("plan") && t.contains("output")) {
            return "PO";
        }
        if (t.contains("real") && t.contains("output")) {
            return "RO";
        }
        return "OT";
    }

    private static Color itemFill(String item) {
        switch (itemKey(item)) {
            case "PI":
                return PLAN_INPUT;
            case "RI":
                return REAL_INPUT;
            case "PO":
                return PLAN_OUTPUT;
            case "RO":
                return REAL_OUTPUT;
            default:
                return OTHER_ITEM;
        }
    }

    private static final Pattern EN_MONTH = Pattern.compile(
            "^(jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)-(\\d{2}|\\d{4})$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern BARE_MONTH = Pattern.compile("^([1-9]|1[0-2])$");
    private static final String[] EN_MONTHS = {
            "jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"
    };

    /**
     * 年度合计、月份列都写成 SUM。
     * 当年 Total（如 2026Total）= 该年全部周列；次年 Total = 各 Jan-27… 月列再汇总（不再直接加周列）。
     * Jan-27 = 该月周列；1～12 月只加第 2 行月份号相同的周；字段1 = 7～12 月周列。
     */
    static void writeYearTotalFormulas(Sheet sheet, int headerRow1, int dataStart1, int dataEnd1) {
        writeYearTotalFormulas(sheet, headerRow1, dataStart1, dataEnd1, null);
    }

    static void writeYearTotalFormulas(Sheet sheet, int headerRow1, int dataStart1, int dataEnd1, String versionNo) {
        Row header = sheet.getRow(headerRow1 - 1);
        if (header == null) {
            return;
        }
        // 明细表周日期在第 1 行，第 3 行常为占位 0；读周列时回落第 1 行，勿把右侧月汇总列当日列。
        Row dateBand = headerRow1 > 2 ? sheet.getRow(0) : null;
        Row helper = headerRow1 > 1 ? sheet.getRow(headerRow1 - 2) : null;
        int last = Math.min(Math.max(header.getLastCellNum(), 120), 280);
        if (dateBand != null) {
            last = Math.max(last, Math.min(dateBand.getLastCellNum(), 280));
        }
        List<WeekHead> weeks = new ArrayList<>();
        for (int c = 0; c < last; c++) {
            if (cellText(header, c).toLowerCase(Locale.ROOT).contains("total")) {
                continue;
            }
            java.time.LocalDate date = resolveWeekAnchorDate(header, dateBand, c, headerRow1);
            if (date == null) {
                continue;
            }
            boolean grouped = weekColumnGrouped(headerRow1, helper, dateBand, c, date);
            if (headerRow1 > 1 && !grouped && date.getDayOfMonth() == 1) {
                continue;
            }
            weeks.add(new WeekHead(c, date, bareMonthKey(helper == null ? null : helper.getCell(c))));
        }
        int lastWeekCol0 = -1;
        for (WeekHead w : weeks) {
            lastWeekCol0 = Math.max(lastWeekCol0, w.col0);
        }
        List<int[]> yearTotals = new ArrayList<>();
        java.util.Set<Integer> yearTotalCols = new java.util.HashSet<>();
        List<int[]> monthTargets = new ArrayList<>();
        java.util.Map<Integer, java.util.List<Integer>> monthColsByYear = new java.util.LinkedHashMap<>();
        collectYearTotalColumns(header, yearTotals, yearTotalCols, last);
        if (dateBand != null) {
            collectYearTotalColumns(dateBand, yearTotals, yearTotalCols, last);
        }
        int rollupEnd0 = detailRollupEndCol0(sheet, headerRow1);
        for (int c = 0; c < last; c++) {
            if (rollupEnd0 >= 0 && c > rollupEnd0) {
                continue;
            }
            String label = cellText(header, c);
            if (label.toLowerCase(Locale.ROOT).contains("total")) {
                continue;
            }
            java.time.LocalDate date = headerDate(header.getCell(c));
            if (date == null && dateBand != null) {
                date = weekDateOf(dateBand.getCell(c), c + 1);
            }
            boolean grouped = weekColumnGrouped(headerRow1, helper, dateBand, c, date);
            if (lastWeekCol0 >= 0 && c > lastWeekCol0) {
                int[] enRollup = enYearMonth(label);
                if (enRollup != null) {
                    monthTargets.add(new int[] { c, 1, enRollup[0], enRollup[1], 0 });
                    monthColsByYear.computeIfAbsent(enRollup[0], k -> new ArrayList<>()).add(c);
                }
                continue;
            }
            // 1/1、2/1… 是计划周锚点列，PI/RI 手填/库值，不能写月 SUM（月汇总只在右侧 JAN-yy 列）
            int[] en = enYearMonth(label);
            if (en != null && (date == null || !grouped)) {
                monthTargets.add(new int[] { c, 1, en[0], en[1], 0 });
                monthColsByYear.computeIfAbsent(en[0], k -> new ArrayList<>()).add(c);
                continue;
            }
            Integer bare = bareMonthKey(header.getCell(c));
            if (bare == null) {
                Matcher m = BARE_MONTH.matcher(label);
                if (m.matches() && date == null) {
                    bare = Integer.parseInt(m.group(1));
                }
            }
            if (bare != null && date == null) {
                monthTargets.add(new int[] { c, 2, 0, 0, bare });
            }
        }
        for (int[] t : monthTargets) {
            applySumFormula(sheet, weeks, t, dataStart1, dataEnd1);
        }
        // 先写 rollup 月列，再写年/TOTAL（优先引用月列）
        writeDetailRollupMonthSums(sheet, headerRow1, header, weeks, dataStart1, dataEnd1, versionNo);
        for (int[] t : yearTotals) {
            // 有月汇总列时年/TOTAL 只加月列（DI4:DT4），不再对几十个周列重算
            List<Integer> sumCols = new ArrayList<>(monthColsByYear.getOrDefault(t[2], List.of()));
            if (sumCols.isEmpty()) {
                sumCols = weekCols(weeks, t);
            }
            sumCols.removeIf(c -> c == t[0]);
            if (sumCols.isEmpty()) {
                continue;
            }
            writeSumRows(sheet, t[0], sumCols, dataStart1, dataEnd1);
        }
    }

    /**
     * rollup 区：月列 = SUM(该月周列)；年 Total = SUM(当年 12 个月列)，不再二次扫周列。
     */
    private static void writeDetailRollupMonthSums(Sheet sheet, int headerRow1, Row header, List<WeekHead> weeks,
                                                   int dataStart1, int dataEnd1, String versionNo) {
        int rollupStart = detailRollupStartCol0(sheet, headerRow1);
        if (rollupStart < 0) {
            return;
        }
        int baseYear = versionNo == null || versionNo.isBlank()
                ? PpWeekWindow.today().getYear()
                : PpVersionPeriodLayout.fromVersion(versionNo).baseYear;
        int nextYear = baseYear + 1;
        List<WeekHead> anchors = weekAnchorColumns(sheet, headerRow1, header, weeks);
        writeRollupMonthBlock(sheet, header, rollupStart, rollupStart + 11, baseYear, anchors, dataStart1, dataEnd1);
        writeRollupYearFromMonths(sheet, rollupStart + 12, rollupStart, rollupStart + 11, dataStart1, dataEnd1);
        writeRollupMonthBlock(sheet, header, rollupStart + 13, rollupStart + 24, nextYear, anchors, dataStart1,
                dataEnd1);
        writeRollupYearFromMonths(sheet, rollupStart + 25, rollupStart + 13, rollupStart + 24, dataStart1, dataEnd1);
    }

    /** 年 Total / TOTAL：直接 SUM(Jan:Dec) 月列。 */
    private static void writeRollupYearFromMonths(Sheet sheet, int yearCol0, int monthFrom0, int monthTo0,
                                                  int dataStart1, int dataEnd1) {
        if (monthTo0 < monthFrom0) {
            return;
        }
        List<Integer> months = new ArrayList<>(monthTo0 - monthFrom0 + 1);
        for (int c = monthFrom0; c <= monthTo0; c++) {
            months.add(c);
        }
        writeSumRows(sheet, yearCol0, months, dataStart1, dataEnd1);
    }

    private static List<WeekHead> weekAnchorColumns(Sheet sheet, int headerRow1, Row header, List<WeekHead> weeks) {
        List<WeekHead> anchors = new ArrayList<>();
        int last = Math.min(header.getLastCellNum(), 280);
        Row dateBand = headerRow1 > 2 ? sheet.getRow(0) : null;
        if (dateBand != null) {
            last = Math.max(last, Math.min(dateBand.getLastCellNum(), 280));
        }
        for (int c = 0; c < last; c++) {
            java.time.LocalDate date = resolveWeekAnchorDate(header, dateBand, c, headerRow1);
            if (date != null) {
                anchors.add(new WeekHead(c, date, null));
            }
        }
        if (anchors.isEmpty()) {
            anchors.addAll(weeks);
        }
        return anchors;
    }

    private static void writeRollupMonthBlock(Sheet sheet, Row header, int fromCol0, int toCol0, int bandYear,
                                              List<WeekHead> anchors, int dataStart1, int dataEnd1) {
        if (header == null) {
            return;
        }
        for (int c = fromCol0; c <= toCol0 && c < 280; c++) {
            String label = cellText(header, c).trim();
            Integer month = monthNumber(label);
            int[] en = enYearMonth(label);
            if (month == null && en != null) {
                month = en[1];
            }
            if (month == null) {
                continue;
            }
            List<Integer> cols = new ArrayList<>();
            for (WeekHead w : anchors) {
                if (w.date.getYear() == bandYear && w.date.getMonthValue() == month) {
                    cols.add(w.col0);
                }
            }
            cols.sort(Integer::compareTo);
            int targetCol = c;
            cols.removeIf(col -> col == targetCol);
            if (!cols.isEmpty()) {
                writeSumRows(sheet, targetCol, cols, dataStart1, dataEnd1);
            }
        }
    }

    private static Integer monthNumber(String label) {
        if (label == null || label.isEmpty()) {
            return null;
        }
        int[] en = enYearMonth(label);
        if (en != null) {
            return en[1];
        }
        int band = PpFixedPeriodLayout.monthIndexFromBandLabel(label);
        if (band > 0) {
            return band;
        }
        Matcher m = BARE_MONTH.matcher(label.trim());
        return m.matches() ? Integer.parseInt(m.group(1)) : null;
    }

    private static void writeSumRows(Sheet sheet, int col0, List<Integer> cols, int dataStart1, int dataEnd1) {
        for (int r = dataStart1; r <= dataEnd1; r++) {
            Row row = sheet.getRow(r - 1);
            if (row == null) {
                continue;
            }
            Cell cell = row.getCell(col0);
            if (cell == null) {
                cell = row.createCell(col0);
            }
            cell.setCellFormula(sumFormula(r, cols));
        }
    }

    private static void applySumFormula(Sheet sheet, List<WeekHead> weeks, int[] t, int dataStart1, int dataEnd1) {
        List<Integer> cols = weekCols(weeks, t);
        if (cols.isEmpty()) {
            return;
        }
        List<Integer> sumCols = new ArrayList<>(cols);
        sumCols.removeIf(c -> c == t[0]);
        if (sumCols.isEmpty()) {
            return;
        }
        for (int r = dataStart1; r <= dataEnd1; r++) {
            Row row = sheet.getRow(r - 1);
            if (row == null) {
                continue;
            }
            Cell cell = row.getCell(t[0]);
            if (cell == null) {
                cell = row.createCell(t[0]);
            }
            cell.setCellFormula(sumFormula(r, sumCols));
        }
    }

    /** kind 0=按年，1=按年月，2=按第 2 行月份号，3=字段1（7～12 月周）。 */
    private static List<Integer> weekCols(List<WeekHead> weeks, int[] target) {
        if (target[1] == 3) {
            List<Integer> cols = new ArrayList<>();
            for (int month = 7; month <= 12; month++) {
                for (WeekHead w : weeks) {
                    if (w.date.getMonthValue() == month) {
                        cols.add(w.col0);
                    }
                }
            }
            cols.sort(Integer::compareTo);
            return cols;
        }
        List<Integer> cols = new ArrayList<>();
        for (WeekHead w : weeks) {
            if (target[1] == 0 && w.date.getYear() != target[2]) {
                continue;
            }
            if (target[1] == 1 && (w.date.getYear() != target[2] || w.date.getMonthValue() != target[3])) {
                continue;
            }
            if (target[1] == 2 && (w.row1Month == null || w.row1Month != target[4])) {
                continue;
            }
            cols.add(w.col0);
        }
        cols.sort(Integer::compareTo);
        return cols;
    }

    private static boolean isWeekAnchorDay(java.time.LocalDate date) {
        if (date == null) {
            return false;
        }
        int dom = date.getDayOfMonth();
        return dom == 1 || dom == 8 || dom == 15 || dom == 22;
    }

    /** 投产明细：第 3 行无日期时，用第 1 行周锚点。月汇总 / 年 Total 不是周列，避免 SUM 把自己加进去。 */
    private static java.time.LocalDate resolveWeekAnchorDate(Row header, Row dateBand, int col0, int headerRow1) {
        String label = cellText(header, col0);
        if (enYearMonth(label) != null || label.toLowerCase(Locale.ROOT).contains("total")) {
            return null;
        }
        java.time.LocalDate date = headerDate(header == null ? null : header.getCell(col0));
        if (date != null && isWeekAnchorDay(date)) {
            return date;
        }
        if (headerRow1 > 2 && dateBand != null) {
            java.time.LocalDate band = weekDateOf(dateBand.getCell(col0), col0 + 1);
            if (band != null && isWeekAnchorDay(band)) {
                return band;
            }
        }
        return null;
    }

    private static boolean weekColumnGrouped(int headerRow1, Row helper, Row dateBand, int col0,
                                             java.time.LocalDate anchor) {
        if (headerRow1 == 1) {
            return true;
        }
        if (filled(helper == null ? null : helper.getCell(col0))) {
            return true;
        }
        if (headerRow1 > 2 && dateBand != null && anchor != null) {
            return weekDateOf(dateBand.getCell(col0), col0 + 1) != null;
        }
        return false;
    }

    private static void collectYearTotalColumns(Row row, List<int[]> yearTotals, java.util.Set<Integer> cols,
                                                int last) {
        if (row == null) {
            return;
        }
        int max = Math.min(Math.max(row.getLastCellNum(), 0), last);
        for (int c = 0; c < max; c++) {
            String label = cellText(row, c);
            if (!label.toLowerCase(Locale.ROOT).contains("total")) {
                continue;
            }
            Integer year = yearOfTotal(label);
            if (year != null && cols.add(c)) {
                yearTotals.add(new int[] { c, 0, year, 0, 0 });
            }
        }
    }

    /**
     * 合计公式：一律连续段 SUM(K4:N4)（空串当 0，避免 A+B→#VALUE!；公式短）。
     * 中间有断档才逗号拼接，避免把年度合计自己加进去。
     */
    private static String sumFormula(int excelRow, List<Integer> cols0) {
        if (cols0 == null || cols0.isEmpty()) {
            return "0";
        }
        java.util.TreeSet<Integer> cols = new java.util.TreeSet<>();
        for (int c : cols0) {
            cols.add(c + 1);
        }
        return rangeSum(excelRow, cols);
    }

    /** 连续列合并成 SUM(O4:BJ4)；中间有断档才用逗号，避免把年度合计自己加进去。 */
    private static String rangeSum(int excelRow, java.util.TreeSet<Integer> cols1) {
        if (cols1 == null || cols1.isEmpty()) {
            return "0";
        }
        StringBuilder sb = new StringBuilder("SUM(");
        Integer start = null;
        Integer prev = null;
        boolean first = true;
        for (int col : cols1) {
            if (start == null) {
                start = col;
                prev = col;
                continue;
            }
            if (col == prev + 1) {
                prev = col;
                continue;
            }
            first = appendSumPart(sb, excelRow, start, prev, first);
            start = col;
            prev = col;
        }
        appendSumPart(sb, excelRow, start, prev, first);
        sb.append(')');
        return sb.toString();
    }

    private static boolean appendSumPart(StringBuilder sb, int excelRow, int start, int end, boolean first) {
        if (!first) {
            sb.append(',');
        }
        String a = PpExportTemplateTrim.columnName(start) + excelRow;
        if (start == end) {
            sb.append(a);
        } else {
            sb.append(a).append(':').append(PpExportTemplateTrim.columnName(end)).append(excelRow);
        }
        return false;
    }

    private static java.time.LocalDate headerDate(Cell cell) {
        java.time.LocalDate date = dateAt(cell);
        if (date != null) {
            return date;
        }
        int[] en = enYearMonth(cell == null ? "" : com.pva.excel.CellValues.rawCellText(cell));
        if (en == null) {
            return null;
        }
        return java.time.LocalDate.of(en[0], en[1], 1);
    }

    private static int[] enYearMonth(String label) {
        Matcher en = EN_MONTH.matcher(label == null ? "" : label.trim());
        if (!en.matches()) {
            return null;
        }
        String mon = en.group(1).toLowerCase(Locale.ROOT);
        int month = 0;
        for (int i = 0; i < EN_MONTHS.length; i++) {
            if (EN_MONTHS[i].equals(mon)) {
                month = i + 1;
                break;
            }
        }
        if (month == 0) {
            return null;
        }
        int year = Integer.parseInt(en.group(2));
        if (year < 100) {
            year += 2000;
        }
        return new int[] { year, month };
    }

    private static Integer yearOfTotal(String label) {
        if (label == null) {
            return null;
        }
        String t = label.toLowerCase(Locale.ROOT);
        Matcher y = Pattern.compile("y(\\d{2})").matcher(t);
        if (y.find()) {
            return 2000 + Integer.parseInt(y.group(1));
        }
        Matcher full = Pattern.compile("(20\\d{2})").matcher(label);
        return full.find() ? Integer.parseInt(full.group(1)) : null;
    }

    private static boolean filled(Cell cell) {
        if (cell == null || cell.getCellType() == CellType.BLANK) {
            return false;
        }
        if (cell.getCellType() == CellType.STRING) {
            String s = cell.getStringCellValue();
            return s != null && !s.trim().isEmpty();
        }
        return true;
    }

    private static Integer bareMonthKey(Cell cell) {
        if (cell == null || cell.getCellType() == CellType.BLANK) {
            return null;
        }
        if (cell.getCellType() == CellType.NUMERIC) {
            double v = cell.getNumericCellValue();
            if (v >= 1 && v <= 12 && v == Math.rint(v)) {
                return (int) v;
            }
            return null;
        }
        String text = com.pva.excel.CellValues.rawCellText(cell).trim();
        Matcher m = BARE_MONTH.matcher(text);
        return m.matches() ? Integer.parseInt(m.group(1)) : null;
    }

    private static final class WeekHead {
        final int col0;
        final java.time.LocalDate date;
        final Integer row1Month;

        WeekHead(int col0, java.time.LocalDate date, Integer row1Month) {
            this.col0 = col0;
            this.date = date;
            this.row1Month = row1Month;
        }
    }

    private static void paintFlat(Sheet sheet, int headerRow1, int rowStart1, int rowEnd1, int colStart0, int colEnd1) {
        Workbook wb = sheet.getWorkbook();
        Map<String, CellStyle> cache = new HashMap<>();
        int colEnd = Math.min(colEnd1, 260);
        for (int r = rowStart1; r <= rowEnd1; r++) {
            Row row = sheet.getRow(r - 1);
            if (row == null) {
                row = sheet.createRow(r - 1);
            }
            boolean header = r <= headerRow1;
            Color fill = header ? HEADER_FILL : PLAIN_FILL;
            for (int c = colStart0; c < colEnd; c++) {
                Cell cell = row.getCell(c);
                if (cell == null) {
                    cell = row.createCell(c);
                }
                short fmt = cell.getCellStyle() == null ? 0 : cell.getCellStyle().getDataFormat();
                String key = (header ? "H" : "W") + ":" + fmt;
                CellStyle styled = cache.get(key);
                if (styled == null) {
                    styled = filledStyle(wb, fill, fmt, header);
                    cache.put(key, styled);
                }
                cell.setCellStyle(styled);
            }
        }
    }

    /** Input 数量格不要沿用周列表头的日期格式，否则 0 会显示成 0/0。 */
    private static boolean isDateFormat(Workbook wb, short fmt) {
        String pattern = wb.createDataFormat().getFormat(fmt);
        return org.apache.poi.ss.usermodel.DateUtil.isADateFormat(fmt, pattern);
    }

    private static CellStyle filledStyle(Workbook wb, Color fill, short dataFormat, boolean header) {
        XSSFCellStyle s = (XSSFCellStyle) wb.createCellStyle();
        s.setFillForegroundColor(new org.apache.poi.xssf.usermodel.XSSFColor(fill, null));
        s.setFillPattern(org.apache.poi.ss.usermodel.FillPatternType.SOLID_FOREGROUND);
        thinBorder(s);
        s.setDataFormat(dataFormat);
        s.setAlignment(HorizontalAlignment.LEFT);
        s.setVerticalAlignment(org.apache.poi.ss.usermodel.VerticalAlignment.CENTER);
        org.apache.poi.ss.usermodel.Font font = wb.createFont();
        font.setFontName("Calibri");
        font.setFontHeightInPoints((short) 9);
        font.setBold(header);
        font.setColor(org.apache.poi.ss.usermodel.IndexedColors.BLACK.getIndex());
        s.setFont(font);
        return s;
    }

    /** 公式改成缓存值，避免打开时报循环引用。良率 AVG 列保留公式；周期列可整段保留。 */
    static void flattenFormulas(Sheet sheet, int keepFormulaCol0) {
        flattenFormulas(sheet, keepFormulaCol0, -1);
    }

    static void flattenFormulas(Sheet sheet, int keepFormulaCol0, int skipFormulaFromCol0) {
        if (sheet == null) {
            return;
        }
        for (Row row : sheet) {
            if (row == null) {
                continue;
            }
            for (Cell cell : row) {
                if (cell == null || cell.getCellType() != CellType.FORMULA) {
                    continue;
                }
                if (skipFormulaFromCol0 >= 0 && cell.getColumnIndex() >= skipFormulaFromCol0) {
                    continue;
                }
                if (keepFormulaCol0 >= 0 && cell.getColumnIndex() == keepFormulaCol0) {
                    continue;
                }
                try {
                    CellType cached = cell.getCachedFormulaResultType();
                    if (cached == CellType.NUMERIC) {
                        cell.setCellValue(cell.getNumericCellValue());
                    } else if (cached == CellType.STRING) {
                        cell.setCellValue(cell.getStringCellValue());
                    } else if (cached == CellType.BOOLEAN) {
                        cell.setCellValue(cell.getBooleanCellValue());
                    } else {
                        cell.setBlank();
                    }
                } catch (RuntimeException e) {
                    cell.setBlank();
                }
            }
        }
    }

    static int findHeaderCol(Sheet sheet, int headerRow1, String name) {
        Row row = sheet.getRow(headerRow1 - 1);
        if (row == null) {
            return -1;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            if (name.equalsIgnoreCase(cellText(row, c))) {
                return c;
            }
        }
        return -1;
    }

    /**
     * 周列右侧：模版若是 1～12 / 乱序 Total，改成与主页相同的 JAN-yy…DEC-yy、次年 Total。
     * 空白标题列（表头为空）原样保留。
     */
    static void applyDetailRollupHeaderLabels(Sheet sheet, int headerRow1, String versionNo, int lastCol1) {
        if (sheet == null || versionNo == null || versionNo.isBlank()) {
            return;
        }
        int rollupStart = detailRollupStartCol0(sheet, headerRow1);
        if (rollupStart < 0) {
            return;
        }
        int baseYear = PpVersionPeriodLayout.fromVersion(versionNo).baseYear;
        int nextYear = baseYear + 1;
        Row header = sheet.getRow(headerRow1 - 1);
        if (header == null) {
            header = sheet.createRow(headerRow1 - 1);
        }
        int c = rollupStart;
        for (int m = 1; m <= 12; m++) {
            setRollupHeaderCell(header, c++, PpFixedPeriodLayout.monthRollupLabel(m, baseYear));
        }
        setRollupHeaderCell(header, c++, PpFixedPeriodLayout.yearTotalLabel(baseYear));
        for (int m = 1; m <= 12; m++) {
            setRollupHeaderCell(header, c++, PpFixedPeriodLayout.monthRollupLabel(m, nextYear));
        }
        setRollupHeaderCell(header, c, PpFixedPeriodLayout.yearTotalLabel(nextYear));
    }

    private static void setRollupHeaderCell(Row header, int col0, String value) {
        Cell cell = header.getCell(col0);
        if (cell == null) {
            cell = header.createCell(col0);
        }
        cell.setCellValue(value);
    }

    /**
     * 周列右侧 rollup 表头：绿/桃色带 + 居中 Calibri（覆盖模版字体）；rollup 数据格与周列数量格式一致。
     */
    static void applyDetailRollupBandStyle(Sheet sheet, PpSheetLayout layout, int headerRow1, int dataStart1,
                                           int dataEnd1, String versionNo) {
        if (sheet == null || versionNo == null || versionNo.isBlank() || dataEnd1 < dataStart1) {
            return;
        }
        int rollupStart0 = detailRollupStartCol0(sheet, headerRow1);
        int rollupEnd0 = detailRollupEndCol0(sheet, headerRow1);
        if (rollupStart0 < 0 || rollupEnd0 < rollupStart0) {
            return;
        }
        int baseYear = PpVersionPeriodLayout.fromVersion(versionNo).baseYear;
        Workbook wb = sheet.getWorkbook();
        short textFmt = wb.createDataFormat().getFormat("@");
        short intQtyFmt = wb.createDataFormat().getFormat(QTY_INTEGER_DISPLAY_FORMAT);
        Map<String, CellStyle> headerCache = new HashMap<>();
        Map<String, CellStyle> bodyCache = new HashMap<>();
        Row headerRow = sheet.getRow(headerRow1 - 1);
        if (headerRow == null) {
            return;
        }
        int width = rollupColumnWidth(sheet, headerRow1, rollupStart0);
        for (int c = rollupStart0; c <= rollupEnd0; c++) {
            boolean nextYear = nextYearRollupLabel(cellText(headerRow, c), baseYear, c >= rollupStart0 + 13);
            Color fill = nextYear ? ROLLUP_NEXT_YEAR_HEADER_FILL : ROLLUP_BASE_YEAR_HEADER_FILL;
            String hKey = nextYear ? "next" : "base";
            CellStyle headerStyle = headerCache.get(hKey);
            if (headerStyle == null) {
                headerStyle = rollupBandHeaderStyle(wb, fill, textFmt);
                headerCache.put(hKey, headerStyle);
            }
            Cell head = headerRow.getCell(c);
            if (head == null) {
                head = headerRow.createCell(c);
            }
            head.setCellStyle(headerStyle);
            sheet.setColumnWidth(c, width);
        }
        for (int r = dataStart1; r <= dataEnd1; r++) {
            Row row = sheet.getRow(r - 1);
            if (row == null) {
                continue;
            }
            for (int c = rollupStart0; c <= rollupEnd0; c++) {
                boolean nextYear = nextYearRollupLabel(cellText(headerRow, c), baseYear, c >= rollupStart0 + 13);
                Color fill = nextYear ? ROLLUP_NEXT_YEAR_HEADER_FILL : ROLLUP_BASE_YEAR_HEADER_FILL;
                String bKey = (nextYear ? "next" : "base") + ":" + intQtyFmt;
                CellStyle bodyStyle = bodyCache.get(bKey);
                if (bodyStyle == null) {
                    bodyStyle = rollupBandBodyStyle(wb, fill, intQtyFmt);
                    bodyCache.put(bKey, bodyStyle);
                }
                Cell cell = row.getCell(c);
                if (cell == null) {
                    cell = row.createCell(c);
                }
                cell.setCellStyle(bodyStyle);
            }
        }
    }

    /** 月/年汇总列宽与当年月列（或最后一周）对齐，避免次年新列吃到模板默认超宽。 */
    private static int rollupColumnWidth(Sheet sheet, int headerRow1, int rollupStart0) {
        int width = sheet.getColumnWidth(rollupStart0);
        if (width >= 6 * 256 && width <= 16 * 256) {
            return width;
        }
        int week = lastWeekHeaderCol0(sheet, headerRow1);
        if (week >= 0) {
            int weekWidth = sheet.getColumnWidth(week);
            if (weekWidth >= 6 * 256 && weekWidth <= 16 * 256) {
                return weekWidth;
            }
        }
        return 10 * 256;
    }

    /** 按表头年份上色：2027 Total / JAN-27 为次年（桃色），JAN-26 / 2026 Total 为当年（绿色）。 */
    private static boolean nextYearRollupLabel(String label, int baseYear, boolean fallbackNext) {
        Integer totalYear = yearOfTotal(label);
        if (totalYear != null && totalYear > 0) {
            return totalYear > baseYear;
        }
        int[] en = enYearMonth(label);
        if (en != null) {
            return en[0] > baseYear;
        }
        return fallbackNext;
    }

    private static CellStyle rollupBandHeaderStyle(Workbook wb, Color fill, short textFmt) {
        XSSFCellStyle s = (XSSFCellStyle) wb.createCellStyle();
        s.setFillForegroundColor(new org.apache.poi.xssf.usermodel.XSSFColor(fill, null));
        s.setFillPattern(org.apache.poi.ss.usermodel.FillPatternType.SOLID_FOREGROUND);
        thinBorder(s);
        s.setDataFormat(textFmt);
        s.setAlignment(HorizontalAlignment.CENTER);
        s.setVerticalAlignment(org.apache.poi.ss.usermodel.VerticalAlignment.CENTER);
        s.setWrapText(false);
        org.apache.poi.ss.usermodel.Font font = wb.createFont();
        font.setFontName("Calibri");
        font.setFontHeightInPoints((short) 9);
        font.setBold(true);
        font.setColor(org.apache.poi.ss.usermodel.IndexedColors.BLACK.getIndex());
        s.setFont(font);
        return s;
    }

    private static CellStyle rollupBandBodyStyle(Workbook wb, Color fill, short qtyFmt) {
        XSSFCellStyle s = (XSSFCellStyle) wb.createCellStyle();
        s.setFillForegroundColor(new org.apache.poi.xssf.usermodel.XSSFColor(fill, null));
        s.setFillPattern(org.apache.poi.ss.usermodel.FillPatternType.SOLID_FOREGROUND);
        thinBorder(s);
        s.setDataFormat(qtyFmt);
        s.setAlignment(HorizontalAlignment.RIGHT);
        s.setVerticalAlignment(org.apache.poi.ss.usermodel.VerticalAlignment.CENTER);
        org.apache.poi.ss.usermodel.Font font = wb.createFont();
        font.setFontName("Calibri");
        font.setFontHeightInPoints((short) 9);
        font.setBold(false);
        font.setColor(org.apache.poi.ss.usermodel.IndexedColors.BLACK.getIndex());
        s.setFont(font);
        return s;
    }

    private static boolean rollupMonthHeaderSlot(Row header, int col0, String label) {
        if (enYearMonth(label) != null || PpFixedPeriodLayout.monthIndexFromBandLabel(label) > 0) {
            return true;
        }
        if (BARE_MONTH.matcher(label).matches()) {
            return true;
        }
        Integer bare = bareMonthKey(header.getCell(col0));
        if (bare != null) {
            return true;
        }
        java.time.LocalDate asWeek = headerDate(header.getCell(col0));
        if (asWeek != null && isWeekAnchorDay(asWeek)) {
            return false;
        }
        return asWeek != null || label.matches("^\\d{1,2}$");
    }

    /** 周列右侧「明年月汇总 / 年汇总」区：去掉第 2 行重复标题，不动前面周列上的 OCT-27 合并带。 */
    static void scrubDetailRollupRow2(Sheet sheet, int headerRow1, int lastCol1) {
        if (sheet == null || !PpPlanSheetRows.hasLegacyMonthBandRow(headerRow1)) {
            return;
        }
        int lastWeekCol0 = lastWeekHeaderCol0(sheet, headerRow1);
        if (lastWeekCol0 < 0) {
            return;
        }
        int from = lastWeekCol0 + 1;
        int to = Math.min(Math.max(lastCol1, from + 1), 280);
        Row band = sheet.getRow(1);
        if (band != null) {
            for (int c = from; c < to; c++) {
                Cell cell = band.getCell(c);
                if (cell != null) {
                    cell.setBlank();
                }
            }
        }
        dropMergesOnRow(sheet, 1, from, to - 1);
    }

    /** 第 3 行里最后一个计划周锚点列（1/8/15/22）。 */
    static int lastWeekHeaderCol0(Sheet sheet, int headerRow1) {
        Row header = sheet.getRow(headerRow1 - 1);
        if (header == null) {
            return -1;
        }
        Row dateBand = headerRow1 > 2 ? sheet.getRow(0) : null;
        int last = Math.min(Math.max(header.getLastCellNum(), 120), 280);
        if (dateBand != null) {
            last = Math.max(last, Math.min(dateBand.getLastCellNum(), 280));
        }
        int lastWeek = -1;
        for (int c = 0; c < last; c++) {
            String label = cellText(header, c);
            // JAN-26 / 2026 Total 不是周列；headerDate 会把 JAN-yy 当成该月 1 日
            if (enYearMonth(label) != null || label.toLowerCase(Locale.ROOT).contains("total")) {
                continue;
            }
            java.time.LocalDate date = resolveWeekAnchorDate(header, dateBand, c, headerRow1);
            if (date != null && isWeekAnchorDay(date)) {
                lastWeek = c;
            }
        }
        return lastWeek;
    }

    /** 投产明细第 1 行：按第 3 行周日期合并月份带并居中（与良率表头同一套）。 */
    static void mergeDetailMonthHeader(Sheet sheet, int headerRow1) {
        mergeYieldMonthBands(sheet, headerRow1);
        finishYieldMonthBandStyle(sheet);
    }

    /** 按第 3 行周日期，把第 2 行同一月的列合并，并写入该月 1 日。 */
    static void mergeYieldMonthBands(Sheet sheet, int headerRow1) {
        if (!PpPlanSheetRows.hasLegacyMonthBandRow(headerRow1)) {
            return;
        }
        Row dates = sheet.getRow(headerRow1 - 1);
        if (dates == null) {
            return;
        }
        Row band = sheet.getRow(1);
        if (band == null) {
            band = sheet.createRow(1);
        }
        int from = weekStartCol0(sheet, headerRow1);
        int lastWeekCol0 = lastWeekHeaderCol0(sheet, headerRow1);
        int last = Math.max(dates.getLastCellNum(), band.getLastCellNum());
        if (lastWeekCol0 >= 0) {
            last = Math.min(last, lastWeekCol0 + 1);
        }
        int start = from;
        while (start < last) {
            java.time.LocalDate d0 = dateAt(dates.getCell(start));
            if (d0 == null || !isWeekAnchorDay(d0)) {
                start++;
                continue;
            }
            int end = start;
            while (end + 1 < last) {
                java.time.LocalDate d1 = dateAt(dates.getCell(end + 1));
                if (d1 == null || !isWeekAnchorDay(d1)
                        || d1.getYear() != d0.getYear() || d1.getMonthValue() != d0.getMonthValue()) {
                    break;
                }
                end++;
            }
            Cell head = band.getCell(start);
            if (head == null) {
                head = band.createCell(start);
            }
            head.setCellValue(PpFixedPeriodLayout.monthBandLabel(d0));
            if (end > start) {
                dropMergesOnRow(sheet, 1, start, end);
                sheet.addMergedRegion(new CellRangeAddress(1, 1, start, end));
            }
            start = end + 1;
        }
    }

    static void collapseYieldBefore(Sheet sheet, int headerRow1, java.time.LocalDate keepFrom) {
        collapseWeeksBefore(sheet, headerRow1, weekStartCol0(sheet, headerRow1), keepFrom);
    }

    /** 上周起点之前的周列打成一组并默认收起，Excel 打开后左侧有「+」。 */
    static void collapseWeeksBefore(Sheet sheet, int headerRow1, int firstWeekCol0, java.time.LocalDate keepFrom) {
        if (sheet == null || keepFrom == null) {
            return;
        }
        Row dates = sheet.getRow(headerRow1 - 1);
        if (dates == null) {
            return;
        }
        int last = dates.getLastCellNum();
        int firstDate = -1;
        int firstKeep = -1;
        for (int c = Math.max(0, firstWeekCol0); c < last; c++) {
            java.time.LocalDate d = weekDateOf(dates.getCell(c), c + 1);
            if (d == null) {
                continue;
            }
            if (firstDate < 0) {
                firstDate = c;
            }
            if (!d.isBefore(keepFrom) && firstKeep < 0) {
                firstKeep = c;
            }
        }
        if (firstDate < 0 || firstKeep <= firstDate) {
            return;
        }
        groupCollapsedColumns(sheet, firstDate, firstKeep - 1);
    }

    private static java.time.LocalDate weekDateOf(Cell cell, int col1) {
        PpPeriodHeader h = PpPeriodHeader.parse(cell, col1);
        if (h != null && PpPeriodHeader.KIND_WEEK.equals(h.kind) && h.periodDate != null) {
            return h.periodDate;
        }
        return dateAt(cell);
    }

    private static void groupCollapsedColumns(Sheet sheet, int fromCol0, int toCol0) {
        if (sheet == null || toCol0 < fromCol0) {
            return;
        }
        if (sheet instanceof XSSFSheet) {
            CTWorksheet ct = ((XSSFSheet) sheet).getCTWorksheet();
            if (!ct.isSetSheetPr()) {
                ct.addNewSheetPr();
            }
            if (!ct.getSheetPr().isSetOutlinePr()) {
                ct.getSheetPr().addNewOutlinePr();
            }
            ct.getSheetPr().getOutlinePr().setSummaryRight(true);
            ct.getSheetPr().getOutlinePr().setApplyStyles(false);
        }
        sheet.groupColumn(fromCol0, toCol0);
        sheet.setColumnGroupCollapsed(fromCol0, true);
        sheet.setDisplayGuts(true);
    }

    private static int weekStartCol0(Sheet sheet, int headerRow1) {
        int from = findHeaderCol(sheet, headerRow1, "AVG") + 1;
        if (from <= 0) {
            from = findHeaderCol(sheet, headerRow1, "Item") + 1;
        }
        return Math.max(0, from);
    }

    private static void finishYieldMonthBandStyle(Sheet sheet) {
        Row row = sheet.getRow(1);
        if (row == null) {
            return;
        }
        Workbook wb = sheet.getWorkbook();
        java.util.Set<Integer> heads = new java.util.HashSet<>();
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region.getFirstRow() == 1 && region.getLastRow() == 1) {
                heads.add(region.getFirstColumn());
            }
        }
        short last = row.getLastCellNum();
        Map<Short, CellStyle> cache = new HashMap<>();
        for (int c = 0; c < last; c++) {
            Cell cell = row.getCell(c);
            if (cell == null) {
                continue;
            }
            if (!heads.contains(c) && cell.getCellType() == CellType.BLANK) {
                continue;
            }
            short old = cell.getCellStyle() == null ? 0 : cell.getCellStyle().getIndex();
            CellStyle styled = cache.get(old);
            if (styled == null) {
                XSSFCellStyle neu = (XSSFCellStyle) wb.createCellStyle();
                if (cell.getCellStyle() != null) {
                    neu.cloneStyleFrom(cell.getCellStyle());
                }
                neu.setAlignment(org.apache.poi.ss.usermodel.HorizontalAlignment.CENTER);
                neu.setVerticalAlignment(org.apache.poi.ss.usermodel.VerticalAlignment.CENTER);
                thinBorder(neu);
                styled = neu;
                cache.put(old, styled);
            }
            cell.setCellStyle(styled);
        }
    }

    static java.time.LocalDate dateAt(Cell cell) {
        if (cell == null) {
            return null;
        }
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA) {
            try {
                type = cell.getCachedFormulaResultType();
            } catch (RuntimeException ex) {
                return null;
            }
        }
        if (type == CellType.NUMERIC) {
            double v = cell.getNumericCellValue();
            if (v < 20000 || v > 80000) {
                return null;
            }
            return java.time.LocalDate.of(1899, 12, 30).plusDays((long) v);
        }
        if (type == CellType.STRING) {
            String raw = cell.getStringCellValue();
            return PpSummaryFormulas.parseLooseDate(raw == null ? "" : raw.replace("//", "/"), null);
        }
        return null;
    }

    private static void dropMergesOnRow(Sheet sheet, int row0, int colStart0, int colEnd0) {
        for (int i = sheet.getNumMergedRegions() - 1; i >= 0; i--) {
            CellRangeAddress r = sheet.getMergedRegion(i);
            if (r.getFirstRow() > row0 || r.getLastRow() < row0) {
                continue;
            }
            if (r.getLastColumn() < colStart0 || r.getFirstColumn() > colEnd0) {
                continue;
            }
            sheet.removeMergedRegion(i);
        }
    }

    /** 显示百分比，公式栏仍是上传的小数（0.8 显示 80%）。 */
    static void applyYieldPercentFormat(Sheet sheet, int headerRow1, int dataStart1, int dataEnd1, int avgCol0) {
        Workbook wb = sheet.getWorkbook();
        short pct = wb.createDataFormat().getFormat("0%");
        Map<Short, CellStyle> cache = new HashMap<>();
        int from = Math.max(0, avgCol0 >= 0 ? avgCol0 + 1 : findHeaderCol(sheet, headerRow1, "Item") + 1);
        int lastCol = Math.max(from + 1, lastWeekHeaderCol0(sheet, headerRow1) + 1);
        for (int r = dataStart1; r <= dataEnd1; r++) {
            Row row = sheet.getRow(r - 1);
            if (row == null) {
                row = sheet.createRow(r - 1);
            }
            for (int c = from; c <= lastCol && c < 280; c++) {
                Cell cell = row.getCell(c);
                if (cell == null) {
                    cell = row.createCell(c);
                }
                if (cell.getCellType() == CellType.NUMERIC) {
                    double v = cell.getNumericCellValue();
                    if (v < 0 || v > 1.5) {
                        continue;
                    }
                }
                short old = cell.getCellStyle() == null ? 0 : cell.getCellStyle().getIndex();
                CellStyle styled = cache.get(old);
                if (styled == null) {
                    XSSFCellStyle neu = (XSSFCellStyle) wb.createCellStyle();
                    if (cell.getCellStyle() != null) {
                        neu.cloneStyleFrom(cell.getCellStyle());
                    }
                    neu.setDataFormat(pct);
                    styled = neu;
                    cache.put(old, styled);
                }
                cell.setCellStyle(styled);
            }
        }
    }

    private static String pcText(Sheet sheet, Row row, int col0) {
        String direct = cellText(row, col0);
        if (!direct.isEmpty() || sheet == null || row == null) {
            return direct;
        }
        int row0 = row.getRowNum();
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (!region.isInRange(row0, col0)) {
                continue;
            }
            Row top = sheet.getRow(region.getFirstRow());
            return cellText(top, region.getFirstColumn());
        }
        return "";
    }

    private static String cellText(Row row, int col0) {
        if (row == null || col0 < 0) {
            return "";
        }
        Cell cell = row.getCell(col0);
        if (cell == null) {
            return "";
        }
        return com.pva.excel.CellValues.rawCellText(cell).trim();
    }

    private static void clearConditionalFormatting(Sheet sheet) {
        if (!(sheet instanceof XSSFSheet)) {
            return;
        }
        CTWorksheet ct = ((XSSFSheet) sheet).getCTWorksheet();
        for (int i = ct.sizeOfConditionalFormattingArray() - 1; i >= 0; i--) {
            ct.removeConditionalFormatting(i);
        }
    }

    /**
     * 投产明细筛选：与用户源表一致，从 Join 扩到周列/rollup 末列（含时间表头）。
     * 卡顿主因是年 Total 重扫周列公式，已改为加月列，不再靠缩筛选范围。
     */
    static void applyMetaAutoFilter(Sheet sheet, PpSheetLayout layout, int headerRow0, int lastRow0) {
        if (sheet == null || layout == null || lastRow0 < headerRow0) {
            return;
        }
        int c0 = Math.max(0, layout.joinColStart);
        int c1 = Math.max(c0, layout.itemCol);
        int lastWeek = lastWeekHeaderCol0(sheet, headerRow0 + 1);
        if (lastWeek > c1) {
            c1 = lastWeek;
        }
        int rollupEnd = detailRollupEndCol0(sheet, headerRow0 + 1);
        if (rollupEnd > c1) {
            c1 = rollupEnd;
        }
        applyAutoFilter(sheet, headerRow0, lastRow0, c0, c1);
    }

    /** 良率：A～最后一周（时间表头可筛）；禁止扩到 XFD。 */
    static void applyYieldAutoFilter(Sheet sheet, int headerRow1, int lastRow0) {
        if (sheet == null || lastRow0 < headerRow1 - 1) {
            return;
        }
        int itemCol = findHeaderCol(sheet, headerRow1, "Item");
        if (itemCol < 0) {
            itemCol = findHeaderCol(sheet, headerRow1, "AVG");
        }
        if (itemCol < 0) {
            itemCol = 12;
        }
        int c1 = itemCol;
        int lastWeek = lastWeekHeaderCol0(sheet, headerRow1);
        if (lastWeek > c1) {
            c1 = lastWeek;
        }
        applyAutoFilter(sheet, headerRow1 - 1, lastRow0, 0, Math.min(c1, 200));
    }

    static void applyAutoFilter(Sheet sheet, int headerRow0, int lastRow0, int firstCol0, int lastCol0) {
        if (sheet == null || lastRow0 < headerRow0 || lastCol0 < firstCol0) {
            return;
        }
        if (sheet instanceof XSSFSheet) {
            try {
                CTWorksheet ct = ((XSSFSheet) sheet).getCTWorksheet();
                if (ct.isSetAutoFilter()) {
                    ct.unsetAutoFilter();
                }
            } catch (RuntimeException ignored) {
                // ignore
            }
        }
        sheet.setAutoFilter(new CellRangeAddress(headerRow0, lastRow0, firstCol0, Math.min(lastCol0, 260)));
    }

    /** 样式/折叠之后再刷一次，保证导出文件一定带筛选。 */
    static void ensureDetailAndYieldAutoFilters(Sheet detail, PpSheetLayout detailLayout, int detailHeaderRow1,
                                                int detailLastRow1, Sheet yield, int yieldHeaderRow1,
                                                int yieldLastRow1) {
        if (detail != null && detailLayout != null && detailLastRow1 >= detailHeaderRow1) {
            applyMetaAutoFilter(detail, detailLayout, detailHeaderRow1 - 1, detailLastRow1 - 1);
        }
        if (yield != null && yieldLastRow1 >= yieldHeaderRow1) {
            applyYieldAutoFilter(yield, yieldHeaderRow1, yieldLastRow1 - 1);
        }
    }

    private static CellStyle blankBorderStyle(Workbook wb) {
        XSSFCellStyle s = (XSSFCellStyle) wb.createCellStyle();
        thinBorder(s);
        org.apache.poi.ss.usermodel.Font font = wb.createFont();
        font.setFontName("Calibri");
        font.setFontHeightInPoints((short) 9);
        s.setFont(font);
        return s;
    }

    private static void thinBorder(XSSFCellStyle s) {
        s.setBorderTop(BorderStyle.THIN);
        s.setBorderBottom(BorderStyle.THIN);
        s.setBorderLeft(BorderStyle.THIN);
        s.setBorderRight(BorderStyle.THIN);
    }

    private static void ensureMerge(Sheet sheet, int r0, int r1, int c0, int c1) {
        for (int i = 0; i < sheet.getNumMergedRegions(); i++) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region.getFirstColumn() == c0 && region.getLastColumn() == c1
                    && region.getFirstRow() == r0 && region.getLastRow() == r1) {
                return;
            }
        }
        sheet.addMergedRegion(new CellRangeAddress(r0, r1, c0, c1));
    }
}
