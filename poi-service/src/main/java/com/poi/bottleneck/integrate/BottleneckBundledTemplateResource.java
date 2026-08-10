package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import java.io.InputStream;

/**
 * 从 classpath 内置 xlsx 注入「用户端模板」BA 内嵌版式（含样式、行高、列宽）。
 */
public final class BottleneckBundledTemplateResource {

    static final String RESOURCE_PATH = "/bottleneck/bundled-user-layout.xlsx";

    private BottleneckBundledTemplateResource() {
    }

    /** 将内置 xlsx 的 BA 内嵌区复制到目标用户端 Sheet。 */
    public static boolean installEmbed(Sheet wsUser, Workbook targetWb) {
        if (wsUser == null || targetWb == null) {
            return false;
        }
        try (InputStream in = BottleneckBundledTemplateResource.class.getResourceAsStream(RESOURCE_PATH)) {
            if (in == null) {
                return false;
            }
            try (Workbook bundled = WorkbookFactory.create(in)) {
                Sheet src = bundled.getSheet(BottleneckConstants.USER_SHEET_NAME);
                if (src == null) {
                    return false;
                }
                copyEmbedFromBundledSheet(src, wsUser, targetWb);
                return true;
            }
        } catch (Exception e) {
            throw new IllegalStateException("读取内置版式 xlsx 失败: " + RESOURCE_PATH, e);
        }
    }

    /** 从已打开的模板 Sheet 复制 BA 内嵌区（对齐宏 PasteSpecial，非逐格赋值）。 */
    public static void copyEmbedFromBundledSheet(Sheet src, Sheet dest, Workbook destWb) {
        int destRow = BottleneckExcelUtils.layoutRow(BottleneckConstants.ROW_LT_DAYS);
        int destCol = BottleneckExcelUtils.layoutCol(1);
        int layoutLast = BottleneckConstants.ROW_DATA_START + BottleneckConstants.BLOCK_SIZE - 1;
        BottleneckExcelUtils.copyLayoutEmbedRange(src, dest,
                BottleneckConstants.ROW_LT_DAYS, 1, layoutLast, BottleneckConstants.COL_TAIL_END,
                destRow, destCol, destWb, true, true, false);
        copyMarkerCell(src, dest, destWb, 0, 25);
        copyMarkerCell(src, dest, destWb, 1, 25);
    }

    private static void copyMarkerCell(Sheet src, Sheet dest, Workbook destWb, int r, int c) {
        Row srcRow = src.getRow(r);
        if (srcRow == null) {
            return;
        }
        Cell srcCell = srcRow.getCell(c);
        if (srcCell == null) {
            return;
        }
        Row destRow = dest.getRow(r);
        if (destRow == null) {
            destRow = dest.createRow(r);
        }
        Cell destCell = destRow.getCell(c);
        if (destCell == null) {
            destCell = destRow.createCell(c);
        }
        if (srcCell.getCellType() == org.apache.poi.ss.usermodel.CellType.STRING) {
            destCell.setCellValue(srcCell.getStringCellValue());
        }
        if (srcCell.getCellStyle() != null) {
            CellStyle st = destWb.createCellStyle();
            st.cloneStyleFrom(srcCell.getCellStyle());
            destCell.setCellStyle(st);
        }
    }
}
