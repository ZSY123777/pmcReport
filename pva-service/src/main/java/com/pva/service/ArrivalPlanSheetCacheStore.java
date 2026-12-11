package com.pva.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * 到料计划 Sheet JSON 的磁盘缓存。
 *
 * <p>为什么必须有这一层：一份 8.8MB 的到料计划 Excel 声明了 16302 列，
 * POI 打开时要把 1400 万个 cell 元素全部解析一遍，单次约 12 秒。
 * 这个代价无法靠遍历优化消除，所以把结果落盘，第二次打开直接读文件（毫秒级）。</p>
 *
 * <p>缓存位置：{@code data/arrival-plan-archive/cache/{存档id}/{sheet名}.json}。
 * 上传时可以在后台预热，用户第一次点开就已经是热的。</p>
 */
@Slf4j
@Service
public class ArrivalPlanSheetCacheStore {

    private static final String CACHE_DIR = "cache";

    @Value("${pva.arrival-plan-archive.directory:./data/arrival-plan-archive}")
    private String directory;

    @Lazy
    @Autowired(required = false)
    private ArrivalPlanOwnerViewService ownerViewService;

    private Path baseDir() {
        return Paths.get(directory).toAbsolutePath().normalize().resolve(CACHE_DIR);
    }

    /** 安全化 sheet 名做文件名（去掉路径分隔符等）。 */
    private static String safeName(String sheetName) {
        String s = sheetName == null ? "" : sheetName.trim();
        s = s.replace("\\", "_").replace("/", "_").replace(":", "_")
                .replace("*", "_").replace("?", "_").replace("\"", "_")
                .replace("<", "_").replace(">", "_").replace("|", "_");
        if (s.isEmpty()) {
            s = "sheet";
        }
        // 防止过长文件名
        return s.length() > 80 ? s.substring(0, 80) : s;
    }

    private Path fileOf(String archiveId, String sheetName, int maxRows) {
        String suffix = maxRows > 0 ? ("__r" + maxRows) : "";
        return baseDir().resolve(archiveId).resolve(safeName(sheetName) + suffix + ".json");
    }

    /** 读缓存；没有返回 null。 */
    public String get(String archiveId, String sheetName, int maxRows) {
        Path f = fileOf(archiveId, sheetName, maxRows);
        if (!Files.isRegularFile(f)) {
            return null;
        }
        try {
            return new String(Files.readAllBytes(f), StandardCharsets.UTF_8);
        } catch (IOException e) {
            log.warn("读到料计划缓存失败 id={} sheet={}: {}", archiveId, sheetName, e.getMessage());
            return null;
        }
    }

    /** 写缓存（原子替换，避免并发读到半截文件）。 */
    public void put(String archiveId, String sheetName, int maxRows, String json) throws IOException {
        Path f = fileOf(archiveId, sheetName, maxRows);
        Files.createDirectories(f.getParent());
        Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
        Files.write(tmp, json.getBytes(StandardCharsets.UTF_8));
        Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    /**
     * 保存后清掉可重建的 JSON/HTML，保留 {@code ooview__} 个人/汇总 xlsx。
     * 总表行已经变了，但别人的个人视图文件还要留着，不能整目录删掉。
     */
    public void dropVolatileCacheKeepOwnerViews(String archiveId) {
        Path dir = baseDir().resolve(archiveId);
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (java.util.stream.Stream<Path> list = Files.list(dir)) {
            list.filter(Files::isRegularFile).forEach(p -> {
                String name = p.getFileName().toString();
                if (name.startsWith("ooview__")) {
                    return;
                }
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignore) {
                    // 清理失败不影响主流程
                }
            });
        } catch (IOException e) {
            log.warn("清理到料计划派生缓存失败 id={}: {}", archiveId, e.getMessage());
        }
    }

    /** 删掉某份存档的全部缓存（存档被删时调用）。 */
    public void dropArchive(String archiveId) {
        Path dir = baseDir().resolve(archiveId);
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (java.util.stream.Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(java.util.Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignore) {
                    // 清理失败不影响主流程
                }
            });
        } catch (IOException e) {
            log.warn("清理到料计划缓存失败 id={}: {}", archiveId, e.getMessage());
        }
        // 注意：这里刻意<b>不删</b> versions/ 里的版本备份。
        // 缓存（ooview*/json/html）是可再生的，随便删；
        // 但版本备份是「写坏了能回退」的唯一凭据，必须留着。
        // 存档真正被删除时，由控制器调 dropVersionsOnArchiveDelete() 清，
        // 那才是明确「这份存档不要了」的场景。
    }

    /**
     * 删除某份存档的全部版本备份。
     *
     * <p>只在「用户明确删除这份存档」时调用 —— 不能混在 dropArchive 里，
     * 因为保存流程也会调 dropArchive，那样会顺手把回退能力清掉。</p>
     */
    public void dropVersionsOnArchiveDelete(String archiveId) {
        Path verDir = archiveDir().resolve("versions");
        if (!Files.isDirectory(verDir)) {
            return;
        }
        try (java.util.stream.Stream<Path> s = Files.list(verDir)) {
            s.filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().startsWith(archiveId + "__"))
                    .forEach(p -> {
                        try {
                            Files.deleteIfExists(p);
                        } catch (IOException ignore) {
                            // 清理失败不影响主流程
                        }
                    });
        } catch (IOException e) {
            log.warn("清理版本备份失败 id={}: {}", archiveId, e.getMessage());
        }
    }

    /** 读缓存的 HTML。 */
    public String getHtml(String archiveId, String sheetName, String viewerKey) {
        Path f = htmlFile(archiveId, sheetName, viewerKey);
        if (!Files.isRegularFile(f)) {
            return null;
        }
        try {
            return new String(Files.readAllBytes(f), StandardCharsets.UTF_8);
        } catch (IOException e) {
            log.warn("读 HTML 缓存失败 id={} sheet={}: {}", archiveId, sheetName, e.getMessage());
            return null;
        }
    }

    // ── ONLYOFFICE 个人视图 xlsx 缓存 ─────────────────────────
    // 8.8MB 的工作簿每次现算要 20~60 秒，DS 早就超时断连了。
    // 这里把「按人生成好的 xlsx」直接落盘，第二次打开是毫秒级。

    /** 个人视图 xlsx 缓存文件。viewerKey = 采购名（"_all" 表示全量）。 */
    private Path ownerViewFile(String archiveId, String viewerKey) {
        String safeViewer = safeName(viewerKey == null || viewerKey.isEmpty() ? "_all" : viewerKey);
        return baseDir().resolve(archiveId).resolve("ooview__" + safeViewer + ".xlsx");
    }

    private Path ownerViewMetaFile(String archiveId, String viewerKey) {
        return ownerViewFile(archiveId, viewerKey).resolveSibling(
                ownerViewFile(archiveId, viewerKey).getFileName() + ".meta");
    }

    private Path ownerExportFile(String archiveId, String viewerKey) {
        String safeViewer = safeName(viewerKey == null || viewerKey.isEmpty() ? "_all" : viewerKey);
        return baseDir().resolve(archiveId).resolve("ooexport__" + safeViewer + ".xlsx");
    }

    private Path ownerExportMetaFile(String archiveId, String viewerKey) {
        return ownerExportFile(archiveId, viewerKey).resolveSibling(
                ownerExportFile(archiveId, viewerKey).getFileName() + ".meta");
    }

    private static long readMetaMillis(Path meta) {
        if (!Files.isRegularFile(meta)) {
            return -1L;
        }
        try {
            String s = new String(Files.readAllBytes(meta), StandardCharsets.UTF_8).trim();
            int nl = s.indexOf('\n');
            if (nl > 0) {
                s = s.substring(0, nl).trim();
            }
            return Long.parseLong(s);
        } catch (Exception e) {
            return -1L;
        }
    }

    private static int readMetaFormat(Path meta) {
        try {
            String s = new String(Files.readAllBytes(meta), StandardCharsets.UTF_8);
            int nl = s.indexOf('\n');
            if (nl < 0) {
                return 1;
            }
            return Integer.parseInt(s.substring(nl + 1).trim());
        } catch (Exception e) {
            return 1;
        }
    }

    /** 个人缓存文件的修改时间，放进 ONLYOFFICE document.key，缓存换新后编辑器才会重新下载。 */
    public long ownerViewModifiedMs(String archiveId, String viewerKey) {
        Path f = ownerViewFile(archiveId, viewerKey);
        try {
            if (!Files.isRegularFile(f)) {
                return 0L;
            }
            return Files.getLastModifiedTime(f).toMillis();
        } catch (IOException e) {
            return 0L;
        }
    }

    private static void writeMetaMillis(Path meta, long masterMtime) throws IOException {
        Files.createDirectories(meta.getParent());
        Path tmp = meta.resolveSibling(meta.getFileName() + ".tmp");
        Files.write(tmp, (masterMtime + "\n7").getBytes(StandardCharsets.UTF_8));
        Files.move(tmp, meta, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    /**
     * 个人视图缓存是否与当前总表同源。
     */
    public boolean isOwnerViewFresh(String archiveId, String viewerKey, long masterMtime) {
        return masterMtime > 0
                && readMetaMillis(ownerViewMetaFile(archiveId, viewerKey)) == masterMtime
                && readMetaFormat(ownerViewMetaFile(archiveId, viewerKey)) >= 7
                && Files.isRegularFile(ownerViewFile(archiveId, viewerKey));
    }

    public boolean isOwnerExportFresh(String archiveId, String viewerKey, long masterMtime) {
        return masterMtime > 0
                && readMetaMillis(ownerExportMetaFile(archiveId, viewerKey)) == masterMtime
                && Files.isRegularFile(ownerExportFile(archiveId, viewerKey));
    }

    /** 读「按人预生成」的 xlsx；没有返回 null。 */
    public byte[] getOwnerView(String archiveId, String viewerKey) {
        Path f = ownerViewFile(archiveId, viewerKey);
        if (!Files.isRegularFile(f)) {
            return null;
        }
        try {
            return Files.readAllBytes(f);
        } catch (IOException e) {
            log.warn("读个人视图缓存失败 id={} viewer={}: {}", archiveId, viewerKey, e.getMessage());
            return null;
        }
    }

    public byte[] getOwnerExport(String archiveId, String viewerKey) {
        Path f = ownerExportFile(archiveId, viewerKey);
        if (!Files.isRegularFile(f)) {
            return null;
        }
        try {
            return Files.readAllBytes(f);
        } catch (IOException e) {
            log.warn("读导出视图缓存失败 id={} viewer={}: {}", archiveId, viewerKey, e.getMessage());
            return null;
        }
    }

    /** 写「按人预生成」的 xlsx（原子替换）。 */
    public void putOwnerView(String archiveId, String viewerKey, byte[] data) throws IOException {
        putOwnerView(archiveId, viewerKey, data, 0L);
    }

    public void putOwnerView(String archiveId, String viewerKey, byte[] data,
                             long masterMtime) throws IOException {
        Path f = ownerViewFile(archiveId, viewerKey);
        Files.createDirectories(f.getParent());
        Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
        Files.write(tmp, data);
        Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        if (masterMtime > 0) {
            writeMetaMillis(ownerViewMetaFile(archiveId, viewerKey), masterMtime);
        }
    }

    public void stampOwnerMeta(String archiveId, String viewerKey, long masterMtime)
            throws IOException {
        if (masterMtime <= 0 || !Files.isRegularFile(ownerViewFile(archiveId, viewerKey))) {
            return;
        }
        writeMetaMillis(ownerViewMetaFile(archiveId, viewerKey), masterMtime);
    }

    /**
     * 只改其他人缓存上的总表时间，不重写他们的 xlsx。
     * 某人保存只动总表里自己的行，别人的个人表内容不用重做，但时间要跟上，否则下次打开会被当成过期。
     */
    public void stampOtherOwnerMetas(String archiveId, long masterMtime, String exceptViewerKey)
            throws IOException {
        if (masterMtime <= 0) {
            return;
        }
        for (String who : listOwnerViews(archiveId)) {
            if ("_all".equals(who) || who.equals(exceptViewerKey)) {
                continue;
            }
            stampOwnerMeta(archiveId, who, masterMtime);
        }
    }

    public void putOwnerExport(String archiveId, String viewerKey, byte[] data,
                              long masterMtime) throws IOException {
        Path f = ownerExportFile(archiveId, viewerKey);
        Files.createDirectories(f.getParent());
        Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
        Files.write(tmp, data);
        Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        if (masterMtime > 0) {
            writeMetaMillis(ownerExportMetaFile(archiveId, viewerKey), masterMtime);
        }
    }

    /** 该存档下已预生成个人视图的采购名列表（用于预热进度显示）。 */
    public List<String> listOwnerViews(String archiveId) {
        Path dir = baseDir().resolve(archiveId);
        if (!Files.isDirectory(dir)) {
            return new ArrayList<String>();
        }
        try (java.util.stream.Stream<Path> s = Files.list(dir)) {
            return s.map(p -> p.getFileName().toString())
                    .filter(n -> n.startsWith("ooview__") && n.endsWith(".xlsx"))
                    .map(n -> n.substring("ooview__".length(), n.length() - ".xlsx".length()))
                    .collect(java.util.stream.Collectors.toList());
        } catch (IOException e) {
            return new ArrayList<String>();
        }
    }

    /** 写缓存的 HTML。 */
    public void putHtml(String archiveId, String sheetName, String viewerKey, String html)
            throws IOException {
        Path f = htmlFile(archiveId, sheetName, viewerKey);
        Files.createDirectories(f.getParent());
        Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
        Files.write(tmp, html.getBytes(StandardCharsets.UTF_8));
        Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    private Path htmlFile(String archiveId, String sheetName, String viewerKey) {
        String safeViewer = safeName(viewerKey == null || viewerKey.isEmpty() ? "_all" : viewerKey);
        return baseDir().resolve(archiveId).resolve(safeName(sheetName) + "__" + safeViewer + ".html");
    }

    /** 该存档已缓存的 sheet 名（用于预热判断）。 */
    public boolean has(String archiveId, String sheetName) {
        return Files.isRegularFile(fileOf(archiveId, sheetName, 0));
    }

    /**
     * 读某个历史备份的内容（用于「回退到这一版」）。
     *
     * <p>安全性：文件名来自前端，必须防路径穿越（{@code ../../etc/passwd}）
     * 和跨存档读取（别的 id 的备份）。这里双重校验：
     * 只允许纯文件名（不含分隔符），且必须以 {@code <archiveId>__} 开头。</p>
     *
     * @return 备份文件字节；不存在或不合法返回 null
     */
    public byte[] readVersion(String archiveId, String fileName) {
        if (archiveId == null || archiveId.isEmpty()
                || fileName == null || fileName.trim().isEmpty()) {
            return null;
        }
        String name = fileName.trim();
        // 1) 必须是纯文件名：不含路径分隔符、不含 ..
        if (name.contains("/") || name.contains("\\") || name.contains("..")) {
            log.warn("拒绝可疑的版本文件名 id={} name={}", archiveId, name);
            return null;
        }
        // 2) 必须属于这个存档
        if (!name.startsWith(archiveId + "__") || !name.endsWith(".xlsx")) {
            log.warn("版本文件与存档不匹配 id={} name={}", archiveId, name);
            return null;
        }
        Path verDir = archiveDir().resolve("versions");
        Path f = verDir.resolve(name).normalize();
        // 3) 归一化后必须仍在 versions 目录内
        if (!f.startsWith(verDir.normalize())) {
            log.warn("版本文件路径越界 id={} name={}", archiveId, name);
            return null;
        }
        if (!Files.isRegularFile(f)) {
            return null;
        }
        try {
            return Files.readAllBytes(f);
        } catch (IOException e) {
            log.warn("读版本备份失败 {}: {}", name, e.getMessage());
            return null;
        }
    }

    /**
     * 用新字节覆盖原 xlsx，并把旧文件另存为版本备份。
     *
     * <p><b>必须保留可回退能力</b>：插入行/合并逻辑一旦有 bug 把表写坏，
     * 没有旧版就等于数据丢失。所以保存前先把旧文件完整拷到 versions/。</p>
     *
     * <p>磁盘控制靠 {@code keep-versions}：只保留最近 N 份，超出的删掉
     * （默认 20 份 ≈ 150MB，足够回退到很久以前，又不会无限增长）。</p>
     *
     * @return 备份文件名（失败返回空串，不影响保存本身）
     */
    public String replaceArchive(String archiveId, byte[] newBytes) throws IOException {
        Path dir = archiveDir();
        Path target = dir.resolve(archiveId + ".xlsx");
        if (!Files.isRegularFile(target)) {
            throw new FileNotFoundException("存档文件已丢失，请重新上传");
        }

        // 1) 先把旧文件备份下来 —— 这一步是「能回退」的保证，绝不可省
        String backupName = "";
        try {
            Path verDir = dir.resolve("versions");
            Files.createDirectories(verDir);
            String stamp = java.time.LocalDateTime.now()
                    .format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
            // 同一秒内多次保存会撞名，加序号兜底
            Path backup = verDir.resolve(archiveId + "__" + stamp + ".xlsx");
            int seq = 1;
            while (Files.isRegularFile(backup)) {
                backup = verDir.resolve(archiveId + "__" + stamp + "-" + seq + ".xlsx");
                seq++;
            }
            Files.copy(target, backup, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            backupName = backup.getFileName().toString();
        } catch (Exception e) {
            // 备份失败就不要覆盖主文件 —— 宁可保存失败，也不能丢掉可回退的旧版本
            throw new IOException("备份旧版本失败，为避免无法回退已取消保存：" + e.getMessage(), e);
        }

        // 2) 原子替换原文件（先写 tmp 再 rename，避免写一半断电损坏）
        Path tmp = dir.resolve(archiveId + ".xlsx.tmp");
        Files.write(tmp, newBytes);
        Files.move(tmp, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);

        // 3) 清掉 JSON/HTML 这类派生缓存。个人视图 xlsx 留下：
        //    别人的个人表这份保存用不到，下一位排队的人还要拿它做基线。
        //    本次要更新的本人视图和汇总视图由保存流程随后覆盖。
        dropVolatileCacheKeepOwnerViews(archiveId);
        if (ownerViewService != null) {
            ownerViewService.invalidateArchive(archiveId);
        }

        // 4) 只保留最近 N 份备份，控制磁盘占用
        int pruned = pruneVersions(archiveId);

        log.info("存档已更新 id={} 新大小={}KB 备份={} 清理旧版={}份（保留上限={}）",
                archiveId, newBytes.length / 1024, backupName, pruned, keepVersions);
        return backupName;
    }

    /**
     * 每个存档保留的版本备份份数。
     *
     * <p>默认 20 份：单份 7~9MB，20 份约 150~180MB/存档，
     * 足够回退到很多次编辑之前；超出后删最旧的，不会无限增长。</p>
     */
    @Value("${pva.arrival-plan-archive.keep-versions:20}")
    private int keepVersions;

    /**
     * 实际生效的保留份数。
     *
     * <p>兜底为至少 1 份：即使配置写成 0 或注入失败（单元测试、配置缺失时
     * int 默认是 0），也绝不能把刚做的备份删掉 —— 那等于「保存一次就丢回退能力」。
     * 这个下限是数据安全底线，不交给配置决定。</p>
     */
    private int effectiveKeepVersions() {
        return Math.max(1, keepVersions);
    }

    /**
     * 清理旧版本备份，只保留最近 {@link #keepVersions} 份。
     *
     * @return 实际删除的份数
     */
    private int pruneVersions(String archiveId) {
        Path verDir = archiveDir().resolve("versions");
        if (!Files.isDirectory(verDir)) {
            return 0;
        }
        try {
            java.util.List<Path> mine = new java.util.ArrayList<Path>();
            try (java.util.stream.Stream<Path> s = Files.list(verDir)) {
                s.filter(Files::isRegularFile)
                        .filter(p -> p.getFileName().toString().startsWith(archiveId + "__"))
                        .forEach(mine::add);
            }
            if (mine.size() <= effectiveKeepVersions()) {
                return 0;
            }
            // 文件名里的时间戳是 yyyyMMdd-HHmmss（定长），字典序 == 时间序
            mine.sort(java.util.Comparator.comparing(p -> p.getFileName().toString()));
            int remove = mine.size() - effectiveKeepVersions();
            int deleted = 0;
            for (int i = 0; i < remove; i++) {
                Path p = mine.get(i);
                try {
                    Files.deleteIfExists(p);
                    deleted++;
                } catch (Exception e) {
                    log.warn("删除历史版本失败 {}: {}", p.getFileName(), e.getMessage());
                }
            }
            if (deleted > 0) {
                log.info("已释放历史版本备份 id={} 删除={}份", archiveId, deleted);
            }
            return deleted;
        } catch (Exception e) {
            log.warn("清理版本备份失败 id={}: {}", archiveId, e.getMessage());
            return 0;
        }
    }

    /** 该存档的版本备份列表（新的在前）。 */
    public List<String> listVersions(String archiveId) {
        Path verDir = archiveDir().resolve("versions");
        if (!Files.isDirectory(verDir)) {
            return new ArrayList<String>();
        }
        try (java.util.stream.Stream<Path> s = Files.list(verDir)) {
            return s.filter(p -> p.getFileName().toString().startsWith(archiveId + "__"))
                    .map(p -> p.getFileName().toString())
                    .sorted(java.util.Comparator.reverseOrder())
                    .collect(java.util.stream.Collectors.toList());
        } catch (IOException e) {
            return new ArrayList<String>();
        }
    }

    /** 存档目录（不含 cache 子目录）。 */
    private Path archiveDir() {
        return Paths.get(directory).toAbsolutePath().normalize();
    }

    /** 读「按人过滤」的缓存；viewerKey 用 "_all" 表示全量。 */
    public String getFiltered(String archiveId, String sheetName, int maxRows, String viewerKey) {
        Path f = fileOfViewer(archiveId, sheetName, maxRows, viewerKey);
        if (!Files.isRegularFile(f)) {
            return null;
        }
        try {
            return new String(Files.readAllBytes(f), StandardCharsets.UTF_8);
        } catch (IOException e) {
            log.warn("读过滤缓存失败 id={} sheet={} viewer={}: {}",
                    archiveId, sheetName, viewerKey, e.getMessage());
            return null;
        }
    }

    /** 写「按人过滤」的缓存。 */
    public void putFiltered(String archiveId, String sheetName, int maxRows,
                            String viewerKey, String json) throws IOException {
        Path f = fileOfViewer(archiveId, sheetName, maxRows, viewerKey);
        Files.createDirectories(f.getParent());
        Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
        Files.write(tmp, json.getBytes(StandardCharsets.UTF_8));
        Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    private Path fileOfViewer(String archiveId, String sheetName, int maxRows, String viewerKey) {
        String safeViewer = safeName(viewerKey == null ? "_all" : viewerKey);
        String suffix = maxRows > 0 ? ("__r" + maxRows) : "";
        return baseDir().resolve(archiveId).resolve(safeName(sheetName) + "__" + safeViewer + suffix + ".json");
    }
}