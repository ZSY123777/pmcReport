import com.pva.materialplan.MpPeriodGenerator;
import java.time.LocalDate;
import java.util.List;
public class T {
  public static void main(String[] a){
    List<MpPeriodGenerator.Period> ps = MpPeriodGenerator.build(LocalDate.of(2026,11,17));
    StringBuilder sb = new StringBuilder();
    for (int i=0;i<6;i++) sb.append(ps.get(i).label).append((char)32);
    System.out.println(sb);
    int n = ps.size();
    for (int i=n-4;i<n;i++) System.out.println(ps.get(i).year + (char)58 + ps.get(i).label);
    System.out.println((char)99 + String.valueOf(n));
  }
}
