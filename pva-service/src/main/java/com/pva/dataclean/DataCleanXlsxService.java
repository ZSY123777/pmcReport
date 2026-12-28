package com.pva.dataclean;

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * 数据清洗：把<b>公式断链</b>的 xlsx 变成「只剩值」的 xlsx，样式/合并/列宽/图表/条件格式全部保留。
 *
 * <p><b>为什么走 zip 级改 XML，而不是把工作簿读进 POI</b>：</p>
 * <ul>
 *   <li>POI 从头重写一遍，样式索引、主题、图表、透视缓存、切片器都可能变样；</li>
 *   <li>只改 {@code <c>} 单元格里的 {@code <f>}，其它字节原样透传，样式与版式 100% 不动。</li>
 * </ul>
 *
 * <p><b>三个必须记住的性能/内存教训</b>（都是大文件上实测踩出来的）：</p>
 * <ol>
 *   <li><b>不能整文件读进内存</b>：{@code byte[]} + UTF-16 {@code String} + {@code StringBuilder}
 *       + 结果副本 = 四份内存，587MB 的表直接压死 JVM，连接被重置，
 *       浏览器只看到 {@code Network Error}。现在全程流式，峰值与文件大小无关。</li>
 *   <li><b>不能逐字节写 {@code ZipOutputStream}</b>：它继承自
 *       {@code DeflaterOutputStream}，{@code write(int)} 每次都要新建 {@code byte[1]}，
 *       5GB 的解压流就是 50 亿次分配 —— 实测 587MB 的表洗 13 分钟还没完、CPU 单核满载。
 *       现在所有写出都走 {@link BufferedOutputStream} + 批量 {@code write(byte[],off,len)}。</li>
 *   <li><b>值格不做整格缓冲</b>：大表里 99% 的格子没有公式，先看开标签后面两个字节就能分流，
 *       值格直接流式透传，一个数组都不建，避免几百万次小对象分配。</li>
 *   <li><b>未改的 zip 部件原样拷贝</b>：styles / 图表 / 字符串表等用
 *       {@code addRawArchiveEntry} 直接复制压缩流（同 {@link com.pva.bottleneck.BnZipXlsxFinisher}），
 *       避免整包「解压 → 再 DEFLATE」——大文件上这是数量级的加速。</li>
 * </ol>
 *
 * <p><b>「断链」的含义</b>：公式还在，但文件里没有算出 {@code <v>} 缓存值
 * （典型是 {@code VLOOKUP(H9,[17]主数据!$B:$E,4,0)} 这种外链公式）。
 * 这种格子删掉公式后必然是空白 —— 无法凭空算出来，只能置空并在报告里列出来。</p>
 *
 * <p><b>必须一起清理的东西</b>（少一样 Excel / ONLYOFFICE 就会报「文件已损坏」）：</p>
 * <ol>
 *   <li>共享公式：{@code <f t="shared" si="N">} 的主格与从格一起删，否则残留悬空 si；</li>
 *   <li>{@code xl/calcChain.xml} + Content_Types Override + workbook.xml.rels 里的关系；</li>
 *   <li>外部链接：{@code xl/externalLinks/*}、{@code <externalReferences>}、
 *       rels 里的 externalLink 关系、指向外部的 definedName；</li>
 *   <li>{@code t="str"} 的公式格改写成 {@code t="inlineStr"}，否则「没有公式的 str 格」不合法。</li>
 * </ol>
 */
@Service
public class DataCleanXlsxService {

    private static final Logger log = LoggerFactory.getLogger(DataCleanXlsxService.class);

    private static final String CONTENT_TYPES = "[Content_Types].xml";
    private static final String WORKBOOK = "xl/workbook.xml";
    private static final String WORKBOOK_RELS = "xl/_rels/workbook.xml.rels";
    private static final String CALC_CHAIN = "xl/calcChain.xml";

    /** 单元格开标签上限：正常几十字节，给足余量。 */
    private static final int MAX_OPEN_TAG = 32 * 1024;
    /** 公式格内容上限：超过说明结构异常，抛错而不是写坏文件。 */
    private static final int MAX_CELL_BODY = 8 * 1024 * 1024;
    /** 写缓冲：与 BnZipXlsxFinisher 同源，批量提交给 Deflater。 */
    private static final int OUT_BUFFER = 262144;
    /** 至少多少张 sheet 才考虑并行清洗。 */
    private static final int PARALLEL_SHEETS_MIN = 2;
    /** 单张工作表解压超过此体积则禁止并行（RD 总需求 sheet8≈8GB，多路同时解压会打爆内存/磁盘）。 */
    private static final long PARALLEL_MAX_SHEET_UNCOMP = 64L * 1024 * 1024;
    /** 并行时同时解压的工作表张数上限（再多路会把 2g 堆顶满）。 */
    private static final int PARALLEL_MAX_SHEET_COUNT = 3;
    /** 全部工作表解压体积之和超过此值则顺序清洗。 */
    private static final long PARALLEL_MAX_TOTAL_SHEET_UNCOMP = 96L * 1024 * 1024;

    private static final byte[] CELL_END = "</c>".getBytes(StandardCharsets.US_ASCII);
    private static final byte[] F_END = "</f>".getBytes(StandardCharsets.US_ASCII);
    private static final OutputStream DISCARD = new OutputStream() {
        @Override
        public void write(int b) {
        }

        @Override
        public void write(byte[] b, int off, int len) {
        }
    };
    private static final byte[] TAG_SHEETDATA = "<sheetData".getBytes(StandardCharsets.US_ASCII);

    /** 单元格上的 t 属性（去掉后按结果类型重建）。 */
    private static final Pattern T_ATTR =
            Pattern.compile("(?i)\\s+t\\s*=\\s*(\"[^\"]*\"|'[^']*')");
    /**
     * 动态数组溢出的单元格元数据属性（{@code cm} / {@code vm}）。
     *
     * <p>它们指向 {@code xl/metadata.xml} 的 cellMetadata 槽位，只在「这一格还是动态数组公式」
     * 时才有意义。公式删掉后若还留着，Excel 打开会判定内容无效、要求修复。</p>
     */
    private static final Pattern META_ATTR =
            Pattern.compile("(?i)\\s+(?:cm|vm)\\s*=\\s*(\"[^\"]*\"|'[^']*')");
    private static final Pattern EXTERNAL_REFS_BLOCK =
            Pattern.compile("(?is)<externalReferences\\s*>.*?</externalReferences>|<externalReferences\\s*/>");
    private static final Pattern DEFINED_NAME =
            Pattern.compile("(?is)<definedName\\b[^>]*>.*?</definedName>|<definedName\\b[^>]*/>");
    private static final Pattern RELATIONSHIP =
            Pattern.compile("(?is)<Relationship\\b[^>]*/>");
    private static final Pattern OVERRIDE =
            Pattern.compile("(?is)<Override\\b[^>]*/>");
    private static final Pattern SHEET_TAG =
            Pattern.compile("(?is)<sheet\\b[^>]*/>");

    /** 属性正则缓存：{@code attr()} 每个公式格调用一次，绝不能每次重新编译。 */
    private static final java.util.concurrent.ConcurrentHashMap<String, Pattern> ATTR_PATTERNS =
            new java.util.concurrent.ConcurrentHashMap<String, Pattern>();

    /** 清洗统计：上传后回给页面看「这次转了多少格、有几格变空」。 */
    public static final class Stats {
        /** 公式格总数 */
        public int formulaCells;
        /** 成功转成数值/文本的值格 */
        public int convertedCells;
        /** 没有缓存值 → 只能置空的格子（真断链） */
        public int blankedCells;
        /** 数组公式格（溢出区可能缺数） */
        public int arrayFormulaCells;
        /** 共享公式格 */
        public int sharedFormulaCells;
        /** 丢弃的外部链接部件数 */
        public int externalLinkParts;
        /** 是否丢弃了 calcChain */
        public boolean calcChainDropped;
        /** 处理耗时（毫秒） */
        public long elapsedMs;
        /** 输出字节数（压缩后） */
        public long outBytes;
        /** 解压读取的总字节数（判断表体积用） */
        public long inBytes;
        /** Sheet 名 -> 公式格数 */
        public final Map<String, Integer> formulaBySheet = new LinkedHashMap<String, Integer>();
        /** 提示信息（给页面直接展示） */
        public final List<String> warnings = new ArrayList<String>();

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<String, Object>();
            m.put("formulaCells", formulaCells);
            m.put("convertedCells", convertedCells);
            m.put("blankedCells", blankedCells);
            m.put("arrayFormulaCells", arrayFormulaCells);
            m.put("sharedFormulaCells", sharedFormulaCells);
            m.put("externalLinkParts", externalLinkParts);
            m.put("calcChainDropped", calcChainDropped);
            m.put("elapsedMs", elapsedMs);
            m.put("outBytes", outBytes);
            m.put("inBytes", inBytes);
            m.put("formulaBySheet", formulaBySheet);
            m.put("warnings", warnings);
            return m;
        }
    }

    /** 清洗结果。{@code data} 只在内存版（{@link #clean(byte[])}）里有值。 */
    public static final class Result {
        public final byte[] data;
        public final Stats stats;

        Result(byte[] data, Stats stats) {
            this.data = data;
            this.stats = stats;
        }
    }

    /**
     * 流式清洗：从 {@code src} 读、往 {@code out} 写，全程不把整个文件读进内存。
     *
     * <p>用 {@link ZipFile} 随机读 + 未改部件 {@code addRawArchiveEntry}；
     * 仅工作表与少量元数据 XML 解压改写。多 sheet 时并行清洗到临时文件再打进包。</p>
     */
    /**
     * 清洗到磁盘文件（推荐路径：{@link ZipArchiveOutputStream} 必须用 {@link Path#toFile()}，
     * 与 {@link com.pva.bottleneck.BnZipXlsxFinisher} 一致，否则 {@code addRawArchiveEntry} 可能产出损坏 zip）。
     */
    public Result cleanToFile(Path src, Path outZip) throws IOException {
        if (src == null || !Files.isRegularFile(src)) {
            throw new IllegalArgumentException("源文件不存在");
        }
        if (outZip == null) {
            throw new IllegalArgumentException("输出路径不能为空");
        }
        Stats st = new Stats();
        long t0 = System.currentTimeMillis();
        doCleanFromZipFile(src, outZip, st);
        st.elapsedMs = System.currentTimeMillis() - t0;
        st.outBytes = Files.size(outZip);
        finishStats(st);
        return new Result(null, st);
    }

    public Result clean(Path src, OutputStream out) throws IOException {
        Path zipTmp = Files.createTempFile("dc-stream-out-", ".xlsx");
        try {
            Result r = cleanToFile(src, zipTmp);
            try (InputStream in = Files.newInputStream(zipTmp)) {
                copy(in, out);
            }
            return r;
        } finally {
            Files.deleteIfExists(zipTmp);
        }
    }

    /** 内存版（单元测试 / 小文件用）。 */
    public Result clean(byte[] xlsx) throws IOException {
        if (xlsx == null || xlsx.length == 0) {
            throw new IllegalArgumentException("文件是空的");
        }
        Path tmp = Files.createTempFile("dc-mem-in-", ".xlsx");
        try {
            Files.write(tmp, xlsx);
            ByteArrayOutputStream bos = new ByteArrayOutputStream(Math.max(8192, xlsx.length / 2));
            Result r = clean(tmp, bos);
            return new Result(bos.toByteArray(), r.stats);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private void finishStats(Stats st) {
        if (st.formulaCells > 0) {
            st.warnings.add("共 " + st.formulaCells + " 个公式格转为纯值");
        }
        if (st.blankedCells > 0) {
            st.warnings.add(st.blankedCells + " 个公式格没有缓存值（断链），已置空 —— 无法从文件里还原");
        }
        if (st.externalLinkParts > 0) {
            st.warnings.add("已丢弃 " + st.externalLinkParts + " 个外部链接部件（[17]主数据 之类）");
        }
        String summary = "数据清洗完成：公式格=" + st.formulaCells
                + " 转值=" + st.convertedCells
                + " 置空=" + st.blankedCells
                + " 外链=" + st.externalLinkParts
                + " 解压=" + (st.inBytes / 1024 / 1024) + "MB"
                + " 输出=" + (st.outBytes / 1024 / 1024) + "MB"
                + " 耗时=" + st.elapsedMs + "ms";
        if (st.blankedCells > 0) {
            log.warn(summary);
        } else {
            log.info(summary);
        }
    }

    // ============================================================ 主流程

    /** 顺序 {@link ZipInputStream} 重打 zip（工作表清洗已验证；未改部件会重新 DEFLATE）。 */
    private void doCleanZipStream(InputStream src, ZipOutputStream zout,
                                  Map<String, String> sheetNameByPath, Stats st) throws IOException {
        boolean sawCalcChain = false;
        CountingZipIn zin = new CountingZipIn(src, st);
        try {
            ZipEntry entry;
            while ((entry = zin.getNextEntry()) != null) {
                String name = entry.getName();
                if (CALC_CHAIN.equals(name)) {
                    sawCalcChain = true;
                    continue;
                }
                if (name.startsWith("xl/externalLinks/")) {
                    st.externalLinkParts++;
                    continue;
                }
                if (name.endsWith("/")) {
                    continue;
                }
                zout.putNextEntry(new ZipEntry(name));
                if (CONTENT_TYPES.equals(name)) {
                    writeText(zout, pruneContentTypes(readText(zin, 4 << 20)));
                } else if (WORKBOOK.equals(name)) {
                    writeText(zout, cleanWorkbook(readText(zin, 16 << 20)));
                } else if (WORKBOOK_RELS.equals(name)) {
                    writeText(zout, pruneWorkbookRels(readText(zin, 4 << 20)));
                } else if (name.startsWith("xl/worksheets/_rels/") && name.endsWith(".rels")) {
                    writeText(zout, pruneSheetRels(readText(zin, 4 << 20)));
                } else if (isWorksheet(name)) {
                    int[] acc = new int[]{0, 0, 0, 0, 0};
                    cleanWorksheet(zin, zout, sheetNameOf(sheetNameByPath, name), acc);
                    mergeSheetAcc(sheetNameOf(sheetNameByPath, name), acc, st);
                } else {
                    copy(zin, zout);
                }
                zout.closeEntry();
            }
        } finally {
            try {
                zout.finish();
                zout.flush();
            } catch (IOException ignore) {
                // already failing
            }
        }
        st.calcChainDropped = sawCalcChain;
        if (sawCalcChain) {
            st.warnings.add("已丢弃 calcChain.xml（公式已不存在，留着会被判为损坏）");
        }
    }

    /**
     * 清洗主流程：只替换必须改的部件，其余字节原样保留。
     *
     * <p>用 {@link DataCleanZipWriter} 而不是 commons-compress：后者会给条目写非法的
     * Zip64 扩展字段、给 ASCII 名字打 UTF-8 标志，Excel 打开就提示「文件已损坏」。</p>
     */
    private void doCleanFromZipFile(Path src, Path outZip, Stats st) throws IOException {
        Map<String, String> sheetNameByPath;
        boolean sawCalcChain = false;
        Set<String> skip = new LinkedHashSet<String>();
        Map<String, Path> replaced = new LinkedHashMap<String, Path>();
        List<Path> temps = new ArrayList<Path>();
        try {
            try (ZipFile zfPeek = new ZipFile(src.toFile())) {
                sheetNameByPath = readSheetNames(zfPeek);
                Enumeration<ZipArchiveEntry> en = zfPeek.getEntries();
                while (en.hasMoreElements()) {
                    ZipArchiveEntry e = en.nextElement();
                    if (e.getSize() > 0) {
                        st.inBytes += e.getSize();
                    }
                }
            }

            if (zipContains(src, CALC_CHAIN)) {
                sawCalcChain = true;
                skip.add(CALC_CHAIN);
            }

            // ① 元数据部件：只在真的改动了内容时才替换
            replaceIfChanged(src, replaced, temps, CONTENT_TYPES,
                    new XmlEditor() {
                        @Override
                        public String edit(String xml) {
                            return pruneContentTypes(xml);
                        }
                    });
            replaceIfChanged(src, replaced, temps, WORKBOOK,
                    new XmlEditor() {
                        @Override
                        public String edit(String xml) {
                            return cleanWorkbook(xml);
                        }
                    });
            replaceIfChanged(src, replaced, temps, WORKBOOK_RELS,
                    new XmlEditor() {
                        @Override
                        public String edit(String xml) {
                            return pruneWorkbookRels(xml);
                        }
                    });

            // ② 工作表：逐张清洗；没有公式的表不进 replaced → 压缩流原样保留
            try (ZipFile zf = new ZipFile(src.toFile())) {
                Map<String, Path> parallel = cleanWorksheetsParallel(src, sheetNameByPath, st);
                temps.addAll(parallel.values());
                Enumeration<ZipArchiveEntry> en = zf.getEntries();
                while (en.hasMoreElements()) {
                    ZipArchiveEntry entry = en.nextElement();
                    String name = entry.getName();
                    if (name.startsWith("xl/externalLinks/")) {
                        st.externalLinkParts++;
                        skip.add(name);
                        continue;
                    }
                    if (name.startsWith("xl/worksheets/_rels/") && name.endsWith(".rels")) {
                        replaceIfChanged(src, replaced, temps, name,
                                new XmlEditor() {
                                    @Override
                                    public String edit(String xml) {
                                        return pruneSheetRels(xml);
                                    }
                                });
                        continue;
                    }
                    if (!isWorksheet(name)) {
                        continue;
                    }
                    log.info("数据清洗工作表：{}（解压约 {}KB）", name,
                            entry.getSize() > 0 ? entry.getSize() / 1024 : 0);
                    Path cleaned = parallel.get(name);
                    if (cleaned != null) {
                        replaced.put(name, cleaned);
                        continue;
                    }
                    Path tmp = Files.createTempFile("dc-sheet-", ".xml");
                    temps.add(tmp);
                    int[] acc = new int[]{0, 0, 0, 0, 0};
                    try (OutputStream os = new BufferedOutputStream(
                            Files.newOutputStream(tmp), OUT_BUFFER)) {
                        cleanWorksheetFromZipEntry(zf, entry, os,
                                sheetNameOf(sheetNameByPath, name), acc);
                    }
                    mergeSheetAcc(sheetNameOf(sheetNameByPath, name), acc, st);
                    // 即使没有公式也要替换：r 坐标压缩对大表的体积/打开速度同样有效
                    replaced.put(name, tmp);
                }
            }

            DataCleanZipWriter.rewrite(src, outZip, replaced, skip);
        } finally {
            for (Path p : temps) {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignore) {
                    // 临时文件删不掉不阻塞主流程
                }
            }
        }
        st.calcChainDropped = sawCalcChain;
        if (sawCalcChain) {
            st.warnings.add("已丢弃 calcChain.xml（公式已不存在，留着会被判为损坏）");
        }
    }

    private interface XmlEditor {
        String edit(String xml);
    }

    /** 读一个小 XML 部件 → 编辑 → 只有内容真的变了才放进 replaced。 */
    private void replaceIfChanged(Path src, Map<String, Path> replaced, List<Path> temps,
                                  String name, XmlEditor editor) throws IOException {
        String original;
        try (ZipFile zf = new ZipFile(src.toFile())) {
            ZipArchiveEntry e = zf.getEntry(name);
            if (e == null) {
                return;
            }
            original = readText(zf.getInputStream(e), 32 << 20);
        }
        String edited = editor.edit(original);
        if (edited.equals(original)) {
            return;
        }
        Path tmp = Files.createTempFile("dc-part-", ".xml");
        temps.add(tmp);
        Files.write(tmp, edited.getBytes(StandardCharsets.UTF_8));
        replaced.put(name, tmp);
    }

    private static boolean zipContains(Path src, String name) throws IOException {
        try (ZipFile zf = new ZipFile(src.toFile())) {
            return zf.getEntry(name) != null;
        }
    }

    /** 多 sheet 并行清洗：每张表单独 ZipFile + 流式改写，产出临时解压 XML。 */
    private Map<String, Path> cleanWorksheetsParallel(Path src, Map<String, String> sheetNameByPath,
                                                      Stats st) throws IOException {
        List<String> names = listWorksheetNames(src);
        if (names.size() < PARALLEL_SHEETS_MIN) {
            return Collections.emptyMap();
        }
        long maxUncomp = maxWorksheetUncompressedBytes(src);
        long sumUncomp = sumWorksheetUncompressedBytes(src);
        if (maxUncomp > PARALLEL_MAX_SHEET_UNCOMP
                || names.size() > PARALLEL_MAX_SHEET_COUNT
                || sumUncomp > PARALLEL_MAX_TOTAL_SHEET_UNCOMP) {
            log.info("数据清洗：{} 张 sheet、最大解压约 {}MB、合计约 {}MB，改为顺序清洗",
                    names.size(), maxUncomp / 1024 / 1024, sumUncomp / 1024 / 1024);
            return Collections.emptyMap();
        }
        Map<String, Path> out = new ConcurrentHashMap<String, Path>();
        final Map<String, String> sheetNames = sheetNameByPath;
        try {
            names.parallelStream().forEach(name -> {
                Path tmp = null;
                try {
                    tmp = Files.createTempFile("dc-ws-", ".part");
                    int[] acc = new int[]{0, 0, 0, 0, 0};
                    try (ZipFile zf = new ZipFile(src.toFile())) {
                        ZipArchiveEntry entry = zf.getEntry(name);
                        if (entry == null) {
                            Files.deleteIfExists(tmp);
                            return;
                        }
                        try (OutputStream os = new BufferedOutputStream(
                                Files.newOutputStream(tmp), OUT_BUFFER)) {
                            cleanWorksheetFromZipEntry(zf, entry, os,
                                    sheetNameOf(sheetNames, name), acc);
                        }
                    }
                    mergeSheetAcc(sheetNameOf(sheetNames, name), acc, st);
                    // 没有公式也保留：r 坐标压缩需要重写全部工作表
                    out.put(name, tmp);
                } catch (IOException e) {
                    if (tmp != null) {
                        try {
                            Files.deleteIfExists(tmp);
                        } catch (IOException ignore) {
                            // ignore
                        }
                    }
                    throw new java.io.UncheckedIOException(e);
                }
            });
        } catch (java.io.UncheckedIOException e) {
            for (Path p : out.values()) {
                Files.deleteIfExists(p);
            }
            throw e.getCause();
        }
        return out;
    }

    private static long maxWorksheetUncompressedBytes(Path src) throws IOException {
        long max = 0L;
        try (ZipFile zf = new ZipFile(src.toFile())) {
            Enumeration<ZipArchiveEntry> en = zf.getEntries();
            while (en.hasMoreElements()) {
                ZipArchiveEntry e = en.nextElement();
                if (isWorksheet(e.getName())) {
                    long sz = e.getSize();
                    if (sz > max) {
                        max = sz;
                    }
                }
            }
        }
        return max;
    }

    private static long sumWorksheetUncompressedBytes(Path src) throws IOException {
        long sum = 0L;
        try (ZipFile zf = new ZipFile(src.toFile())) {
            Enumeration<ZipArchiveEntry> en = zf.getEntries();
            while (en.hasMoreElements()) {
                ZipArchiveEntry e = en.nextElement();
                if (isWorksheet(e.getName())) {
                    long sz = e.getSize();
                    if (sz > 0) {
                        sum += sz;
                    }
                }
            }
        }
        return sum;
    }

    private static List<String> listWorksheetNames(Path src) throws IOException {
        List<String> names = new ArrayList<String>();
        try (ZipFile zf = new ZipFile(src.toFile())) {
            Enumeration<ZipArchiveEntry> en = zf.getEntries();
            while (en.hasMoreElements()) {
                String n = en.nextElement().getName();
                if (isWorksheet(n)) {
                    names.add(n);
                }
            }
        }
        return names;
    }

    private void mergeSheetAcc(String sheetName, int[] acc, Stats st) {
        int formulas = acc[0];
        if (formulas <= 0) {
            return;
        }
        String key = sheetName == null || sheetName.isEmpty() ? "(未命名)" : sheetName;
        synchronized (st) {
            st.formulaCells += formulas;
            st.convertedCells += acc[1];
            st.blankedCells += acc[2];
            st.arrayFormulaCells += acc[3];
            st.sharedFormulaCells += acc[4];
            Integer prev = st.formulaBySheet.get(key);
            st.formulaBySheet.put(key, (prev == null ? 0 : prev.intValue()) + formulas);
            if (acc[2] > 0) {
                st.warnings.add("Sheet「" + key + "」有 " + acc[2] + " 个公式格没有缓存值，已置空");
            }
        }
    }

    /**
     * 先把 zip 条目完整解压到临时文件再 Scan。
     *
     * <p>边解压边写前瞻缓冲时，个别 JDK/zip 组合会在 ~15KB 处误报 EOF；
     * 先落盘再扫可保证与 {@code copy(in,out)} 一样读满整张 sheet。</p>
     */
    private void cleanWorksheetFromZipEntry(ZipFile zf, ZipArchiveEntry entry, OutputStream out,
                                           String sheetName, int[] acc) throws IOException {
        Path raw = Files.createTempFile("dc-sheet-raw-", ".part");
        try {
            try (InputStream in = zf.getInputStream(entry);
                 OutputStream os = new BufferedOutputStream(Files.newOutputStream(raw), OUT_BUFFER)) {
                copy(in, os);
            }
            long rawBytes = Files.size(raw);
            long expect = entry.getSize();
            if (expect > 0 && rawBytes < expect - 512) {
                throw new IOException("解压 worksheet 不完整：实际 " + rawBytes + " 字节，预期约 " + expect);
            }
            try (InputStream in = new BufferedInputStream(Files.newInputStream(raw), OUT_BUFFER)) {
                cleanWorksheet(in, out, sheetName, acc);
            }
        } finally {
            Files.deleteIfExists(raw);
        }
    }

    /**
     * 流式清洗一张工作表。
     *
     * <p>只重写 {@code <sheetData>} 里的 {@code <c>}，其余区域（列宽、合并、条件格式、
     * 视图、打印设置）字节原样输出。</p>
     */
    private void cleanWorksheet(InputStream in, OutputStream rawOut,
                               String sheetName, int[] acc) throws IOException {
        OutputStream out = rawOut instanceof BufferedOutputStream
                ? rawOut
                : new BufferedOutputStream(rawOut, OUT_BUFFER);
        Scan sc = new Scan(in);

        // 「PIC需求」引本簿光学投产汇总：公式保留，避免洗成纯值后断链
        if (preserveWorksheetFormulas(sheetName)) {
            passthroughSheetData(sc, out);
            out.flush();
            sc.drainTo(out);
            out.flush();
            return;
        }
        if (!sc.copyUntilSeq(out, TAG_SHEETDATA)) {
            // 没有 sheetData（异常/空表）：copyUntilSeq 已把内容全部写出
            out.flush();
            return;
        }
        // ② <sheetData 的属性 → '>'
        int tail = sc.copyThrough(out, '>');
        if (tail < 0) {
            // 开标签不完整：尽量把余下字节写出，避免 15KB 截断
            sc.drainTo(out);
            out.flush();
            return;
        }
        if (tail == 1) {
            sc.drainTo(out);
            out.flush();
            return;
        }
        // ③ 逐单元格改写，直到 </sheetData
        int[] colCtx = new int[1];    // 本行上一格的列号；0 = 行首（第一格也能按 A 列隐式省略 r）
        while (true) {
            if (!sc.copyUntilLt(out)) {
                // 前瞻缓冲误以为 EOF 时，仍要从底层流抽干余下数据
                sc.drainTo(out);
                break;
            }
            sc.skip(1);                 // 消费 '<'
            if (sc.at("/sheetData")) {
                writeText(out, "</sheetData");
                sc.skip(10);
                sc.copyThrough(out, '>');
                sc.drainTo(out);        // ④ 表尾整段透传
                break;
            }
            if (sc.at("row") && sc.isRowStart()) {
                // <row ...>：整段透传 + 重置列游标
                out.write('<');
                byte[] rowTag = sc.readUntil('>', MAX_OPEN_TAG);
                if (rowTag == null) {
                    throw new IOException("row 标签异常长，文件结构可能已损坏");
                }
                out.write(rowTag);
                colCtx[0] = 0;
                continue;
            }
            if (sc.at("/row")) {
                writeText(out, "</row");
                sc.skip(4);
                sc.copyThrough(out, '>');
                colCtx[0] = 0;
                continue;
            }
            if (sc.at("c") && sc.isCellStart()) {
                writeText(out, "<c");
                sc.skip(1);
                processCell(sc, out, acc, colCtx);
                continue;
            }
            // 其它标签：补回 '<'，内容留给下一轮批量拷贝
            out.write('<');
        }
        out.flush();
        sc.drainTo(out);
        out.flush();
    }

    /** 引用本工作簿「光学投产汇总」的 Sheet：清洗时保留公式。 */
    private static boolean preserveWorksheetFormulas(String sheetName) {
        return "PIC需求".equals(sheetName);
    }

    /**
     * 整格原样写出（保留公式）。必须用流式 {@link Scan#copyUntilSeq}，
     * 不能 {@link Scan#readUntilSeq} 整格缓冲——自闭合格、超长公式都会误判。
     */
    private void passthroughCell(Scan sc, OutputStream out) throws IOException {
        writeText(out, "<c");
        sc.skip(1);
        byte[] openBytes = sc.readUntil('>', MAX_OPEN_TAG);
        if (openBytes == null) {
            throw new IOException("PIC需求 单元格开标签异常长或损坏");
        }
        out.write(openBytes);
        if (openBytes.length >= 2 && openBytes[openBytes.length - 2] == '/') {
            return;
        }
        if (sc.atFormulaTag()) {
            byte[] fOpen = sc.readFormulaTagThroughClose();
            out.write(fOpen);
            boolean fSelfClose = fOpen.length >= 2 && fOpen[fOpen.length - 2] == '/';
            if (!fSelfClose && !sc.copyUntilSeq(out, F_END)) {
                throw new IOException("PIC需求 公式格异常长或结构损坏");
            }
        }
        if (!sc.copyUntilSeq(out, CELL_END)) {
            throw new IOException("PIC需求 单元格缺少正常结束 </c>");
        }
    }

    /** sheetData 内所有单元格原样透传（不删公式）。 */
    private void passthroughSheetData(Scan sc, OutputStream out) throws IOException {
        if (!sc.copyUntilSeq(out, TAG_SHEETDATA)) {
            return;
        }
        int tail = sc.copyThrough(out, '>');
        if (tail < 0) {
            sc.drainTo(out);
            return;
        }
        while (true) {
            if (!sc.copyUntilLt(out)) {
                sc.drainTo(out);
                break;
            }
            sc.skip(1);
            if (sc.at("/sheetData")) {
                writeText(out, "</sheetData");
                sc.skip(10);
                sc.copyThrough(out, '>');
                break;
            }
            if (sc.at("c") && sc.isCellStart()) {
                passthroughCell(sc, out);
                continue;
            }
            if (sc.at("row") && sc.isRowStart()) {
                out.write('<');
                byte[] rowTag = sc.readUntil('>', MAX_OPEN_TAG);
                if (rowTag == null) {
                    throw new IOException("row 标签异常");
                }
                out.write(rowTag);
                continue;
            }
            if (sc.at("/row")) {
                writeText(out, "</row");
                sc.skip(4);
                sc.copyThrough(out, '>');
                continue;
            }
            out.write('<');
        }
    }

    /**
     * 处理一个单元格（{@code "<c"} 已写出，sc 在其后）。
     *
     * <p>{@code colCtx[0]} 是本行上一格的列号（0 = 行首）。格子紧邻上一格右侧时，
     * 按 OOXML 规范省略 {@code r="…"} 坐标——大表里这能占掉 XML 的两成多。</p>
     */
    private void processCell(Scan sc, OutputStream out, int[] acc, int[] colCtx) throws IOException {
        byte[] openBytes = sc.readUntil('>', MAX_OPEN_TAG);
        if (openBytes == null) {
            throw new IOException("单元格标签异常长（超过 " + MAX_OPEN_TAG
                    + " 字节），文件结构可能已损坏，请用 Excel 打开另存后再试");
        }

        // ── r 坐标压缩：只有「列号 == 上一格 + 1」才安全可省；行首第一格按 A 列隐式 ──
        int rAt = findRAtr(openBytes);
        if (rAt >= 0) {
            int q = rAt + 4;
            while (q < openBytes.length && openBytes[q] != '"') {
                q++;
            }
            // r="B12"：只取前缀字母算列号，后面的数字是行号
            int col = 0;
            int p = rAt + 4;
            boolean ok = p < q;
            while (p < q) {
                int c = openBytes[p] & 0xFF;
                if (c >= 'a' && c <= 'z') {
                    c = c - 'a' + 'A';
                }
                if (c < 'A' || c > 'Z') {
                    break;
                }
                col = col * 26 + (c - 'A' + 1);
                p++;
            }
            if (p == rAt + 4) {
                ok = false;   // 引用里一个字母都没有：异常写法，不省略
            }
            if (ok && col == colCtx[0] + 1) {
                openBytes = spliceOut(openBytes, rAt, q);
            }
            if (ok) {
                colCtx[0] = col;
            }
        } else {
            // 源文件本来就没写 r：位置就是隐式位置（上一格右边一格）
            colCtx[0] = colCtx[0] + 1;
        }

        // 自闭合 <c .../>：空格子，原样写出（但仍要去掉指向已删公式的 cm/vm 元数据）
        if (openBytes.length >= 2 && openBytes[openBytes.length - 2] == '/') {
            if (openBytes.length > 6 && indexOfMetaAttr(openBytes)) {
                out.write(stripMetaAttrs(new String(openBytes, StandardCharsets.UTF_8))
                        .getBytes(StandardCharsets.UTF_8));
            } else {
                out.write(openBytes);
            }
            return;
        }

        // 值格、共享字符串文字：只看开头是不是 <f，确认不是公式后整格原样拷贝（指针不能提前吃掉 <v>）。
        if (!sc.atFormulaTag()) {
            if (openBytes.length > 6 && indexOfMetaAttr(openBytes)) {
                out.write(stripMetaAttrs(new String(openBytes, StandardCharsets.UTF_8))
                        .getBytes(StandardCharsets.UTF_8));
            } else {
                out.write(openBytes);
            }
            if (!sc.copyUntilSeq(out, CELL_END)) {
                throw new IOException("单元格没有正常结束（缺少 </c>），文件可能已损坏");
            }
            return;
        }

        // 公式正文直接丢掉，只留后面的缓存值。公式文本里的 </c> 不能拿来当格子结束。
        byte[] fOpen = sc.readFormulaTagThroughClose();
        boolean fSelfClose = fOpen.length >= 2 && fOpen[fOpen.length - 2] == '/';
        String fOpenText = new String(fOpen, StandardCharsets.UTF_8);
        if (!fSelfClose && !sc.copyUntilSeq(DISCARD, F_END)) {
            throw new IOException("公式格异常长（超过 " + MAX_CELL_BODY
                    + " 字节），文件可能已损坏，请用 Excel 打开另存后再试");
        }
        byte[] tailBytes = sc.readUntilSeq(CELL_END, MAX_CELL_BODY);
        if (tailBytes == null) {
            throw new IOException("公式格缺少结束 </c>");
        }
        String body = fOpenText + new String(tailBytes, StandardCharsets.UTF_8);
        acc[0]++;
        // 循环已写出 "<c"，此处只拼开标签余下属性（勿再带 "<c"）
        String openInner = new String(openBytes, StandardCharsets.UTF_8);
        if (openInner.endsWith(">")) {
            openInner = openInner.substring(0, openInner.length() - 1);
        }
        String openTag = "<c" + openInner + ">";
        if (body.contains("t=\"array\"") || body.contains("t='array'")) {
            acc[3]++;
        }
        if (body.contains("t=\"shared\"") || body.contains("t='shared'")) {
            acc[4]++;
        }
        String t = attr(openTag, "t");
        String attrs = META_ATTR.matcher(T_ATTR.matcher(openInner).replaceAll("")).replaceAll("");
        String v = cachedValue(body);

        if (v == null) {
            // 真断链：没有 <v> —— 删公式只留样式空格
            writeText(out, attrs + "/>");
            acc[2]++;
        } else if (v.isEmpty()) {
            // 有 <v> 但内容为空：合法空结果（"" 等）
            writeText(out, attrs + "/>");
        } else if ("str".equalsIgnoreCase(t)) {
            writeText(out, attrs
                    + " t=\"inlineStr\"><is><t xml:space=\"preserve\">"
                    + escapeXmlText(v) + "</t></is></c>");
            acc[1]++;
        } else if (t != null && !t.isEmpty()) {
            writeText(out, attrs + " t=\"" + t.toLowerCase(Locale.ROOT) + "\"><v>"
                    + escapeXmlText(v) + "</v></c>");
            acc[1]++;
        } else {
            writeText(out, attrs + "><v>" + escapeXmlText(v) + "</v></c>");
            acc[1]++;
        }
    }

    /** 在开标签字节里找 {@code  r="}（含前导空格）的位置；找不到返回 -1。 */
    private static int findRAtr(byte[] open) {
        for (int i = 0; i + 4 < open.length; i++) {
            if (open[i] == ' ' && open[i + 1] == 'r' && open[i + 2] == '=' && open[i + 3] == '"') {
                return i;
            }
        }
        return -1;
    }

    /** 删掉 {@code [from, to]}（含两端）这一段字节。 */
    private static byte[] spliceOut(byte[] src, int from, int to) {
        byte[] out = new byte[src.length - (to - from + 1)];
        System.arraycopy(src, 0, out, 0, from);
        System.arraycopy(src, to + 1, out, from, src.length - to - 1);
        return out;
    }

    /** 快判：这段开标签里是否含 {@code cm=} / {@code vm=}（避免每个值格都跑正则）。 */
    private static boolean indexOfMetaAttr(byte[] openBytes) {
        for (int i = 1; i + 3 < openBytes.length; i++) {
            byte b = openBytes[i];
            if (b != 'c' && b != 'v') {
                continue;
            }
            if (openBytes[i + 1] == 'm' && openBytes[i + 2] == '=') {
                int prev = openBytes[i - 1] & 0xFF;
                if (prev == ' ' || prev == '\t' || prev == '\n' || prev == '\r') {
                    return true;
                }
            }
        }
        return false;
    }

    private static String stripMetaAttrs(String openTag) {
        return META_ATTR.matcher(openTag).replaceAll("");
    }

    // ============================================================ 打包部件

    /**
     * 读公式格的 {@code <v>} 缓存值。
     *
     * @return {@code null} = 压根没有 {@code <v>}（真断链，无法还原）；
     *         空字符串 = 有 {@code <v>} 但内容为空（合法的空结果）
     */
    private static String cachedValue(String body) {
        int v = body.indexOf("<v");
        if (v < 0) {
            return null;
        }
        int nxt = v + 2 < body.length() ? body.charAt(v + 2) : '\u0000';
        if (nxt != '>' && nxt != '/' && !Character.isWhitespace(nxt)) {
            return null;   // 不是 <v> 元素（如 <vSomething>），保守跳过
        }
        int gt = body.indexOf('>', v);
        if (gt < 0) {
            return null;
        }
        if (body.charAt(gt - 1) == '/') {
            return "";     // <v/>
        }
        int end = body.indexOf("</v>", gt);
        if (end < 0) {
            return null;
        }
        return body.substring(gt + 1, end);
    }

    /** 清 workbook.xml：去外链引用 + 去失效/外部命名区域。 */
    private static String cleanWorkbook(String xml) {
        String noRefs = EXTERNAL_REFS_BLOCK.matcher(xml).replaceAll("");
        return dropDefinedNames(noRefs);
    }

    /**
     * 删掉指向外部的 / 已失效的 definedName。
     *
     * <p>判据：内容含 {@code #REF!}，或以 {@code [}（外链编号）、{@code '[}（外链文件名）开头。
     * 不能只看「含 {@code [}」—— 表结构化引用 {@code Table1[列]} 是合法的。</p>
     */
    private static String dropDefinedNames(String xml) {
        Matcher m = DEFINED_NAME.matcher(xml);
        StringBuffer sb = new StringBuffer();
        boolean changed = false;
        while (m.find()) {
            String tag = m.group();
            String inner = tag;
            int gt = tag.indexOf('>');
            int lt = tag.lastIndexOf("</");
            if (gt > 0 && lt > gt) {
                inner = tag.substring(gt + 1, lt);
            }
            String body = inner.trim();
            boolean bad = body.contains("#REF!")
                    || body.startsWith("[")
                    || body.contains("'[");
            if (bad) {
                m.appendReplacement(sb, "");
                changed = true;
            } else {
                m.appendReplacement(sb, Matcher.quoteReplacement(tag));
            }
        }
        m.appendTail(sb);
        return changed ? sb.toString() : xml;
    }

    private static String pruneWorkbookRels(String xml) {
        return dropRelationships(xml, new Predicate<String>() {
            @Override
            public boolean test(String tag) {
                String type = attr(tag, "Type");
                String target = attr(tag, "Target");
                String ty = type == null ? "" : type;
                String tg = target == null ? "" : target;
                return ty.endsWith("/externalLink") || ty.endsWith("/calcChain")
                        || tg.contains("externalLink") || tg.contains("calcChain");
            }
        });
    }

    private static String pruneSheetRels(String xml) {
        return dropRelationships(xml, new Predicate<String>() {
            @Override
            public boolean test(String tag) {
                String target = attr(tag, "Target");
                return target != null && target.contains("externalLink");
            }
        });
    }

    private static String dropRelationships(String xml, Predicate<String> drop) {
        Matcher m = RELATIONSHIP.matcher(xml);
        StringBuffer sb = new StringBuffer();
        boolean changed = false;
        while (m.find()) {
            String tag = m.group();
            if (drop.test(tag)) {
                m.appendReplacement(sb, "");
                changed = true;
            } else {
                m.appendReplacement(sb, Matcher.quoteReplacement(tag));
            }
        }
        m.appendTail(sb);
        return changed ? sb.toString() : xml;
    }

    private static String pruneContentTypes(String xml) {
        Matcher m = OVERRIDE.matcher(xml);
        StringBuffer sb = new StringBuffer();
        boolean changed = false;
        while (m.find()) {
            String tag = m.group();
            String part = attr(tag, "PartName");
            String p = part == null ? "" : part;
            if (p.endsWith("/calcChain.xml") || p.contains("/externalLinks/")) {
                m.appendReplacement(sb, "");
                changed = true;
            } else {
                m.appendReplacement(sb, Matcher.quoteReplacement(tag));
            }
        }
        m.appendTail(sb);
        return changed ? sb.toString() : xml;
    }

    // ============================================================ 工具

    private static boolean isWorksheet(String name) {
        return name != null && name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml");
    }

    private static String sheetNameOf(Map<String, String> map, String path) {
        return map == null ? null : map.get(path);
    }

    private Map<String, String> readSheetNamesFromZipStream(InputStream src) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        String wb = null;
        String rels = null;
        try (ZipInputStream zin = new ZipInputStream(src)) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                String name = e.getName();
                if (WORKBOOK.equals(name)) {
                    wb = readText(zin, 16 << 20);
                } else if (WORKBOOK_RELS.equals(name)) {
                    rels = readText(zin, 4 << 20);
                }
                if (wb != null && rels != null) {
                    break;
                }
            }
        } catch (Exception ex) {
            log.warn("读 sheet 名映射失败: {}", ex.getMessage());
            return out;
        }
        if (wb == null || rels == null) {
            return out;
        }
        return buildSheetNameMap(wb, rels);
    }

    /** 从 workbook + rels 建「xl/worksheets/sheetN.xml → 显示名」映射（用于统计）。 */
    private Map<String, String> readSheetNames(ZipFile zf) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        try {
            ZipArchiveEntry wbE = zf.getEntry(WORKBOOK);
            ZipArchiveEntry relsE = zf.getEntry(WORKBOOK_RELS);
            if (wbE == null || relsE == null) {
                return out;
            }
            String wb = readText(zf.getInputStream(wbE), 16 << 20);
            String rels = readText(zf.getInputStream(relsE), 4 << 20);
            return buildSheetNameMap(wb, rels);
        } catch (Exception ex) {
            log.warn("读 sheet 名映射失败（统计里只显示 sheetN.xml）: {}", ex.getMessage());
            return out;
        }
    }

    private static Map<String, String> buildSheetNameMap(String wb, String rels) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        Map<String, String> targetById = new LinkedHashMap<String, String>();
        Matcher rm = RELATIONSHIP.matcher(rels);
        while (rm.find()) {
            String tag = rm.group();
            String id = attr(tag, "Id");
            String target = attr(tag, "Target");
            if (id != null && target != null) {
                targetById.put(id, normalizeTarget(target));
            }
        }
        Matcher sm = SHEET_TAG.matcher(wb);
        while (sm.find()) {
            String tag = sm.group();
            String display = attr(tag, "name");
            String rid = attr(tag, "r:id");
            if (rid == null) {
                rid = attr(tag, "id");
            }
            String target = rid == null ? null : targetById.get(rid);
            if (display != null && target != null) {
                out.put(target, display);
            }
        }
        return out;
    }

    private static String escapeXmlText(String s) {
        if (s == null || s.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '&') {
                sb.append("&amp;");
            } else if (c == '<') {
                sb.append("&lt;");
            } else if (c == '>') {
                sb.append("&gt;");
            } else if (c == '\u0000') {
                continue;
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static String normalizeTarget(String target) {
        String s = target == null ? "" : target.trim();
        if (s.startsWith("/")) {
            return s.substring(1);
        }
        if (s.startsWith("xl/")) {
            return s;
        }
        return "xl/" + s;
    }

    /** 取标签属性，{@code r:id} 不会被 {@code id} 误命中。 */
    private static String attr(String tag, String name) {
        if (tag == null || name == null) {
            return null;
        }
        Pattern p = ATTR_PATTERNS.get(name);
        if (p == null) {
            p = Pattern.compile("(?i)(?<![\\w:.\\-])" + Pattern.quote(name)
                    + "\\s*=\\s*(\"([^\"]*)\"|'([^']*)')");
            ATTR_PATTERNS.putIfAbsent(name, p);
        }
        Matcher m = p.matcher(tag);
        if (m.find()) {
            return m.group(2) != null ? m.group(2) : m.group(3);
        }
        return null;
    }

    /** 读一个小 zip 部件为字符串（只用于 workbook / rels / content-types）。 */
    private static String readText(InputStream in, int maxBytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(1 << 14);
        byte[] buf = new byte[8192];
        int total = 0;
        int n;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > maxBytes) {
                throw new IOException("XML 部件超过预期大小（" + maxBytes + " 字节），可能是异常文件");
            }
            out.write(buf, 0, n);
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }

    private static void writeText(OutputStream out, String s) throws IOException {
        out.write(s.getBytes(StandardCharsets.UTF_8));
    }

    /** 流式拷贝（zip 条目之间用）。 */
    private static void copy(InputStream in, OutputStream out) throws IOException {
        byte[] buf = new byte[OUT_BUFFER];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
    }

    private static final class CountingZipIn extends ZipInputStream {
        private final Stats st;

        CountingZipIn(InputStream in, Stats st) {
            super(in);
            this.st = st;
        }

        @Override
        public int read(byte[] b, int off, int len) throws IOException {
            int n = super.read(b, off, len);
            if (n > 0) {
                st.inBytes += n;
            }
            return n;
        }

        @Override
        public int read() throws IOException {
            int b = super.read();
            if (b >= 0) {
                st.inBytes++;
            }
            return b;
        }
    }

    /** 统计写出字节数（用于报告产物大小）。 */
    private static final class CountOut extends OutputStream {
        private final OutputStream target;
        long count;

        CountOut(OutputStream target) {
            this.target = target;
        }

        @Override
        public void write(int b) throws IOException {
            target.write(b);
            count++;
        }

        @Override
        public void write(byte[] b, int off, int len) throws IOException {
            target.write(b, off, len);
            count += len;
        }

        @Override
        public void flush() throws IOException {
            target.flush();
        }
    }

    /**
     * 固定缓冲的流式扫描器（1MB）。所有「先看一眼」都靠它做前瞻，不消费。
     */
    private static final class Scan {
        private static final int CAP = 1 << 20;

        private final InputStream in;
        private final byte[] buf = new byte[CAP];
        private int pos;
        private int end;

        Scan(InputStream in) {
            this.in = in;
        }

        /** 保证至少 n 字节可用；不够则压缩 + 续读。 */
        private boolean fill(int n) throws IOException {
            if (end - pos >= n) {
                return true;
            }
            if (pos > 0) {
                System.arraycopy(buf, pos, buf, 0, end - pos);
                end -= pos;
                pos = 0;
            }
            while (end < n) {
                int r = in.read(buf, end, buf.length - end);
                if (r <= 0) {
                    return false;
                }
                end += r;
            }
            return true;
        }

        /** 压缩后至少再读进 1 字节；返回 false 表示流结束。 */
        private boolean fillMore() throws IOException {
            if (pos > 0) {
                System.arraycopy(buf, pos, buf, 0, end - pos);
                end -= pos;
                pos = 0;
            }
            if (end >= buf.length) {
                return true;    // 缓冲已满（marker 比 1MB 还难找，交由调用方处理）
            }
            int r = in.read(buf, end, buf.length - end);
            if (r <= 0) {
                return false;
            }
            end += r;
            return true;
        }

        int read() throws IOException {
            if (!fill(1)) {
                return -1;
            }
            return buf[pos++] & 0xFF;
        }

        /** 接下来的字节是否正好是 {@code s}（不消费）。 */
        boolean at(String s) throws IOException {
            int n = s.length();
            if (!fill(n)) {
                return false;
            }
            for (int i = 0; i < n; i++) {
                if (buf[pos + i] != (byte) s.charAt(i)) {
                    return false;
                }
            }
            return true;
        }

        /**
         * {@code <c} 之后必须是空白 / {@code >} / {@code /}，否则是 {@code <cols>} 之类。
         *
         * <p>⚠️ 调用时扫描位置仍停在 {@code 'c'} 上（{@code at()} 不消费），
         * 所以要检查的是<b>下一个</b>字节。</p>
         */
        boolean isCellStart() throws IOException {
            if (!fill(2)) {
                return false;
            }
            int c = buf[pos + 1] & 0xFF;
            return c == ' ' || c == '>' || c == '/' || c == '\t' || c == '\n' || c == '\r';
        }

        /**
         * {@code <row} 之后必须是空白 / {@code >}，防止匹配到别的标签。
         */
        boolean isRowStart() throws IOException {
            if (!fill(4)) {
                return false;
            }
            int c = buf[pos + 3] & 0xFF;
            return c == ' ' || c == '>' || c == '\t' || c == '\n' || c == '\r';
        }

        /**
         * 开标签之后（跳过空白）是否紧跟 {@code <f}。是则把位置停在 {@code <f} 上；否则位置不动。
         */
        boolean atFormulaTag() throws IOException {
            if (!fill(6)) {
                return false;
            }
            int i = pos;
            int limit = Math.min(end - 3, pos + 32);
            while (i <= limit) {
                int c = buf[i] & 0xFF;
                if (c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                    i++;
                    continue;
                }
                if (c == '<' && (buf[i + 1] & 0xFF) == 'f') {
                    int n = buf[i + 2] & 0xFF;
                    if (n == ' ' || n == '>' || n == '/' || n == '\t' || n == '\n' || n == '\r') {
                        pos = i;
                        return true;
                    }
                }
                return false;
            }
            return false;
        }

        /** 读 {@code <f…>} 开标签直到属性区的 {@code >}（公式体里的 {@code >} 不算）。 */
        byte[] readFormulaTagThroughClose() throws IOException {
            if (!at("<f")) {
                throw new IOException("公式格结构异常（缺少 <f）");
            }
            byte[] out = new byte[64];
            int size = 0;
            boolean inQuote = false;
            int quote = -1;
            while (true) {
                int b = read();
                if (b < 0) {
                    throw new IOException("公式 <f> 标签未完成");
                }
                if (size == out.length) {
                    out = java.util.Arrays.copyOf(out, Math.min(MAX_OPEN_TAG, out.length * 2));
                }
                out[size++] = (byte) b;
                if (!inQuote && b == '>') {
                    return java.util.Arrays.copyOf(out, size);
                }
                if (b == '"' || b == '\'') {
                    if (!inQuote) {
                        inQuote = true;
                        quote = b;
                    } else if (b == quote) {
                        inQuote = false;
                        quote = -1;
                    }
                }
            }
        }

        void skip(int n) throws IOException {
            int left = n;
            while (left > 0) {
                if (!fill(1)) {
                    return;
                }
                int step = Math.min(left, end - pos);
                pos += step;
                left -= step;
            }
        }

        /** 逐块写出直到 '>'（含）。返回 -1=到末尾；1=自闭合；0=普通。 */
        int copyThrough(OutputStream out, char stop) throws IOException {
            byte stopB = (byte) stop;
            int prev = -1;
            while (true) {
                if (pos >= end && !fill(1)) {
                    return -1;
                }
                int i = pos;
                while (i < end && buf[i] != stopB) {
                    i++;
                }
                if (i > pos) {
                    out.write(buf, pos, i - pos);
                    pos = i;
                }
                if (i < end) {
                    int before = (i > 0) ? (buf[i - 1] & 0xFF) : prev;
                    if (i > pos) {
                        out.write(buf, pos, i - pos);
                        pos = i;
                    }
                    out.write(buf[pos++]);
                    return before == '/' ? 1 : 0;
                }
            }
        }

        /** 批量写出直到遇到 '<'（不消费它）。返回 false = 到末尾。 */
        boolean copyUntilLt(OutputStream out) throws IOException {
            while (true) {
                if (pos >= end && !fill(1)) {
                    return false;
                }
                int i = pos;
                while (i < end && buf[i] != '<') {
                    i++;
                }
                if (i > pos) {
                    out.write(buf, pos, i - pos);
                    pos = i;
                }
                if (i < end) {
                    return true;
                }
            }
        }

        /**
         * 批量写出直到遇到字节序列（含）。全程不做单字节写、不建中间数组。
         *
         * <p>缓冲满仍未匹配时，先把「确定不可能是 marker 起点」的部分写掉、
         * 尾部留 {@code mlen-1} 字节，从而支持任意长的单元格。</p>
         *
         * @return false = 到末尾都没遇到 marker（剩余内容已写出）
         */
        boolean copyUntilSeq(OutputStream out, byte[] mb) throws IOException {
            int mlen = mb.length;
            while (true) {
                if (pos >= end && !fill(1)) {
                    return false;
                }
                int found = -1;
                int limit = end - mlen;
                for (int k = pos; k <= limit; k++) {
                    if (buf[k] != mb[0]) {
                        continue;
                    }
                    boolean hit = true;
                    for (int j = 1; j < mlen; j++) {
                        if (buf[k + j] != mb[j]) {
                            hit = false;
                            break;
                        }
                    }
                    if (hit) {
                        found = k;
                        break;
                    }
                }
                if (found >= 0) {
                    out.write(buf, pos, found + mlen - pos);
                    pos = found + mlen;
                    return true;
                }
                int keep = mlen - 1;
                int flushEnd = end - keep;
                if (flushEnd > pos) {
                    out.write(buf, pos, flushEnd - pos);
                    pos = flushEnd;
                }
                if (!fillMore()) {
                    // 末尾了：剩下的直接写出
                    if (end > pos) {
                        out.write(buf, pos, end - pos);
                        pos = end;
                    }
                    return false;
                }
            }
        }

        /** 读一个 '>' 结尾的标签（含 '>'）；超过 max 返回 null。 */
        byte[] readUntil(char stop, int max) throws IOException {
            byte[] out = new byte[128];
            int size = 0;
            while (true) {
                int b = read();
                if (b < 0) {
                    return size == 0 ? null : java.util.Arrays.copyOf(out, size);
                }
                if (size == out.length) {
                    if (out.length >= max) {
                        return null;
                    }
                    out = java.util.Arrays.copyOf(out, Math.min(max, out.length * 2));
                }
                out[size++] = (byte) b;
                if (b == stop) {
                    return java.util.Arrays.copyOf(out, size);
                }
            }
        }

        /**
         * 读到字节序列（含）并返回；超过 max 或到末尾返回 null。
         *
         * <p>只在「确认是公式格」时用，数量远少于值格，允许累积。</p>
         */
        byte[] readUntilSeq(byte[] mb, int max) throws IOException {
            int mlen = mb.length;
            byte[] out = new byte[512];
            int size = 0;
            while (true) {
                int b = read();
                if (b < 0) {
                    return null;
                }
                if (size == out.length) {
                    if (out.length >= max) {
                        return null;
                    }
                    out = java.util.Arrays.copyOf(out, Math.min(max, out.length * 2));
                }
                out[size++] = (byte) b;
                if (size >= mlen && (byte) b == mb[mlen - 1]) {
                    boolean hit = true;
                    int off = size - mlen;
                    for (int j = 0; j < mlen; j++) {
                        if (out[off + j] != mb[j]) {
                            hit = false;
                            break;
                        }
                    }
                    if (hit) {
                        return java.util.Arrays.copyOf(out, size);
                    }
                }
            }
        }

        /** 把剩余全部内容批量写出（用于表尾）。 */
        void drainTo(OutputStream out) throws IOException {
            while (true) {
                if (end > pos) {
                    out.write(buf, pos, end - pos);
                    pos = end;
                }
                end = 0;
                pos = 0;
                int r = in.read(buf, 0, buf.length);
                if (r <= 0) {
                    return;
                }
                end = r;
            }
        }
    }
}
