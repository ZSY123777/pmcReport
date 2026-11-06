package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.xssf.usermodel.DefaultIndexedColorMap;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

/**
 * 生成瓶颈明细「填写模板」：仅含投产/BOM/物料/库存/RD/到料/替代组等源表。
 * 示例数据摘自 {@link BottleneckSampleHistoricalSnapshot}（历史集成用例切片，一个机种若干料号）。
 * 「用户端模板」不在下载文件中——集成时由服务端自动注入 BA 版式。
 */
public final class BottleneckSampleTemplateBuilder {

    private static final int BOM_HDR_ROW = 1;
    private static final int MAT_HDR_ROW = 1;
    private static final int STK_HDR_ROW = 1;
    private static final int RD_HDR_ROW = 1;
    private static final int ARR_HDR_ROW = 1;
    private static final int ALT_HDR_ROW = 1;
    private static final int PLAN_HDR_ROW = 1;

    private static final int BOM_COL_MODEL = 0;
    private static final int BOM_COL_PARENT = 1;
    private static final int BOM_COL_PN = 2;
    private static final int BOM_COL_PROC = 3;
    private static final int BOM_COL_ALT = 4;
    private static final int BOM_COL_PRIORITY = 5;
    private static final int BOM_COL_PROJECT = 7;
    private static final int BOM_COL_DESC = 8;
    private static final int BOM_COL_QTY = 9;
    private static final int BOM_COL_SUPP = 10;
    private static final int BOM_COL_SCRAP = 11;
    private static final int BOM_COL_VER = 12;

    private static final byte[] HEADER_FILL = {(byte) 198, (byte) 239, (byte) 206};

    private BottleneckSampleTemplateBuilder() {
    }

    public static byte[] buildWorkbookBytes() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            buildSheets(wb);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            wb.write(bos);
            return BottleneckExcelUtils.sanitizeOoxmlZipFormulas(bos.toByteArray());
        }
    }

    public static String defaultFileName() {
        String md = LocalDate.now().format(DateTimeFormatter.ofPattern("M-d", Locale.ROOT));
        return "瓶颈明细汇总_填写模板_" + md + ".xlsx";
    }

    static void buildSheets(XSSFWorkbook wb) {
        CellStyle hdrStyle = createHeaderStyle(wb);

        Sheet plan = wb.createSheet(BottleneckConstants.SHEET_PLAN);
        Sheet bom = wb.createSheet("BOM清单");
        Sheet mat = wb.createSheet(BottleneckConstants.SHEET_MAT);
        Sheet stk = wb.createSheet(BottleneckConstants.SHEET_STOCK);
        Sheet rd = wb.createSheet(BottleneckConstants.SHEET_RD);
        Sheet arrive = wb.createSheet(BottleneckConstants.SHEET_ARRIVE);
        Sheet alt = wb.createSheet(BottleneckConstants.SHEET_ALT_GROUP);

        writePlanSheet(plan, hdrStyle);
        writeBomSheet(bom, hdrStyle);
        writeMatSheet(mat, hdrStyle);
        writeStockSheet(stk, hdrStyle);
        writeRdSheet(rd, hdrStyle);
        writeArriveSheet(arrive, hdrStyle);
        writeAltGroupSheet(alt, hdrStyle);
    }

    private static CellStyle createHeaderStyle(XSSFWorkbook wb) {
        XSSFCellStyle st = wb.createCellStyle();
        Font font = wb.createFont();
        font.setBold(true);
        font.setFontHeightInPoints((short) 10);
        font.setFontName("微软雅黑");
        st.setFont(font);
        st.setAlignment(HorizontalAlignment.CENTER);
        st.setVerticalAlignment(VerticalAlignment.CENTER);
        st.setWrapText(true);
        st.setBorderTop(BorderStyle.THIN);
        st.setBorderBottom(BorderStyle.THIN);
        st.setBorderLeft(BorderStyle.THIN);
        st.setBorderRight(BorderStyle.THIN);
        st.setTopBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
        st.setBottomBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
        st.setLeftBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
        st.setRightBorderColor(IndexedColors.GREY_50_PERCENT.getIndex());
        st.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        st.setFillForegroundColor(new XSSFColor(HEADER_FILL, new DefaultIndexedColorMap()));
        return st;
    }

    private static void applyHeaderStyle(Sheet sheet, int hdrRow0, CellStyle style) {
        int lastCol = BottleneckExcelUtils.lastColWithData(sheet, hdrRow0);
        Row row = sheet.getRow(hdrRow0);
        if (row == null) {
            return;
        }
        for (int c = 0; c <= lastCol; c++) {
            Cell cell = row.getCell(c);
            if (cell != null) {
                cell.setCellStyle(style);
            }
        }
    }

    private static void writePlanSheet(Sheet plan, CellStyle hdrStyle) {
        int hdr = PLAN_HDR_ROW - 1;
        BottleneckExcelUtils.setCellString(plan, hdr, BottleneckConstants.PLAN_COL_MODEL - 1, "机型");
        BottleneckExcelUtils.setCellString(plan, hdr, BottleneckConstants.PLAN_COL_PROC - 1, "制程");
        BottleneckExcelUtils.setCellString(plan, hdr, 3, "生产工厂");

        int col = BottleneckConstants.PLAN_COL_WEEK_START;
        for (String wh : BottleneckSampleHistoricalSnapshot.PLAN_WEEK_HDRS) {
            BottleneckExcelUtils.setCellString(plan, hdr, col - 1, wh);
            col++;
        }

        int dataRow = PLAN_HDR_ROW + 1;
        for (BottleneckSampleHistoricalSnapshot.PlanRow row : BottleneckSampleHistoricalSnapshot.planRows()) {
            int r0 = dataRow - 1;
            BottleneckExcelUtils.setCellString(plan, r0, BottleneckConstants.PLAN_COL_MODEL - 1,
                    BottleneckSampleHistoricalSnapshot.MODEL);
            BottleneckExcelUtils.setCellString(plan, r0, BottleneckConstants.PLAN_COL_PROC - 1, row.proc);
            BottleneckExcelUtils.setCellString(plan, r0, 3, row.factory);
            int c = BottleneckConstants.PLAN_COL_WEEK_START;
            for (double w : row.weeks) {
                BottleneckExcelUtils.setCellNumeric(plan, r0, c - 1, w);
                c++;
            }
            dataRow++;
        }
        applyHeaderStyle(plan, hdr, hdrStyle);
    }

    private static void writeBomSheet(Sheet bom, CellStyle hdrStyle) {
        String[] headers = {
                "机种", "Parent PN", "料号", "制程端/PCBA料号", "AlternateGroup", "Priority", "组号",
                "项目代码", "描述", "Qty_BOM", "供应商", "报废率", "版本"
        };
        int hdrIdx = BOM_HDR_ROW - 1;
        for (int i = 0; i < headers.length; i++) {
            BottleneckExcelUtils.setCellString(bom, hdrIdx, i, headers[i]);
        }

        int row = BOM_HDR_ROW + 1;
        for (BottleneckSampleHistoricalSnapshot.BomRow b : BottleneckSampleHistoricalSnapshot.bomRows()) {
            int r0 = row - 1;
            BottleneckExcelUtils.setCellString(bom, r0, BOM_COL_MODEL, b.model);
            BottleneckExcelUtils.setCellString(bom, r0, BOM_COL_PARENT, b.parentPn);
            BottleneckExcelUtils.setCellString(bom, r0, BOM_COL_PN, b.pn);
            BottleneckExcelUtils.setCellString(bom, r0, BOM_COL_PROC, b.proc);
            if (!b.altGroup.isEmpty()) {
                BottleneckExcelUtils.setCellString(bom, r0, BOM_COL_ALT, b.altGroup);
            }
            BottleneckExcelUtils.setCellString(bom, r0, BOM_COL_PRIORITY, b.priority);
            BottleneckExcelUtils.setCellString(bom, r0, BOM_COL_PROJECT, b.project);
            BottleneckExcelUtils.setCellString(bom, r0, BOM_COL_DESC, b.desc);
            BottleneckExcelUtils.setCellNumeric(bom, r0, BOM_COL_QTY, b.qty);
            BottleneckExcelUtils.setCellString(bom, r0, BOM_COL_SUPP, b.supp);
            BottleneckExcelUtils.setCellNumeric(bom, r0, BOM_COL_SCRAP, b.scrap);
            BottleneckExcelUtils.setCellString(bom, r0, BOM_COL_VER, b.ver);
            row++;
        }
        applyHeaderStyle(bom, hdrIdx, hdrStyle);
    }

    private static void writeMatSheet(Sheet mat, CellStyle hdrStyle) {
        int hdr = MAT_HDR_ROW - 1;
        BottleneckExcelUtils.setCellString(mat, hdr, BottleneckConstants.MAT_COL_PN - 1, "物料号");
        BottleneckExcelUtils.setCellString(mat, hdr, BottleneckConstants.MAT_COL_VER - 1, "版本");
        BottleneckExcelUtils.setCellString(mat, hdr, BottleneckConstants.MAT_COL_DESC - 1, "描述");
        BottleneckExcelUtils.setCellString(mat, hdr, BottleneckConstants.MAT_COL_BUY - 1, "采购组");
        BottleneckExcelUtils.setCellString(mat, hdr, 7, "制造商");
        BottleneckExcelUtils.setCellString(mat, hdr, BottleneckConstants.MAT_COL_LT - 1, "L/T");
        BottleneckExcelUtils.setCellString(mat, hdr, BottleneckConstants.MAT_COL_CATEGORY - 1, "三级品类");
        BottleneckExcelUtils.setCellString(mat, hdr, 19, "装配报废率");

        int row = MAT_HDR_ROW + 1;
        for (BottleneckSampleHistoricalSnapshot.MatRow m : BottleneckSampleHistoricalSnapshot.matRows()) {
            int r0 = row - 1;
            BottleneckExcelUtils.setCellString(mat, r0, BottleneckConstants.MAT_COL_PN - 1, m.pn);
            BottleneckExcelUtils.setCellString(mat, r0, BottleneckConstants.MAT_COL_VER - 1, m.ver);
            BottleneckExcelUtils.setCellString(mat, r0, BottleneckConstants.MAT_COL_DESC - 1, m.desc);
            BottleneckExcelUtils.setCellString(mat, r0, BottleneckConstants.MAT_COL_BUY - 1, m.buy);
            BottleneckExcelUtils.setCellString(mat, r0, 7, m.mfr);
            BottleneckExcelUtils.setCellNumeric(mat, r0, BottleneckConstants.MAT_COL_LT - 1, m.lt);
            BottleneckExcelUtils.setCellString(mat, r0, BottleneckConstants.MAT_COL_CATEGORY - 1, m.category);
            BottleneckExcelUtils.setCellNumeric(mat, r0, 19, m.assemblyScrap);
            row++;
        }
        applyHeaderStyle(mat, hdr, hdrStyle);
    }

    private static void writeStockSheet(Sheet stk, CellStyle hdrStyle) {
        int hdr = STK_HDR_ROW - 1;
        BottleneckExcelUtils.setCellString(stk, hdr, 0, "工厂");
        BottleneckExcelUtils.setCellString(stk, hdr, 1, "物料号");
        BottleneckExcelUtils.setCellString(stk, hdr, 10, "库存汇总");
        BottleneckExcelUtils.setCellString(stk, hdr, 13, "RD OPR");
        BottleneckExcelUtils.setCellString(stk, hdr, 19, "线边");
        BottleneckExcelUtils.setCellString(stk, hdr, 21, "OPO汇总");

        int row = STK_HDR_ROW + 1;
        for (BottleneckSampleHistoricalSnapshot.StockRow s : BottleneckSampleHistoricalSnapshot.stockRows()) {
            int r0 = row - 1;
            BottleneckExcelUtils.setCellString(stk, r0, 0, s.factory);
            BottleneckExcelUtils.setCellString(stk, r0, 1, s.pn);
            BottleneckExcelUtils.setCellNumeric(stk, r0, 10, s.stockSum);
            BottleneckExcelUtils.setCellNumeric(stk, r0, 13, s.rdOpr);
            BottleneckExcelUtils.setCellString(stk, r0, 19, s.lineSide);
            BottleneckExcelUtils.setCellNumeric(stk, r0, 21, s.opoSum);
            row++;
        }
        applyHeaderStyle(stk, hdr, hdrStyle);
    }

    private static void writeRdSheet(Sheet rd, CellStyle hdrStyle) {
        int hdr = RD_HDR_ROW - 1;
        BottleneckExcelUtils.setCellString(rd, hdr, 0, "BOM料号");
        BottleneckExcelUtils.setCellString(rd, hdr, 1, "项目代码");
        BottleneckExcelUtils.setCellString(rd, hdr, 2, "机种");

        int row = RD_HDR_ROW + 1;
        for (BottleneckSampleHistoricalSnapshot.RdRow r : BottleneckSampleHistoricalSnapshot.rdRows()) {
            int r0 = row - 1;
            BottleneckExcelUtils.setCellString(rd, r0, 0, r.pn);
            BottleneckExcelUtils.setCellString(rd, r0, 1, r.project);
            BottleneckExcelUtils.setCellString(rd, r0, 2, r.model);
            row++;
        }
        applyHeaderStyle(rd, hdr, hdrStyle);
    }

    private static void writeArriveSheet(Sheet arrive, CellStyle hdrStyle) {
        int hdr = ARR_HDR_ROW - 1;
        BottleneckExcelUtils.setCellString(arrive, hdr, 0, "辅助列");
        BottleneckExcelUtils.setCellString(arrive, hdr, 2, "料号");
        int col = 4;
        for (String wh : BottleneckSampleHistoricalSnapshot.ARRIVE_WEEK_HDRS) {
            BottleneckExcelUtils.setCellString(arrive, hdr, col - 1, wh);
            col++;
        }

        int row = ARR_HDR_ROW + 1;
        for (BottleneckSampleHistoricalSnapshot.ArriveRow a : BottleneckSampleHistoricalSnapshot.arriveRows()) {
            int r0 = row - 1;
            BottleneckExcelUtils.setCellString(arrive, r0, 0, "到料-" + a.pn);
            BottleneckExcelUtils.setCellString(arrive, r0, 2, a.pn);
            col = 4;
            for (double w : a.weeks) {
                BottleneckExcelUtils.setCellNumeric(arrive, r0, col - 1, w);
                col++;
            }
            row++;
        }
        applyHeaderStyle(arrive, hdr, hdrStyle);
    }

    private static void writeAltGroupSheet(Sheet alt, CellStyle hdrStyle) {
        int hdr = ALT_HDR_ROW - 1;
        BottleneckExcelUtils.setCellString(alt, hdr, 0, "机种");
        BottleneckExcelUtils.setCellString(alt, hdr, 1, "料号");
        BottleneckExcelUtils.setCellString(alt, hdr, 2, "AlternateGroup");

        int row = ALT_HDR_ROW + 1;
        for (BottleneckSampleHistoricalSnapshot.AltGroupRow a : BottleneckSampleHistoricalSnapshot.altGroupRows()) {
            int r0 = row - 1;
            BottleneckExcelUtils.setCellString(alt, r0, 0, a.model);
            BottleneckExcelUtils.setCellString(alt, r0, 1, a.pn);
            BottleneckExcelUtils.setCellString(alt, r0, 2, a.altGroup);
            row++;
        }
        applyHeaderStyle(alt, hdr, hdrStyle);
    }
}
