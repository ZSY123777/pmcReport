import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.ss.usermodel.*;
import java.io.FileOutputStream;
public class WriteMps {
  public static void main(String[] a) throws Exception {
    Workbook wb = new XSSFWorkbook();
    Sheet p1 = wb.createSheet("1000");
    Sheet p2 = wb.createSheet("2000");
    Sheet p3 = wb.createSheet("5000");
    Sheet s = wb.createSheet("汇总");
    p1.createRow(15).createCell(77).setCellValue("-");
    p2.createRow(15).createCell(77).setCellValue("-");
    p3.createRow(15).createCell(77).setCellValue("-");
    String sum = "IFERROR('1000'!BZ16*1,0)\n  + IFERROR('2000'!BZ16*1,0)\n  + IFERROR('5000'!BZ16*1,0)";
    String f = "IF(\n  (" + sum + ")=0,\n  \"-\",\n  " + sum + "\n)";
    s.createRow(15).createCell(77).setCellFormula(f);
    // also write with plant VALUE error
    p1.getRow(15).createCell(78).setCellFormula("1+\"x\"");
    p2.getRow(15).createCell(78).setCellValue("-");
    p3.getRow(15).createCell(78).setCellValue("-");
    String sum2 = "IFERROR('1000'!CA16*1,0)\n  + IFERROR('2000'!CA16*1,0)\n  + IFERROR('5000'!CA16*1,0)";
    s.getRow(15).createCell(78).setCellFormula("IF(\n  (" + sum2 + ")=0,\n  \"-\",\n  " + sum2 + "\n)");
    try (FileOutputStream out = new FileOutputStream("d:/report/_bn_debug/value_test.xlsx")) {
      wb.write(out);
    }
    wb.close();
    System.out.println("wrote " + f);
  }
}