package com.pva.service;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 到料计划存档：按采购（人员）裁剪上传的 xlsx，样式/公式/合并原样保留。
 *
 * <p>做法是「隐藏不相关行」而不是删行：</p>
 * <ul>
 *   <li>删行会让 merged region、条件格式、公式引用全部错位，且不同 sheet 版式不固定；</li>
 *   <li>隐藏行（{@code zeroHeight}）在 Excel / WPS 里看不到、也不参与打印，但样式、合并、
 *       公式位置都不动，是最稳的保格式过滤方式。</li>
 * </ul>
 *
 * <p>采购列按表头猜，不写死列号：表头里找「采购 / 采购员 / 采购担当 / buyer」这几种写法，
 * 找不到就退回 C 列（与飞书到料计划一致）。</p>
 */
public final class ArrivalPlanArchiveFilter {

    /** 可看全部行的管理员（与飞书到料计划一致）。 */
    public static final List<String> ADMINS =
            java.util.Collections.unmodifiableList(java.util.Arrays.asList(
                    "赵永晓", "王月娟", "孙静", "admin"));

    /** 表头扫描的最大行数（表头可能在第 1 行，也可能在第 8 行） */
    private static final int HEADER_SCAN_ROWS = 30;

    /** 「采购」列表头的候选写法（小写比较） */
    private static final String[] OWNER_HEADER_HINTS = {
            "采购", "采购员", "采购担当", "采购负责人", "buyer", "purchaser", "owner"
    };

    /**
     * 采购名合法性判断：过滤掉「不是人」的值。
     *
     * <p>真实表里采购列会混进这些东西，直接当成人名会造成两个严重后果：</p>
     * <ul>
     *   <li>{@code C13} / {@code B9} —— 坐标样式的垃圾（表被拖拽/复制时错位留下的），
     *       会把 owner 撑到几百个，预热时白跑几百次；</li>
     *   <li>{@code VLOOKUP(H9,[17]主数据!$B:$E,4,0)} —— 公式没算出缓存值，
     *       POI 读到的是公式字面量。</li>
     * </ul>
     *
     * <p>规则：含中文或英文字母、且不是公式、长度 2~20、不含常见公式/错误标记。</p>
     */
    static boolean isLikelyPersonName(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty() || s.length() < 2 || s.length() > 20) {
            return false;
        }
        String upper = s.toUpperCase(Locale.ROOT);
        // 公式 / Excel 错误值
        if (upper.startsWith("=") || upper.contains("VLOOKUP") || upper.contains("INDEX(")
                || upper.contains("MATCH(") || upper.contains("IF(")
                || upper.contains("SUM(") || upper.contains("CONCAT")
                || upper.contains("!")) {
            return false;
        }
        if (s.startsWith("#") || upper.startsWith("N/A")) {
            return false; // #REF! / #N/A 等
        }
        // 纯坐标样式：C13、B9、AA100（一到两个字母 + 数字）
        if (s.matches("(?i)^[A-Z]{1,2}\\d{1,7}$")) {
            return false;
        }
        // 纯数字 / 纯符号
        if (!s.matches(".*[\\u4e00-\\u9fa5A-Za-z].*")) {
            return false;
        }
        // 必须至少有 2 个「像名字」的字符（中文或字母）
        int letters = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if ((c >= '一' && c <= '龥') || Character.isLetter(c)) {
                letters++;
            }
        }
        return letters >= 2;
    }

    private ArrivalPlanArchiveFilter() {
    }

    /** 汇总页默认只给采购看的 Sheet（与飞书到料计划一致）。 */
    public static final String SUMMARY_SHEET_CANONICAL = "RD瓶颈（汇总)";

    /**
     * 采购分发名单：优先用上传时从「RD瓶颈（汇总)」采购列提取的名单。
     *
     * <p>不要用全工作簿扫描的 {@code owners}：其它 Sheet 的说明文字、分类名
     * 也会被当成采购，导致上传后白白生成几十份无效视图、预热进度一直等不到头。</p>
     */
    public static List<String> distributionOwners(Map<String, Object> entry) {
        Object raw = entry == null ? null : entry.get("summaryOwners");
        if (!(raw instanceof List)) {
            raw = entry == null ? null : entry.get("owners");
        }
        List<String> out = new java.util.ArrayList<String>();
        if (!(raw instanceof List)) {
            return out;
        }
        java.util.Set<String> seen = new java.util.LinkedHashSet<String>();
        for (Object o : (List<?>) raw) {
            String name = plainName(o == null ? "" : String.valueOf(o));
            if (isLikelyPersonName(name)) {
                seen.add(name);
            }
        }
        out.addAll(seen);
        return out;
    }

    /**
     * 从存档 Sheet 列表里解析「RD瓶颈（汇总)」页名（兼容轻微命名差异）。
     *
     * @return 匹配到的 sheet 名；没有则 null
     */
    /**
     * 从存档 index 条目解析汇总 Sheet 名（个人页 / 采购 ONLYOFFICE 仅用此页）。
     */
    public static String pickSummarySheetFromEntry(Map<String, Object> entry) {
        if (entry == null) {
            return null;
        }
        Object sn = entry.get("sheetNames");
        if (sn instanceof List) {
            return pickSummarySheet((List<?>) sn);
        }
        return null;
    }

    public static String pickSummarySheet(List<?> sheetNames) {
        if (sheetNames == null || sheetNames.isEmpty()) {
            return null;
        }
        for (Object o : sheetNames) {
            String n = o == null ? "" : String.valueOf(o).trim();
            if (SUMMARY_SHEET_CANONICAL.equals(n)) {
                return n;
            }
        }
        for (Object o : sheetNames) {
            String n = o == null ? "" : String.valueOf(o).trim();
            String lower = n.toLowerCase(Locale.ROOT);
            if (n.contains("RD瓶颈") && n.contains("汇总")) {
                return n;
            }
            if (lower.contains("rd") && n.contains("汇总")) {
                return n;
            }
        }
        return null;
    }

    /**
     * 汇总存档页（非个人页）：采购只能看汇总 Sheet，管理员/上传人看全部。
     */
    public static boolean restrictArchiveToSummarySheet(boolean admin, boolean canManage,
                                                        boolean personalOnly) {
        return !personalOnly && !admin && !canManage;
    }

    /** 解析结果：每个 sheet 的采购列位置 + 该列出现过的值。 */
    public static final class Scan {
        /** sheet 名 -> 采购列（0-based，-1 表示没找到） */
        public final Map<String, Integer> ownerColBySheet = new LinkedHashMap<String, Integer>();
        /** sheet 名 -> 表头行（0-based） */
        public final Map<String, Integer> headerRowBySheet = new LinkedHashMap<String, Integer>();
        /** 全部出现过的采购名（去重、保持出现顺序） */
        public final Set<String> owners = new LinkedHashSet<String>();
        /** sheet 名 -> 该 sheet 的行数 */
        public final Map<String, Integer> rowCountBySheet = new LinkedHashMap<String, Integer>();
        /** sheet 名 -> 采购列逐行值（下标 0 = 表头下一行），供快速生成视图用 */
        public final Map<String, java.util.List<String>> cellsBySheet =
                new LinkedHashMap<String, java.util.List<String>>();

        /**
         * 计算「该隐藏的行号」（1-based Excel 行号）。
         *
         * <p>只做内存计算，不碰 POI —— 采购列值在 scan 时已缓存到 cellsBySheet。</p>
         */
        public Set<Integer> hideRowsFor(String sheetName, int ownerCol,
                                        int headerRow, String me) {
            Set<Integer> out = new java.util.LinkedHashSet<Integer>();
            java.util.List<String> owners = cellsBySheet.get(sheetName);
            if (owners == null) {
                return out;
            }
            // owners 下标 0 = 表头下一行（0-based 的 headerRow+1）
            for (int i = 0; i < owners.size(); i++) {
                int excelRow = headerRow + 2 + i;   // 转成 1-based Excel 行号
                if (!ArrivalPlanArchiveFilter.isMine(owners.get(i), me)) {
                    out.add(excelRow);
                }
            }
            return out;
        }

        /** 某 sheet 的总行数（含表头）。 */
        public int rowCountOf(String sheetName) {
            Integer n = rowCountBySheet.get(sheetName);
            return n == null ? 0 : n;
        }
    }

    /** 扫描上传的 xlsx：定位采购列、收集采购名。 */
    public static Scan scan(byte[] bytes) throws IOException {
        if (bytes == null || bytes.length == 0) {
            throw new IOException("上传的文件是空的");
        }
        Scan scan = new Scan();
        DataFormatter fmt = new DataFormatter();
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                Sheet sheet = wb.getSheetAt(i);
                if (sheet == null) {
                    continue;
                }
                String name = sheet.getSheetName();
                int headerRow = findHeaderRow(sheet, fmt);
                int ownerCol = findOwnerCol(sheet, headerRow, fmt);
                scan.headerRowBySheet.put(name, headerRow);
                scan.ownerColBySheet.put(name, ownerCol);
                scan.rowCountBySheet.put(name, sheet.getLastRowNum() + 1);
                if (ownerCol < 0) {
                    continue;
                }
                // 与 filterForViewer / 合并写回同源：合并格只在左上角有值，
                // 不摊平会把下面几十行判成「空采购」→ FastView 整行 hidden → 只剩表头。
                java.util.Map<Integer, String> mergedOwners =
                        mergedOwnerValues(sheet, ownerCol, fmt);
                java.util.List<String> colVals = new java.util.ArrayList<String>();
                for (int r = headerRow + 1; r <= sheet.getLastRowNum(); r++) {
                    String owner = ownerOfRow(sheet, r, ownerCol, fmt, mergedOwners);
                    colVals.add(owner);
                    if (!owner.isEmpty() && isLikelyPersonName(owner)) {
                        scan.owners.add(owner);
                    }
                }
                scan.cellsBySheet.put(name, colVals);
            }
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("解析 xlsx 失败：" + e.getMessage(), e);
        }
        return scan;
    }

    /**
     * 按登录人裁剪：只保留「采购列 = 本人」的数据行，其余行隐藏。
     *
     * @param viewer 登录人（可能形如「Eva 战思宇」，会取中文名比对）
     * @param seeAll 管理员/上传人：原样返回，不动任何行
     * @param scan   之前 {@link #scan(byte[])} 的结果；传 null 会重新扫描
     */
    public static byte[] filterForViewer(byte[] bytes, String viewer, boolean seeAll, Scan scan)
            throws IOException {
        if (seeAll) {
            return bytes;
        }
        String plain = plainName(viewer);
        if (plain.isEmpty()) {
            // 拿不到登录名：全部隐藏，避免越权看到整表
            plain = "\u0000NOBODY";
        }
        Scan s = scan == null ? scan(bytes) : scan;
        DataFormatter fmt = new DataFormatter();
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                Sheet sheet = wb.getSheetAt(i);
                if (sheet == null) {
                    continue;
                }
                Integer colBoxed = s.ownerColBySheet.get(sheet.getSheetName());
                Integer hdrBoxed = s.headerRowBySheet.get(sheet.getSheetName());
                int ownerCol = colBoxed == null ? -1 : colBoxed;
                int headerRow = hdrBoxed == null ? 0 : hdrBoxed;
                hideRowsNotOwned(sheet, headerRow, ownerCol, plain, fmt);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream(Math.max(8192, bytes.length / 2));
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("按采购裁剪 xlsx 失败：" + e.getMessage(), e);
        }
    }

    /** 隐藏「采购列 != 本人」的行；采购列缺失时整表隐藏数据区。 */
    private static void hideRowsNotOwned(Sheet sheet, int headerRow, int ownerCol,
                                         String plain, DataFormatter fmt) {
        int last = sheet.getLastRowNum();
        if (last <= headerRow) {
            return;
        }
        // 合并单元格里的值只在左上角那一格：先按合并区域把值摊平，
        // 避免跨行合并的采购列在下面几行读成空、被误判成别人的行。
        Map<Integer, String> mergedOwnerByRow = ownerCol < 0
                ? new LinkedHashMap<Integer, String>()
                : mergedOwnerValues(sheet, ownerCol, fmt);
        for (int r = headerRow + 1; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            if (isBlankRow(row, fmt)) {
                continue;
            }
            String owner = ownerOfRow(sheet, r, ownerCol, fmt, mergedOwnerByRow);
            boolean mine = ownerCol >= 0 && isMine(owner, plain);
            if (!mine) {
                row.setZeroHeight(true);
            }
        }
    }

    /**
     * 解析某行「采购」列归属（合并格 + {@code =C9} 向上追溯），与
     * {@link ArrivalPlanSheetJsonBuilder} 过滤逻辑一致。
     */
    static String ownerOfRow(Sheet sheet, int rowIdx, int ownerCol,
                             DataFormatter fmt, Map<Integer, String> mergedOwner) {
        if (ownerCol < 0) {
            return "";
        }
        if (mergedOwner != null && mergedOwner.containsKey(rowIdx)) {
            return mergedOwner.get(rowIdx);
        }
        return ownerValueAt(sheet, rowIdx, ownerCol, fmt, 0);
    }

    private static String ownerValueAt(Sheet sheet, int rowIdx, int col,
                                       DataFormatter fmt, int depth) {
        if (depth > 50 || rowIdx < 0) {
            return "";
        }
        Row row = sheet.getRow(rowIdx);
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(col);
        if (cell == null) {
            return "";
        }
        String f = formulaOf(cell);
        if (!f.isEmpty()) {
            String ref = f.replace("=", "").replace("$", "").trim().toUpperCase(Locale.ROOT);
            java.util.regex.Matcher m = java.util.regex.Pattern
                    .compile("^([A-Z]+)(\\d+)$").matcher(ref);
            if (m.matches()) {
                int refCol = colOfLetters(m.group(1));
                int refRow = Integer.parseInt(m.group(2)) - 1;
                if (refCol == col && refRow >= 0 && refRow < rowIdx) {
                    String up = ownerValueAt(sheet, refRow, col, fmt, depth + 1);
                    if (!up.isEmpty()) {
                        return up;
                    }
                }
            }
            String cache = cellText(cell, fmt);
            return "0".equals(cache) ? "" : cache;
        }
        return cellText(cell, fmt);
    }

    private static String formulaOf(Cell cell) {
        if (cell == null) {
            return "";
        }
        CellType t = cell.getCellType();
        if (t != CellType.FORMULA) {
            return "";
        }
        try {
            String f = cell.getCellFormula();
            if (f == null || f.trim().isEmpty()) {
                return "";
            }
            f = f.trim();
            return f.startsWith("=") ? f.substring(1) : f;
        } catch (Exception e) {
            return "";
        }
    }

    private static int colOfLetters(String letters) {
        int n = 0;
        for (int i = 0; i < letters.length(); i++) {
            n = n * 26 + (letters.charAt(i) - 'A' + 1);
        }
        return n - 1;
    }

    /**
     * 是否算是「本人」的行。
     *
     * <p>统一在这里判，避免 scan / filter / prep / writer 四处口径不一致。
     * 垃圾值（C13、VLOOKUP公式）一律不算任何人，既不匹配别人也不会误判成本人。</p>
     */
    static boolean isMine(String ownerRaw, String me) {
        if (ownerRaw == null || me == null) {
            return false;
        }
        if (!isLikelyPersonName(ownerRaw)) {
            return false;
        }
        return plainName(ownerRaw).equalsIgnoreCase(me);
    }

    /** 把「采购」列上合并区域的值摊到区域内每一行，供逐行判断归属。 */
    private static Map<Integer, String> mergedOwnerValues(Sheet sheet, int ownerCol, DataFormatter fmt) {
        Map<Integer, String> out = new LinkedHashMap<Integer, String>();
        for (CellRangeAddress range : sheet.getMergedRegions()) {
            if (ownerCol < range.getFirstColumn() || ownerCol > range.getLastColumn()) {
                continue;
            }
            Row first = sheet.getRow(range.getFirstRow());
            String value = cellText(first, ownerCol, fmt);
            if (value.isEmpty()) {
                continue;
            }
            for (int r = range.getFirstRow(); r <= range.getLastRow(); r++) {
                out.put(r, value);
            }
        }
        return out;
    }

    /** 表头行：在前若干行里找「采购」列最像的一行。 */
    static int findHeaderRow(Sheet sheet, DataFormatter fmt) {
        int limit = Math.min(sheet.getLastRowNum(), HEADER_SCAN_ROWS - 1);
        int bestRow = 0;
        int bestScore = -1;
        for (int r = 0; r <= limit; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            int score = 0;
            for (int c = 0; c < Math.max(row.getLastCellNum(), 0); c++) {
                String text = cellText(row, c, fmt);
                if (text.isEmpty()) {
                    continue;
                }
                String lower = text.toLowerCase(Locale.ROOT);
                for (String hint : OWNER_HEADER_HINTS) {
                    if (lower.contains(hint)) {
                        score += 10;
                        break;
                    }
                }
                if (text.contains("料号") || text.contains("项目") || text.contains("机种")
                        || text.contains("供应商") || text.contains("描述")) {
                    score += 1;
                }
            }
            if (score > bestScore) {
                bestScore = score;
                bestRow = r;
            }
        }
        return bestRow;
    }

    /** 采购列：表头命中候选词优先，否则退回 C 列（飞书到料计划约定）。 */
    static int findOwnerCol(Sheet sheet, int headerRow, DataFormatter fmt) {
        Row header = sheet.getRow(headerRow);
        if (header != null) {
            for (int c = 0; c < Math.max(header.getLastCellNum(), 0); c++) {
                String text = cellText(header, c, fmt).toLowerCase(Locale.ROOT);
                if (text.isEmpty()) {
                    continue;
                }
                for (String hint : OWNER_HEADER_HINTS) {
                    if (text.contains(hint)) {
                        return c;
                    }
                }
            }
            // 没有「采购」表头：按飞书到料计划的 C 列
            return header.getLastCellNum() > 2 ? 2 : -1;
        }
        return -1;
    }

    private static boolean isBlankRow(Row row, DataFormatter fmt) {
        for (int c = 0; c < Math.max(row.getLastCellNum(), 0); c++) {
            if (!cellText(row, c, fmt).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    /**
     * 取单元格文本（**公式取缓存值，不取公式字符串**）。
     *
     * <p>这是本类最关键的细节。{@code DataFormatter.formatCellValue(cell)}
     * 对公式单元格返回的是**公式文本**（如 {@code C13}、{@code VLOOKUP(...)}），
     * 不是 Excel 上次保存时算出来的值。到料计划表的「采购」列大量使用
     * 「=上一行」这种引用公式（C9 引用 C8，C8 才是人名），
     * 直接 format 会把整列读成一串 {@code C13/C14/...}。</p>
     *
     * <p>正确做法：先看 cell type，公式就取 {@code getCachedFormulaResultType()}
     * 对应的缓存值。POI 在读取时会把 xlsx 里存的 {@code <v>} 缓存值一并载入。</p>
     */
    public static String cellText(Row row, int col, DataFormatter fmt) {
        if (row == null || col < 0) {
            return "";
        }
        Cell cell = row.getCell(col);
        if (cell == null) {
            return "";
        }
        return cellText(cell, fmt);
    }

    /** 取单元格文本（公式取缓存值）。 */
    public static String cellText(Cell cell, DataFormatter fmt) {
        if (cell == null) {
            return "";
        }
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA) {
            // 关键：不 format 公式本身，改读缓存结果
            type = cell.getCachedFormulaResultType();
        }
        if (type == CellType.NUMERIC) {
            double d = cell.getNumericCellValue();
            if (d == Math.rint(d) && !Double.isInfinite(d)) {
                return String.valueOf((long) d);
            }
            return String.valueOf(d);
        }
        if (type == CellType.STRING) {
            String v = cell.getStringCellValue();
            return v == null ? "" : v.trim();
        }
        if (type == CellType.BOOLEAN) {
            return String.valueOf(cell.getBooleanCellValue());
        }
        if (type == CellType.ERROR) {
            return ""; // #REF! / #N/A 之类不当数据用
        }
        if (type == CellType.BLANK) {
            return "";
        }
        // 兜底：只有非公式才交给 DataFormatter（保留日期/百分比等格式）
        String text = fmt == null ? "" : fmt.formatCellValue(cell);
        return text == null ? "" : text.trim();
    }

    /** 「Eva 战思宇」→「战思宇」；纯英文名原样返回（去空格）。 */
    public static String plainName(String raw) {
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) {
            return "";
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("([\\u4e00-\\u9fa5]{2,4})$").matcher(s);
        if (m.find()) {
            return m.group(1);
        }
        return s.replaceAll("\\s+", "");
    }

    /** 供统计：返回文件里出现过的采购名（去重）。 */
    public static List<String> ownersOf(byte[] bytes) throws IOException {
        return new ArrayList<String>(scan(bytes).owners);
    }

    /** 只接受 .xlsx / .xlsm。 */
    public static void requireExcelName(String name) {
        if (name == null || !name.toLowerCase(Locale.ROOT).matches(".*\\.(xlsx|xlsm)$")) {
            throw new IllegalArgumentException("只支持 .xlsx / .xlsm");
        }
    }

    /** OOXML 是 zip（PK 头），拦下改了扩展名的文件，避免存进去却打不开。 */
    public static void requireZip(byte[] data) throws IOException {
        if (data == null || data.length < 4
                || data[0] != 'P' || data[1] != 'K') {
            throw new IOException("文件不是有效的 xlsx（可能是旧版 .xls 直接改名）");
        }
    }
}