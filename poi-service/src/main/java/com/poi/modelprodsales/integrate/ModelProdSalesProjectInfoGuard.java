package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFSheet;

import java.util.HashMap;
import java.util.Map;

/**
 * 分厂、汇总的项目信息全部锁定。格子仍指向「项目」套首行，不改公式，也不改成灰底。
 * 「项目」表的套首行继续可填；Total良率、瓶颈物料由各自的置灰步骤锁定。
 */
public final class ModelProdSalesProjectInfoGuard {

    private ModelProdSalesProjectInfoGuard() {
    }

    public static void lockDerived(Sheet sheet) {
        if (!(sheet instanceof XSSFSheet) || sheet == null) {
            return;
        }
        String name = sheet.getSheetName();
        if (name == null || ModelProdSalesConstants.isProjectSummarySheetName(name)) {
            return;
        }
        if (!ModelProdSalesConstants.isPlantOutputSheetName(name)
                && !ModelProdSalesConstants.isSummarySheetName(name)) {
            return;
        }
        int header0 = findHeader(sheet);
        if (header0 < 0) {
            return;
        }
        Row header = sheet.getRow(header0);
        if (header == null) {
            return;
        }
        int[] cols = new int[Math.max(0, header.getLastCellNum())];
        int colCount = 0;
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            if (ModelProdSalesProjectInfoLinkSupport.isProjectInfoHeader(
                    ModelProdSalesCellReader.read(sheet, header0, c))) {
                cols[colCount++] = c;
            }
        }
        if (colCount == 0) {
            return;
        }
        Workbook wb = sheet.getWorkbook();
        Map<Integer, CellStyle> cache = new HashMap<Integer, CellStyle>();
        int lastRow = sheet.getLastRowNum();
        for (int r = header0 + 1; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int i = 0; i < colCount; i++) {
                Cell cell = row.getCell(cols[i]);
                if (cell == null) {
                    continue;
                }
                cell.setCellStyle(lockKeep(wb, cell.getCellStyle(), cache));
            }
        }
    }

    private static int findHeader(Sheet sheet) {
        int found = -1;
        int last = Math.min(sheet.getLastRowNum(), 40);
        for (int r = 0; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            short n = row.getLastCellNum();
            for (int c = 0; c < n; c++) {
                String text = ModelProdSalesCellReader.read(sheet, r, c);
                if (text != null && ("类别".equals(text.trim()) || "部门".equals(text.trim()))) {
                    found = r;
                    break;
                }
            }
        }
        return found;
    }

    private static CellStyle lockKeep(Workbook wb, CellStyle src, Map<Integer, CellStyle> cache) {
        int key = src == null ? -1 : src.getIndex();
        CellStyle hit = cache.get(Integer.valueOf(key));
        if (hit != null) {
            return hit;
        }
        XSSFCellStyle copy = (XSSFCellStyle) wb.createCellStyle();
        if (src != null) {
            copy.cloneStyleFrom(src);
        }
        copy.setLocked(true);
        copy.getCoreXf().setApplyProtection(true);
        cache.put(Integer.valueOf(key), copy);
        return copy;
    }
}
