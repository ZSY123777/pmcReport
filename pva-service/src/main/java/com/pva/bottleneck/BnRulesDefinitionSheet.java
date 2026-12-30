package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.apache.poi.xssf.usermodel.DefaultIndexedColorMap;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * 瓶颈明细工作簿首页「规则定义」（纯文本+样式，无公式；不参与上传落库）。
 */
public final class BnRulesDefinitionSheet {

    private static final int COL_L_LABEL = 1;
    private static final int COL_L_TEXT = 2;
    private static final int COL_L_END = 4;
    private static final int COL_GAP_1 = 5;
    private static final int COL_M_LABEL = 6;
    private static final int COL_M_TEXT = 7;
    private static final int COL_M_END = 9;
    private static final int COL_GAP_2 = 10;
    private static final int COL_R_TYPE = 11;
    private static final int COL_R_RULE = 12;
    private static final int COL_R_DESC = 13;
    private static final int COL_R_END = 14;

    private static final String[][] UPLOAD_ITEMS = {
            {"大替代组", "全库统一，不需各人上传。每周 RD 物料总需求在「数据清洗」洗完后台自动同步；导出时用于竖排替代料与汇总行。"},
            {"投产计划", "必填。Sheet 名称≤31 字符且与分机种页签一致；生产工厂；"
                    + "机种与「RD需求汇总」逐字一致（含逗号）；制程与 BOM 一致；"
                    + "周期第 1 行分组为「光学投产-DP」或「瓶颈分配-物料」。"},
            {"BOM 清单", "必填。每行机种列须填完整机种名（勿只合并首格）；与投产机种完全一致；"
                    + "内外制/DO 按模板维护。"},
            {"物料主数据", "上传包不导入。公共主数据写入 BN_MaterialMaster 全表；导出按本人 BOM 料号及其同大替代组成员筛选。"},
            {"RD 总需求", "上传包不导入。导出时按本人投产+BOM 料号从库内 RD需求汇总 筛选生成。"},
            {"库存数据", "上传包不导入。公共库存写入 BN_Inventory 全表，导出时只按本人 BOM 料号筛选，不按人筛。"},
            {"库存禁用", "上传包不导入。导出时按本人 BOM 料号从库存禁用公共表筛选。"},
            {"到料计划", "固定表头；含分机种单板与电子料公用表。"},
            {"库位归属", "上传包不导入。导出时带入库位归属公共表全表。"},
    };

    private static final String[][] EXPORT_ITEMS = {
            {"RD需求汇总（门户）", "全员共用、导出周量来源。可独立页上传；也可在「数据清洗」上传 RD 物料总需求后后台自动导入（第 1 行分配类型会在后台规范为光学投产-DP / 瓶颈分配-物料）。"},
            {"RD总需求", "导出源表；仅含与本人 BOM 料号匹配的需求行。"},
            {"需求汇总", "导出生成；备注可上传带回。"},
            {"瓶颈汇总", "导出生成（风险料号）；备注风险按分配后总缺口；仍保留分配前/后明细行对照。"},
            {"分机种 Sheet", "按投产机种/Sheet 生成；有 RD需求汇总 时周需求固定「瓶颈分配-物料」；投产/订单缺口与两列风险均按分配后。"},
            {"拆月成周", "可选；改写本人库内周列后重新导出。"},
            {"数据隔离", "上传/导出按登录 UploadUser 隔离。"},
    };

    private static final String[][] PROD_RISK = {
            {"类型", "规则", "划分原则"},
            {"紧急停线风险", "从今天起一个月内", "分配后投产缺口为负，且列区间与今天～+30 天相交"},
            {"高风险预警", "拆周后其余周为负", "周列缺口为负即拆周缺料，不看 L/T"},
            {"潜在风险监控", "月份列为负", "拆周后月份缺口为负且落在今天+L/T 内"},
            {"新物料/项目导入", "手动备注", "验证/打样/新项目爬坡等在备注说明"},
    };

    private static final String[][] ORDER_RISK = {
            {"类型", "规则（列结束日相对 TODAY+L/T）", "划分原则"},
            {"（口径）", "分配后", "分机种读「订单缺口」行；周需求=瓶颈分配-物料"},
            {BnOrdGapRiskLabels.HIGH, "≤ 截止日 − 56 天（约 8 周以外）",
                    "订单缺口为负，且区间结束日距 L/T 截止超过约 8 周"},
            {BnOrdGapRiskLabels.MEDIUM, "截止日 − 56 天 ～ − 28 天（约 4～8 周）",
                    "订单缺口为负，落在约 4～8 周带"},
            {BnOrdGapRiskLabels.LOW, "截止日 − 28 天 ～ − 14 天（约 2～4 周）",
                    "订单缺口为负，落在约 2～4 周带"},
            {"（不标等级）", "截止日前 14 天内", "最近约 2 周内为负暂不标订单风险"},
    };

    private BnRulesDefinitionSheet() {
    }

    /** 写完数据后调用：生成规则页并移到索引 0（须在公式登记完成之后、{@link BnWorkbookFinish} 之前）。 */
    public static void appendAndMoveFirst(Workbook wb, BnExportStyles styles) {
        Sheet sheet = wb.createSheet(BnSheetNames.RULES_DEFINITION);
        fill(sheet, styles);
        moveToFirst(wb);
    }

    public static void moveToFirst(Workbook wb) {
        if (wb.getSheetIndex(BnSheetNames.RULES_DEFINITION) > 0) {
            wb.setSheetOrder(BnSheetNames.RULES_DEFINITION, 0);
        }
    }

    static void fill(Sheet sheet, BnExportStyles styles) {
        RuleStyles rs = RuleStyles.create(sheet.getWorkbook(), styles);
        BnSummarySheetTheme summaryTheme = rs.summaryTheme;

        int row = 1;
        setMerged(sheet, row, COL_L_LABEL, COL_R_END, "PMC 瓶颈明细 · 规则定义", rs.title);
        BnSheetTheme.setRowHeight(sheet, row, 26f);
        row++;
        setMerged(sheet, row, COL_L_LABEL, COL_R_END,
                "本页为说明，不参与上传与公式计算。整理数据见左栏；完整包在门户「瓶颈明细」上传后「生成瓶颈并导出」。",
                rs.body);
        row += 2;

        paintSectionHeader(sheet, row, "上传整理清单", COL_L_LABEL, COL_L_END, rs.section);
        paintSectionHeader(sheet, row, "导出自动生成", COL_M_LABEL, COL_M_END, rs.section);
        paintSectionHeader(sheet, row, "投产缺口 · 风险", COL_R_TYPE, COL_R_END, rs.section);
        row++;

        int bodyRows = Math.max(UPLOAD_ITEMS.length, Math.max(EXPORT_ITEMS.length, PROD_RISK.length));
        int bodyStart = row;
        for (int i = 0; i < bodyRows; i++) {
            if (i < UPLOAD_ITEMS.length) {
                writeItem(sheet, row, COL_L_LABEL, COL_L_TEXT, COL_L_END,
                        UPLOAD_ITEMS[i][0], UPLOAD_ITEMS[i][1], rs.label, rs.body);
            }
            if (i < EXPORT_ITEMS.length) {
                writeItem(sheet, row, COL_M_LABEL, COL_M_TEXT, COL_M_END,
                        EXPORT_ITEMS[i][0], EXPORT_ITEMS[i][1], rs.label, rs.body);
            }
            if (i < PROD_RISK.length) {
                writeRiskRow(sheet, row, PROD_RISK[i], summaryTheme, rs);
            }
            BnSheetTheme.setRowHeight(sheet, row, i == 0 ? 22f : 44f);
            row++;
        }
        int bodyEnd = row - 1;
        frameBlock(sheet, bodyStart, bodyEnd, COL_L_LABEL, COL_L_END, rs.grid);
        frameBlock(sheet, bodyStart, bodyEnd, COL_M_LABEL, COL_M_END, rs.grid);
        frameBlock(sheet, bodyStart, bodyEnd, COL_R_TYPE, COL_R_END, rs.grid);

        row++;
        paintSectionHeader(sheet, row, "订单缺口 · 风险（分机种 B 列）", COL_R_TYPE, COL_R_END, rs.section);
        row++;
        int ordStart = row;
        for (String[] ord : ORDER_RISK) {
            writeOrderRiskRow(sheet, row, ord, rs);
            BnSheetTheme.setRowHeight(sheet, row, ordStart == row ? 22f : 40f);
            row++;
        }
        frameBlock(sheet, ordStart, row - 1, COL_R_TYPE, COL_R_END, rs.grid);

        row++;
        setMerged(sheet, row, COL_L_LABEL, COL_R_END,
                "口径与当前门户导出一致；线下旧模板冲突时以导出为准。",
                rs.body);

        setColumnWidths(sheet);
        sheet.createFreezePane(0, 4);
    }

    private static void writeItem(Sheet sheet, int row, int colLabel, int colText, int colEnd,
                                  String name, String detail, CellStyle label, CellStyle body) {
        BnExportCells.header(sheet, row, colLabel, name, label);
        setMerged(sheet, row, colText, colEnd, detail, body);
    }

    private static void writeRiskRow(Sheet sheet, int row, String[] cols, BnSummarySheetTheme theme, RuleStyles rs) {
        if (cols.length == 0) {
            return;
        }
        CellStyle typeStyle = prodRiskStyle(theme, cols[0], rs.label);
        BnExportCells.header(sheet, row, COL_R_TYPE, cols[0], typeStyle);
        if (cols.length > 1) {
            BnExportCells.header(sheet, row, COL_R_RULE, cols[1], rs.body);
        }
        if (cols.length > 2) {
            setMerged(sheet, row, COL_R_DESC, COL_R_END, cols[2], rs.body);
        }
    }

    private static void writeOrderRiskRow(Sheet sheet, int row, String[] cols, RuleStyles rs) {
        if (cols.length == 0) {
            return;
        }
        CellStyle typeStyle = orderRiskStyle(rs, cols[0]);
        BnExportCells.header(sheet, row, COL_R_TYPE, cols[0], typeStyle);
        if (cols.length > 1) {
            BnExportCells.header(sheet, row, COL_R_RULE, cols[1], rs.body);
        }
        if (cols.length > 2) {
            setMerged(sheet, row, COL_R_DESC, COL_R_END, cols[2], rs.body);
        }
    }

    private static CellStyle prodRiskStyle(BnSummarySheetTheme theme, String type, CellStyle fallback) {
        if (theme == null) {
            return fallback;
        }
        if ("紧急停线风险".equals(type)) {
            return theme.riskEmergency;
        }
        if ("高风险预警".equals(type)) {
            return theme.riskHigh;
        }
        if ("潜在风险监控".equals(type)) {
            return theme.riskPotential;
        }
        if ("新物料/项目导入".equals(type)) {
            return theme.riskNew;
        }
        if ("类型".equals(type)) {
            return theme.legend;
        }
        return fallback;
    }

    private static CellStyle orderRiskStyle(RuleStyles rs, String type) {
        if (BnOrdGapRiskLabels.HIGH.equals(type)) {
            return rs.ordHigh;
        }
        if (BnOrdGapRiskLabels.MEDIUM.equals(type)) {
            return rs.ordMed;
        }
        if (BnOrdGapRiskLabels.LOW.equals(type)) {
            return rs.ordLow;
        }
        if ("类型".equals(type)) {
            return rs.label;
        }
        return rs.body;
    }

    private static void paintSectionHeader(Sheet sheet, int row, String text, int c0, int c1, CellStyle style) {
        setMerged(sheet, row, c0, c1, text, style);
    }

    private static void setMerged(Sheet sheet, int row1, int colStart, int colEnd, String text, CellStyle style) {
        if (colEnd > colStart) {
            sheet.addMergedRegion(new CellRangeAddress(row1 - 1, row1 - 1, colStart - 1, colEnd - 1));
        }
        BnExportCells.header(sheet, row1, colStart, text == null ? "" : text, style);
        for (int c = colStart; c <= colEnd; c++) {
            Cell cell = cellAt(sheet, row1, c);
            cell.setCellStyle(style);
            if (c == colStart && text != null) {
                cell.setCellValue(text);
            }
        }
    }

    private static void frameBlock(Sheet sheet, int rowStart, int rowEnd, int colStart, int colEnd, CellStyle grid) {
        for (int r = rowStart; r <= rowEnd; r++) {
            for (int c = colStart; c <= colEnd; c++) {
                Cell cell = cellAt(sheet, r, c);
                if (cell.getCellStyle() == null || cell.getCellStyle().getIndex() == 0) {
                    cell.setCellStyle(grid);
                } else {
                    cell.setCellStyle(gridWithBase(sheet.getWorkbook(), cell.getCellStyle(), grid));
                }
            }
        }
    }

    private static Cell cellAt(Sheet sheet, int row1, int col1) {
        Row row = sheet.getRow(row1 - 1);
        if (row == null) {
            row = sheet.createRow(row1 - 1);
        }
        Cell cell = row.getCell(col1 - 1);
        if (cell == null) {
            cell = row.createCell(col1 - 1);
        }
        return cell;
    }

    private static CellStyle gridWithBase(Workbook wb, CellStyle base, CellStyle grid) {
        CellStyle st = wb.createCellStyle();
        st.cloneStyleFrom(base);
        st.setBorderTop(grid.getBorderTop());
        st.setBorderBottom(grid.getBorderBottom());
        st.setBorderLeft(grid.getBorderLeft());
        st.setBorderRight(grid.getBorderRight());
        st.setTopBorderColor(grid.getTopBorderColor());
        st.setBottomBorderColor(grid.getBottomBorderColor());
        st.setLeftBorderColor(grid.getLeftBorderColor());
        st.setRightBorderColor(grid.getRightBorderColor());
        return st;
    }

    private static void setColumnWidths(Sheet sheet) {
        BnSheetTheme.setColWidth(sheet, COL_L_LABEL, 13);
        BnSheetTheme.setColWidth(sheet, COL_L_TEXT, 16);
        BnSheetTheme.setColWidth(sheet, 3, 16);
        BnSheetTheme.setColWidth(sheet, COL_L_END, 16);
        BnSheetTheme.setColWidth(sheet, COL_GAP_1, 2);
        BnSheetTheme.setColWidth(sheet, COL_M_LABEL, 14);
        BnSheetTheme.setColWidth(sheet, COL_M_TEXT, 16);
        BnSheetTheme.setColWidth(sheet, 8, 16);
        BnSheetTheme.setColWidth(sheet, COL_M_END, 16);
        BnSheetTheme.setColWidth(sheet, COL_GAP_2, 2);
        BnSheetTheme.setColWidth(sheet, COL_R_TYPE, 14);
        BnSheetTheme.setColWidth(sheet, COL_R_RULE, 22);
        BnSheetTheme.setColWidth(sheet, COL_R_DESC, 18);
        BnSheetTheme.setColWidth(sheet, COL_R_END, 18);
    }

    private static final class RuleStyles {
        final CellStyle title;
        final CellStyle section;
        final CellStyle label;
        final CellStyle body;
        final CellStyle grid;
        final CellStyle ordHigh;
        final CellStyle ordMed;
        final CellStyle ordLow;
        final BnSummarySheetTheme summaryTheme;

        private RuleStyles(CellStyle title, CellStyle section, CellStyle label, CellStyle body, CellStyle grid,
                           CellStyle ordHigh, CellStyle ordMed, CellStyle ordLow, BnSummarySheetTheme summaryTheme) {
            this.title = title;
            this.section = section;
            this.label = label;
            this.body = body;
            this.grid = grid;
            this.ordHigh = ordHigh;
            this.ordMed = ordMed;
            this.ordLow = ordLow;
            this.summaryTheme = summaryTheme;
        }

        static RuleStyles create(Workbook wb, BnExportStyles styles) {
            BnSummarySheetTheme summaryTheme = BnSummarySheetTheme.create(wb);
            CellStyle body = bordered(wb, styles.dengxianData, true);
            CellStyle label = bordered(wb, styles.groupLabelPlain, true);
            CellStyle section = bordered(wb, styles.groupHeader, true);
            CellStyle title = bordered(wb, styles.prodFixedHeader, true);
            CellStyle grid = gridOnly(wb);
            CellStyle ordHigh = fillBordered(wb, styles.dengxianData, 255, 0, 0);
            CellStyle ordMed = fillBordered(wb, styles.dengxianData, 255, 255, 0);
            CellStyle ordLow = fillBordered(wb, styles.dengxianData, 146, 208, 80);
            return new RuleStyles(title, section, label, body, grid, ordHigh, ordMed, ordLow, summaryTheme);
        }

        private static CellStyle bordered(Workbook wb, CellStyle base, boolean wrap) {
            CellStyle st = wb.createCellStyle();
            st.cloneStyleFrom(base);
            st.setWrapText(wrap);
            st.setVerticalAlignment(VerticalAlignment.TOP);
            st.setAlignment(HorizontalAlignment.LEFT);
            applyThinBorder(st);
            return st;
        }

        private static CellStyle gridOnly(Workbook wb) {
            CellStyle st = wb.createCellStyle();
            applyThinBorder(st);
            return st;
        }

        private static CellStyle fillBordered(Workbook wb, CellStyle base, int r, int g, int b) {
            if (!(wb instanceof XSSFWorkbook) && !(wb instanceof SXSSFWorkbook)) {
                return bordered(wb, base, true);
            }
            XSSFWorkbook xssf = wb instanceof XSSFWorkbook
                    ? (XSSFWorkbook) wb
                    : ((SXSSFWorkbook) wb).getXSSFWorkbook();
            XSSFCellStyle st = xssf.createCellStyle();
            st.cloneStyleFrom(base);
            st.setWrapText(true);
            st.setVerticalAlignment(VerticalAlignment.TOP);
            st.setAlignment(HorizontalAlignment.LEFT);
            st.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            st.setFillForegroundColor(new XSSFColor(new byte[]{(byte) r, (byte) g, (byte) b}, new DefaultIndexedColorMap()));
            applyThinBorder(st);
            return st;
        }

        private static void applyThinBorder(CellStyle st) {
            st.setBorderTop(BorderStyle.THIN);
            st.setBorderBottom(BorderStyle.THIN);
            st.setBorderLeft(BorderStyle.THIN);
            st.setBorderRight(BorderStyle.THIN);
        }
    }
}