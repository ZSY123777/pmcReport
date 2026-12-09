package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesCellReader;
import com.poi.modelprodsales.integrate.ModelProdSalesColumnGrouping;
import com.poi.modelprodsales.integrate.ModelProdSalesColumnMap;
import com.poi.modelprodsales.integrate.ModelProdSalesExcelFormula;
import com.poi.modelprodsales.integrate.ModelProdSalesGroupSummarySupport;
import com.poi.modelprodsales.integrate.ModelProdSalesHistoryLockSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesPlantMonthSumSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesProjectInfoLinkSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import com.poi.modelprodsales.integrate.ModelProdSalesProjectBottleneckRollupSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesProjectSheetViewSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesSheetTopTotalSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesSummaryModuleRollupSupport;
import com.poi.modelprodsales.integrate.ModelProdSalesStyles;
import com.poi.modelprodsales.integrate.ModelProdSalesVisualGroupSupport;
import com.poi.modelprodsales.rollup.ModelProdSalesRollupHeaderValidator;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 生成产销表 / 手改 Excel：按月版本锚点 +1，漂移「项目汇总」「产销汇总」「产销xxxx」。
 * <p>
 * 要点：
 * <ul>
 *   <li>格子、公式、列位置都不动。项目表已是周列，不再把月列拆成四周，也不 ÷4</li>
 *   <li>例外：项目表 Total良率改成引用目标月四周。一周只有光学或模块就取那个，都有则相乘，都没有不进平均；没有可平均的周或出错显示「0%」</li>
 *   <li>项目表列组合按填写模板（A–G / L–T + 历史周折叠），不调用旧表对齐 / 对账 / 底部返修</li>
 *   <li>厂别、汇总、集团汇总只按目标月重刷列组合，不重建表、不重写公式</li>
 * </ul>
 */
final class ModelProdSalesFinalWorkbookRollSupport {

    private ModelProdSalesFinalWorkbookRollSupport() {
    }

    static final class RollResult {
        final byte[] bytes;
        final YearMonth sourcePeriod;
        final YearMonth targetPeriod;
        final int rolledSheetCount;

        RollResult(byte[] bytes, YearMonth sourcePeriod, YearMonth targetPeriod, int rolledSheetCount) {
            this.bytes = bytes;
            this.sourcePeriod = sourcePeriod;
            this.targetPeriod = targetPeriod;
            this.rolledSheetCount = rolledSheetCount;
        }
    }

    /** 生成下月落库/下载名：与三四步一致，按目标月 + 公式/数据 */
    static String rolledFileName(YearMonth targetPeriod, boolean formulaMode) {
        YearMonth dst = targetPeriod != null ? targetPeriod : YearMonth.now().plusMonths(1);
        return ModelProdSalesDownloadFileNames.forFormulaOrData(dst, formulaMode);
    }

    /** @deprecated 请用 {@link #rolledFileName(YearMonth, boolean)} */
    @Deprecated
    static String rolledFileName(YearMonth sourcePeriod, YearMonth targetPeriod, int sourceFileId) {
        YearMonth dst = targetPeriod != null ? targetPeriod
                : (sourcePeriod != null ? sourcePeriod.plusMonths(1) : YearMonth.now().plusMonths(1));
        return ModelProdSalesDownloadFileNames.forFormula(dst);
    }

    static RollResult rollForwardOneMonth(byte[] sourceBytes, YearMonth sourcePeriod) throws Exception {
        if (sourceBytes == null || sourceBytes.length == 0) {
            throw new IllegalArgumentException("源产销表为空");
        }
        YearMonth srcYm = sourcePeriod != null ? sourcePeriod : YearMonth.now();
        YearMonth dstYm = srcYm.plusMonths(1);

        try (Workbook srcWb = ModelProdSalesPoiBootstrap.openWorkbook(sourceBytes, "产销表滚动下月");
             ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            // 源表若已含 #REF!（曾指向已删的中间表），滚动治不好，直报让用户先按新逻辑重新生成
            if (hasRefError(srcWb)) {
                throw new IllegalArgumentException("这份表里有 #REF! 公式错误（曾指向已删除的中间表）。"
                        + "请先用「生成产销表」按新逻辑重新生成，再做「生成下月」。");
            }
            List<String> rollable = listRollableSheets(srcWb);
            if (rollable.isEmpty()) {
                throw new IllegalArgumentException("源文件缺少「项目」「汇总」或厂别产销表，无法生成下月");
            }

            // 功能隔离：不跑 LegacyConfigAlignSupport.align / refreshTop
            // （refreshTop → SheetBalanceSupport 会加「对账」和底部「瓶颈投产-*」）

            // 年窗必须跟源表物理表头一致，不能按源月版本重算。
            // 厂别年窗本身已固定为版本年上一年+当年（如 2027 各月均为 [2026,2027]）；
            // 若误按旧「2 月滚成 [2027,2028]」重算，组合会把物理 2026-03 当成 2027-03。
            List<Integer> srcYears = yearsFromWorkbookOrPeriod(srcWb, srcYm);
            ModelProdSalesLayout.setPeriodAnchor(dstYm);
            try {
                ModelProdSalesColumnMap plantCols = new ModelProdSalesColumnMap(srcYears, dstYm);
                for (int i = 0; i < srcWb.getNumberOfSheets(); i++) {
                    Sheet sheet = srcWb.getSheetAt(i);
                    String name = sheet.getSheetName();
                    if (ModelProdSalesConstants.isProjectSummarySheetName(name)) {
                        // Total良率 + 第三组合：循环后统一按目标月刷
                        continue;
                    } else if (ModelProdSalesConstants.isGroupSummarySheetName(name)) {
                        // 只按新锚点折历史月列，不重建行大纲/冻结
                        ModelProdSalesColumnGrouping.applyGroupSummaryColumnOutlinesForRollNext(
                                sheet, plantCols);
                        ModelProdSalesGroupSummarySupport.ensureMonthFormulas(sheet);
                    } else if (ModelProdSalesConstants.isSummarySheetName(name)
                            || ModelProdSalesSummaryModuleRollupSupport.countsAsPlantResultSheet(sheet)) {
                        // 只按新锚点折历史周列；不重做生成产销已做好的冻结/上方隐藏
                        ModelProdSalesColumnGrouping.applyColumnOutlinesForRollNext(sheet, plantCols);
                    }
                }
                ModelProdSalesProjectInfoLinkSupport.refreshProjectYieldAndThirdGroup(srcWb, dstYm);
                ModelProdSalesPlantMonthSumSupport.fillBlankHistoryMonths(srcWb);
                ModelProdSalesHistoryLockSupport.clearSheetProtection(srcWb);
            } finally {
                ModelProdSalesLayout.clearPeriodAnchor();
            }

            ModelProdSalesWorkbookFinish.write(srcWb, bos);
            return new RollResult(bos.toByteArray(), srcYm, dstYm, rollable.size());
        } finally {
            ModelProdSalesCellReader.clearCaches();
        }
    }

    /** 扫描整本，出现 #REF! 的公式或错误缓存即视为旧文件损坏。 */
    private static boolean hasRefError(Workbook wb) {
        if (wb == null) {
            return false;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet == null) {
                continue;
            }
            int last = sheet.getLastRowNum();
            for (int r = 0; r <= last; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                short cells = row.getLastCellNum();
                for (int c = 0; c < cells; c++) {
                    Cell cell = row.getCell(c);
                    if (cell == null) {
                        continue;
                    }
                    if (cell.getCellType() == CellType.FORMULA) {
                        String f;
                        try {
                            f = cell.getCellFormula();
                        } catch (Exception ex) {
                            continue;
                        }
                        if (f != null && f.contains("#REF!")) {
                            return true;
                        }
                        try {
                            if (cell.getCachedFormulaResultType() == CellType.ERROR
                                    && cell.getErrorCellValue() == 0x2A) {
                                return true;
                            }
                        } catch (Exception ignore) {
                            // ignore
                        }
                    } else if (cell.getCellType() == CellType.ERROR && cell.getErrorCellValue() == 0x2A) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private enum SheetKind {
        PROJECT,
        PLANT
    }

    private static final class SheetPlan {
        final SheetKind kind;
        final int headerRow0;
        final List<String> srcHeaders;
        final Map<String, Integer> srcLabelToCol;
        final List<String> dstHeaders;
        final Map<String, Integer> dstLabelToCol;
        /** 源列 → 目标列（同标签）；月→周时四周都映射到源月列，由填充逻辑拆分 */
        final Map<Integer, Integer> oldColToNewCol;
        final ModelProdSalesPersonalDateTemplateSupport.DateCols projectDstCols;
        final int bizOrItemCol;

        SheetPlan(SheetKind kind, int headerRow0, List<String> srcHeaders, Map<String, Integer> srcLabelToCol,
                  List<String> dstHeaders, Map<String, Integer> dstLabelToCol,
                  Map<Integer, Integer> oldColToNewCol,
                  ModelProdSalesPersonalDateTemplateSupport.DateCols projectDstCols,
                  int bizOrItemCol) {
            this.kind = kind;
            this.headerRow0 = headerRow0;
            this.srcHeaders = srcHeaders;
            this.srcLabelToCol = srcLabelToCol;
            this.dstHeaders = dstHeaders;
            this.dstLabelToCol = dstLabelToCol;
            this.oldColToNewCol = oldColToNewCol;
            this.projectDstCols = projectDstCols;
            this.bizOrItemCol = bizOrItemCol;
        }
    }

    private static List<String> listRollableSheets(Workbook wb) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            String name = sheet.getSheetName();
            if (isRollableSheetName(name)
                    || ModelProdSalesSummaryModuleRollupSupport.countsAsPlantResultSheet(sheet)) {
                out.add(name);
            }
        }
        return out;
    }

    static boolean isRollableSheetName(String name) {
        if (name == null || name.isBlank()) {
            return false;
        }
        String t = name.trim();
        return ModelProdSalesConstants.isProjectSummarySheetName(t)
                || ModelProdSalesConstants.isSummarySheetName(t)
                || ModelProdSalesConstants.isGroupSummarySheetName(t)
                || ModelProdSalesConstants.isPlantOutputSheetName(t);
    }

    private static int headerRow0(Sheet sheet) {
        String sheetName = sheet == null ? "" : sheet.getSheetName();
        if (ModelProdSalesConstants.isProjectSummarySheetName(sheetName)) {
            return ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        }
        int scanned = sheet == null ? -1 : com.poi.modelprodsales.integrate.ModelProdSalesSheetBalanceSupport.findHeader(sheet);
        if (scanned >= 0) {
            return scanned;
        }
        if (ModelProdSalesConstants.isGroupSummarySheetName(sheetName)) {
            return ModelProdSalesLayout.groupSummaryHeaderRow0();
        }
        return ModelProdSalesLayout.rowHeader() - 1;
    }

    /**
     * 从分厂/汇总实际月列表头扫年份窗口；扫不到再回退 {@code yearsCoveringRollingWindow(period)}。
     */
    private static List<Integer> yearsFromWorkbookOrPeriod(Workbook wb, YearMonth period) {
        Set<Integer> years = new LinkedHashSet<Integer>();
        if (wb != null) {
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                Sheet sheet = wb.getSheetAt(i);
                if (sheet == null) {
                    continue;
                }
                String name = sheet.getSheetName();
                if (!(ModelProdSalesConstants.isSummarySheetName(name)
                        || ModelProdSalesSummaryModuleRollupSupport.countsAsPlantResultSheet(sheet))) {
                    continue;
                }
                Row header = sheet.getRow(ModelProdSalesLayout.rowHeader() - 1);
                if (header == null) {
                    continue;
                }
                short last = header.getLastCellNum();
                for (int c = 0; c < last; c++) {
                    Cell cell = header.getCell(c);
                    if (cell == null || cell.getCellType() != CellType.STRING) {
                        continue;
                    }
                    String t = cell.getStringCellValue();
                    if (t == null) {
                        continue;
                    }
                    t = t.trim();
                    if (t.matches("\\d{4}-\\d{2}")) {
                        years.add(Integer.valueOf(Integer.parseInt(t.substring(0, 4))));
                    }
                }
                if (!years.isEmpty()) {
                    break;
                }
            }
        }
        if (!years.isEmpty()) {
            List<Integer> out = new ArrayList<Integer>(years);
            Collections.sort(out);
            return out;
        }
        return ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(period);
    }

    private static SheetPlan buildPlan(Sheet sheet, String name, YearMonth srcYm, YearMonth dstYm) {
        SheetKind kind = ModelProdSalesConstants.isProjectSummarySheetName(name)
                ? SheetKind.PROJECT : SheetKind.PLANT;
        int hr = headerRow0(sheet);
        List<String> srcHeaders = readHeaders(sheet, hr);
        Map<String, Integer> srcLabelToCol = labelIndex(srcHeaders);

        List<String> dstHeaders;
        ModelProdSalesPersonalDateTemplateSupport.DateCols projectCols = null;
        if (kind == SheetKind.PROJECT) {
            projectCols = ModelProdSalesPersonalDateTemplateSupport.DateCols.of(dstYm);
            dstHeaders = projectCols.expectedHeaderLabels();
        } else {
            // 厂别：目标表头与源一致（年份窗口不换），列映射恒等；跨表引用靠「项目汇总」colMap 改写
            dstHeaders = new ArrayList<>(srcHeaders);
        }
        Map<String, Integer> dstLabelToCol = labelIndex(dstHeaders);

        Map<Integer, Integer> oldToNew = new HashMap<>();
        for (Map.Entry<String, Integer> e : srcLabelToCol.entrySet()) {
            Integer dstCol = dstLabelToCol.get(e.getKey());
            if (dstCol != null) {
                oldToNew.put(e.getValue(), dstCol);
            }
        }
        // 月列进入近窗周区：公式仍引用旧月列时，落到该月第一周列
        if (kind == SheetKind.PROJECT && projectCols != null) {
            for (int mi = 0; mi < projectCols.weekOnly.size(); mi++) {
                YearMonth ym = projectCols.weekOnly.get(mi);
                String monthLabel = ModelProdSalesLayout.monthHeaderText(ym.getYear(), ym.getMonthValue());
                Integer srcMonthCol = srcLabelToCol.get(monthLabel);
                if (srcMonthCol == null || oldToNew.containsKey(srcMonthCol)) {
                    continue;
                }
                oldToNew.put(srcMonthCol, projectCols.weekCol(mi, 0));
            }
        }

        int bizOrItem = -1;
        if (kind == SheetKind.PROJECT) {
            Integer c = srcLabelToCol.get("类别");
            if (c == null) {
                c = srcLabelToCol.get("业务分类");
            }
            bizOrItem = c == null ? indexOf(srcHeaders, "类别") : c;
            if (bizOrItem < 0) {
                bizOrItem = indexOf(srcHeaders, "业务分类");
            }
        } else {
            Integer c = srcLabelToCol.get(ModelProdSalesLayout.HEADER_CATEGORY);
            bizOrItem = c == null ? indexOf(srcHeaders, ModelProdSalesLayout.HEADER_CATEGORY) : c;
        }
        return new SheetPlan(kind, hr, srcHeaders, srcLabelToCol, dstHeaders, dstLabelToCol,
                oldToNew, projectCols, bizOrItem);
    }

    private static void rebuildProjectSheet(Sheet src, Sheet dest, Workbook destWb, SheetPlan plan,
                                            Map<String, Map<Integer, Integer>> colMaps,
                                            Map<CellStyle, CellStyle> styleMap) {
        ModelProdSalesPersonalDateTemplateSupport.DateCols cols = plan.projectDstCols;
        int hr = plan.headerRow0;
        int groupRow = hr - 1;

        // 拷贝表头以上的标题行（若有）
        for (int r = 0; r < groupRow; r++) {
            copyRowShallow(src.getRow(r), dest.createRow(r), destWb, styleMap, null, colMaps, src.getSheetName());
        }

        Row srcGroup = src.getRow(groupRow);
        Row srcHeader = src.getRow(hr);
        Row destGroup = dest.createRow(groupRow);
        Row destHeader = dest.createRow(hr);
        if (srcGroup != null) {
            destGroup.setHeight(srcGroup.getHeight());
        }
        if (srcHeader != null) {
            destHeader.setHeight(srcHeader.getHeight());
        }

        CellStyle headerStyle = styleFrom(srcHeader, 0, destWb, styleMap);
        String[] fixed = ModelProdSalesHeaderCatalog.fillFixedHeaders();
        for (int c = 0; c < cols.fixedCount; c++) {
            Cell hc = destHeader.createCell(c);
            hc.setCellValue(c < fixed.length ? fixed[c] : "");
            if (headerStyle != null) {
                hc.setCellStyle(headerStyle);
            }
            Cell gc = destGroup.createCell(c);
            if (headerStyle != null) {
                gc.setCellStyle(headerStyle);
            }
        }
        writeProjectWeekHeaders(destGroup, destHeader, cols.historyWeeks, cols.historyStart, headerStyle);
        for (int mi = 0; mi < cols.weekOnly.size(); mi++) {
            YearMonth ym = cols.weekOnly.get(mi);
            String period = ModelProdSalesLayout.periodLabel(ym.getYear(), ym.getMonthValue());
            for (int w = 0; w < ModelProdSalesLayout.WEEKS_PER_MONTH; w++) {
                int c = cols.weekCol(mi, w);
                Cell g = destGroup.createCell(c);
                g.setCellValue(period);
                if (headerStyle != null) {
                    g.setCellStyle(headerStyle);
                }
                Cell h = destHeader.createCell(c);
                h.setCellValue(ModelProdSalesLayout.weekHeaderText(ym.getYear(), ym.getMonthValue(), w));
                if (headerStyle != null) {
                    h.setCellStyle(headerStyle);
                }
            }
        }
        for (int mi = 0; mi < cols.monthOnly.size(); mi++) {
            YearMonth ym = cols.monthOnly.get(mi);
            int c = cols.monthStart + mi;
            Cell h = destHeader.createCell(c);
            h.setCellValue(ModelProdSalesLayout.monthHeaderText(ym.getYear(), ym.getMonthValue()));
            if (headerStyle != null) {
                h.setCellStyle(headerStyle);
            }
            Cell g = destGroup.createCell(c);
            if (headerStyle != null) {
                g.setCellStyle(headerStyle);
            }
        }

        for (int r = hr + 1; r <= src.getLastRowNum(); r++) {
            Row srcRow = src.getRow(r);
            if (srcRow == null || isBlankRow(srcRow)) {
                continue;
            }
            Row destRow = dest.createRow(r);
            destRow.setHeight(srcRow.getHeight());
            String biz = plan.bizOrItemCol >= 0 ? cellText(srcRow.getCell(plan.bizOrItemCol)) : "";
            boolean keepEqual = ModelProdSalesPersonalRollSupport.isYieldOrCycleBiz(biz);

            for (int dstCol = 0; dstCol < cols.totalCols; dstCol++) {
                String label = dstCol < plan.dstHeaders.size() ? plan.dstHeaders.get(dstCol) : "";
                Integer srcCol = resolveProjectSrcCol(label, plan.srcLabelToCol, keepEqual);
                if (srcCol == null) {
                    continue;
                }
                Cell srcCell = srcRow.getCell(srcCol);
                if (srcCell == null) {
                    continue;
                }
                boolean divide = needsMonthToWeekDivide(label, plan.srcLabelToCol, keepEqual);
                Cell destCell = destRow.createCell(dstCol);
                writeRolledCell(srcCell, destCell, src.getSheetName(), colMaps, divide, destWb, styleMap);
            }
        }

        copyColumnWidths(src, dest, Math.max(srcHeadersWidth(src, hr), cols.totalCols));
        copyFreeze(src, dest);
        remapMergedRegions(src, dest, plan.oldColToNewCol, hr + 1);
    }

    private static void writeProjectWeekHeaders(Row group, Row header, List<YearMonth> months, int startCol,
                                                CellStyle style) {
        if (months == null) {
            return;
        }
        int c = startCol;
        for (YearMonth ym : months) {
            String period = ModelProdSalesLayout.periodLabel(ym.getYear(), ym.getMonthValue());
            for (int w = 0; w < ModelProdSalesLayout.WEEKS_PER_MONTH; w++) {
                Cell g = group.createCell(c);
                g.setCellValue(period);
                if (style != null) {
                    g.setCellStyle(style);
                }
                Cell h = header.createCell(c);
                h.setCellValue(ModelProdSalesLayout.weekHeaderText(ym.getYear(), ym.getMonthValue(), w));
                if (style != null) {
                    h.setCellStyle(style);
                }
                c++;
            }
        }
    }

    /**
     * 目标列标签 → 源列：优先同周/同月标签；近窗新周若源无周则回退该月月列。
     */
    private static Integer resolveProjectSrcCol(String dstLabel, Map<String, Integer> srcLabelToCol,
                                                boolean keepEqualIgnored) {
        if (dstLabel == null || dstLabel.isEmpty()) {
            return null;
        }
        Integer exact = srcLabelToCol.get(dstLabel);
        if (exact != null) {
            return exact;
        }
        int[] week = parseWeekLabel(dstLabel);
        if (week != null) {
            String monthLabel = ModelProdSalesLayout.monthHeaderText(week[0], week[1]);
            return srcLabelToCol.get(monthLabel);
        }
        return null;
    }

    private static boolean needsMonthToWeekDivide(String dstLabel, Map<String, Integer> srcLabelToCol,
                                                  boolean keepEqual) {
        if (keepEqual || dstLabel == null || dstLabel.isEmpty()) {
            return false;
        }
        if (srcLabelToCol.containsKey(dstLabel)) {
            return false; // 源已有同周，不拆
        }
        int[] week = parseWeekLabel(dstLabel);
        if (week == null) {
            return false;
        }
        String monthLabel = ModelProdSalesLayout.monthHeaderText(week[0], week[1]);
        return srcLabelToCol.containsKey(monthLabel);
    }

    private static void rebuildPlantSheet(Sheet src, Sheet dest, Workbook destWb, SheetPlan plan,
                                          List<Integer> dstYears, YearMonth dstYm,
                                          Map<String, Map<Integer, Integer>> colMaps,
                                          Map<CellStyle, CellStyle> styleMap) {
        ModelProdSalesColumnMap cols = new ModelProdSalesColumnMap(dstYears, dstYm);
        int hr = plan.headerRow0;
        int groupRow = ModelProdSalesLayout.rowWeekGroup() - 1;

        // 顶部 1～9 行是 Total 区（含第 1 行主表头副本）。年份窗口变化后列标签整体平移，
        // 不能浅拷贝旧区（会残留旧年表头、Total 合并丢失）；数据写完后用 writeTopTotal 重建。

        Row srcGroup = src.getRow(groupRow);
        Row srcHeader = src.getRow(hr);
        Row destGroup = dest.createRow(groupRow);
        Row destHeader = dest.createRow(hr);
        if (srcGroup != null) {
            destGroup.setHeight(srcGroup.getHeight());
        }
        if (srcHeader != null) {
            destHeader.setHeight(srcHeader.getHeight());
        }
        CellStyle headerStyle = styleFrom(srcHeader, 0, destWb, styleMap);

        String[] plantHeaders = ModelProdSalesHeaderCatalog.plantFixedHeaders();
        for (int c = 0; c < plantHeaders.length; c++) {
            Cell cell = destHeader.createCell(c);
            cell.setCellValue(plantHeaders[c]);
            if (headerStyle != null) {
                cell.setCellStyle(headerStyle);
            }
        }
        int col = cols.monthStart();
        for (int year : dstYears) {
            for (int month = 1; month <= ModelProdSalesLayout.MONTHS_PER_YEAR; month++) {
                Cell monthCell = destHeader.createCell(col++);
                monthCell.setCellValue(ModelProdSalesLayout.monthHeaderText(year, month));
                if (headerStyle != null) {
                    monthCell.setCellStyle(headerStyle);
                }
            }
        }
        if (cols.spacerLeft() >= 0) {
            destHeader.createCell(cols.spacerLeft());
        }
        for (int b = 0; b < ModelProdSalesHeaderCatalog.plantBridgeHeaders().length; b++) {
            Cell bridge = destHeader.createCell(cols.bridgeStart() + b);
            bridge.setCellValue(ModelProdSalesHeaderCatalog.plantBridgeHeaders()[b]);
            if (headerStyle != null) {
                bridge.setCellStyle(headerStyle);
            }
        }
        if (cols.spacerRight() >= 0) {
            destHeader.createCell(cols.spacerRight());
        }
        for (int year : dstYears) {
            for (int month = 1; month <= ModelProdSalesLayout.MONTHS_PER_YEAR; month++) {
                int yearIdx = ModelProdSalesLayout.yearIndex(dstYears, year);
                int weekFirst = cols.weekCol(yearIdx, month, 0);
                String period = ModelProdSalesLayout.periodLabel(year, month);
                for (int w = 0; w < ModelProdSalesLayout.WEEKS_PER_MONTH; w++) {
                    int weekCol = weekFirst + w;
                    Cell g = destGroup.createCell(weekCol);
                    g.setCellValue(period);
                    if (headerStyle != null) {
                        g.setCellStyle(headerStyle);
                    }
                    Cell h = destHeader.createCell(weekCol);
                    h.setCellValue(ModelProdSalesLayout.weekHeaderText(year, month, w));
                    if (headerStyle != null) {
                        h.setCellStyle(headerStyle);
                    }
                }
            }
        }

        // 刷新 plan 的 dst 映射（重建后列位与 expectedPlantHeaders 一致）
        Map<String, Integer> dstLabelToCol = labelIndex(readHeaders(dest, hr));
        int lastDataRow0 = ModelProdSalesLayout.rowDataStart() - 2;
        for (int r = hr + 1; r <= src.getLastRowNum(); r++) {
            Row srcRow = src.getRow(r);
            if (srcRow == null || isBlankRow(srcRow)) {
                continue;
            }
            Row destRow = dest.createRow(r);
            destRow.setHeight(srcRow.getHeight());
            for (Map.Entry<String, Integer> e : plan.srcLabelToCol.entrySet()) {
                Integer dstCol = dstLabelToCol.get(e.getKey());
                if (dstCol == null) {
                    continue;
                }
                Cell srcCell = srcRow.getCell(e.getValue());
                if (srcCell == null) {
                    continue;
                }
                Cell destCell = destRow.createCell(dstCol);
                writeRolledCell(srcCell, destCell, src.getSheetName(), colMaps, false, destWb, styleMap);
            }
            lastDataRow0 = Math.max(lastDataRow0, r);
        }
        copyColumnWidths(src, dest, cols.totalCols());
        copyFreeze(src, dest);
        remapMergedRegions(src, dest, plan.oldColToNewCol, hr + 1);

        ModelProdSalesStyles styles = new ModelProdSalesStyles((XSSFWorkbook) destWb);
        ModelProdSalesSheetTopTotalSupport.writeTopTotal(
                dest, cols, styles, lastDataRow0, dest.getSheetName());
    }

    private static void rewriteFormulasInPlace(Sheet sheet, Map<String, Map<Integer, Integer>> colMaps) {
        String sheetName = sheet.getSheetName();
        for (int r = 0; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            short last = row.getLastCellNum();
            for (int c = 0; c < last; c++) {
                Cell cell = row.getCell(c);
                if (cell == null || cell.getCellType() != CellType.FORMULA) {
                    continue;
                }
                String original = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(cell);
                String rewritten = ModelProdSalesColumnFormulaRewriter.rewrite(original, sheetName, colMaps);
                if (original != null && !original.equals(rewritten)) {
                    ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, rewritten);
                }
            }
        }
    }

    private static void writeRolledCell(Cell src, Cell dest, String currentSheet,
                                        Map<String, Map<Integer, Integer>> colMaps,
                                        boolean divideByFour, Workbook destWb,
                                        Map<CellStyle, CellStyle> styleMap) {
        if (src.getCellStyle() != null) {
            CellStyle st = styleMap.computeIfAbsent(src.getCellStyle(), s -> {
                CellStyle cloned = destWb.createCellStyle();
                cloned.cloneStyleFrom(s);
                return cloned;
            });
            dest.setCellStyle(st);
        }
        CellType type = src.getCellType();
        if (type == CellType.FORMULA) {
            String f = ModelProdSalesColumnFormulaRewriter.rewrite(ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(src), currentSheet, colMaps);
            if (divideByFour) {
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(dest, ModelProdSalesExcelFormula.divideMonthToWeek("(" + f + ")"));
            } else {
                ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(dest, f);
            }
            return;
        }
        if (type == CellType.NUMERIC) {
            double v = src.getNumericCellValue();
            dest.setCellValue(divideByFour ? v / 4.0 : v);
            return;
        }
        if (type == CellType.BOOLEAN) {
            dest.setCellValue(src.getBooleanCellValue());
            return;
        }
        if (type == CellType.STRING) {
            if (divideByFour) {
                String divided = ModelProdSalesPersonalRollSupport.divideByFour(src.getStringCellValue());
                if (!divided.isEmpty()) {
                    try {
                        dest.setCellValue(Double.parseDouble(divided));
                        return;
                    } catch (NumberFormatException ignore) {
                        // fall through
                    }
                }
            }
            dest.setCellValue(src.getRichStringCellValue());
            return;
        }
        if (type == CellType.BLANK) {
            dest.setBlank();
            return;
        }
        String text = cellText(src);
        if (divideByFour) {
            String divided = ModelProdSalesPersonalRollSupport.divideByFour(text);
            if (!divided.isEmpty()) {
                try {
                    dest.setCellValue(Double.parseDouble(divided));
                    return;
                } catch (NumberFormatException ignore) {
                    // fall through
                }
            }
        }
        if (!text.isEmpty()) {
            dest.setCellValue(text);
        }
    }

    private static void copySheetWithStyles(Sheet src, Sheet dest, Workbook destWb,
                                            Map<CellStyle, CellStyle> styleMap, boolean keepMerges) {
        int maxCol = 0;
        for (int r = 0; r <= src.getLastRowNum(); r++) {
            Row srcRow = src.getRow(r);
            Row destRow = dest.createRow(r);
            if (srcRow == null) {
                continue;
            }
            destRow.setHeight(srcRow.getHeight());
            short last = srcRow.getLastCellNum();
            if (last > maxCol) {
                maxCol = last;
            }
            for (int c = 0; c < last; c++) {
                Cell srcCell = srcRow.getCell(c);
                if (srcCell == null) {
                    continue;
                }
                Cell destCell = destRow.createCell(c);
                copyCellRaw(srcCell, destCell);
                if (srcCell.getCellStyle() != null) {
                    CellStyle destStyle = styleMap.computeIfAbsent(srcCell.getCellStyle(), style -> {
                        CellStyle cloned = destWb.createCellStyle();
                        cloned.cloneStyleFrom(style);
                        return cloned;
                    });
                    destCell.setCellStyle(destStyle);
                }
            }
        }
        for (int c = 0; c < maxCol; c++) {
            dest.setColumnWidth(c, src.getColumnWidth(c));
            dest.setColumnHidden(c, src.isColumnHidden(c));
        }
        for (int i = 0; i < src.getNumMergedRegions(); i++) {
            dest.addMergedRegion(src.getMergedRegion(i).copy());
        }
        dest.setDisplayGridlines(src.isDisplayGridlines());
        dest.setDefaultColumnWidth(src.getDefaultColumnWidth());
        dest.setDefaultRowHeight(src.getDefaultRowHeight());
        copyFreeze(src, dest);
    }

    private static void copyRowShallow(Row srcRow, Row destRow, Workbook destWb,
                                       Map<CellStyle, CellStyle> styleMap,
                                       Map<Integer, Integer> colRemap,
                                       Map<String, Map<Integer, Integer>> colMaps,
                                       String sheetName) {
        if (srcRow == null || destRow == null) {
            return;
        }
        destRow.setHeight(srcRow.getHeight());
        short last = srcRow.getLastCellNum();
        for (int c = 0; c < last; c++) {
            Cell srcCell = srcRow.getCell(c);
            if (srcCell == null) {
                continue;
            }
            int dstCol = colRemap != null && colRemap.containsKey(c) ? colRemap.get(c) : c;
            Cell destCell = destRow.createCell(dstCol);
            if (srcCell.getCellType() == CellType.FORMULA) {
                writeRolledCell(srcCell, destCell, sheetName, colMaps, false, destWb, styleMap);
            } else {
                copyCellRaw(srcCell, destCell);
                if (srcCell.getCellStyle() != null) {
                    CellStyle st = styleMap.computeIfAbsent(srcCell.getCellStyle(), s -> {
                        CellStyle cloned = destWb.createCellStyle();
                        cloned.cloneStyleFrom(s);
                        return cloned;
                    });
                    destCell.setCellStyle(st);
                }
            }
        }
    }

    private static void copyCellRaw(Cell src, Cell dest) {
        CellType type = src.getCellType();
        if (type == CellType.FORMULA) {
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(dest, ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(src));
            return;
        }
        switch (type) {
            case NUMERIC:
                dest.setCellValue(src.getNumericCellValue());
                break;
            case BOOLEAN:
                dest.setCellValue(src.getBooleanCellValue());
                break;
            case STRING:
                dest.setCellValue(src.getRichStringCellValue());
                break;
            case BLANK:
                dest.setBlank();
                break;
            default:
                String t = cellText(src);
                if (!t.isEmpty()) {
                    dest.setCellValue(t);
                }
                break;
        }
    }

    private static void copyFreeze(Sheet src, Sheet dest) {
        if (src.getPaneInformation() != null && src.getPaneInformation().isFreezePane()) {
            dest.createFreezePane(
                    src.getPaneInformation().getVerticalSplitPosition(),
                    src.getPaneInformation().getHorizontalSplitPosition());
        }
    }

    private static void copyColumnWidths(Sheet src, Sheet dest, int maxCol) {
        for (int c = 0; c < maxCol; c++) {
            try {
                dest.setColumnWidth(c, src.getColumnWidth(Math.min(c, srcHeadersWidth(src, 0))));
            } catch (Exception ignore) {
                dest.setColumnWidth(c, 11 * 256);
            }
        }
    }

    private static int srcHeadersWidth(Sheet src, int hr) {
        Row row = src.getRow(hr);
        if (row == null) {
            return 64;
        }
        return Math.max(row.getLastCellNum(), 64);
    }

    private static void remapMergedRegions(Sheet src, Sheet dest, Map<Integer, Integer> oldToNew, int dataStart0) {
        for (int i = 0; i < src.getNumMergedRegions(); i++) {
            CellRangeAddress region = src.getMergedRegion(i);
            if (region.getFirstRow() < dataStart0) {
                continue;
            }
            Integer c1 = oldToNew.get(region.getFirstColumn());
            Integer c2 = oldToNew.get(region.getLastColumn());
            if (c1 == null || c2 == null) {
                continue;
            }
            int left = Math.min(c1, c2);
            int right = Math.max(c1, c2);
            dest.addMergedRegion(new CellRangeAddress(
                    region.getFirstRow(), region.getLastRow(), left, right));
        }
    }

    /** 锚点当月及之后的周列取消隐藏（滚动后原先历史折叠可能仍带着 hidden） */
    private static void unhideWeekColumnsFromAnchor(Sheet sheet, int headerRow0, YearMonth anchor) {
        if (sheet == null || anchor == null) {
            return;
        }
        Row header = sheet.getRow(headerRow0);
        if (header == null) {
            return;
        }
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            int[] week = parseWeekLabel(cellText(header.getCell(c)));
            if (week == null) {
                continue;
            }
            YearMonth ym = YearMonth.of(week[0], week[1]);
            if (!ym.isBefore(anchor)) {
                sheet.setColumnHidden(c, false);
            }
        }
    }

    private static List<String> readHeaders(Sheet sheet, int headerRow0) {
        List<String> out = new ArrayList<>();
        Row row = sheet == null ? null : sheet.getRow(headerRow0);
        if (row == null) {
            return out;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            out.add(cellText(row.getCell(c)));
        }
        return out;
    }

    private static Map<String, Integer> labelIndex(List<String> headers) {
        Map<String, Integer> out = new LinkedHashMap<>();
        if (headers == null) {
            return out;
        }
        for (int i = 0; i < headers.size(); i++) {
            String h = headers.get(i);
            if (h == null || h.isBlank()) {
                continue;
            }
            out.putIfAbsent(h.trim(), i);
        }
        return out;
    }

    private static int indexOf(List<String> headers, String name) {
        if (headers == null || name == null) {
            return -1;
        }
        for (int i = 0; i < headers.size(); i++) {
            if (name.equals(headers.get(i))) {
                return i;
            }
        }
        return -1;
    }

    private static CellStyle styleFrom(Row row, int col, Workbook destWb, Map<CellStyle, CellStyle> styleMap) {
        if (row == null) {
            return null;
        }
        Cell cell = row.getCell(col);
        if (cell == null || cell.getCellStyle() == null) {
            return null;
        }
        return styleMap.computeIfAbsent(cell.getCellStyle(), s -> {
            CellStyle cloned = destWb.createCellStyle();
            cloned.cloneStyleFrom(s);
            return cloned;
        });
    }

    private static boolean isBlankRow(Row row) {
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            if (!cellText(row.getCell(c)).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private static String cellText(Cell cell) {
        if (cell == null) {
            return "";
        }
        return ModelProdSalesCellReader.read(cell, cell.getSheet() == null ? null : cell.getSheet().getWorkbook());
    }

    /** 解析周表头如 26/5/1 → [2026,5,0]；失败返回 null */
    private static int[] parseWeekLabel(String label) {
        if (label == null || label.isBlank()) {
            return null;
        }
        return com.poi.modelprodsales.integrate.ModelProdSalesBundleAlignedLayout.parseWeekLabel(label.trim());
    }
}
