package com.poi.util;

import com.poi.service.impl.TuvFormulaResetServiceImpl;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;

import java.io.File;
import java.io.FileInputStream;
import java.lang.reflect.Method;

/**
 * 本地干跑：仅验证“删除T列+重写固定公式”是否能在 POI 上跑通。
 */
public class PoiTuvResetDryRun {

    public static void main(String[] args) throws Exception {
        String path = args != null && args.length > 0 ? args[0] : "tmp/tuvFormulaReset/upload_1774489247334_____.xlsx.bin";
        File f = new File(path);
        if (!f.exists()) {
            System.out.println("not found: " + f.getAbsolutePath());
            return;
        }
        try (FileInputStream fis = new FileInputStream(f)) {
            Workbook wb = WorkbookFactory.create(fis);
            Sheet sheet = wb.getSheetAt(0);

            TuvFormulaResetServiceImpl impl = new TuvFormulaResetServiceImpl();
            Method m = TuvFormulaResetServiceImpl.class.getDeclaredMethod("deleteTColumnAndResetExcelColumn", Workbook.class);
            m.setAccessible(true);
            m.invoke(impl, wb);

            FormulaEvaluator evaluator = wb.getCreationHelper().createFormulaEvaluator();
            evaluator.evaluateAll();

            // 验证 T13、T14 公式
            int T_COL = 19;
            int startRow = 13; // excel row
            int rowIndex = startRow - 1; // poi row
            Row r = sheet.getRow(rowIndex);
            if (r == null) {
                System.out.println("row missing");
                return;
            }
            Cell t13 = r.getCell(T_COL);
            System.out.println("After reset, T13 cell type=" + (t13 == null ? "null" : t13.getCellType()));
            if (t13 != null && t13.getCellType() == CellType.FORMULA) {
                System.out.println("T13 formula=" + t13.getCellFormula());
            }
        }
        System.out.println("dry-run OK");
    }
}

