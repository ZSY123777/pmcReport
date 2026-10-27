import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import java.io.*;

public class VerifyExport {
    public static void main(String[] args) throws Exception {
        String p = "d:/new/pmcReport/budget/tools/export_check4.xlsx";
        try (InputStream in = new FileInputStream(p); Workbook wb = new XSSFWorkbook(in)) {
            System.out.println("sheets: " + wb.getNumberOfSheets());
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                Sheet s = wb.getSheetAt(i);
                String name = s.getSheetName();
                if (name.contains("投产明细") && name.contains("填写")) {
                    System.out.println("=== " + name + " ===");
                    Row h = s.getRow(2);
                    if (h != null) {
                        for (int c = 14; c < 26; c++) {
                            Cell cell = h.getCell(c);
                            if (cell != null) {
                                System.out.println("  col" + (c+1) + " " + colName(c+1) + ": type=" + cell.getCellType() + " val=" + cellText(cell));
                            }
                        }
                    }
                    // find a PO row
                    for (int r = 3; r < 20; r++) {
                        Row row = s.getRow(r);
                        if (row == null) continue;
                        Cell item = row.getCell(14);
                        if (item != null && "Plan Output".equals(item.getStringCellValue().trim())) {
                            System.out.println("PO row " + (r+1) + ":");
                            Cell b = row.getCell(1);
                            Cell k = row.getCell(10);
                            Cell m = row.getCell(12);
                            Cell sCol = row.getCell(18);
                            System.out.println("  B=" + cellText(b));
                            System.out.println("  K=" + cellText(k));
                            System.out.println("  M=" + cellText(m));
                            System.out.println("  S=" + cellText(sCol));
                            Cell po = row.getCell(20);
                            if (po != null && po.getCellType() == CellType.FORMULA) {
                                System.out.println("  U formula: " + po.getCellFormula());
                            }
                            break;
                        }
                    }
                }
            }
        } catch (Exception e) {
            System.out.println("ERROR: " + e.getMessage());
            e.printStackTrace();
        }
    }
    static String cellText(Cell c) {
        if (c == null) return "null";
        try {
            if (c.getCellType() == CellType.NUMERIC) return String.valueOf(c.getNumericCellValue());
            if (c.getCellType() == CellType.STRING) return c.getStringCellValue();
            if (c.getCellType() == CellType.FORMULA) return "F:" + c.getCellFormula();
            return c.toString();
        } catch (Exception e) { return "ERR:" + e.getMessage(); }
    }
    static String colName(int c1) {
        StringBuilder sb = new StringBuilder();
        int c = c1;
        while (c > 0) { c--; sb.insert(0, (char)('A'+c%26)); c/=26; }
        return sb.toString();
    }
}
