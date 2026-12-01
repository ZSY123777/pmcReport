package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesCellReader;
import com.poi.modelprodsales.integrate.ModelProdSalesColumnGrouping;
import com.poi.modelprodsales.integrate.ModelProdSalesColumnMap;
import com.poi.modelprodsales.integrate.ModelProdSalesExcelFormula;
import com.poi.modelprodsales.integrate.ModelProdSalesGroupSummarySupport;
import com.poi.modelprodsales.integrate.ModelProdSalesHistoryWeekFoldSupport;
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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 生成产销表 / 手改 Excel：按月版本锚点 +1，漂移「项目汇总」「产销汇总」「产销xxxx」。
 * <p>
 * 要点：
 * <ul>
 *   <li>按标准表头标签对齐列（不绑死列号）</li>
 *   <li>项目汇总：近窗平移；新进近窗的月列拆四周（数量÷4；良率/周期/厂别比例原样）</li>
 *   <li>公式：按各 Sheet「旧列→新列」重写列字母（含跨表引用），行号不变</li>
 *   <li>厂别表年份窗口随源表保留（生成下月不扩到「再下一年」）；结构原样拷贝，只改写跨表公式列引用并刷新历史周折叠</li>
 *   <li>若源/目标年份窗口确有不同（异常源表），才重建厂别表头/数据并重写顶部 Total 区</li>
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
            List<String> rollable = listRollableSheets(srcWb);
            if (rollable.isEmpty()) {
                throw new IllegalArgumentException("源文件缺少「项目」「汇总」或厂别产销表，无法生成下月");
            }

            Map<String, SheetPlan> plans = new LinkedHashMap<>();
            for (String name : rollable) {
                Sheet sheet = srcWb.getSheet(name);
                plans.put(name, buildPlan(sheet, name, srcYm, dstYm));
            }
            Map<String, Map<Integer, Integer>> colMaps = new HashMap<>();
            for (Map.Entry<String, SheetPlan> e : plans.entrySet()) {
                colMaps.put(e.getKey(), e.getValue().oldColToNewCol);
                // 项目 Sheet 落盘名为「项目」：旧名「项目汇总」的列映射也挂到新名上
                if (ModelProdSalesConstants.isProjectSummarySheetName(e.getKey())) {
                    colMaps.put(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME,
                            e.getValue().oldColToNewCol);
                }
            }

            // 厂别动态列年份窗口：生成下月保持与源表一致（如 2026+2027），不随跨年变成 2027+2028
            List<Integer> srcYears = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(srcYm);
            List<Integer> dstYears = srcYears;
            boolean plantYearsSame = true;

            try (Workbook outWb = new XSSFWorkbook()) {
                Map<CellStyle, CellStyle> styleMap = new HashMap<>();
                for (int i = 0; i < srcWb.getNumberOfSheets(); i++) {
                    Sheet srcSheet = srcWb.getSheetAt(i);
                    String name = srcSheet.getSheetName();
                    SheetPlan plan = plans.get(name);
                    if (plan == null) {
                        boolean keepMerges = ModelProdSalesConstants.isPublicSheetSlot(name)
                                || ModelProdSalesConstants.isPublicTailSheet(name);
                        copySheetWithStyles(srcSheet, outWb.createSheet(name), outWb, styleMap, keepMerges);
                        continue;
                    }
                    if (plan.kind == SheetKind.PROJECT) {
                        String destName = ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME;
                        rebuildProjectSheet(srcSheet, outWb.createSheet(destName), outWb, plan, colMaps,
                                styleMap);
                    } else if (plantYearsSame) {
                        // 年份窗口不变：原样拷贝后就地改写公式列引用
                        Sheet dest = outWb.createSheet(name);
                        copySheetWithStyles(srcSheet, dest, outWb, styleMap, false);
                        rewriteFormulasInPlace(dest, colMaps);
                    } else {
                        rebuildPlantSheet(srcSheet, outWb.createSheet(name), outWb, plan, dstYears, dstYm,
                                colMaps, styleMap);
                    }
                }

                ModelProdSalesLayout.setPeriodAnchor(dstYm);
                try {
                    ModelProdSalesColumnMap plantCols = new ModelProdSalesColumnMap(dstYears, dstYm);
                    for (String name : rollable) {
                        Sheet sheet = outWb.getSheet(name);
                        if (sheet == null && ModelProdSalesConstants.isProjectSummarySheetName(name)) {
                            sheet = ModelProdSalesConstants.findProjectSummarySheet(outWb);
                        }
                        if (sheet == null) {
                            continue;
                        }
                        String sheetName = sheet.getSheetName();
                        int hr = headerRow0(sheet);
                        // 新进历史的周列隐藏；离开历史区的由 collapse 只处理「之前」——先解除再折叠
                        unhideWeekColumnsFromAnchor(sheet, hr, dstYm);
                        // copySheet 不带列大纲：按目标月锚点重建组合（近窗周随「生成下月」前移）
                        if (ModelProdSalesConstants.isProjectSummarySheetName(sheetName)) {
                            // 与产销数据同一套填写模板大纲（含当月前历史周）
                            ModelProdSalesPersonalDateTemplateSupport.ensureProjectSheetMatchesFill(
                                    sheet, dstYm);
                            ModelProdSalesProjectBottleneckRollupSupport.grayLockCurrentAndLaterWeeks(
                                    sheet, dstYm);
                            ModelProdSalesProjectSheetViewSupport.applyHideAndFreeze(sheet);
                            continue;
                        }
                        ModelProdSalesHistoryWeekFoldSupport.collapseWeekColumnsBeforeAnchor(sheet, hr);
                        if (ModelProdSalesConstants.isGroupSummarySheetName(sheetName)) {
                            // 月视图 + 删周列 + 库存 SUM（与生成口径一致）
                            ModelProdSalesGroupSummarySupport.finalizeExisting(sheet);
                        } else if (ModelProdSalesConstants.isSummarySheetName(sheetName)
                                || ModelProdSalesSummaryModuleRollupSupport.countsAsPlantResultSheet(sheet)) {
                            ModelProdSalesColumnGrouping.apply(sheet, plantCols);
                        }
                    }
                    rewriteLegacyProjectSheetNameInFormulas(outWb);
                    ModelProdSalesPercentSupport.applyYieldIntegerDisplay(outWb);
                    ModelProdSalesProjectSheetViewSupport.applyHideAndFreeze(outWb);
                    com.poi.modelprodsales.integrate.ModelProdSalesProjectInfoLinkSupport.applyWorkbook(outWb, dstYm);
                    com.poi.modelprodsales.integrate.ModelProdSalesSheetBalanceSupport.applyWorkbook(outWb);
                    com.poi.modelprodsales.integrate.ModelProdSalesFormulaLostHighlight.mark(outWb);
                    com.poi.modelprodsales.integrate.ModelProdSalesHistoryLockSupport.lockBeforeAnchor(outWb, dstYm);
                    com.poi.modelprodsales.integrate.ModelProdSalesFinalWorkbookTrimSupport.hideSummarySheet(outWb);
                } finally {
                    ModelProdSalesLayout.clearPeriodAnchor();
                }

                ModelProdSalesWorkbookFinish.write(outWb, bos);
            }
            return new RollResult(bos.toByteArray(), srcYm, dstYm, rollable.size());
        } finally {
            ModelProdSalesCellReader.clearCaches();
        }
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
            Integer c = srcLabelToCol.get("业务分类");
            bizOrItem = c == null ? indexOf(srcHeaders, "业务分类") : c;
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

    /** 厂别公式里若仍写『项目汇总』，改为『项目』以匹配落盘 Sheet 名。 */
    private static void rewriteLegacyProjectSheetNameInFormulas(Workbook wb) {
        String legacy = ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME_LEGACY;
        String modern = ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME;
        if (wb == null || legacy.equals(modern)) {
            return;
        }
        String fromQuoted = "'" + legacy + "'!";
        String toQuoted = "'" + modern + "'!";
        String fromPlain = legacy + "!";
        String toPlain = modern + "!";
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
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
                    String f = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(cell);
                    if (f == null || (!f.contains(legacy))) {
                        continue;
                    }
                    ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, f.replace(fromQuoted, toQuoted).replace(fromPlain, toPlain));
                }
            }
        }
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
