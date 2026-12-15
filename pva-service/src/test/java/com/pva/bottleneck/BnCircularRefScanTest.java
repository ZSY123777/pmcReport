package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 用 admin 真实数据导出一次，扫描工作簿里「公式引用到自身单元格」的格子（循环引用的直接成因）。
 *
 * <p>纯只读诊断：不改业务代码，只把导出文件落到 target 并打印自引用清单。</p>
 *
 * <p>分两档报告：</p>
 * <ul>
 *   <li><b>确定</b>：公式里的单元格/区域引用把自身框了进去（手工插行、粘贴错位就会出现）</li>
 *   <li><b>可能</b>：公式里出现整行区间（如 {@code INDEX(167:169,...)}）且自身行落在区间内。
 *       这类区间列范围由 {@code COLUMN()} 动态决定，静态扫描只能按整行判定，属保守估计。</li>
 * </ul>
 */
@SpringBootTest
class BnCircularRefScanTest {

    private static final String USER = "admin";
    private static final int MAXCOL = 16384;

    /** 带表名前缀的引用：'Sheet Name'!$A$1:$B$2 或 Sheet!A1 */
    private static final Pattern SHEET_REF = Pattern.compile(
            "(?:'((?:[^']|'')+)'|([\\u4e00-\\u9fffA-Za-z0-9_.]+))!(\\$?[A-Z]{1,3}\\$?\\d+(?::\\$?[A-Z]{1,3}\\$?\\d+)?)");
    /** 裸引用：$A$1 / A1 / A1:B2 */
    private static final Pattern CELL_REF = Pattern.compile(
            "(?<![A-Za-z0-9_.!:])(\\$?[A-Z]{1,3}\\$?\\d+)(?::(\\$?[A-Z]{1,3}\\$?\\d+))?");
    /** 整行区间：167:169（INDEX 动态列范围的写法） */
    private static final Pattern ROW_RANGE = Pattern.compile(
            "(?<![A-Za-z0-9_.$:])(\\d+):(\\d+)(?![0-9])");

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @Timeout(value = 40, unit = TimeUnit.MINUTES)
    void scanCircularReferencesInFreshExport() throws Exception {
        byte[] bytes = new BottleneckStyledExporter(jdbcTemplate).export(USER);
        Path out = Path.of("target", "bn-circular-check.xlsx");
        Files.createDirectories(out.toAbsolutePath().getParent());
        Files.write(out, bytes);
        System.out.println("[SCAN] exported bytes=" + bytes.length);
        System.out.println("[SCAN] saved to " + out.toAbsolutePath());

        List<String> certain = new ArrayList<>();
        List<String> possible = new ArrayList<>();
        int formulaCells = 0;
        int unparsable = 0;

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            for (int si = 0; si < wb.getNumberOfSheets(); si++) {
                Sheet sheet = wb.getSheetAt(si);
                String sheetName = sheet.getSheetName();
                int sheetFormulas = 0;
                for (Row row : sheet) {
                    if (row == null) {
                        continue;
                    }
                    for (Cell cell : row) {
                        if (cell == null || cell.getCellType() != CellType.FORMULA) {
                            continue;
                        }
                        String f;
                        try {
                            f = cell.getCellFormula();
                        } catch (RuntimeException ex) {
                            unparsable++;
                            continue;
                        }
                        if (f == null || f.isEmpty()) {
                            continue;
                        }
                        sheetFormulas++;
                        int r = row.getRowNum() + 1;
                        int c = cell.getColumnIndex() + 1;
                        String where = sheetName + "!" + cell.getAddress().formatAsString();
                        if (contains(rects(f, sheetName, false), r, c)) {
                            certain.add(where + "  <<  " + abbreviate(f));
                        } else if (contains(rects(f, sheetName, true), r, c)) {
                            possible.add(where + "  <<  " + abbreviate(f));
                        }
                    }
                }
                formulaCells += sheetFormulas;
                System.out.println("[SCAN] sheet[" + si + "] " + sheetName + "  formulas=" + sheetFormulas);
            }
        }

        System.out.println("[SCAN] ===================================================");
        System.out.println("[SCAN] formula cells = " + formulaCells
                + " , unparsable = " + unparsable);
        System.out.println("[SCAN] 确定自引用（单元格/区域把自身框进去） = " + certain.size());
        System.out.println("[SCAN] 可能自引用（整行动态区间覆盖自身行）   = " + possible.size());

        List<String> report = new ArrayList<>();
        report.add("=== 确定自引用 ===");
        report.addAll(certain);
        report.add("=== 可能自引用（整行区间，保守判定）===");
        report.addAll(possible);
        Path reportPath = Path.of("target", "bn-circular-findings.txt");
        Files.write(reportPath, report, StandardCharsets.UTF_8);
        System.out.println("[SCAN] 明细 -> " + reportPath.toAbsolutePath());

        certain.stream().limit(40).forEach(x -> System.out.println("  [确定] " + x));
        possible.stream().limit(40).forEach(x -> System.out.println("  [可能] " + x));

        if (certain.isEmpty() && possible.isEmpty()) {
            System.out.println("[SCAN] 结论：本次导出没有任何公式引用自身 → 导出文件本身无循环引用。");
        }
    }

    private static boolean contains(List<int[]> rects, int r, int c) {
        for (int[] rect : rects) {
            if (r >= rect[0] && r <= rect[1] && c >= rect[2] && c <= rect[3]) {
                return true;
            }
        }
        return false;
    }

    private static List<int[]> rects(String formula, String curSheet, boolean includeWholeRow) {
        List<int[]> out = new ArrayList<>();
        Matcher sm = SHEET_REF.matcher(formula);
        while (sm.find()) {
            String sheet = sm.group(1) != null ? sm.group(1).replace("''", "'") : sm.group(2);
            if (sheet != null && sheet.equalsIgnoreCase(curSheet)) {
                addRef(out, sm.group(3));
            }
        }
        String rest = SHEET_REF.matcher(formula).replaceAll(" ");
        Matcher cm = CELL_REF.matcher(rest);
        while (cm.find()) {
            addRef(out, cm.group(1) + (cm.group(2) == null ? "" : ":" + cm.group(2)));
        }
        if (includeWholeRow) {
            Matcher rm = ROW_RANGE.matcher(rest);
            while (rm.find()) {
                int a = Integer.parseInt(rm.group(1));
                int b = Integer.parseInt(rm.group(2));
                if (a <= 0 || b <= 0) {
                    continue;
                }
                out.add(new int[]{Math.min(a, b), Math.max(a, b), 1, MAXCOL});
            }
        }
        return out;
    }

    private static void addRef(List<int[]> out, String ref) {
        String[] parts = ref.split(":");
        int[] a = addr(parts[0]);
        int[] b = parts.length > 1 ? addr(parts[1]) : a;
        if (a == null || b == null) {
            return;
        }
        out.add(new int[]{Math.min(a[0], b[0]), Math.max(a[0], b[0]),
                Math.min(a[1], b[1]), Math.max(a[1], b[1])});
    }

    /** @return {row, col}，均 1-based；忽略 $ 锁 */
    private static int[] addr(String token) {
        String t = token.replace("$", "");
        int i = 0;
        while (i < t.length() && Character.isLetter(t.charAt(i))) {
            i++;
        }
        if (i == 0 || i == t.length()) {
            return null;
        }
        try {
            int c = 0;
            String col = t.substring(0, i);
            for (int k = 0; k < col.length(); k++) {
                c = c * 26 + (col.charAt(k) - 'A' + 1);
            }
            return new int[]{Integer.parseInt(t.substring(i)), c};
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String abbreviate(String f) {
        return f.length() <= 220 ? f : f.substring(0, 220) + " …";
    }
}
