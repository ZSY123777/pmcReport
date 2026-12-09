import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol;

import java.io.FileInputStream;
import java.io.InputStream;

public class MpsInspect {
    public static void main(String[] a) throws Exception {
        String path = a[0];
        try (InputStream in = new FileInputStream(path); Workbook wb = WorkbookFactory.create(in)) {
            System.out.println("sheets=" + wb.getNumberOfSheets());
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                System.out.println("  " + i + ":" + wb.getSheetName(i));
            }
            Sheet project = wb.getSheet("项目");
            Sheet plant = wb.getSheet("1000");
            if (project instanceof XSSFSheet) {
                XSSFSheet xs = (XSSFSheet) project;
                var cols = xs.getCTWorksheet().getColsArray();
                System.out.println("project colsArray=" + (cols == null ? 0 : cols.length));
                if (cols != null) {
                    for (var ctCols : cols) {
                        for (CTCol c : ctCols.getColArray()) {
                            if (c.isSetOutlineLevel() || c.getMin() <= 25) {
                                System.out.println("  P col " + c.getMin() + "-" + c.getMax()
                                        + " ol=" + (c.isSetOutlineLevel() ? c.getOutlineLevel() : 0)
                                        + " hid=" + c.getHidden() + " w=" + c.getWidth());
                            }
                        }
                    }
                }
                Row h = project.getRow(13);
                if (h != null) {
                    System.out.print("project header:");
                    for (int c = 0; c < Math.min(25, h.getLastCellNum()); c++) {
                        Cell cell = h.getCell(c);
                        String v = cell == null ? "" : cell.toString();
                        System.out.print(" [" + c + "]" + v);
                    }
                    System.out.println();
                }
                System.out.println("project merges=" + project.getNumMergedRegions());
                for (int r = 14; r <= 16; r++) {
                    Row row = project.getRow(r);
                    System.out.print("project r" + (r + 1) + ":");
                    for (int c = 0; c <= 8; c++) {
                        Cell cell = row == null ? null : row.getCell(c);
                        if (cell == null) {
                            System.out.print(" []");
                            continue;
                        }
                        if (cell.getCellType() == CellType.FORMULA) {
                            System.out.print(" [F=" + cell.getCellFormula() + "]");
                        } else {
                            System.out.print(" [" + cell + "]");
                        }
                    }
                    System.out.println();
                }
            }
            if (plant != null) {
                Row h = plant.getRow(39);
                if (h != null) {
                    System.out.print("plant header:");
                    for (int c = 0; c < Math.min(22, h.getLastCellNum()); c++) {
                        Cell cell = h.getCell(c);
                        String v = cell == null ? "" : cell.toString();
                        System.out.print(" [" + c + "]" + v);
                    }
                    System.out.println();
                }
                for (int r = 40; r <= 42; r++) {
                    Row row = plant.getRow(r);
                    System.out.print("plant r" + (r + 1) + ":");
                    for (int c = 0; c <= 19; c++) {
                        Cell cell = row == null ? null : row.getCell(c);
                        if (cell == null) {
                            System.out.print(" []");
                            continue;
                        }
                        if (cell.getCellType() == CellType.FORMULA) {
                            System.out.print(" [F=" + cell.getCellFormula() + "]");
                        } else {
                            System.out.print(" [" + cell + "]");
                        }
                    }
                    System.out.println();
                }
            }
        }
    }
}
