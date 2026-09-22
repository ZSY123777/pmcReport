import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import java.io.FileInputStream;
public class EvalMps {
  public static void main(String[] a) throws Exception {
    try (FileInputStream in = new FileInputStream("d:/report/_bn_debug/mps_self_verify/02_out_formula.xlsx");
         Workbook wb = new XSSFWorkbook(in)) {
      FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
      Sheet s = wb.getSheet("汇总");
      for (String addr : new String[]{"BZ16", "BZ17", "BZ18", "CC15", "CC17"}) {
        CellReference cr = new CellReference(addr);
        Cell c = s.getRow(cr.getRow()).getCell(cr.getCol());
        System.out.println(addr + " rawType=" + c.getCellType());
        try {
          CellValue cv = ev.evaluate(c);
          System.out.println("  eval type=" + cv.getCellType()
            + (cv.getCellType() == CellType.NUMERIC ? (" n=" + cv.getNumberValue()) : "")
            + (cv.getCellType() == CellType.STRING ? (" s=" + cv.getStringValue()) : "")
            + (cv.getCellType() == CellType.ERROR ? (" e=" + cv.getErrorValue()) : ""));
        } catch (Exception ex) {
          System.out.println("  EX " + ex.getClass().getSimpleName() + ": " + ex.getMessage());
        }
      }
    }
    Workbook w2 = new XSSFWorkbook();
    Sheet p = w2.createSheet("1000");
    Sheet b = w2.createSheet("汇总");
    p.createRow(15).createCell(77).setCellValue("-");
    Cell f = b.createRow(15).createCell(77);
    f.setCellFormula("IF((IFERROR('1000'!BZ16*1,0))=0,\"-\",IFERROR('1000'!BZ16*1,0))");
    FormulaEvaluator ev2 = w2.getCreationHelper().createFormulaEvaluator();
    CellValue cv2 = ev2.evaluate(f);
    System.out.println("minimal type=" + cv2.getCellType()
      + (cv2.getCellType() == CellType.STRING ? (" s=" + cv2.getStringValue()) : "")
      + (cv2.getCellType() == CellType.ERROR ? (" e=" + cv2.getErrorValue()) : "")
      + (cv2.getCellType() == CellType.NUMERIC ? (" n=" + cv2.getNumberValue()) : ""));
    w2.close();
  }
}