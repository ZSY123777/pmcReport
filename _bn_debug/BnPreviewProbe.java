import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import java.io.*;
import java.util.*;
public class BnPreviewProbe {
  static String norm(String s){
    if(s==null)return "";
    return s.replace('\u00A0',' ').trim();
  }
  public static void main(String[] a) throws Exception {
    try(InputStream in=new FileInputStream(a[0]); Workbook wb=WorkbookFactory.create(in)){
      System.out.println("sheets="+wb.getNumberOfSheets());
      for(int i=0;i<wb.getNumberOfSheets();i++){
        System.out.println("SH["+i+"]="+wb.getSheetName(i));
      }
      Sheet plan=null;
      for(int i=0;i<wb.getNumberOfSheets();i++){
        String n=wb.getSheetName(i);
        if(n!=null && n.contains("投产")){ plan=wb.getSheetAt(i); break; }
      }
      if(plan==null){ System.out.println("NO PLAN"); return; }
      System.out.println("PLAN="+plan.getSheetName());
      // find header row with 机种/机型
      int modelCol=-1, hdr=-1;
      for(int r=0;r<30;r++){
        Row row=plan.getRow(r); if(row==null)continue;
        for(int c=0;c<20;c++){
          Cell cell=row.getCell(c); if(cell==null)continue;
          String v=norm(cell.toString());
          if(v.equals("机种")||v.equals("机型")||v.contains("机种")||v.contains("机型")){
            modelCol=c; hdr=r; break;
          }
        }
        if(modelCol>=0)break;
      }
      System.out.println("hdrRow0="+hdr+" modelCol0="+modelCol);
      LinkedHashSet<String> models=new LinkedHashSet<>();
      for(int r=hdr+1;r<=plan.getLastRowNum();r++){
        Row row=plan.getRow(r); if(row==null)continue;
        Cell cell=row.getCell(modelCol); if(cell==null)continue;
        String v=norm(cell.toString());
        if(!v.isEmpty()) models.add(v);
      }
      System.out.println("planDistinct="+models.size());
      for(String m:models) System.out.println("PLAN_MODEL=["+m+"]");
    }
  }
}
