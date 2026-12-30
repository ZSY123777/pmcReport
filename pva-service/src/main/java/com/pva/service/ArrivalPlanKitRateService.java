package com.pva.service;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 「生成齐套率」：在总表里新增一个「齐套率」sheet。
 *
 * <p>口径（业务确认）：</p>
 * <ul>
 *   <li>汇总表里有两组周列：第一组是「分配前 / 用量」（分母），第二组是「分配后」（分子）；</li>
 *   <li>单个料单周齐套率 =（需求 + min(0, 分配后)）/ 需求；分配后 ≥ 0 即 100%；</li>
 *   <li>项目齐套率按木桶效应取组内最短的料；全组都齐套才是 100%；</li>
 *   <li>例：需求 1000、分配后 -400 → 分到 600 → 齐套率 60%。</li>
 * </ul>
 */
@Slf4j
@Service
public class ArrivalPlanKitRateService {

    public static final String SHEET_NAME = "齐套率";

    private static final Pattern WEEK_HEADER = Pattern.compile(
            "^\\d{1,2}/\\d{1,2}(`|$)|^\\d{4}-\\d{2}-\\d{2}");

    @Autowired
    private ArrivalPlanArchiveStore store;

    @Autowired
    private ArrivalPlanMcMergeService mcMerge;

    /** 计算结果（controller 负责写回总表）。 */
    public static final class KitResult {
        public byte[] bytes;
        public int projects;
        public List<String> weeks = new ArrayList<String>();
        public double overallMin = 1.0d;
    }

    public KitResult build(String archiveId) throws IOException {
        byte[] master = store.read(archiveId).getData();
        byte[] source = mcMerge.mergedOrRaw(archiveId, master);
        Map<String, Object> entry = store.findRaw(archiveId);
        String summary = ArrivalPlanArchiveFilter.pickSummarySheetFromEntry(entry);
        DataFormatter fmt = new DataFormatter();
        try (Workbook swb = new XSSFWorkbook(new ByteArrayInputStream(source))) {
            Sheet sheet = summary == null ? null : swb.getSheet(summary);
            if (sheet == null) {
                throw new IllegalArgumentException("找不到汇总 Sheet：" + summary);
            }
            int headerRow = ArrivalPlanArchiveFilter.findHeaderRow(sheet, fmt);
            int projectCol = findCol(sheet, headerRow, fmt, "项目");
            int partCol = ArrivalPlanImportService.findPartCol(sheet, headerRow, fmt);
            if (projectCol < 0) {
                throw new IllegalArgumentException("汇总表里找不到「项目」列");
            }
            int typeCol = findTypeCol(sheet, headerRow, fmt);
            int[][] groups = weekGroups(sheet, headerRow, fmt);
            Map<String, double[]> perProject;
            int[] weekCols;
            if (groups.length >= 2) {
                // 列式（新表）：第一组周列=分配前/用量（分母），第二组=分配后（分子）
                perProject = computeColumnWise(sheet, headerRow, fmt,
                        projectCol, typeCol, groups[0], groups[1]);
                weekCols = groups[0];
            } else {
                // 行式（旧表）：一组周列，T 列标「分配前 / 分配后」两行一组
                if (typeCol < 0) {
                    throw new IllegalArgumentException("汇总表里没找到「分配前/分配后」的行标记列，无法计算齐套率");
                }
                Row header = sheet.getRow(headerRow);
                int markCol = -1;
                for (int c = 0; c < header.getLastCellNum(); c++) {
                    String t = ArrivalPlanArchiveFilter.cellText(header, c, fmt)
                            .replaceAll("\\s+", "");
                    if (t.equals("类型")) {
                        markCol = c;
                    }
                }
                if (markCol < 0) {
                    throw new IllegalArgumentException("汇总表里没找到「分配前/分配后」的行标记列，无法计算齐套率");
                }
                Row probe = sheet.getRow(headerRow + 1);
                Row probe2 = sheet.getRow(Math.min(headerRow + 12, sheet.getLastRowNum()));
                boolean hasRowMarks = containsMark(sheet, headerRow + 1, sheet.getLastRowNum(),
                        markCol, fmt, "分配前")
                        && containsMark(sheet, headerRow + 1, sheet.getLastRowNum(),
                                markCol, fmt, "分配后");
                if (!hasRowMarks) {
                    throw new IllegalArgumentException("汇总表里没找到「分配前/用量」和「分配后」两组周列，"
                            + "只识别到 " + groups.length + " 组");
                }
                perProject = computeRowWise(sheet, headerRow, fmt,
                        projectCol, partCol, markCol, groups[0]);
                weekCols = groups[0];
            }
            if (perProject.isEmpty()) {
                throw new IllegalArgumentException("汇总表里没有可用「分配前/用量」数据行，无法计算齐套率");
            }

            // ── 写进总表 ─────────────────────────────────────────────
            KitResult out = new KitResult();
            try (Workbook mwb = new XSSFWorkbook(new ByteArrayInputStream(master))) {
                if (mwb.getSheet(SHEET_NAME) != null) {
                    mwb.removeSheetAt(mwb.getSheetIndex(SHEET_NAME));
                }
                Sheet dst = mwb.createSheet(SHEET_NAME);
                // 样式从汇总表克隆过来（source 是合并视图簿，总表是另一本，
                // POI 不允许直接共享 CellStyle，必须 createCellStyle + cloneStyleFrom）
                Row srcHeader = sheet.getRow(headerRow);
                Row srcData = sheet.getRow(headerRow + 1);
                CellStyle headerStyle = cloneStyle(mwb, srcHeader != null
                        && weekCols.length > 0
                        && srcHeader.getCell(weekCols[0]) != null
                        ? srcHeader.getCell(weekCols[0]).getCellStyle() : null);
                CellStyle dataStyle = cloneStyle(mwb, srcData != null
                        && weekCols.length > 0
                        && srcData.getCell(weekCols[0]) != null
                        ? srcData.getCell(weekCols[0]).getCellStyle() : null);
                CellStyle projectStyle = cloneStyle(mwb, srcData != null
                        && srcData.getCell(projectCol) != null
                        ? srcData.getCell(projectCol).getCellStyle() : null);
                // 数据样式换百分比数字格式（其余边框/底色/字体全保留）
                if (dataStyle != null) {
                    try {
                        dataStyle.setDataFormat(mwb.createDataFormat().getFormat("0.0%"));
                    } catch (Exception ignore) {
                        // 格式覆盖失败就保留原格式
                    }
                }

                Row h = dst.createRow(0);
                if (srcHeader != null) {
                    h.setHeight(srcHeader.getHeight());
                }
                Cell c0 = h.createCell(0);
                c0.setCellValue("项目");
                if (projectStyle != null) {
                    c0.setCellStyle(projectStyle);
                }
                Cell c1 = h.createCell(1);
                c1.setCellValue("整体齐套率");
                if (headerStyle != null) {
                    c1.setCellStyle(headerStyle);
                }
                for (int w = 0; w < weekCols.length; w++) {
                    Cell cell = h.createCell(w + 2);
                    cell.setCellValue(headerText(sheet, headerRow, weekCols[w], fmt));
                    if (headerStyle != null) {
                        cell.setCellStyle(headerStyle);
                    }
                    out.weeks.add(headerText(sheet, headerRow, weekCols[w], fmt));
                }
                int rIdx = 1;
                for (Map.Entry<String, double[]> e : perProject.entrySet()) {
                    Row row = dst.createRow(rIdx++);
                    if (srcData != null) {
                        row.setHeight(srcData.getHeight());
                    }
                    Cell p = row.createCell(0);
                    p.setCellValue(e.getKey());
                    if (projectStyle != null) {
                        p.setCellStyle(projectStyle);
                    }
                    double overall = -1d;
                    for (double v : e.getValue()) {
                        if (v >= 0d) {
                            overall = overall < 0d ? v : Math.min(overall, v);
                        }
                    }
                    Cell o = row.createCell(1);
                    if (overall >= 0d) {
                        o.setCellValue(overall);
                        if (dataStyle != null) {
                            o.setCellStyle(dataStyle);
                        }
                        out.overallMin = Math.min(out.overallMin, overall);
                    }
                    for (int w = 0; w < e.getValue().length; w++) {
                        double v = e.getValue()[w];
                        if (v < 0d) {
                            continue;
                        }
                        Cell cell = row.createCell(w + 2);
                        cell.setCellValue(v);
                        if (dataStyle != null) {
                            cell.setCellStyle(dataStyle);
                        }
                    }
                }
                dst.setColumnWidth(0, sheet.getColumnWidth(projectCol));
                dst.setColumnWidth(1, weekCols.length > 0
                        ? sheet.getColumnWidth(weekCols[0]) : 12 * 256);
                for (int w = 0; w < weekCols.length; w++) {
                    dst.setColumnWidth(w + 2, sheet.getColumnWidth(weekCols[w]));
                }
                out.projects = perProject.size();
                ByteArrayOutputStream bos = new ByteArrayOutputStream(master.length);
                mwb.write(bos);
                out.bytes = bos.toByteArray();
            }
            log.info("齐套率已生成 id={} 项目数={} 周数={}", archiveId, out.projects, out.weeks.size());
            return out;
        }
    }

    /** 跨簿克隆样式（source 簿 → 总表簿）。 */
    private static CellStyle cloneStyle(Workbook target, CellStyle src) {
        if (src == null) {
            return null;
        }
        try {
            CellStyle next = target.createCellStyle();
            next.cloneStyleFrom(src);
            return next;
        } catch (Exception e) {
            return null;
        }
    }

    /** 单元格数值（公式取缓存值）。 */
    private static double num(Row row, int col) {
        if (row == null || col < 0) {
            return 0d;
        }
        Cell cell = row.getCell(col);
        if (cell == null) {
            return 0d;
        }
        try {
            if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC) {
                return cell.getNumericCellValue();
            }
            if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.FORMULA) {
                if (cell.getCachedFormulaResultType() == org.apache.poi.ss.usermodel.CellType.NUMERIC) {
                    return cell.getNumericCellValue();
                }
                return 0d;
            }
            String t = cell.getStringCellValue();
            if (t == null || t.trim().isEmpty()) {
                return 0d;
            }
            return Double.parseDouble(t.trim().replace(",", ""));
        } catch (Exception e) {
            return 0d;
        }
    }

    /** 每行同时有分母列与分子列（新表：两组周列）。 */
    private Map<String, double[]> computeColumnWise(Sheet sheet, int headerRow, DataFormatter fmt,
                                                    int projectCol, int typeCol,
                                                    int[] denom, int[] numer) {
        Map<String, double[]> perProject = new LinkedHashMap<String, double[]>();
        String carryProject = "";
        int last = sheet.getLastRowNum();
        for (int r = headerRow + 1; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            String project = ArrivalPlanArchiveFilter.cellText(row, projectCol, fmt);
            if (!project.isEmpty()) {
                carryProject = project;
            }
            if (carryProject.isEmpty()) {
                continue;
            }
            String type = typeCol >= 0
                    ? ArrivalPlanArchiveFilter.cellText(row, typeCol, fmt) : "";
            if (type.contains("到料计划") || type.contains("总缺口")
                    || type.contains("订单缺口") || type.contains("总需求")) {
                continue;
            }
            double[] rates = perProject.get(carryProject);
            if (rates == null) {
                rates = new double[denom.length];
                for (int i = 0; i < rates.length; i++) {
                    rates[i] = -1d;
                }
                perProject.put(carryProject, rates);
            }
            for (int w = 0; w < denom.length && w < numer.length; w++) {
                double demand = num(row, denom[w]);
                if (demand <= 0) {
                    continue;
                }
                double after = num(row, numer[w]);
                // 缺口 = |分配后|：负数（-400=缺400）和行式正数（230=仍缺230）统一
                double gap = Math.abs(after);
                double rate = clampRate((demand - gap) / demand);
                rates[w] = rates[w] < 0d ? rate : Math.min(rates[w], rate);
            }
        }
        return perProject;
    }

    /**
     * 旧行式：每个料号单独算，再取最小（木桶）。
     *
     * <p>结构（实测）：每个料号是「分配前」行 + 紧跟的「分配后」行；
     * 组尾可能跟「到料计划」行（机种列文本 = 到料计划&lt;料号&gt;），到料补缺口。
     * 总需求 / 总缺口 / 订单缺口的公式对全部跳过。</p>
     */
    private Map<String, double[]> computeRowWise(Sheet sheet, int headerRow, DataFormatter fmt,
                                                 int projectCol, int partCol, int markCol,
                                                 int[] weekCols) {
        // 找「机种」列：到料计划行靠它的文本（到料计划<料号>）归属料号
        int modelCol = -1;
        Row header = sheet.getRow(headerRow);
        if (header != null) {
            for (int c = 0; c < header.getLastCellNum(); c++) {
                String t = ArrivalPlanArchiveFilter.cellText(header, c, fmt)
                        .replaceAll("\\s+", "");
                if (t.equals("机种")) {
                    modelCol = c;
                    break;
                }
            }
        }
        Map<String, double[]> perProject = new LinkedHashMap<String, double[]>();
        String carryProject = "";
        // 每个料号：demand / after / arrival 三条周序列，配对齐才计算
        List<double[]> pendDemand = new ArrayList<double[]>();
        List<double[]> pendAfter = new ArrayList<double[]>();
        List<String> pendKey = new ArrayList<String>();
        Map<String, double[]> arrivalBy = new LinkedHashMap<String, double[]>();
        String carryPart = "";
        int last = sheet.getLastRowNum();
        for (int r = headerRow + 1; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            String project = ArrivalPlanArchiveFilter.cellText(row, projectCol, fmt);
            if (!project.isEmpty()) {
                carryProject = project;
            }
            if (carryProject.isEmpty()) {
                continue;
            }
            String mark = ArrivalPlanArchiveFilter.cellText(row, markCol, fmt);
            String modelText = modelCol >= 0
                    ? ArrivalPlanArchiveFilter.cellText(row, modelCol, fmt) : "";
            boolean isDenom = mark.contains("分配前");
            boolean isNumer = mark.contains("分配后");

            // 到料计划行：机种列文本以「到料计划」开头；归属它点名的料号
            if (!isDenom && !isNumer && (mark.contains("到料计划")
                    || modelText.contains("到料计划"))) {
                String part = arrivalPartOf(modelText, sheet, partCol, fmt);
                if (part.isEmpty()) {
                    part = carryPart;
                }
                if (!part.isEmpty()) {
                    double[] arr = arrivalBy.get(carryProject + "\u0000" + part);
                    if (arr == null) {
                        arr = new double[weekCols.length];
                        arrivalBy.put(carryProject + "\u0000" + part, arr);
                    }
                    for (int w = 0; w < weekCols.length; w++) {
                        arr[w] += num(row, weekCols[w]);
                    }
                }
                continue;
            }
            if (!isDenom && !isNumer) {
                continue;
            }
            // 总需求 / 总缺口 / 订单缺口 的公式对不算料
            if (modelText.contains("总需求") || modelText.contains("总缺口")
                    || modelText.contains("订单缺口")) {
                continue;
            }
            String part = partCol >= 0
                    ? ArrivalPlanArchiveFilter.cellText(row, partCol, fmt) : "";
            if (!part.isEmpty()) {
                carryPart = part;
            }
            if (isDenom) {
                double[] arr = new double[weekCols.length];
                for (int w = 0; w < weekCols.length; w++) {
                    arr[w] = num(row, weekCols[w]);
                }
                pendDemand.add(arr);
                pendKey.add(carryProject + "\u0000" + carryPart);
            } else {
                double[] arr = new double[weekCols.length];
                for (int w = 0; w < weekCols.length; w++) {
                    arr[w] = num(row, weekCols[w]);
                }
                pendAfter.add(arr);
            }
        }
        // 配对：第 i 个分配前 ↔ 第 i 个分配后（同料号相邻成对）
        for (int i = 0; i < pendDemand.size() && i < pendAfter.size(); i++) {
            String key = pendKey.get(i);
            String project = key.split("\u0000", 2)[0];
            double[] rates = perProject.get(project);
            if (rates == null) {
                rates = new double[weekCols.length];
                for (int j = 0; j < rates.length; j++) {
                    rates[j] = -1d;
                }
                perProject.put(project, rates);
            }
            double[] demand = pendDemand.get(i);
            double[] after = pendAfter.get(i);
            double[] arrival = arrivalBy.get(key);
            for (int w = 0; w < weekCols.length; w++) {
                double d = demand[w];
                if (d <= 0) {
                    continue;
                }
                double gap = Math.abs(after[w]);
                if (arrival != null) {
                    gap = Math.max(0d, gap - arrival[w]);
                }
                double rate = clampRate((d - gap) / d);
                rates[w] = rates[w] < 0d ? rate : Math.min(rates[w], rate);
            }
        }
        return perProject;
    }

    /** 从「到料计划<料号>」文本或公式（="到料计划"&E9）里解析料号。 */
    private static String arrivalPartOf(String modelText, Sheet sheet, int partCol,
                                        DataFormatter fmt) {
        if (modelText == null) {
            return "";
        }
        String t = modelText.trim();
        int p = t.indexOf("到料计划");
        if (p < 0) {
            return "";
        }
        String rest = t.substring(p + "到料计划".length()).trim();
        if (rest.isEmpty()) {
            return "";
        }
        // 公式引用（E9 / $E$9）：去 $ 后读指向的单元格值
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("^([A-Z]{1,3})(\\d+)$").matcher(rest.replace("$", ""));
        if (m.matches()) {
            try {
                int col = org.apache.poi.ss.util.CellReference.convertColStringToIndex(m.group(1));
                Row row = sheet.getRow(Integer.parseInt(m.group(2)) - 1);
                String v = ArrivalPlanArchiveFilter.cellText(row, col, fmt);
                if (!v.isEmpty()) {
                    return v;
                }
            } catch (Exception ignore) {
                // 引用解析失败就走原文
            }
        }
        return rest;
    }

    private static boolean containsMark(Sheet sheet, int fromRow, int toRow, int col,
                                        DataFormatter fmt, String mark) {
        int checked = 0;
        for (int r = Math.max(0, fromRow); r <= toRow && checked < 400; r++, checked++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            String t = ArrivalPlanArchiveFilter.cellText(row, col, fmt);
            if (t.contains(mark)) {
                return true;
            }
        }
        return false;
    }

    private static double clampRate(double rate) {
        if (rate < 0d) {
            return 0d;
        }
        return Math.min(rate, 1d);
    }

    private static String headerText(Sheet sheet, int headerRow, int col, DataFormatter fmt) {
        String t = ArrivalPlanArchiveFilter.cellText(sheet.getRow(headerRow), col, fmt);
        return t.replace('\n', ' ').trim();
    }

    private static int findCol(Sheet sheet, int headerRow, DataFormatter fmt, String title) {
        Row header = sheet.getRow(headerRow);
        if (header == null) {
            return -1;
        }
        for (int c = 0; c < header.getLastCellNum(); c++) {
            String t = ArrivalPlanArchiveFilter.cellText(header, c, fmt)
                    .replaceAll("\\s+", "");
            if (t.equals(title)) {
                return c;
            }
        }
        return -1;
    }

    /** 「类型」列在表头里出现多次（B 列品类、右侧行类型）；取值像行类型的那一列。 */
    private static int findTypeCol(Sheet sheet, int headerRow, DataFormatter fmt) {
        Row header = sheet.getRow(headerRow);
        if (header == null) {
            return -1;
        }
        int hit = -1;
        for (int c = 0; c < header.getLastCellNum(); c++) {
            String t = ArrivalPlanArchiveFilter.cellText(header, c, fmt)
                    .replaceAll("\\s+", "");
            if (t.equals("类型")) {
                hit = c;
            }
        }
        return hit;
    }

    /**
     * 找周列分组：表头匹配周/月日期格式的列按连续段分组，段间隔 &gt; 3 列即断开。
     * 第一组=分配前/用量（分母），第二组=分配后（分子）。
     *
     * <p>月份列（2027-03-01 等）常是<b>日期型单元格</b>，DataFormatter 会格式化成
     * 「3/1/27」之类，文本匹配不上 —— 所以数值日期也算周列。</p>
     */
    static int[][] weekGroups(Sheet sheet, int headerRow, DataFormatter fmt) {
        Row header = sheet.getRow(headerRow);
        if (header == null) {
            return new int[0][];
        }
        List<List<Integer>> groups = new ArrayList<List<Integer>>();
        List<Integer> current = null;
        int lastHit = -100;
        for (int c = 0; c < header.getLastCellNum(); c++) {
            if (!isWeekHeader(header.getCell(c), fmt)) {
                continue;
            }
            if (current == null || c - lastHit > 3) {
                current = new ArrayList<Integer>();
                groups.add(current);
            }
            current.add(c);
            lastHit = c;
        }
        int[][] out = new int[groups.size()][];
        for (int i = 0; i < groups.size(); i++) {
            List<Integer> g = groups.get(i);
            int[] arr = new int[g.size()];
            for (int j = 0; j < g.size(); j++) {
                arr[j] = g.get(j);
            }
            out[i] = arr;
        }
        return out;
    }

    /** 表头是不是周/月列：文本匹配（12/22`12/31、2027-03-01）或日期型单元格。 */
    private static boolean isWeekHeader(Cell headerCell, DataFormatter fmt) {
        if (headerCell == null) {
            return false;
        }
        try {
            if (headerCell.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC
                    && org.apache.poi.ss.usermodel.DateUtil.isCellDateFormatted(headerCell)) {
                return true;
            }
        } catch (Exception ignore) {
            // 日期判断失败就只看文本
        }
        String t = ArrivalPlanArchiveFilter.cellText(
                headerCell.getRow(), headerCell.getColumnIndex(), fmt).trim();
        return WEEK_HEADER.matcher(t).find();
    }
}
