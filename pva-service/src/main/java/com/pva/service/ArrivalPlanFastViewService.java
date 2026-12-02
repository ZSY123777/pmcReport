package com.pva.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * 个人视图快速生成器：**直接改 OOXML 里的 sheet XML**，不经过 POI。
 *
 * <h2>为什么不能用 POI</h2>
 * <p>实测一份 8.8MB 的到料计划（12 sheet / 39 万单元格 / 2957 个合并区域）：</p>
 * <pre>
 *   new XSSFWorkbook(bytes)  = 7.2 秒
 *   wb.write(out)            = 16.2 秒
 *   ─────────────────────────────────
 *   合计约 23.5 秒/份，而真正改数据只要 0.05 秒
 * </pre>
 * <p>23 个采购就是 9 分钟，怎么并行都不够快（每份要 500MB 堆，并行反而被 GC 拖死）。</p>
 *
 * <h2>本类的做法</h2>
 * <p>「别人的行不显示」在 Excel 里的本质就是 {@code <row hidden="1">}。
 * 所以只需解开 zip、给不该看到的行加 hidden、重新打包。
 * 纯字符串处理，实测 0.2~0.8 秒/份（快 30~100 倍），内存几 MB 可放心并行。</p>
 *
 * <h2>安全性</h2>
 * <p>只隐藏行、不删行，所以合并区域、条件格式、公式引用、行折叠全部原样保留。</p>
 */
@Slf4j
@Service
public class ArrivalPlanFastViewService {

    /** 一份视图的统计。 */
    public static final class Stat {
        public int hiddenRows;
        public int keptRows;
        public int sheetsTouched;

        @Override
        public String toString() {
            return "隐藏" + hiddenRows + "行/保留" + keptRows + "行/" + sheetsTouched + "个sheet";
        }
    }

    /** 生成结果。 */
    public static final class View {
        public final byte[] data;
        public final Stat stat;

        View(byte[] data, Stat stat) {
            this.data = data;
            this.stat = stat;
        }
    }

    /**
     * 生成「只看本人」的 xlsx。
     *
     * @param xlsx   原始工作簿
     * @param scan   采购列扫描结果（必须已算好，避免重复解析）
     * @param viewer 登录人（会取中文名）
     * @param seeAll true 则原样返回
     */
    public View build(byte[] xlsx, ArrivalPlanArchiveFilter.Scan scan,
                      String viewer, boolean seeAll) throws IOException {
        if (seeAll) {
            return new View(xlsx, new Stat());
        }
        String me = ArrivalPlanArchiveFilter.plainName(viewer);
        if (me.isEmpty()) {
            me = "\u0000NOBODY";
        }

        // 1) sheet 名 → sheetN.xml
        Map<String, String> sheetFileByName = readSheetFileMap(xlsx);

        // 2) 每个 sheet 要隐藏的行号（1-based）
        Map<String, Set<Integer>> hideByFile = new HashMap<String, Set<Integer>>();
        Stat total = new Stat();
        for (Map.Entry<String, Integer> e : scan.ownerColBySheet.entrySet()) {
            String sheetName = e.getKey();
            Integer ownerCol = e.getValue();
            if (ownerCol == null || ownerCol < 0) {
                continue;
            }
            String file = sheetFileByName.get(sheetName);
            if (file == null) {
                continue;
            }
            Integer hdr = scan.headerRowBySheet.get(sheetName);
            Set<Integer> hide = scan.hideRowsFor(sheetName, ownerCol,
                    hdr == null ? 0 : hdr, me);
            if (!hide.isEmpty()) {
                hideByFile.put(file, hide);
                total.hiddenRows += hide.size();
            }
            total.keptRows += Math.max(0, scan.rowCountOf(sheetName) - hide.size());
        }

        // 3) 逐条目改写 zip
        ByteArrayOutputStream out = new ByteArrayOutputStream(xlsx.length);
        byte[] buf = new byte[65536];
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(xlsx));
             ZipOutputStream zout = new ZipOutputStream(out)) {
            // 重打包 8MB+ xlsx：默认压缩极慢（整表 30s+）；极速档约快 3～5 倍，体积略增可接受
            zout.setLevel(Deflater.BEST_SPEED);
            ZipEntry entry;
            while ((entry = zin.getNextEntry()) != null) {
                String name = entry.getName();
                Set<Integer> hide = hideByFile.get(name);
                if (hide == null) {
                    zout.putNextEntry(new ZipEntry(name));
                    int n;
                    while ((n = zin.read(buf)) > 0) {
                        zout.write(buf, 0, n);
                    }
                    zout.closeEntry();
                    continue;
                }
                ByteArrayOutputStream tmp = new ByteArrayOutputStream();
                int n;
                while ((n = zin.read(buf)) > 0) {
                    tmp.write(buf, 0, n);
                }
                String xml = new String(tmp.toByteArray(), StandardCharsets.UTF_8);
                zout.putNextEntry(new ZipEntry(name));
                // 在线下发：只隐藏行，不手工删 <f>/<v>，避免破坏共享公式
                zout.write(hideRows(xml, hide, false).getBytes(StandardCharsets.UTF_8));
                zout.closeEntry();
                total.sheetsTouched++;
            }
        }
        return new View(out.toByteArray(), total);
    }

    /**
     * 采购分发：只保留「RD瓶颈（汇总)」一个 Sheet，并隐藏非本人行（不走 POI）。
     *
     * <p>比 {@link ArrivalPlanEditorPrepService#exportForOffline} 快一个数量级：
     * 不在 12 个 Sheet 上跑 XSSFWorkbook。</p>
     */
    public View buildDistributedSummary(byte[] xlsx, ArrivalPlanArchiveFilter.Scan scan,
                                      String viewer, String summarySheetName)
            throws IOException {
        String me = ArrivalPlanArchiveFilter.plainName(viewer);
        if (me.isEmpty()) {
            me = "\u0000NOBODY";
        }
        Map<String, String> sheetFileByName = readSheetFileMap(xlsx);
        String keepPath = sheetFileByName.get(summarySheetName);
        if (keepPath == null) {
            throw new IOException("找不到 Sheet：" + summarySheetName);
        }
        Integer ownerCol = scan.ownerColBySheet.get(summarySheetName);
        Integer hdr = scan.headerRowBySheet.get(summarySheetName);
        Set<Integer> hide = (ownerCol == null || ownerCol < 0)
                ? new java.util.LinkedHashSet<Integer>()
                : scan.hideRowsFor(summarySheetName, ownerCol,
                hdr == null ? 0 : hdr, me);

        String keepFileName = keepPath.contains("/")
                ? keepPath.substring(keepPath.lastIndexOf('/') + 1) : keepPath;
        String keepRels = "xl/worksheets/_rels/" + keepFileName + ".rels";

        Map<String, String> workbookParts = readWorkbookParts(xlsx);
        String workbookXml = workbookParts.get("workbook");
        String relsXml = workbookParts.get("rels");
        // 关键：不能把 rels 重写成「只有一条 worksheet」。那样 styles.xml /
        // sharedStrings.xml / theme 的关系全没了，ONLYOFFICE 解析不到样式表，
        // 表现为整页发白、无边框 —— 这正是之前「样式又没了」的原因。
        // 正确做法：保留除被删 Sheet 外的所有关系，只把多余的 worksheet 摘掉。
        String keepRelId = findSheetRelId(workbookXml, summarySheetName);
        int keepSheetIndex = sheetIndexInWorkbook(workbookXml, summarySheetName);
        String newWorkbook = rewriteWorkbookSingleSheet(
                workbookXml, summarySheetName, keepRelId, keepSheetIndex);
        String newRels = rewriteWorkbookRelsSingle(relsXml, keepPath);

        Stat total = new Stat();
        total.sheetsTouched = 1;
        total.hiddenRows = hide.size();
        total.keptRows = Math.max(0, scan.rowCountOf(summarySheetName) - hide.size());

        ByteArrayOutputStream out = new ByteArrayOutputStream(xlsx.length / 4 + 8192);
        byte[] buf = new byte[65536];
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(xlsx));
             ZipOutputStream zout = new ZipOutputStream(out)) {
            zout.setLevel(Deflater.BEST_SPEED);
            ZipEntry entry;
            while ((entry = zin.getNextEntry()) != null) {
                String name = entry.getName();
                if ("xl/calcChain.xml".equals(name)) {
                    continue;
                }
                // 外部链接 workbook 关系：汇总表没引用，整包丢弃
                if (name.startsWith("xl/externalLinks/")) {
                    continue;
                }
                if ("[Content_Types].xml".equals(name)) {
                    ByteArrayOutputStream tmp = new ByteArrayOutputStream();
                    int n;
                    while ((n = zin.read(buf)) > 0) {
                        tmp.write(buf, 0, n);
                    }
                    String xml = new String(tmp.toByteArray(), StandardCharsets.UTF_8);
                    zout.putNextEntry(new ZipEntry(name));
                    zout.write(pruneContentTypes(xml, keepPath, keepRels)
                            .getBytes(StandardCharsets.UTF_8));
                    zout.closeEntry();
                    continue;
                }
                if ("xl/workbook.xml".equals(name)) {
                    zout.putNextEntry(new ZipEntry(name));
                    zout.write(newWorkbook.getBytes(StandardCharsets.UTF_8));
                    zout.closeEntry();
                    continue;
                }
                if ("xl/_rels/workbook.xml.rels".equals(name)) {
                    zout.putNextEntry(new ZipEntry(name));
                    zout.write(newRels.getBytes(StandardCharsets.UTF_8));
                    zout.closeEntry();
                    continue;
                }
                if (name.startsWith("xl/worksheets/sheet") && !keepPath.equals(name)
                        && !keepRels.equals(name)) {
                    continue;
                }
                if (name.startsWith("xl/worksheets/_rels/sheet")
                        && !keepRels.equals(name)) {
                    continue;
                }
                if (keepPath.equals(name)) {
                    ByteArrayOutputStream tmp = new ByteArrayOutputStream();
                    int n;
                    while ((n = zin.read(buf)) > 0) {
                        tmp.write(buf, 0, n);
                    }
                    String xml = new String(tmp.toByteArray(), StandardCharsets.UTF_8);
                    zout.putNextEntry(new ZipEntry(name));
                    zout.write(hideRows(xml, hide, false).getBytes(StandardCharsets.UTF_8));
                    zout.closeEntry();
                    continue;
                }
                zout.putNextEntry(new ZipEntry(name));
                int n;
                while ((n = zin.read(buf)) > 0) {
                    zout.write(buf, 0, n);
                }
                zout.closeEntry();
            }
        }
        return new View(out.toByteArray(), total);
    }

    /**
     * 从「已只剩汇总 Sheet」的基础包生成个人视图：<b>只给他人行加 hidden</b>。
     *
     * <p>基础包由上传时一次性 POI 生成（{@link ArrivalPlanEditorPrepService#buildSummaryOnlyPackage}），
     * 所以这里不再需要裁 Sheet、改 workbook.xml、清 definedNames —— 只需扫一遍
     * {@code sheetN.xml} 给不该看的行打 {@code hidden="1"}，几百毫秒/份。</p>
     *
     * <p>样式/分组/公式全部原样透传，不动 styles.xml，因此不会出现「样式丢失」。</p>
     */
    public View filterRowsFromSummaryPackage(byte[] summaryPackage,
                                             ArrivalPlanArchiveFilter.Scan scan,
                                             String viewer, String summarySheetName)
            throws IOException {
        String me = ArrivalPlanArchiveFilter.plainName(viewer);
        if (me.isEmpty()) {
            me = "\u0000NOBODY";
        }
        Map<String, String> sheetFileByName = readSheetFileMap(summaryPackage);
        String keepPath = sheetFileByName.get(summarySheetName);
        if (keepPath == null) {
            throw new IOException("基础包里找不到 Sheet：" + summarySheetName);
        }
        Integer ownerCol = scan.ownerColBySheet.get(summarySheetName);
        Integer hdr = scan.headerRowBySheet.get(summarySheetName);
        Set<Integer> hide = (ownerCol == null || ownerCol < 0)
                ? new java.util.LinkedHashSet<Integer>()
                : scan.hideRowsFor(summarySheetName, ownerCol,
                hdr == null ? 0 : hdr, me);

        Stat total = new Stat();
        total.sheetsTouched = 1;
        total.hiddenRows = hide.size();
        total.keptRows = Math.max(0, scan.rowCountOf(summarySheetName) - hide.size());

        ByteArrayOutputStream out = new ByteArrayOutputStream(summaryPackage.length + 8192);
        byte[] buf = new byte[65536];
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(summaryPackage));
             ZipOutputStream zout = new ZipOutputStream(out)) {
            zout.setLevel(Deflater.BEST_SPEED);
            ZipEntry entry;
            while ((entry = zin.getNextEntry()) != null) {
                String name = entry.getName();
                zout.putNextEntry(new ZipEntry(name));
                if (keepPath.equals(name) && !hide.isEmpty()) {
                    ByteArrayOutputStream tmp = new ByteArrayOutputStream();
                    int n;
                    while ((n = zin.read(buf)) > 0) {
                        tmp.write(buf, 0, n);
                    }
                    String xml = new String(tmp.toByteArray(), StandardCharsets.UTF_8);
                    // 别人的行删掉格子，只留 hidden 空行。打开时这些行是隐藏的，本人行号不变。
                    zout.write(hideRowsAsEmpty(xml, hide).getBytes(StandardCharsets.UTF_8));
                } else {
                    int n;
                    while ((n = zin.read(buf)) > 0) {
                        zout.write(buf, 0, n);
                    }
                }
                zout.closeEntry();
            }
        }
        return new View(out.toByteArray(), total);
    }

    private Map<String, String> readWorkbookParts(byte[] xlsx) throws IOException {
        Map<String, String> out = new HashMap<String, String>();
        byte[] buf = new byte[65536];
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                String name = e.getName();
                if (!"xl/workbook.xml".equals(name) && !"xl/_rels/workbook.xml.rels".equals(name)) {
                    continue;
                }
                ByteArrayOutputStream tmp = new ByteArrayOutputStream();
                int n;
                while ((n = zin.read(buf)) > 0) {
                    tmp.write(buf, 0, n);
                }
                String s = new String(tmp.toByteArray(), StandardCharsets.UTF_8);
                if ("xl/workbook.xml".equals(name)) {
                    out.put("workbook", s);
                } else {
                    out.put("rels", s);
                }
            }
        }
        return out;
    }

    private static String rewriteWorkbookSingleSheet(String workbookXml, String sheetName,
                                                     String relId) {
        return rewriteWorkbookSingleSheet(workbookXml, sheetName, relId, -1);
    }

    private static String rewriteWorkbookSingleSheet(String workbookXml, String sheetName,
                                                     String relId, int keepSheetIndex) {
        if (workbookXml == null) {
            return "";
        }
        int sheetsStart = workbookXml.indexOf("<sheets>");
        int sheetsEnd = workbookXml.indexOf("</sheets>");
        if (sheetsStart < 0 || sheetsEnd < 0) {
            return workbookXml;
        }
        String sheetTag = "<sheet name=\"" + escapeXml(sheetName) + "\" sheetId=\"1\" "
                + "r:id=\"" + relId + "\"/>";
        String before = workbookXml.substring(0, sheetsStart);
        String after = workbookXml.substring(sheetsEnd + "</sheets>".length());
        String out = before + "<sheets>" + sheetTag + "</sheets>" + after;
        // 删掉 11 张表后，原来按 localSheetId 绑定的 definedName 全部错位
        // （甚至指向不存在的表）。ONLYOFFICE 会逐条解析这些名字，错位的直接报错/卡住，
        // 也会让「名称管理器」里一堆 #REF!。只保留「属于汇总表」和「全局」的定义。
        out = pruneDefinedNames(out, keepSheetIndex);
        // externalLink*.xml 已在打包时丢弃，workbook 里的 <externalReferences> 必须一起去掉，
        // 否则 DS / POI 会报「relationship defined but missing」，也可能卡在解析阶段。
        out = removeExternalReferences(out);
        return out;    }

    private static String rewriteWorkbookRelsSingle(String relsXml, String keepPath) {
        if (relsXml == null) {
            return "";
        }
        String keepPart = keepPath.startsWith("/") ? keepPath : "/" + keepPath;
        StringBuilder sb = new StringBuilder(relsXml.length() + 256);
        int headEnd = relsXml.indexOf("<Relationship");
        String head = headEnd < 0 ? relsXml : relsXml.substring(0, headEnd);
        sb.append(head);
        int idx = 0;
        while (true) {
            int start = relsXml.indexOf("<Relationship", idx);
            if (start < 0) {
                break;
            }
            int selfClose = relsXml.indexOf("/>", start);
            int close = relsXml.indexOf("</Relationship>", start);
            int end;
            if (selfClose >= 0 && (close < 0 || selfClose < close)) {
                end = selfClose + 2;
            } else if (close >= 0) {
                end = close + "</Relationship>".length();
            } else {
                break;
            }
            String tag = relsXml.substring(start, end);
            String type = attr(tag, "Type");
            String target = attr(tag, "Target");
            boolean drop = false;
            if (type != null && type.endsWith("/worksheet")) {
                String t = target == null ? "" : target;
                String norm = t.startsWith("/") ? t
                        : (t.startsWith("xl/") ? t : "xl/" + t);
                drop = !keepPart.equals("/" + norm);
            } else if (type != null && type.endsWith("/externalLink")) {
                // 外部链接文件已在打包时丢弃，关系必须同步移除，
                // 否则 ONLYOFFICE / POI 都会报「relationship defined but missing」。
                drop = true;
            }
            if (!drop) {
                sb.append(tag);
            }
            idx = end;
        }
        int tailStart = relsXml.lastIndexOf("</Relationships>");
        if (tailStart >= 0) {
            sb.append(relsXml, tailStart, relsXml.length());
        }
        return sb.toString();
    }

    /** 在 workbook.xml 里找到汇总 Sheet 的 r:id（保留它，其余 sheet 项删掉）。 */
    private static String findSheetRelId(String workbookXml, String sheetName) {
        if (workbookXml == null) {
            return "rId1";
        }
        int idx = 0;
        while (true) {
            int s = workbookXml.indexOf("<sheet ", idx);
            if (s < 0) {
                return "rId1";
            }
            int e = workbookXml.indexOf("/>", s);
            if (e < 0) {
                return "rId1";
            }
            String tag = workbookXml.substring(s, e + 2);
            if (sheetName != null && sheetName.equals(attr(tag, "name"))) {
                String rid = attr(tag, "r:id");
                if (rid == null) {
                    rid = attr(tag, "rId");
                }
                if (rid != null) {
                    return rid;
                }
            }
            idx = e + 2;
        }
    }

    private static String escapeXml(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;");
    }

    /**
     * 个人缓存不保留别人的行。留下的行仍用原来的 {@code r=}，保存时按行号对回总表。
     */
    private static String dropHiddenRows(String xml, Set<Integer> hide) {
        if (hide.isEmpty()) {
            return xml;
        }
        StringBuilder sb = new StringBuilder(xml.length() / 2);
        int maxRow = 1;
        int idx = 0;
        while (true) {
            int start = xml.indexOf("<row ", idx);
            if (start < 0) {
                sb.append(xml, idx, xml.length());
                break;
            }
            sb.append(xml, idx, start);
            int end = xml.indexOf('>', start);
            if (end < 0) {
                sb.append(xml, start, xml.length());
                break;
            }
            String tag = xml.substring(start, end + 1);
            int r = readRowIndex(tag);
            boolean selfClose = tag.endsWith("/>");
            if (r > 0 && hide.contains(r)) {
                if (selfClose) {
                    idx = end + 1;
                } else {
                    int bodyEnd = xml.indexOf("</row>", end);
                    idx = bodyEnd < 0 ? end + 1 : bodyEnd + "</row>".length();
                }
                continue;
            }
            if (r > maxRow) {
                maxRow = r;
            }
            if (selfClose) {
                sb.append(tag);
                idx = end + 1;
            } else {
                int bodyEnd = xml.indexOf("</row>", end);
                if (bodyEnd < 0) {
                    sb.append(tag);
                    idx = end + 1;
                } else {
                    sb.append(xml, start, bodyEnd + "</row>".length());
                    idx = bodyEnd + "</row>".length();
                }
            }
        }
        return shrinkDimension(dropFullyHiddenMerges(sb.toString(), hide), maxRow);
    }

    /** 合并区整段都在被删掉的行上时去掉，避免编辑器修复合并。 */
    private static String dropFullyHiddenMerges(String xml, Set<Integer> hide) {
        StringBuilder sb = new StringBuilder(xml.length());
        int idx = 0;
        while (true) {
            int start = xml.indexOf("<mergeCell ", idx);
            if (start < 0) {
                sb.append(xml, idx, xml.length());
                break;
            }
            sb.append(xml, idx, start);
            int end = xml.indexOf("/>", start);
            if (end < 0) {
                sb.append(xml, start, xml.length());
                break;
            }
            String tag = xml.substring(start, end + 2);
            if (!mergeFullyHidden(tag, hide)) {
                sb.append(tag);
            }
            idx = end + 2;
        }
        return sb.toString();
    }

    private static boolean mergeFullyHidden(String tag, Set<Integer> hide) {
        int p = tag.indexOf("ref=\"");
        if (p < 0) {
            return false;
        }
        int q = tag.indexOf('"', p + 5);
        if (q < 0) {
            return false;
        }
        String ref = tag.substring(p + 5, q);
        int colon = ref.indexOf(':');
        int r1 = rowOfCellRef(colon < 0 ? ref : ref.substring(0, colon));
        int r2 = rowOfCellRef(colon < 0 ? ref : ref.substring(colon + 1));
        if (r1 <= 0 || r2 <= 0) {
            return false;
        }
        int from = Math.min(r1, r2);
        int to = Math.max(r1, r2);
        for (int r = from; r <= to; r++) {
            if (!hide.contains(r)) {
                return false;
            }
        }
        return true;
    }

    private static int rowOfCellRef(String cell) {
        int i = 0;
        while (i < cell.length() && Character.isLetter(cell.charAt(i))) {
            i++;
        }
        try {
            return Integer.parseInt(cell.substring(i));
        } catch (Exception e) {
            return -1;
        }
    }

    /** 把 dimension 收到实际留下的最后一行，编辑器不必按 855 行去铺。 */
    private static String shrinkDimension(String xml, int maxRow) {
        int i = xml.indexOf("<dimension ");
        if (i < 0 || maxRow < 1) {
            return xml;
        }
        int j = xml.indexOf("/>", i);
        if (j < 0) {
            return xml;
        }
        String tag = xml.substring(i, j + 2);
        int p = tag.indexOf("ref=\"");
        int q = p < 0 ? -1 : tag.indexOf('"', p + 5);
        if (p < 0 || q < 0) {
            return xml;
        }
        String ref = tag.substring(p + 5, q);
        int colon = ref.indexOf(':');
        String end = colon < 0 ? ref : ref.substring(colon + 1);
        int c = 0;
        while (c < end.length() && Character.isLetter(end.charAt(c))) {
            c++;
        }
        String col = c == 0 ? "A" : end.substring(0, c);
        String neu = tag.substring(0, p + 5) + "A1:" + col + maxRow + tag.substring(q);
        return xml.substring(0, i) + neu + xml.substring(j + 2);
    }

    /** 别人的行：删掉单元格，留下带 hidden 的空行，打开即隐藏。 */
    private static String hideRowsAsEmpty(String xml, Set<Integer> hide) {
        if (hide.isEmpty()) {
            return xml;
        }
        StringBuilder sb = new StringBuilder(xml.length() / 2);
        int idx = 0;
        while (true) {
            int start = xml.indexOf("<row ", idx);
            if (start < 0) {
                sb.append(xml, idx, xml.length());
                break;
            }
            sb.append(xml, idx, start);
            int end = xml.indexOf('>', start);
            if (end < 0) {
                sb.append(xml, start, xml.length());
                break;
            }
            String tag = xml.substring(start, end + 1);
            int r = readRowIndex(tag);
            boolean selfClose = tag.endsWith("/>");
            if (r > 0 && hide.contains(r)) {
                sb.append("<row r=\"").append(r).append("\" hidden=\"1\"/>");
                if (selfClose) {
                    idx = end + 1;
                } else {
                    int bodyEnd = xml.indexOf("</row>", end);
                    idx = bodyEnd < 0 ? end + 1 : bodyEnd + "</row>".length();
                }
                continue;
            }
            if (selfClose) {
                sb.append(tag);
                idx = end + 1;
            } else {
                int bodyEnd = xml.indexOf("</row>", end);
                if (bodyEnd < 0) {
                    sb.append(tag);
                    idx = end + 1;
                } else {
                    sb.append(xml, start, bodyEnd + "</row>".length());
                    idx = bodyEnd + "</row>".length();
                }
            }
        }
        return polishWorksheetXml(sb.toString());
    }

    /** 个人视图 worksheet 写出前：固定视口 + 与 Excel 一致关闭默认网格线。 */
    static String polishWorksheetXml(String xml) {
        return ensureShowGridLinesOff(sanitizeSheetViews(xml));
    }

    /**
     * 网格线开关在 {@code sheetView} 上（主表是 {@code showGridLines="0"}）。
     * 收束视口时如果丢掉这个属性，ONLYOFFICE 会按默认把整张表的灰线画出来。
     */
    static String ensureShowGridLinesOff(String xml) {
        if (xml == null || xml.isEmpty() || xml.contains("showGridLines=\"0\"")) {
            return xml;
        }
        if (xml.contains("showGridLines=\"1\"")) {
            return xml.replace("showGridLines=\"1\"", "showGridLines=\"0\"");
        }
        int sv = xml.indexOf("<sheetView ");
        if (sv < 0) {
            sv = xml.indexOf("<sheetView>");
        }
        if (sv < 0) {
            return xml;
        }
        int gt = xml.indexOf('>', sv);
        if (gt < 0) {
            return xml;
        }
        String open = xml.substring(sv, gt + 1);
        if (open.contains("showGridLines")) {
            return xml;
        }
        String neu = open.endsWith("/>")
                ? open.substring(0, open.length() - 2) + " showGridLines=\"0\"/>"
                : open.substring(0, open.length() - 1) + " showGridLines=\"0\">";
        return xml.substring(0, sv) + neu + xml.substring(gt + 1);
    }

    /**
     * 桌面 Excel 对 sheetView 很挑：主表保存时常带出多窗格、activeCell 在很下面（如 L735），
     * 我们改成 hidden 空行后，Excel 打开会提示「视图」损坏。导出/在线统一收束到 A1。
     */
    static String sanitizeSheetViews(String xml) {
        int start = xml.indexOf("<sheetViews");
        if (start < 0) {
            return xml;
        }
        int end = xml.indexOf("</sheetViews>", start);
        if (end < 0) {
            return xml;
        }
        String zoom = "100";
        String z1 = xml.substring(start, Math.min(start + 400, end));
        java.util.regex.Matcher zm = java.util.regex.Pattern
                .compile("zoomScale=\"(\\d+)\"").matcher(z1);
        if (zm.find()) {
            zoom = zm.group(1);
        }
        String minimal = "<sheetViews><sheetView tabSelected=\"1\" workbookViewId=\"0\""
                + " showGridLines=\"0\""
                + " zoomScale=\"" + zoom + "\" zoomScaleNormal=\"" + zoom + "\""
                + " topLeftCell=\"A1\"><selection activeCell=\"A1\" sqref=\"A1\"/>"
                + "</sheetView></sheetViews>";
        return xml.substring(0, start) + minimal + xml.substring(end + "</sheetViews>".length());
    }

    /** 汇总基础包写出后，修正各 worksheet 的 sheetViews（只扫 xl/worksheets）。 */
    public byte[] sanitizeAllWorksheetViews(byte[] xlsx) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(xlsx.length);
        byte[] buf = new byte[65536];
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(xlsx));
             ZipOutputStream zout = new ZipOutputStream(out)) {
            zout.setLevel(Deflater.BEST_SPEED);
            ZipEntry entry;
            while ((entry = zin.getNextEntry()) != null) {
                String name = entry.getName();
                zout.putNextEntry(new ZipEntry(name));
                if (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml")) {
                    ByteArrayOutputStream tmp = new ByteArrayOutputStream();
                    int n;
                    while ((n = zin.read(buf)) > 0) {
                        tmp.write(buf, 0, n);
                    }
                    String xml = polishWorksheetXml(
                            new String(tmp.toByteArray(), StandardCharsets.UTF_8));
                    zout.write(xml.getBytes(StandardCharsets.UTF_8));
                } else {
                    int n;
                    while ((n = zin.read(buf)) > 0) {
                        zout.write(buf, 0, n);
                    }
                }
                zout.closeEntry();
            }
        }
        return out.toByteArray();
    }

    /**
     * 给指定行号加 {@code hidden="1"}。
     *
     * @param clearHiddenCells true 时清空隐藏格子的值（会破坏共享公式，**仅勿用于导出**）；
     *                         在线视图用 false。
     */
    private static String hideRows(String xml, Set<Integer> hide, boolean clearHiddenCells) {
        if (hide.isEmpty()) {
            return xml;
        }
        StringBuilder sb = new StringBuilder(xml.length() + hide.size() * 12);
        int idx = 0;
        while (true) {
            int start = xml.indexOf("<row ", idx);
            if (start < 0) {
                sb.append(xml, idx, xml.length());
                break;
            }
            sb.append(xml, idx, start);
            int end = xml.indexOf('>', start);
            if (end < 0) {
                sb.append(xml, start, xml.length());
                break;
            }
            String tag = xml.substring(start, end + 1);
            int r = readRowIndex(tag);
            if (r > 0 && hide.contains(r)) {
                if (!clearHiddenCells) {
                    int bodyEnd = xml.indexOf("</row>", end);
                    if (bodyEnd < 0) {
                        sb.append(withHidden(tag));
                        idx = end + 1;
                    } else {
                        sb.append(withHidden(tag));
                        sb.append(xml, end + 1, bodyEnd + "</row>".length());
                        idx = bodyEnd + "</row>".length();
                    }
                } else {
                    sb.append(withHidden(tag));
                    int bodyEnd = xml.indexOf("</row>", end);
                    if (bodyEnd < 0) {
                        idx = end + 1;
                    } else {
                        String body = xml.substring(end + 1, bodyEnd);
                        sb.append(clearCellValues(body));
                        sb.append("</row>");
                        idx = bodyEnd + "</row>".length();
                    }
                }
            } else {
                sb.append(tag);
                idx = end + 1;
            }
        }
        return hide.isEmpty() ? sb.toString() : polishWorksheetXml(sb.toString());
    }

    /**
     * 清空一段 {@code <c>} 里的值，**保留样式索引 s=**。
     *
     * <p>例：{@code <c r="A9" s="12"><v>123</v></c>} → {@code <c r="A9" s="12"/>}
     * 自闭合的 {@code <c r="A9" s="12"/>} 本来就没值，原样保留。</p>
     *
     * <p>这样单元格的边框/底色/数字格式（都由 s= 指向样式表）完全不变，
     * 只是内容空了 —— 与 POI 方案 clearRowValues 的效果一致。</p>
     */
    private static String clearCellValues(String body) {
        if (body.indexOf("<c") < 0) {
            return body;
        }
        StringBuilder sb = new StringBuilder(body.length());
        int idx = 0;
        while (true) {
            int start = body.indexOf("<c ", idx);
            if (start < 0) {
                sb.append(body, idx, body.length());
                break;
            }
            sb.append(body, idx, start);
            int gt = body.indexOf('>', start);
            if (gt < 0) {
                sb.append(body, start, body.length());
                break;
            }
            String openTag = body.substring(start, gt + 1);
            if (openTag.endsWith("/>")) {
                // 本来就空
                sb.append(openTag);
                idx = gt + 1;
                continue;
            }
            int cellEnd = body.indexOf("</c>", gt);
            if (cellEnd < 0) {
                sb.append(body, start, body.length());
                break;
            }
            String inner = body.substring(gt + 1, cellEnd);
            // 只清掉值/公式，保留 <is> 富文本？也一起清 —— 反正不该看到
            if (inner.indexOf("<v") >= 0 || inner.indexOf("<f") >= 0
                    || inner.indexOf("<is") >= 0 || !inner.isEmpty()) {
                sb.append(openTag, 0, openTag.length() - 1).append("/>");
            } else {
                sb.append(openTag).append("</c>");
            }
            idx = cellEnd + "</c>".length();
        }
        return sb.toString();
    }

    /** 从 {@code <row r="12" ...>} 里取 12。 */
    private static int readRowIndex(String tag) {
        int p = tag.indexOf(" r=\"");
        if (p < 0) {
            return -1;
        }
        int q = p + 4;
        int e = tag.indexOf('"', q);
        if (e < 0) {
            return -1;
        }
        try {
            return Integer.parseInt(tag.substring(q, e));
        } catch (NumberFormatException ex) {
            return -1;
        }
    }

    /** 给 row 标签加 hidden="1"（已有则不动）。 */
    private static String withHidden(String tag) {
        if (tag.contains("hidden=\"1\"")) {
            return tag;
        }
        int p = tag.indexOf(" r=\"");
        if (p < 0) {
            return tag;
        }
        int e = tag.indexOf('"', p + 4);
        if (e < 0) {
            return tag;
        }
        return tag.substring(0, e + 1) + " hidden=\"1\"" + tag.substring(e + 1);
    }

    /** 解析 workbook.xml + rels，得到「sheet 名 → xl/worksheets/sheetN.xml」。 */
    private Map<String, String> readSheetFileMap(byte[] xlsx) throws IOException {
        String workbook = null;
        String rels = null;
        byte[] buf = new byte[65536];
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                String name = e.getName();
                if (!"xl/workbook.xml".equals(name) && !"xl/_rels/workbook.xml.rels".equals(name)) {
                    continue;
                }
                ByteArrayOutputStream tmp = new ByteArrayOutputStream();
                int n;
                while ((n = zin.read(buf)) > 0) {
                    tmp.write(buf, 0, n);
                }
                String s = new String(tmp.toByteArray(), StandardCharsets.UTF_8);
                if ("xl/workbook.xml".equals(name)) {
                    workbook = s;
                } else {
                    rels = s;
                }
            }
        }
        Map<String, String> out = new LinkedHashMap<String, String>();
        if (workbook == null || rels == null) {
            return out;
        }
        Map<String, String> targetById = new HashMap<String, String>();
        int idx = 0;
        while (true) {
            int s = rels.indexOf("<Relationship", idx);
            if (s < 0) {
                break;
            }
            int e = rels.indexOf("/>", s);
            if (e < 0) {
                break;
            }
            String tag = rels.substring(s, e + 2);
            String id = attr(tag, "Id");
            String target = attr(tag, "Target");
            if (id != null && target != null) {
                targetById.put(id, target.startsWith("/") ? target.substring(1)
                        : "xl/" + target);
            }
            idx = e + 2;
        }
        idx = 0;
        while (true) {
            int s = workbook.indexOf("<sheet ", idx);
            if (s < 0) {
                break;
            }
            int e = workbook.indexOf("/>", s);
            if (e < 0) {
                break;
            }
            String tag = workbook.substring(s, e + 2);
            String nm = attr(tag, "name");
            String rid = attr(tag, "r:id");
            if (rid == null) {
                rid = attr(tag, "rId");
            }
            if (nm != null && rid != null) {
                String file = targetById.get(rid);
                if (file != null) {
                    out.put(nm, file);
                }
            }
            idx = e + 2;
        }
        return out;
    }

    /**
     * 删表后清理 {@code <definedNames>}：
     * <ul>
     *   <li>只保留「无 localSheetId（全局）」和「localSheetId == 汇总表原下标」的定义；</li>
     *   <li>保留项一律去掉 localSheetId（只剩一张表，等于全局）；</li>
     *   <li>值含 {@code #REF!} / {@code #NAME?} 的丢弃 —— 它们本来就已经失效，
     *       留着只会让 ONLYOFFICE 逐条解析报错。</li>
     * </ul>
     */
    private static String pruneDefinedNames(String workbookXml, int keepSheetIndex) {
        int start = workbookXml.indexOf("<definedNames>");
        int end = workbookXml.indexOf("</definedNames>");
        if (start < 0 || end < 0) {
            return workbookXml;
        }
        String block = workbookXml.substring(start, end + "</definedNames>".length());
        StringBuilder kept = new StringBuilder();
        int idx = 0;
        while (true) {
            int s = block.indexOf("<definedName ", idx);
            if (s < 0) {
                break;
            }
            int selfClose = block.indexOf("/>", s);
            int close = block.indexOf("</definedName>", s);
            int e;
            if (selfClose >= 0 && (close < 0 || selfClose < close)) {
                e = selfClose + 2;
            } else if (close >= 0) {
                e = close + "</definedName>".length();
            } else {
                break;
            }
            String tag = block.substring(s, e);
            String scope = attr(tag, "localSheetId");
            boolean globalScope = scope == null || scope.trim().isEmpty();
            boolean mineScope = keepSheetIndex >= 0
                    && scope != null && String.valueOf(keepSheetIndex).equals(scope.trim());
            if (!globalScope && !mineScope) {
                idx = e;
                continue;
            }
            int bodyStart = tag.indexOf('>');
            String body = bodyStart < 0 ? ""
                    : tag.substring(bodyStart + 1, Math.max(bodyStart + 1,
                            tag.length() - "</definedName>".length()));
            if (body.contains("#REF!") || body.contains("#NAME?")) {
                // 已失效的名字留着只会拖慢解析；汇总表实测不引用任何 definedName
                idx = e;
                continue;
            }
            if (mineScope) {
                tag = tag.replace(" localSheetId=\"" + scope.trim() + "\"", "");
            }
            kept.append(tag);
            idx = e;
        }
        String replacement = kept.length() == 0 ? ""
                : "<definedNames>" + kept + "</definedNames>";
        return workbookXml.substring(0, start) + replacement + workbookXml.substring(end + "</definedNames>".length());
    }

    /** 去掉 {@code <externalReferences>…</externalReferences>} 整块（含自闭合形式）。 */
    private static String removeExternalReferences(String workbookXml) {
        if (workbookXml == null) {
            return "";
        }
        int start = workbookXml.indexOf("<externalReferences>");
        int selfClose = workbookXml.indexOf("<externalReferences/>");
        if (selfClose >= 0 && (start < 0 || selfClose < start)) {
            return workbookXml.substring(0, selfClose)
                    + workbookXml.substring(selfClose + "<externalReferences/>".length());
        }
        if (start < 0) {
            return workbookXml;
        }
        int end = workbookXml.indexOf("</externalReferences>", start);
        if (end < 0) {
            return workbookXml;
        }
        return workbookXml.substring(0, start)
                + workbookXml.substring(end + "</externalReferences>".length());
    }

    /** 汇总 Sheet 在 workbook 里的原始顺序下标（0-based，供 localSheetId 对齐）。 */
    private static int sheetIndexInWorkbook(String workbookXml, String sheetName) {
        if (workbookXml == null || sheetName == null) {
            return -1;
        }
        int idx = 0;
        int order = 0;
        while (true) {
            int s = workbookXml.indexOf("<sheet ", idx);
            if (s < 0) {
                return -1;
            }
            int e = workbookXml.indexOf("/>", s);
            if (e < 0) {
                return -1;
            }
            String tag = workbookXml.substring(s, e + 2);
            if (sheetName.equals(attr(tag, "name"))) {
                return order;
            }
            order++;
            idx = e + 2;
        }
    }

    /** 取 XML 标签里的属性值。 */
    private static String attr(String tag, String key) {
        String p1 = key + "=\"";
        int i = tag.indexOf(p1);
        if (i >= 0) {
            int q = i + p1.length();
            int e = tag.indexOf('"', q);
            return e < 0 ? null : tag.substring(q, e);
        }
        String p2 = key + "='";
        i = tag.indexOf(p2);
        if (i >= 0) {
            int q = i + p2.length();
            int e = tag.indexOf('\'', q);
            return e < 0 ? null : tag.substring(q, e);
        }
        return null;
    }

    /**
     * 单 Sheet 分包后去掉已删 worksheet / calcChain 的 Content_Types 项，
     * 避免 ONLYOFFICE 按失效 Part 解析导致样式丢失。
     */
    private static String pruneContentTypes(String xml, String keepWorksheetPath,
                                            String keepWorksheetRels) {
        if (xml == null || xml.isEmpty()) {
            return xml;
        }
        String keepPart = keepWorksheetPath.startsWith("/")
                ? keepWorksheetPath : "/" + keepWorksheetPath;
        StringBuilder sb = new StringBuilder(xml.length());
        int idx = 0;
        while (true) {
            int start = xml.indexOf("<Override ", idx);
            if (start < 0) {
                sb.append(xml, idx, xml.length());
                break;
            }
            sb.append(xml, idx, start);
            int end = xml.indexOf("/>", start);
            int endClose = xml.indexOf("</Override>", start);
            if (end < 0 || (endClose >= 0 && endClose < end)) {
                if (endClose < 0) {
                    sb.append(xml, start, xml.length());
                    break;
                }
                end = endClose + "</Override>".length();
            } else {
                end += 2;
            }
            String tag = xml.substring(start, end);
            boolean drop = false;
            if (tag.contains("PartName=\"/xl/worksheets/")) {
                drop = !tag.contains("PartName=\"" + keepPart + "\"");
            } else if (tag.contains("PartName=\"/xl/calcChain.xml\"")) {
                drop = true;
            }
            if (!drop) {
                sb.append(tag);
            }
            idx = end;
        }
        return sb.toString();
    }
}