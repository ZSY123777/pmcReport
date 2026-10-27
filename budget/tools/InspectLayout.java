import java.util.*;
import java.util.regex.*;
import java.util.zip.*;

public class InspectLayout {
    public static void main(String[] args) throws Exception {
        String p = "d:/new/pmcReport/budget/tools/export_check2.xlsx";
        java.util.zip.ZipFile z = new ZipFile(p);
        String ss = new String(z.getInputStream(z.getEntry("xl/sharedStrings.xml")).readAllBytes(), "UTF-8");
        List<String> strings = new ArrayList<>();
        Matcher m = Pattern.compile("<t[^>]*>([^<]*)</t>").matcher(ss);
        while (m.find()) strings.add(m.group(1));
        String xml = new String(z.getInputStream(z.getEntry("xl/worksheets/sheet7.xml")).readAllBytes(), "UTF-8");
        Matcher rm = Pattern.compile("<row r=\"3\"[^>]*>(.*?)</row>").matcher(xml);
        rm.find();
        Map<String, Integer> headers = new LinkedHashMap<>();
        Matcher cm = Pattern.compile("<c [^>]*r=\"([A-Z]+)3\"[^>]*>(.*?)</c>").matcher(rm.group(1));
        while (cm.find()) {
            String ref = cm.group(1);
            String body = cm.group(2);
            String text = "";
            Matcher vm = Pattern.compile("<v>(\\d+)</v>").matcher(body);
            Matcher tm = Pattern.compile("<t[^>]*>([^<]*)</t>").matcher(body);
            if (tm.find()) text = tm.group(1);
            else if (vm.find()) {
                int idx = Integer.parseInt(vm.group(1));
                text = idx < strings.size() ? strings.get(idx) : "?";
            }
            int col0 = col0(ref);
            headers.putIfAbsent(text, col0);
            if (text.contains("制程") || text.contains("Item") || text.contains("PC") || text.contains("厂区"))
                System.out.println(ref + " col0=" + col0 + " text=" + text);
        }
        System.out.println("--- forNameMap ---");
        // replicate PpSheetLayout.forNameMap logic
        int itemCol = nameOf(headers, new String[]{"Item"}, 15);
        int pcCol = nameOf(headers, new String[]{"PC"}, 4);
        int pfCol = nameOf(headers, new String[]{"产品组"}, pcCol+1);
        int pmCol = nameOf(headers, new String[]{"PM"}, pfCol+1);
        int pnCol = nameOf(headers, new String[]{"项目名称"}, pmCol+1);
        int pc2 = nameOf(headers, new String[]{"项目代码"}, pnCol+1);
        int bq = nameOf(headers, new String[]{"批量","厂区","厂别"}, pc2+1);
        int lt = nameOf(headers, new String[]{"线别","组织","LineType"}, bq+1);
        int ps = nameOf(headers, new String[]{"制程","ProcessStage"}, lt+1);
        int psub = nameOf(headers, new String[]{"制程细分","制程周期","ProcessSub"}, ps+1);
        System.out.println("item="+itemCol+" pc="+pcCol+" pf="+pfCol+" pm="+pmCol+" pn="+pnCol+" code="+pc2+" batch="+bq+" line="+lt+" stage="+ps+" sub="+psub);
        System.out.println("formula col = " + (psub+1) + " = " + colName(psub+1));
    }
    static int nameOf(Map<String,Integer> cols, String[] names, int fb) {
        for (Map.Entry<String,Integer> e : cols.entrySet()) {
            String t = e.getKey()==null?"":e.getKey().trim();
            for (String n : names) if (n.equals(t) || n.equalsIgnoreCase(t)) return e.getValue();
        }
        return fb;
    }
    static int col0(String ref) {
        int c = 0;
        for (char ch : ref.toCharArray()) {
            if (ch < 'A' || ch > 'Z') break;
            c = c*26 + (ch-'A'+1);
        }
        return c - 1;
    }
    static String colName(int c1) {
        StringBuilder sb = new StringBuilder();
        int c = c1;
        while (c > 0) {
            c--;
            sb.insert(0, (char)('A' + c % 26));
            c /= 26;
        }
        return sb.toString();
    }
}
