import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.ss.usermodel.*;
import java.io.FileOutputStream;
public class ShiftTest {
  public static void main(String[] a) throws Exception {
    XSSFWorkbook wb = new XSSFWorkbook();
    Sheet p = wb.createSheet("1000");
    XSSFSheet s = wb.createSheet("汇总");
    p.createRow(15).createCell(77).setCellValue("plant16");
    p.createRow(17).createCell(77).setCellValue("plant18");
    Row r = s.createRow(15);
    Cell c = r.createCell(77);
    c.setCellFormula("IFERROR('1000'!BZ16*1,0)");
    System.out.println("before=" + c.getCellFormula());
    // shift rows 15+ down by 2 (like top total expand)
    s.shiftRows(15, 15, 2, true, false);
    Row r2 = s.getRow(17);
    Cell c2 = r2.getCell(77);
    System.out.println("after row17=" + (c2==null?"null":c2.getCellFormula()));
    wb.close();
  }
}