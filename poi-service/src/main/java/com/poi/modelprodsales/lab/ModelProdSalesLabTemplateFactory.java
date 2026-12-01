package com.poi.modelprodsales.lab;

import com.poi.modelprodsales.integrate.ModelProdSalesSheetBuilder;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.xssf.usermodel.DefaultIndexedColorMap;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.time.YearMonth;

/**
 * 试验区种子模板。上传覆盖后，套用样式只认上传件里的「版式」Sheet。
 */
final class ModelProdSalesLabTemplateFactory {

    static final String SHEET_LAYOUT = "版式";
    static final String SHEET_NOTE = "说明";

    private ModelProdSalesLabTemplateFactory() {
    }

    static byte[] buildSeed() throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        try {
            writeNote(wb);
            writeLayout(wb);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            wb.write(bos);
            return bos.toByteArray();
        } finally {
            wb.close();
        }
    }

    private static void writeNote(XSSFWorkbook wb) {
        XSSFSheet sheet = wb.createSheet(SHEET_NOTE);
        sheet.setColumnWidth(0, 28 * 256);
        sheet.setColumnWidth(1, 88 * 256);
        String[][] rows = new String[][] {
                {"这是什么", "产销试验模板。只给超级管理员试用，未启动前不进正式生成、不改旧文件。"},
                {"谁能改", "现在只有超级管理员能上传。启动后改为：PC管理可上传，其他人只能查看和下载。"},
                {"和旧表", "不回写已经生成的 Excel。只有「套用到最新生成」会另存一份，原文件不动。"},
                {"版式 Sheet", "和正式厂别表同一套：第 1 行表头副本、第 2～9 行 Total、第 10 行周分组、第 11 行表头、下面一套数据。列是当年和下一年的全部月、周、Total、备注。"},
                {"示例", "项目信息来自现有厂别表第一套：部门 RD、速率 100G、量产PC 量产、项目号 500、大机种 2777、Module 库存 489899。周格公式是 0（显示「-」），月格是 SUM(四周)。"},
                {"可以改", "列宽、行高、填充色、边框、字体、数字格式。套用时只复制样式，不把示例文字写进正式数据。"},
                {"不要改", "不要删掉「类别」「RD/智禾 PC」「Total」和月、周表头名字，否则套用对不上列。"},
                {"拆分", "最终汇总按「RD/智禾 PC」拆开，另存并标明归属。不覆盖第四步已有手改表。"}
        };
        XSSFCellStyle keyStyle = textStyle(wb, rgb(232, 240, 248), true);
        XSSFCellStyle valStyle = textStyle(wb, rgb(255, 255, 255), false);
        for (int i = 0; i < rows.length; i++) {
            XSSFRow row = sheet.createRow(i);
            row.setHeightInPoints(22f);
            XSSFCell key = row.createCell(0);
            key.setCellValue(rows[i][0]);
            key.setCellStyle(keyStyle);
            XSSFCell val = row.createCell(1);
            val.setCellValue(rows[i][1]);
            val.setCellStyle(valStyle);
        }
    }

    private static void writeLayout(XSSFWorkbook wb) {
        ModelProdSalesSheetBuilder.writeStyleExampleSheet(wb, SHEET_LAYOUT, YearMonth.now());
    }

    private static XSSFColor rgb(int r, int g, int b) {
        return new XSSFColor(new byte[] {(byte) r, (byte) g, (byte) b}, new DefaultIndexedColorMap());
    }

    private static XSSFCellStyle textStyle(XSSFWorkbook wb, XSSFColor fill, boolean bold) {
        XSSFCellStyle style = base(wb, fill, bold);
        style.setAlignment(HorizontalAlignment.LEFT);
        return style;
    }

    private static XSSFCellStyle base(XSSFWorkbook wb, XSSFColor fill, boolean bold) {
        XSSFCellStyle style = wb.createCellStyle();
        style.setFillForegroundColor(fill);
        style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setWrapText(true);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        XSSFColor line = rgb(220, 220, 220);
        style.setTopBorderColor(line);
        style.setBottomBorderColor(line);
        style.setLeftBorderColor(line);
        style.setRightBorderColor(line);
        XSSFFont font = wb.createFont();
        font.setFontName("微软雅黑");
        font.setFontHeightInPoints((short) 10);
        font.setBold(bold);
        style.setFont(font);
        return style;
    }
}
