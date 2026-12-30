package com.pva.controller;

import com.pva.common.Result;
import com.pva.config.PvaAuthInterceptor;
import com.pva.service.ArrivalPlanArchiveFilter;
import com.pva.service.ArrivalPlanKitRateService;
import com.pva.service.ArrivalPlanArchiveStore;
import com.pva.service.ArrivalPlanCellWriter;
import com.pva.service.ArrivalPlanSheetCacheStore;
import com.pva.service.ArrivalPlanSheetHtmlRenderer;
import com.pva.service.ArrivalPlanSheetJsonBuilder;
import com.pva.service.ArrivalPlanSheetPermissionStore;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 到料计划 · 上传存档与按采购分发。
 *
 * <p>和旧的飞书在线表方案的区别：**不新建飞书表格**，所以表链接/表 ID 永远不变，
 * 也不需要每次给应用重新授权。每次上传的 xlsx 原样存到服务器，
 * 用户打开时后端按 C 列（采购）把不属于他的行隐藏后再下发，样式、公式、合并全保留。</p>
 */
@Slf4j
@RestController
@RequestMapping("/arrival-plan-archive")
public class ArrivalPlanArchiveController {

    @Autowired
    private ArrivalPlanArchiveStore store;

    @Autowired
    private ArrivalPlanSheetPermissionStore permissionStore;

    @Autowired
    private ArrivalPlanSheetCacheStore sheetCache;

    @Autowired
    private ArrivalPlanCellWriter cellWriter;

    @Autowired
    private com.pva.service.ArrivalPlanImportService importService;

    @Autowired
    private com.pva.service.ArrivalPlanEditorPrepService prepService;

    @Autowired
    private com.pva.service.ArrivalPlanFastViewService fastViewService;

    @Autowired
    private com.pva.service.ArrivalPlanOwnerViewService ownerViewService;

    @Autowired
    private com.pva.service.ArrivalPlanSheetOutlineMetaService outlineMetaService;

    @Autowired
    private com.pva.service.ArrivalPlanSubmitLogStore submitLogStore;

    @Autowired
    private com.pva.service.ArrivalPlanSessionBaseStore sessionBaseStore;

    @Autowired
    private com.pva.service.ArrivalPlanKitRateService kitRateService;

    @Autowired
    private com.pva.service.ArrivalPlanMcOverlayStore mcOverlayStore;

    @Autowired
    private com.pva.service.ArrivalPlanMcMergeService mcMergeService;

    /**
     * 行/列大纲层级（ONLYOFFICE 自带 +/- 在 7.5 上对 Excel 分组常点不动，前端用 API 折叠）。
     */
    @GetMapping("/{id}/outline-meta")
    public Result<Map<String, Object>> outlineMeta(@PathVariable("id") String id,
                                                  HttpServletRequest request) {
        String actor = username(request);
        Map<String, Object> entry = store.findRaw(id);
        if (entry == null) {
            return Result.error("存档不存在或已被删除");
        }
        if (!ArrivalPlanArchiveStore.canView(entry, actor, isAdmin(actor))) {
            return Result.error("这份到料计划没有释放给你");
        }
        try {
            boolean seeAll = isAdmin(actor) || canManage(entry, actor);
            byte[] data = ownerViewService.openFromCache(id, actor, seeAll);
            if (data == null) {
                return Result.error("个人表还在后台生成，请稍后再试");
            }
            Map<String, com.pva.service.ArrivalPlanSheetOutlineMetaService.SheetOutline> sheets =
                    outlineMetaService.parseAll(data);
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            Map<String, Object> sheetMap = new LinkedHashMap<String, Object>();
            for (Map.Entry<String, com.pva.service.ArrivalPlanSheetOutlineMetaService.SheetOutline> e
                    : sheets.entrySet()) {
                com.pva.service.ArrivalPlanSheetOutlineMetaService.SheetOutline so = e.getValue();
                Map<String, Object> one = new LinkedHashMap<String, Object>();
                one.put("maxColLevel", so.maxColLevel);
                one.put("maxRowLevel", so.maxRowLevel);
                one.put("summaryRight", so.summaryRight);
                one.put("summaryBelow", so.summaryBelow);
                one.put("colLevel", so.colLevel);
                one.put("rowLevel", so.rowLevel);
                sheetMap.put(e.getKey(), one);
            }
            out.put("sheets", sheetMap);
            return Result.success(out);
        } catch (IOException e) {
            log.warn("读取大纲失败 id={}: {}", id, e.getMessage());
            return Result.error("读取大纲失败：" + e.getMessage());
        }
    }

    /**
     * 保存编辑：只写改过的单元格，样式/合并原样保留，原文件被覆盖（并留版本备份）。
     *
     * <p>请求体：{@code { sheet: "Sheet名", edits: [{row, col, value}], rowMap: [...] }}</p>
     * <p>{@code row} 是 Luckysheet 行下标；{@code rowMap} 是过滤视图的行号映射，
     * 全量视图可省略（行号恒等）。</p>
     */
    @PostMapping("/{id}/save")
    @SuppressWarnings("unchecked")
    public Result<Map<String, Object>> saveCells(@PathVariable("id") String id,
                                                 @RequestBody Map<String, Object> body,
                                                 HttpServletRequest request) {
        String actor = username(request);
        Map<String, Object> entry = store.findRaw(id);
        if (entry == null) {
            return Result.error("存档不存在或已被删除");
        }
        boolean seeAll = isAdmin(actor) || canManage(entry, actor);
        String sheetName = body == null ? "" : String.valueOf(body.get("sheet") == null
                ? "" : body.get("sheet")).trim();
        if (sheetName.isEmpty()) {
            return Result.error("缺少 Sheet 名");
        }
        Object rawEdits = body.get("edits");
        if (!(rawEdits instanceof List) || ((List<?>) rawEdits).isEmpty()) {
            return Result.error("没有要保存的修改");
        }
        List<ArrivalPlanCellWriter.Edit> edits = new ArrayList<ArrivalPlanCellWriter.Edit>();
        for (Object o : (List<?>) rawEdits) {
            if (!(o instanceof Map)) {
                continue;
            }
            Map<String, Object> m = (Map<String, Object>) o;
            ArrivalPlanCellWriter.Edit e = new ArrivalPlanCellWriter.Edit();
            e.row = toInt(m.get("row"), -1);
            e.col = toInt(m.get("col"), -1);
            Object v = m.get("value");
            e.value = v == null ? "" : String.valueOf(v);
            edits.add(e);
        }
        List<Integer> rowMap = null;
        Object rawMap = body.get("rowMap");
        if (rawMap instanceof List) {
            rowMap = new ArrayList<Integer>();
            for (Object o : (List<?>) rawMap) {
                rowMap.add(toInt(o, 0));
            }
            if (rowMap.isEmpty()) {
                rowMap = null;
            }
        }
        try {
            byte[] data = store.read(id).getData();
            ArrivalPlanCellWriter.SaveResult sr = cellWriter.apply(
                    data, sheetName, edits, rowMap, seeAll ? null : actor);
            if (sr.written <= 0) {
                Map<String, Object> out = new LinkedHashMap<String, Object>();
                out.put("written", 0);
                out.put("skipped", sr.skipped);
                return Result.error("没有任何修改被写入。"
                        + (sr.skipped.isEmpty() ? "" : "原因：" + String.join("；", sr.skipped)));
            }
            String backup = sheetCache.replaceArchive(id, sr.bytes);
            log.info("到料计划保存成功 actor={} id={} sheet={} 写入={} 备份={}",
                    actor, id, sheetName, sr.written, backup);
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("written", sr.written);
            out.put("skipped", sr.skipped);
            out.put("backup", backup);
            return Result.success("已保存 " + sr.written + " 个单元格（原文件已更新）", out);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("到料计划保存失败 id={} sheet={}: {}", id, sheetName, e.getMessage());
            return Result.error("保存失败：" + e.getMessage());
        }
    }

    /**
     * 线下改（第 1 步）：导出**只含本人行**的 xlsx 给采购。
     *
     * <p>与在线 ONLYOFFICE 打开的是<b>同一份</b>采购分发视图（{@code ooview__}：
     * 「RD瓶颈（汇总)」+ 仅本人行），页面上看到的和导出的文件一致。</p>
     *
     * @param sheet 只要某个 Sheet；不传则导出全部
     */
    @GetMapping("/{id}/export")
    public void exportForOffline(@PathVariable("id") String id,
                                 @RequestParam(value = "sheet", required = false) String sheet,
                                 HttpServletRequest request,
                                 HttpServletResponse response) {
        String actor = username(request);
        Map<String, Object> entry = store.findRaw(id);
        if (entry == null) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "存档不存在或已被删除");
            return;
        }
        if (!ArrivalPlanArchiveStore.canView(entry, actor, isAdmin(actor))) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN, "这份到料计划没有释放给你");
            return;
        }
        boolean seeAll = isAdmin(actor) || canManage(entry, actor);
        try {
            long exportT0 = System.currentTimeMillis();
            boolean cacheHit = false;
            byte[] out;
            if (StringUtils.hasText(sheet)) {
                byte[] raw = store.read(id).getData();
                out = prepService.exportForOffline(raw, actor, seeAll, sheet);
            } else {
                out = ownerViewService.openFromCache(id, actor, seeAll);
                cacheHit = out != null;
                if (out == null) {
                    writeError(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                            "个人表还在后台生成，请稍后再导出");
                    return;
                }
            }
            Object named = entry.get("fileName");
            String base = named == null ? "" : String.valueOf(named).trim();
            if (base.isEmpty()) {
                base = "到料计划.xlsx";
            }
            if (!seeAll) {
                base = withOwnerSuffix(base, actor);
            }
            String encoded = URLEncoder.encode(base, StandardCharsets.UTF_8).replace("+", "%20");
            response.setStatus(HttpServletResponse.SC_OK);
            response.setContentType(
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setHeader("Content-Disposition",
                    "attachment; filename=\"export.xlsx\"; filename*=UTF-8''" + encoded);
            response.setHeader("Cache-Control", "private, no-store");
            response.setHeader("X-Aps-Export-Cache", cacheHit ? "hit" : "miss");
            response.setContentLength(out.length);
            response.getOutputStream().write(out);
            log.info("到料计划线下导出完成 id={} actor={} seeAll={} cache={} genMs={} size={}KB",
                    id, actor, seeAll, cacheHit ? "hit" : "miss",
                    System.currentTimeMillis() - exportT0, out.length / 1024);
        } catch (Exception e) {
            log.warn("到料计划线下导出失败 id={} actor={}: {}", id, actor, e.getMessage());
            writeError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "导出失败：" + e.getMessage());
        }
    }

    /**
     * 线下改（第 2 步）：把采购改好的 xlsx 合并回总表。
     *
     * <p>只采纳「采购列 = 本人」的行；新增行插到他自己那组里，后面行自动下移。
     * 写回复用 {@link ArrivalPlanCellWriter} 的校验规则，越权改动会被跳过。</p>
     */
    /**
     * 线下改（第 2 步）：把改好的 xlsx 合并回总表。
     *
     * <p>只采纳「采购列 = 本人」的行。**是否允许新增行按角色区分**：</p>
     * <ul>
     *   <li><b>管理员 / 上传人</b>：允许新增到料行（他们维护整份权威数据）；</li>
     *   <li><b>采购</b>：只允许改已有行。上传文件里多出来的行会被忽略并明确提示，
     *       避免「填了却没保存」的困惑。</li>
     * </ul>
     */
    @PostMapping("/{id}/import")
    public Result<Map<String, Object>> importFromOffline(@PathVariable("id") String id,
                                                         @RequestParam("file") MultipartFile file,
                                                         HttpServletRequest request) {
        String actor = username(request);
        Map<String, Object> entry = store.findRaw(id);
        if (entry == null) {
            return Result.error("存档不存在或已被删除");
        }
        if (!ArrivalPlanArchiveStore.canView(entry, actor, isAdmin(actor))) {
            return Result.error("这份到料计划没有释放给你");
        }
        if (file == null || file.isEmpty()) {
            return Result.error("请选择要导入的 xlsx 文件");
        }
        ArrivalPlanArchiveFilter.requireExcelName(file.getOriginalFilename());
        // 管理员/上传人维护整份数据，允许新增行；采购只能改已有行
        boolean allowInsertRows = isAdmin(actor) || canManage(entry, actor);
        try {
            byte[] uploaded = file.getBytes();
            ArrivalPlanArchiveFilter.requireZip(uploaded);
            java.util.concurrent.locks.ReentrantLock queue = store.writeLock(id);
            queue.lock();
            try {
            String mcTag = request.getParameter("mc");
            if (isMcImport(mcTag, actor)) {
                Integer pasteRow = parsePasteRow(request.getParameter("pasteRow"));
                Map<String, Object> detail = mcMergeService.importPastedWorkbook(
                        id, ArrivalPlanArchiveFilter.plainName(actor), uploaded, pasteRow);
                int rows = detail.get("appendedRows") instanceof Number
                        ? ((Number) detail.get("appendedRows")).intValue() : 0;
                ownerViewService.refreshAfterMcSave(id, ArrivalPlanArchiveFilter.plainName(actor));
                List<Map<String, Object>> changes = new ArrayList<Map<String, Object>>();
                Map<String, Object> hit = new LinkedHashMap<String, Object>();
                hit.put("message", "Excel 导入 " + rows + " 行（含公式）");
                changes.add(hit);
                submitLogStore.append(id, actor, "mc-import", "merged", rows, rows, "", changes);
                log.info("MC Excel 导入 id={} actor={} 追加行={}", id, actor, rows);
                Map<String, Object> out = new LinkedHashMap<String, Object>();
                out.put("insertedRows", rows);
                out.put("appendedRows", rows);
                out.put("mcImport", true);
                return Result.success("已导入 " + rows + " 行（公式已按 Excel 规则平移）", out);
            }
            byte[] master = store.read(id).getData();
            // 有效总表 = 基表 + MC 增量；采购视图/导出都基于它，行号对齐必须用它
            byte[] effective = mcMergeService.mergedOrRaw(id, master);
            String summarySheet = ArrivalPlanArchiveFilter.pickSummarySheetFromEntry(entry);
            com.pva.service.ArrivalPlanImportService.ImportResult ir;
            byte[] next;
            if (!allowInsertRows) {
                long tProbe = System.currentTimeMillis();
                byte[] baseline = com.pva.service.ArrivalPlanProcurementRowGuard
                        .ownerBaseline(sheetCache, id, actor, effective);
                byte[] masterCompact = ownerViewService.compactionForMerge(id, effective);
                java.util.List<java.util.Map<String, Object>> blocked =
                        importService.probeProcurementNewRows(
                                baseline, masterCompact, uploaded, actor, summarySheet);
                if (!blocked.isEmpty()) {
                    throw new com.pva.service.ArrivalPlanRowCountChangedException(blocked);
                }
                log.info("导入新增行快检 id={} actor={} sheet={} 通过 耗时={}ms",
                        id, actor, summarySheet, System.currentTimeMillis() - tProbe);
                master = masterCompact;
                ir = importService.merge(master, uploaded, actor, false, summarySheet);
                // 采购改动只写回总表基表区，MC 行不固化
                next = mcMergeService.applyCellChangesToMaster(id, master, effective, ir.bytes);
            } else {
                ir = importService.merge(effective, uploaded, actor, true);
                next = ir.bytes;
                // 管理员导入 = 固化：MC 增量已并入新总表
                mcMergeService.foldIntoMaster(id);
            }
            if (ir.changedCells <= 0 && ir.insertedRows <= 0) {
                String why = ir.skipped.isEmpty()
                        ? "请确认导入的是「导出」下载的那份文件。"
                        : "原因：" + String.join("；", ir.skipped);
                return Result.error("没有检测到属于你的修改。" + why);
            }
            // 合并结果写回总表，并留版本备份
            String backup = sheetCache.replaceArchive(id, next);
            ownerViewService.refreshAfterSaveNow(id, actor, allowInsertRows);
            submitLogStore.append(id, actor, "import", allowInsertRows ? "all" : "merged",
                    ir.changedCells, ir.insertedRows, backup, ir.cellChanges);
            log.info("到料计划线下导入成功 id={} actor={} 允许插行={} 改动={} 新增行={} 备份={}",
                    id, actor, allowInsertRows, ir.changedCells, ir.insertedRows, backup);
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("changedCells", ir.changedCells);
            out.put("insertedRows", ir.insertedRows);
            out.put("changedBySheet", ir.changedBySheet);
            out.put("skipped", ir.skipped);
            out.put("blockedInserts", ir.blockedInserts);
            out.put("blockedModelEdits", ir.blockedModelEdits);
            out.put("backup", backup);
            out.put("allowInsertRows", allowInsertRows);
            String msg = "已保存 " + ir.changedCells + " 个单元格"
                    + (ir.insertedRows > 0 ? "，新增 " + ir.insertedRows + " 行" : "");
            return Result.success(msg + "（总表已更新）", out);
            } finally {
                queue.unlock();
            }
        } catch (com.pva.service.ArrivalPlanRowCountChangedException e) {
            // 行数变动（采购新增行）→ 整次保存取消，把明细回给前端弹窗
            log.warn("到料计划导入被拒（行数变动） id={} actor={}: {}", id, actor, e.getMessage());
            Map<String, Object> extra = e.toPayload();
            return new Result<Map<String, Object>>(500, e.getMessage(), extra);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("到料计划线下导入失败 id={} actor={}: {}", id, actor, e.getMessage());
            return Result.error("导入失败：" + e.getMessage());
        }
    }

    /** 版本备份列表（用于「改错了回退」）。 */
    @GetMapping("/{id}/versions")
    public Result<List<String>> versions(@PathVariable("id") String id,
                                         HttpServletRequest request) {
        Map<String, Object> entry = store.findRaw(id);
        if (entry == null) {
            return Result.error("存档不存在或已被删除");
        }
        if (!canManage(entry, username(request))) {
            return Result.error("只有上传人或管理员可以查看版本");
        }
        return Result.success(sheetCache.listVersions(id));
    }

    /**
     * 提交记录：谁在何时改了哪一行哪一格。
     * 汇总页展开文件时读取；仅上传人/管理员可看。
     */
    @GetMapping("/{id}/submit-logs")
    public Result<List<Map<String, Object>>> submitLogs(@PathVariable("id") String id,
                                                        HttpServletRequest request) {
        Map<String, Object> entry = store.findRaw(id);
        if (entry == null) {
            return Result.error("存档不存在或已被删除");
        }
        if (!canManage(entry, username(request))) {
            return Result.error("只有上传人或管理员可以查看提交记录");
        }
        return Result.success(submitLogStore.list(id));
    }

    /**
     * 总表版本号。采购保存后汇总页、管理员保存后个人页，都靠它发现「该刷新了」。
     */
    @GetMapping("/{id}/revision")
    public Result<Map<String, Object>> revision(@PathVariable("id") String id,
                                                @RequestParam(value = "personal", required = false) String personal,
                                                @RequestParam(value = "mc", required = false) String mc,
                                                HttpServletRequest request) {
        String actor = username(request);
        Map<String, Object> entry = store.findRaw(id);
        if (entry == null) {
            return Result.error("存档不存在或已被删除");
        }
        if (!ArrivalPlanArchiveStore.canView(entry, actor, isAdmin(actor))) {
            return Result.error("这份到料计划没有释放给你");
        }
        try {
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("id", id);
            out.put("mcMerged", mcOverlayStore.maxMtime(id));
            Object size = entry.get("size");
            out.put("size", size == null ? 0 : size);
            if (mc != null && ("1".equals(mc.trim()) || "true".equalsIgnoreCase(mc.trim()))) {
                // MC 页：版本 = 基表 与 本人 MC 视图 的最新修改时间；视图可现场生成，不阻塞
                String me = ArrivalPlanArchiveFilter.plainName(actor);
                long base = store.masterLastModifiedMs(id);
                long view = mcMergeService.viewMtime(id, me);
                out.put("mtime", Math.max(base, view));
                out.put("viewsReady", true);
                out.put("syncing", false);
                return Result.success(out);
            }
            boolean seeAll = seeAllForMyView(actor, entry, personal);
            boolean viewsReady = ownerViewService.isViewReady(id, actor, seeAll);
            // 采购/汇总页监听的是「合并视图版本」：MC 保存只改增量文件，
            // 总表 mtime 不变，必须把增量 mtime 也带出去，打开中的页面才会刷新。
            out.put("mtime", mcMergeService.effectiveMtime(id));
            out.put("viewsReady", viewsReady);
            out.put("syncing", !viewsReady);
            return Result.success(out);
        } catch (Exception e) {
            return Result.error("读取总表版本失败：" + e.getMessage());
        }
    }

    /**
     * 生成齐套率：按项目维度、按周，木桶取最短，写进总表新 sheet「齐套率」。
     */
    @PostMapping("/{id}/kit-rate")
    public Result<Map<String, Object>> kitRate(@PathVariable("id") String id,
                                               HttpServletRequest request) {
        String actor = username(request);
        Map<String, Object> entry = store.findRaw(id);
        if (entry == null) {
            return Result.error("存档不存在或已被删除");
        }
        if (!canManage(entry, actor)) {
            return Result.error("只有上传人或管理员可以生成齐套率");
        }
        java.util.concurrent.locks.ReentrantLock queue = store.writeLock(id);
        queue.lock();
        try {
            byte[] before = store.read(id).getData();
            ArrivalPlanKitRateService.KitResult kr = kitRateService.build(id);
            String backup = sheetCache.replaceArchive(id, kr.bytes);
            ownerViewService.refreshAfterSaveNow(id, actor, true);
            try {
                submitLogStore.append(id, actor, "kitRate", "kitRate", kr.projects, 0, backup,
                        java.util.Collections.singletonList(new LinkedHashMap<String, Object>() { {
                            put("sheet", ArrivalPlanKitRateService.SHEET_NAME);
                            put("message", "生成齐套率 sheet（" + kr.projects + " 个项目 × "
                                    + kr.weeks.size() + " 周）");
                        } }));
            } catch (Exception ignore) {
                // 记录失败不影响生成
            }
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("projects", kr.projects);
            out.put("weeks", kr.weeks.size());
            out.put("backup", backup);
            return Result.success("齐套率已生成：新 sheet「" + ArrivalPlanKitRateService.SHEET_NAME
                    + "」（" + kr.projects + " 个项目 × " + kr.weeks.size() + " 周）", out);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("生成齐套率失败 id={}: {}", id, e.getMessage(), e);
            return Result.error("生成齐套率失败：" + e.getMessage());
        } finally {
            queue.unlock();
        }
    }

    /**
     * 用某个历史备份覆盖回主文件（改错了回退）。
     *
     * <p><b>这是「能回退」真正生效的地方。</b>光有 versions/ 备份文件不够 ——
     * 如果没有恢复入口，备份等于摆设，写坏了还是救不回来。</p>
     *
     * <p>行为：把 {@code fileName} 指定的备份内容覆盖到主文件，
     * 缓存随之失效重建。当前版本也会先备份一份，所以「回退」本身也能再回退。</p>
     *
     * @param fileName 备份文件名，来自 {@link #versions} 接口的返回列表
     */
    @PostMapping("/{id}/restore")
    public Result<Map<String, Object>> restoreVersion(@PathVariable("id") String id,
                                                      @RequestBody Map<String, Object> body,
                                                      HttpServletRequest request) {
        String actor = username(request);
        Map<String, Object> entry = store.findRaw(id);
        if (entry == null) {
            return Result.error("存档不存在或已被删除");
        }
        if (!canManage(entry, actor)) {
            return Result.error("只有上传人或管理员可以回退版本");
        }
        String fileName = body == null ? "" : String.valueOf(
                body.get("fileName") == null ? "" : body.get("fileName")).trim();
        if (fileName.isEmpty()) {
            return Result.error("请指定要回退的版本文件");
        }
        try {
            byte[] restored = sheetCache.readVersion(id, fileName);
            if (restored == null || restored.length == 0) {
                return Result.error("找不到这个版本备份：" + fileName);
            }
            // 复用 replaceArchive：它会先把「当前版本」备份下来（所以回退也能再回退），
            // 再覆盖主文件、清缓存、按上限裁剪旧备份。
            byte[] before = store.read(id).getData();
            String newBackup = sheetCache.replaceArchive(id, restored);
            ownerViewService.refreshAfterSaveNow(id, actor, true);
            try {
                submitLogStore.append(id, actor, "restore", "restore",
                        0, 0, newBackup,
                        com.pva.service.ArrivalPlanWorkbookDiff.diff(before, restored));
            } catch (Exception ignore) {
                // 记录失败不影响回退
            }
            log.warn("到料计划回退版本 id={} actor={} 用备份={} 当前版已存为={}",
                    id, actor, fileName, newBackup);
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("restoredFrom", fileName);
            out.put("currentSavedAs", newBackup);
            return Result.success("已回退到 " + fileName + "（当前版本已另存为 "
                    + newBackup + "，可再次回退）", out);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("到料计划回退失败 id={} file={}: {}", id, fileName, e.getMessage());
            return Result.error("回退失败：" + e.getMessage());
        }
    }

    private static int toInt(Object o, int def) {
        if (o instanceof Number) {
            return ((Number) o).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(o).trim());
        } catch (Exception e) {
            return def;
        }
    }

    /**
     * 预热线程池：上传后在后台把每个 sheet 解析成 JSON 落盘。
     * 单线程即可，避免多个大文件同时解析把 CPU 打满。
     */
    private final java.util.concurrent.ExecutorService warmupPool =
            java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "aps-sheet-warmup");
                t.setDaemon(true);
                return t;
            });

    /**
     * 预热：把「每个采购的个人视图 xlsx」提前生成好并落盘。
     *
     * <p>8.8MB 的到料计划现算一次要几十秒，采购打开时 DS 早就超时断连了。
     * 上传后（或手动点预热）在后台跑一遍，之后每个人打开就是读文件，毫秒级。</p>
     */
    /**
     * 采购打开页时预热「本人」导出/在线视图（后台生成，不阻塞）。
     */
    @GetMapping("/{id}/my-view-ready")
    public Result<Map<String, Object>> myViewReady(@PathVariable("id") String id,
                                                   @RequestParam(value = "personal", required = false) String personal,
                                                   HttpServletRequest request) {
        String actor = username(request);
        Map<String, Object> entry = store.findRaw(id);
        if (entry == null) {
            return Result.error("存档不存在或已被删除");
        }
        if (!ArrivalPlanArchiveStore.canView(entry, actor, isAdmin(actor))) {
            return Result.error("这份到料计划没有释放给你");
        }
        boolean seeAll = seeAllForMyView(actor, entry, personal);
        boolean ready = ownerViewService.isViewReady(id, actor, seeAll);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("ready", ready);
        out.put("archiveId", id);
        return Result.success(ready ? "个人视图已就绪" : "个人视图尚未就绪", out);
    }

    @PostMapping("/{id}/prepare-my-view")
    public Result<Map<String, Object>> prepareMyView(@PathVariable("id") String id,
                                                    @RequestParam(value = "sync", defaultValue = "false") boolean sync,
                                                    @RequestParam(value = "personal", required = false) String personal,
                                                    HttpServletRequest request) {
        String actor = username(request);
        Map<String, Object> entry = store.findRaw(id);
        if (entry == null) {
            return Result.error("存档不存在或已被删除");
        }
        if (!ArrivalPlanArchiveStore.canView(entry, actor, isAdmin(actor))) {
            return Result.error("这份到料计划没有释放给你");
        }
        boolean seeAll = seeAllForMyView(actor, entry, personal);
        // 打开/导出不生成视图。文件在上传或对应保存时已经写好，这里只看磁盘上有没有。
        boolean ready = ownerViewService.openFromCache(id, actor, seeAll) != null;
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("ready", ready);
        out.put("archiveId", id);
        String msg = ready ? "视图已就绪" : "还没有这份视图。请等上传或保存完成后的视图生成结束再打开";
        return Result.success(msg, out);
    }

    @PostMapping("/{id}/warmup")
    public Result<Map<String, Object>> warmup(@PathVariable("id") String id,
                                              HttpServletRequest request) {
        String actor = username(request);
        Map<String, Object> entry = store.findRaw(id);
        if (entry == null) {
            return Result.error("存档不存在或已被删除");
        }
        if (!canManage(entry, actor)) {
            return Result.error("只有上传人或管理员可以预热");
        }
        warmupAsync(id);
        return Result.success("已开始后台预热，稍后打开会变快", Map.of("archiveId", id));
    }

    /**
     * 预热进度：已预生成多少人 / 一共多少人。
     * 前端可轮询，用来告诉用户「正在准备 3/7」。
     */
    @GetMapping("/{id}/warmup-status")
    public Result<Map<String, Object>> warmupStatus(@PathVariable("id") String id,
                                                    HttpServletRequest request) {
        String actor = username(request);
        Map<String, Object> entry = store.findRaw(id);
        if (entry == null) {
            return Result.error("存档不存在或已被删除");
        }
        if (!canManage(entry, actor)) {
            return Result.error("只有上传人或管理员可以查看");
        }
        List<String> done = sheetCache.listOwnerViews(id);
        List<String> owners = ArrivalPlanArchiveFilter.distributionOwners(entry);
        boolean hasAll = done.contains("_all");
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("owners", owners);
        out.put("ready", done);
        out.put("allReady", hasAll);
        out.put("total", owners.size() + 1);
        out.put("finished", done.size());
        return Result.success(out);
    }

    /**
     * Sheet JSON 缓存：key = 存档id|sheet名|maxRows。
     * 首次解析 8.8MB 文件约 2~4 秒，之后直接命中缓存（LRU，最多 60 份）。
     */
    private final java.util.Map<String, String> sheetJsonCache =
            java.util.Collections.synchronizedMap(
                    new java.util.LinkedHashMap<String, String>(16, 0.75f, true) {
                        @Override
                        protected boolean removeEldestEntry(Map.Entry<String, String> eldest) {
                            return size() > 60;
                        }
                    });

    private static String username(HttpServletRequest request) {
        Object u = request == null ? null : request.getAttribute(PvaAuthInterceptor.ATTR_USERNAME);
        return u == null ? "" : String.valueOf(u).trim();
    }

    /** 上传人或管理员才能配置释放、删除。 */
    private boolean canManage(Map<String, Object> entry, String actor) {
        if (isAdmin(actor)) {
            return true;
        }
        String uploader = String.valueOf(entry.get("uploadedBy") == null ? "" : entry.get("uploadedBy"));
        return ArrivalPlanArchiveFilter.plainName(uploader)
                .equalsIgnoreCase(ArrivalPlanArchiveFilter.plainName(actor));
    }

    /** MC 页导入：带 {@code mc} 查询参数且与登录人一致时，走增量导入（保留公式），不写总表。 */
    private static boolean isMcImport(String mcTag, String actor) {
        if (!StringUtils.hasText(mcTag) || !StringUtils.hasText(actor)) {
            return false;
        }
        return ArrivalPlanArchiveFilter.plainName(mcTag)
                .equalsIgnoreCase(ArrivalPlanArchiveFilter.plainName(actor));
    }

    private static Integer parsePasteRow(String raw) {
        if (!StringUtils.hasText(raw)) {
            return null;
        }
        try {
            int n = Integer.parseInt(raw.trim());
            return n > 0 ? n : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 个人页 {@code personal=1}：与 ONLYOFFICE 一致，即便管理员也只生成「本人行」视图。 */
    private static boolean seeAllForMyView(String actor, Map<String, Object> entry, String personal) {
        if (personal != null) {
            String p = personal.trim();
            if ("1".equals(p) || "true".equalsIgnoreCase(p)) {
                return false;
            }
        }
        if (isAdmin(actor)) {
            return true;
        }
        String uploader = String.valueOf(entry.get("uploadedBy") == null ? "" : entry.get("uploadedBy"));
        return ArrivalPlanArchiveFilter.plainName(uploader)
                .equalsIgnoreCase(ArrivalPlanArchiveFilter.plainName(actor));
    }

    /**
     * 能否在汇总页上传新存档。
     *
     * <p>与 {@code PvaUploadAccess}（赵永晓/王月娟/admin 原始表白名单）无关：
     * 能进「TOP7瓶颈明细汇总」菜单并已登录即可上传；谁能看到菜单由 POI 页面矩阵控制。</p>
     */
    private static boolean canUploadArchive(String actor) {
        return StringUtils.hasText(ArrivalPlanArchiveFilter.plainName(actor));
    }

    /** 登录人的采购名（中文名）；管理员看全部。 */
    private static boolean isAdmin(String viewer) {
        String me = ArrivalPlanArchiveFilter.plainName(viewer);
        if (me.isEmpty()) {
            return false;
        }
        for (String a : ArrivalPlanArchiveFilter.ADMINS) {
            if (a.equalsIgnoreCase(me)) {
                return true;
            }
        }
        return false;
    }

    /** 权限摘要：能否上传、能否看全部。 */
    @GetMapping("/scope")
    public Result<Map<String, Object>> scope(HttpServletRequest request) {
        String actor = username(request);
        boolean admin = isAdmin(actor);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("mc", ArrivalPlanArchiveFilter.plainName(actor));
        out.put("canUpload", canUploadArchive(actor));
        out.put("viewAll", admin);
        out.put("label", admin
                ? "可看全部 Sheet（管理员）"
                : "只看「RD瓶颈（汇总)」Sheet（仅本人采购行）");
        return Result.success(out);
    }

    /** 存档列表：采购只看「RD瓶颈（汇总)」Sheet；行级过滤在后端完成。 */
    @GetMapping("/list")
    public Result<List<Map<String, Object>>> list(HttpServletRequest request) {
        String actor = username(request);
        boolean admin = isAdmin(actor);
        String me = ArrivalPlanArchiveFilter.plainName(actor);
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> item : store.list()) {
            String id = String.valueOf(item.get("id"));
            Map<String, Object> entry = store.findRaw(id);
            if (entry == null) {
                continue;
            }
            boolean manage = canManage(entry, actor);
            // 采购名单里有他，或者他是上传人/管理员，才看得到这份存档
            if (!manage && !ArrivalPlanArchiveStore.canView(entry, actor, admin)) {
                // MC 名单在释放配置里：勾了就算可见（MC 页按这个列出文件）
                java.util.Set<String> granted = permissionStore.allowedSheets(id, actor, admin);
                if (granted == null || granted.isEmpty()) {
                    continue;
                }
            }
            item.put("viewAll", admin);
            item.put("canManage", manage);
            item.put("mc", me);
            Object sheetNames = entry.get("sheetNames");
            if (ArrivalPlanArchiveFilter.restrictArchiveToSummarySheet(admin, manage, false)) {
                String summary = sheetNames instanceof List
                        ? ArrivalPlanArchiveFilter.pickSummarySheet((List<?>) sheetNames) : null;
                List<String> vis = new ArrayList<String>();
                if (summary != null) {
                    vis.add(summary);
                }
                item.put("visibleSheets", vis);
            } else {
                item.put("visibleSheets",
                        sheetNames instanceof List ? sheetNames : new ArrayList<String>());
            }
            item.put("rowScope", manage ? "全部行（上传人/管理员）" : "仅「采购 = " + me + "」的行");
            out.add(item);
        }
        return Result.success(out);
    }

    /** 某份存档的授权表（仅管理员/上传人可读，用于页面配置）。 */
    @GetMapping("/{id}/permissions")
    public Result<Map<String, Object>> permissions(@PathVariable("id") String id,
                                                   HttpServletRequest request) {
        String actor = username(request);
        Map<String, Object> entry = store.findRaw(id);
        if (entry == null) {
            return Result.error("存档不存在或已被删除");
        }
        if (!canManage(entry, actor)) {
            return Result.error("只有上传人或管理员可以配置释放权限");
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("grants", permissionStore.forArchive(id));
        out.put("sheetNames", entry.get("sheetNames"));
        return Result.success(out);
    }

    /** 保存某份存档的授权表：{ grants: { "采购名": ["sheet1","sheet2"] } }。 */
    @PostMapping("/{id}/permissions")
    @SuppressWarnings("unchecked")
    public Result<Map<String, Object>> savePermissions(@PathVariable("id") String id,
                                                       @RequestBody Map<String, Object> body,
                                                       HttpServletRequest request) {
        String actor = username(request);
        Map<String, Object> entry = store.findRaw(id);
        if (entry == null) {
            return Result.error("存档不存在或已被删除");
        }
        if (!canManage(entry, actor)) {
            return Result.error("只有上传人或管理员可以配置释放权限");
        }
        Object raw = body == null ? null : body.get("grants");
        if (!(raw instanceof Map)) {
            return Result.error("缺少 grants");
        }
        Map<String, List<String>> grants = new LinkedHashMap<String, List<String>>();
        for (Map.Entry<String, Object> e : ((Map<String, Object>) raw).entrySet()) {
            List<String> sheets = new ArrayList<String>();
            if (e.getValue() instanceof List) {
                for (Object s : (List<Object>) e.getValue()) {
                    if (s != null) {
                        sheets.add(String.valueOf(s));
                    }
                }
            }
            grants.put(e.getKey(), sheets);
        }
        try {
            permissionStore.saveForArchive(id, grants);
            log.info("到料计划 Sheet 授权已更新 actor={} id={} 人数={}", actor, id, grants.size());
            return Result.success("已保存释放配置", Map.of("people", grants.size()));
        } catch (Exception e) {
            log.warn("保存 Sheet 授权失败 id={}: {}", id, e.getMessage());
            return Result.error("保存失败：" + e.getMessage());
        }
    }

    /** 上传一份 xlsx（原样存档，保留全部样式）。 */
    @PostMapping("/upload")
    public Result<Map<String, Object>> upload(@RequestParam("file") MultipartFile file,
                                              HttpServletRequest request) {
        String actor = username(request);
        if (!canUploadArchive(actor)) {
            return Result.error("请先登录");
        }
        try {
            Map<String, Object> item = store.save(file, actor);
            log.info("到料计划存档上传 actor={} id={} name={}",
                    actor, item.get("id"), item.get("fileName"));
            // 上传后立即后台预热，用户第一次点开就是热的
            warmupAsync(String.valueOf(item.get("id")));
            return Result.success(
                    "上传成功，已存档（正在后台预热各采购的汇总 Sheet 分发视图，稍后打开更快）", item);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("到料计划存档上传失败 actor={}: {}", actor, e.getMessage());
            return Result.error("上传失败：" + e.getMessage());
        }
    }

    /** 单条元信息（含能否上传）。 */
    @GetMapping("/{id}/meta")
    public Result<Map<String, Object>> meta(@PathVariable("id") String id,
                                            HttpServletRequest request) {
        String actor = username(request);
        Map<String, Object> entry = store.findRaw(id);
        if (entry == null) {
            return Result.error("存档不存在或已被删除");
        }
        if (!ArrivalPlanArchiveStore.canView(entry, actor, isAdmin(actor))) {
            return Result.error("这份到料计划没有释放给你，请联系上传人");
        }
        Map<String, Object> item = store.findItem(id);
        return Result.success(item);
    }

    /**
     * 下载 / 预览：一律按登录人裁剪（管理员和上传人拿原文件）。
     *
     * @param download true=附件下载，其它=inline（供前端解析后渲染）
     */
    @GetMapping("/{id}/file")
    public void file(@PathVariable("id") String id,
                     @RequestParam(value = "download", required = false) String download,
                     HttpServletRequest request,
                     HttpServletResponse response) {
        String actor = username(request);
        Map<String, Object> entry = store.findRaw(id);
        if (entry == null) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "存档不存在或已被删除");
            return;
        }
        boolean admin = isAdmin(actor);
        java.util.Set<String> allowed = permissionStore.allowedSheets(id, actor, admin);
        if (allowed != null && allowed.isEmpty()) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN,
                    "这份到料计划没有释放给你，请联系上传人");
            return;
        }
        boolean manage = canManage(entry, actor);
        boolean seeAll = admin || manage;
        try {
            byte[] data;
            String fileName;
            if (seeAll) {
                ArrivalPlanArchiveStore.ArchiveFile f = store.readForViewer(id, actor, true);
                // 在线汇总看到的是「基表 + MC 增量」，下载也必须是同一份结果，
                // 否则 MC 填完下载还是空表，会以为数据丢了。
                data = mcMergeService.mergedOrRaw(id, f.getData());
                fileName = f.getFileName();
            } else if (ArrivalPlanArchiveFilter.restrictArchiveToSummarySheet(admin, manage, false)) {
                Object names = entry.get("sheetNames");
                String summary = names instanceof List
                        ? ArrivalPlanArchiveFilter.pickSummarySheet((List<?>) names) : null;
                if (!StringUtils.hasText(summary)) {
                    writeError(response, HttpServletResponse.SC_NOT_FOUND,
                            "找不到「RD瓶颈（汇总)」Sheet");
                    return;
                }
                byte[] effective = mcMergeService.mergedOrRaw(id, store.read(id).getData());
                data = prepService.exportForOffline(effective, actor, false, summary);
                fileName = store.readForViewer(id, actor, false).getFileName();
            } else {
                ArrivalPlanArchiveStore.ArchiveFile f = store.readForViewer(id, actor, false);
                data = f.getData();
                fileName = f.getFileName();
            }
            String name = fileName;
            if (!seeAll) {
                name = withOwnerSuffix(name, actor);
            }
            String encoded = URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20");
            String mode = "true".equalsIgnoreCase(download) || "1".equals(download)
                    ? "attachment" : "inline";
            response.setContentType(
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setContentLength(data.length);
            response.setHeader("Content-Disposition", mode + "; filename*=UTF-8''" + encoded);
            response.setHeader("Cache-Control", "private, no-store");
            response.getOutputStream().write(data);
        } catch (FileNotFoundException e) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, e.getMessage());
        } catch (IllegalArgumentException e) {
            writeError(response, HttpServletResponse.SC_BAD_REQUEST, e.getMessage());
        } catch (Exception e) {
            log.warn("到料计划存档读取失败 id={} viewer={}: {}", id, actor, e.getMessage());
            writeError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "读取失败：" + e.getMessage());
        }
    }

    /** 删除存档（仅上传人与管理员）。 */
    @DeleteMapping("/{id}")
    public Result<Map<String, Object>> delete(@PathVariable("id") String id,
                                              HttpServletRequest request) {
        String actor = username(request);
        Map<String, Object> entry = store.findRaw(id);
        if (entry == null) {
            return Result.error("存档不存在或已被删除");
        }
        String uploader = String.valueOf(entry.get("uploadedBy") == null ? "" : entry.get("uploadedBy"));
        boolean canDelete = isAdmin(actor)
                || ArrivalPlanArchiveFilter.plainName(uploader)
                .equalsIgnoreCase(ArrivalPlanArchiveFilter.plainName(actor));
        if (!canDelete) {
            return Result.error("只有上传人或管理员可以删除");
        }
        try {
            String name = store.delete(id);
            try {
                permissionStore.dropArchive(id);
            } catch (Exception ignore) {
                log.warn("清理 Sheet 授权失败 id={}", id);
            }
            try {
                sheetCache.dropArchive(id);
            } catch (Exception ignore) {
                log.warn("清理 Sheet 缓存失败 id={}", id);
            }
            // 存档被明确删除 → 连版本备份一起清（这是唯一该清备份的场景）
            try {
                sheetCache.dropVersionsOnArchiveDelete(id);
            } catch (Exception ignore) {
                log.warn("清理版本备份失败 id={}", id);
            }
            try {
                submitLogStore.drop(id);
            } catch (Exception ignore) {
                log.warn("清理提交记录失败 id={}", id);
            }
            try {
                sessionBaseStore.dropArchive(id);
            } catch (Exception ignore) {
                log.warn("清理打开基线失败 id={}", id);
            }
            try {
                mcOverlayStore.dropArchive(id);
            } catch (Exception ignore) {
                log.warn("清理 MC 增量失败 id={}", id);
            }
            try {
                mcMergeService.invalidateViews(id, null);
            } catch (Exception ignore) {
                log.warn("清理 MC 合并缓存失败 id={}", id);
            }
            log.info("到料计划存档删除 actor={} id={} name={}", actor, id, name);
            return Result.success("已删除：" + name, null);
        } catch (FileNotFoundException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.warn("到料计划存档删除失败 id={}: {}", id, e.getMessage());
            return Result.error("删除失败：" + e.getMessage());
        }
    }

    /** 给裁剪后的文件名加「-本人」后缀，避免下载后误以为是整表。 */
    private static String withOwnerSuffix(String name, String actor) {
        String me = ArrivalPlanArchiveFilter.plainName(actor);
        if (!StringUtils.hasText(me)) {
            return name;
        }
        int dot = name.lastIndexOf('.');
        if (dot <= 0) {
            return name + "-" + me;
        }
        return name.substring(0, dot) + "-" + me + name.substring(dot);
    }

    /** Sheet 列表 + 规模，供前端建页签（不返回单元格数据，很快）。 */
    @GetMapping("/{id}/sheets")
    public Result<Map<String, Object>> sheets(@PathVariable("id") String id,
                                              HttpServletRequest request) {
        String actor = username(request);
        Map<String, Object> entry = store.findRaw(id);
        if (entry == null) {
            return Result.error("存档不存在或已被删除");
        }
        boolean admin = isAdmin(actor);
        boolean manage = canManage(entry, actor);
        java.util.Set<String> allowed = permissionStore.allowedSheets(id, actor, admin);
        if (allowed != null && allowed.isEmpty()) {
            return Result.error("这份到料计划还没有释放给你，请联系上传人");
        }
        String summaryOnly = null;
        if (ArrivalPlanArchiveFilter.restrictArchiveToSummarySheet(admin, manage, false)) {
            Object names = entry.get("sheetNames");
            summaryOnly = names instanceof List
                    ? ArrivalPlanArchiveFilter.pickSummarySheet((List<?>) names) : null;
        }
        try {
            ArrivalPlanArchiveStore.ArchiveFile f = store.read(id);
            Map<String, Object> idx = ArrivalPlanSheetJsonBuilder.index(f.getData());
            Object raw = idx.get("sheets");
            List<Map<String, Object>> visible = new ArrayList<Map<String, Object>>();
            if (raw instanceof List) {
                for (Object o : (List<?>) raw) {
                    if (!(o instanceof Map)) {
                        continue;
                    }
                    @SuppressWarnings("unchecked")
                    Map<String, Object> m = (Map<String, Object>) o;
                    String name = String.valueOf(m.get("name"));
                    if (summaryOnly != null && !summaryOnly.equals(name)) {
                        continue;
                    }
                    if (allowed == null || allowed.contains(name)) {
                        visible.add(m);
                    }
                }
            }
            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("sheets", visible);
            out.put("viewAll", admin);
            return Result.success(out);
        } catch (Exception e) {
            log.warn("读取 Sheet 列表失败 id={}: {}", id, e.getMessage());
            return Result.error("读取失败：" + e.getMessage());
        }
    }

    /**
     * 单个 Sheet 的单元格 JSON（Luckysheet 格式），后端缓存 + gzip。
     *
     * <p>这是解决「8.8MB 文件在浏览器里解析十几秒」的关键：解析只做一次，
     * 之后同一个人再打开同一个 Sheet 直接命中内存缓存。</p>
     */
    @GetMapping(value = "/{id}/sheet-json", produces = "application/json;charset=UTF-8")
    public void sheetJson(@PathVariable("id") String id,
                          @RequestParam(value = "name", required = false) String sheetName,
                          @RequestParam(value = "maxRows", required = false, defaultValue = "0") int maxRows,
                          HttpServletRequest request,
                          HttpServletResponse response) {
        String actor = username(request);
        Map<String, Object> entry = store.findRaw(id);
        if (entry == null) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "存档不存在或已被删除");
            return;
        }
        boolean admin = isAdmin(actor);
        boolean manage = canManage(entry, actor);
        java.util.Set<String> allowed = permissionStore.allowedSheets(id, actor, admin);
        if (allowed != null && allowed.isEmpty()) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN,
                    "这份到料计划没有释放给你，请联系上传人");
            return;
        }
        String target = sheetName == null ? "" : sheetName.trim();
        try {
            String json;
            if (target.isEmpty()) {
                writeError(response, HttpServletResponse.SC_BAD_REQUEST, "缺少 Sheet 名");
                return;
            }
            if (ArrivalPlanArchiveFilter.restrictArchiveToSummarySheet(admin, manage, false)) {
                Object names = entry.get("sheetNames");
                String summary = names instanceof List
                        ? ArrivalPlanArchiveFilter.pickSummarySheet((List<?>) names) : null;
                if (!StringUtils.hasText(summary) || !summary.equals(target)) {
                    writeError(response, HttpServletResponse.SC_FORBIDDEN,
                            "汇总页仅开放「RD瓶颈（汇总)」Sheet");
                    return;
                }
            }
            boolean seeAll = admin || manage;
            // 缓存键带上「谁看」：过滤后的 JSON 每个人都不一样
            String cacheKey = id + "|" + target + "|" + maxRows + "|" + (seeAll ? "*" : actor);
            json = sheetJsonCache.get(cacheKey);
            if (json == null) {
                json = sheetCache.getFiltered(id, target, maxRows, seeAll ? "_all" : actor);
                if (json != null) {
                    sheetJsonCache.put(cacheKey, json);
                }
            }
            if (json == null) {
                byte[] data = store.read(id).getData();
                json = ArrivalPlanSheetJsonBuilder.buildJson(
                        data, target, maxRows, seeAll ? null : actor, seeAll);
                sheetJsonCache.put(cacheKey, json);
                try {
                    sheetCache.putFiltered(id, target, maxRows, seeAll ? "_all" : actor, json);
                } catch (Exception e) {
                    log.warn("写到料计划缓存失败 id={} sheet={}: {}", id, target, e.getMessage());
                }
            }
            byte[] bytes = json.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            response.setStatus(HttpServletResponse.SC_OK);
            response.setContentType("application/json;charset=UTF-8");
            response.setHeader("Cache-Control", "private, max-age=300");
            response.setContentLength(bytes.length);
            response.getOutputStream().write(bytes);
        } catch (IllegalArgumentException e) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, e.getMessage());
        } catch (Exception e) {
            log.warn("构建 Sheet JSON 失败 id={} sheet={}: {}", id, target, e.getMessage());
            writeError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "解析失败：" + e.getMessage());
        }
    }

    /**
 * 按采购预览某存档某个 Sheet 的过滤结果（仅上传人/管理员可调）。
 * 用于验证「采购只能看到自己的行」。
 */
@GetMapping("/{id}/preview-as")
public Result<Map<String, Object>> previewAs(@PathVariable("id") String id,
                                             @RequestParam("sheet") String sheetName,
                                             @RequestParam(value = "as", required = false) String asViewer,
                                             @RequestParam(value = "maxRows", required = false, defaultValue = "0") int maxRows,
                                             HttpServletRequest request) {
    String actor = username(request);
    Map<String, Object> entry = store.findRaw(id);
    if (entry == null) {
        return Result.error("存档不存在或已被删除");
    }
    if (!canManage(entry, actor)) {
        return Result.error("只有上传人或管理员可以用「按采购预览」");
    }
    String target = sheetName == null ? "" : sheetName.trim();
    if (target.isEmpty()) {
        return Result.error("缺少 Sheet 名");
    }
    boolean all = asViewer == null || asViewer.trim().isEmpty() || "*".equals(asViewer.trim());
    try {
        byte[] data = store.read(id).getData();
        Map<String, Object> sheetJson = ArrivalPlanSheetJsonBuilder.build(
                data, target, maxRows, all ? null : asViewer, all);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("sheet", sheetJson);
        out.put("viewAs", all ? "全部行" : ArrivalPlanArchiveFilter.plainName(asViewer));
        out.put("keptRows", sheetJson.get("keptRows"));
        out.put("candidateOwners", entry.get("owners"));
        return Result.success(out);
    } catch (IllegalArgumentException e) {
        return Result.error(e.getMessage());
    } catch (Exception e) {
        log.warn("按采购预览失败 id={} sheet={} as={}: {}", id, target, asViewer, e.getMessage());
        return Result.error("预览失败：" + e.getMessage());
    }
}

/** 能在页面上查看某 Sheet（返回保留原格式的 HTML）。 */
    @GetMapping(value = "/{id}/sheet", produces = "text/html;charset=UTF-8")
    public void sheetHtml(@PathVariable("id") String id,
                          @RequestParam(value = "name", required = false) String sheetName,
                          HttpServletRequest request,
                          HttpServletResponse response) {
        String actor = username(request);
        Map<String, Object> entry = store.findRaw(id);
        if (entry == null) {
            writeHtml(response, HttpServletResponse.SC_NOT_FOUND, "存档不存在或已被删除");
            return;
        }
        boolean admin = isAdmin(actor);
        // 所有 Sheet 都可见（按「采购列 = 本人」过滤行，不再按 Sheet 授权）
        boolean seeAll = admin || canManage(entry, actor);
        try {
            ArrivalPlanArchiveStore.ArchiveFile f = store.read(id);
            List<String> names = ArrivalPlanSheetHtmlRenderer.sheetNames(f.getData());
            String target = sheetName == null ? "" : sheetName.trim();
            if (target.isEmpty() && !names.isEmpty()) {
                target = names.get(0);
            }
            if (target.isEmpty()) {
                writeHtml(response, HttpServletResponse.SC_NOT_FOUND, "这个文件没有可查看的 Sheet");
                return;
            }
            // 关键：先查 HTML 缓存。8.8MB 的 Excel 每次重新用 POI 解析要 10 秒以上，
            // 缓存后第二次打开就是纯 IO，几十毫秒。
            String viewerKey = seeAll ? "_all" : actor;
            String html = sheetCache.getHtml(id, target, viewerKey);
            if (html == null) {
                html = ArrivalPlanSheetHtmlRenderer.render(f.getData(), target,
                        null, seeAll ? null : actor);
                try {
                    sheetCache.putHtml(id, target, viewerKey, html);
                } catch (Exception e) {
                    log.warn("写 HTML 缓存失败 id={} sheet={}: {}", id, target, e.getMessage());
                }
            }
            response.setStatus(HttpServletResponse.SC_OK);
            response.setContentType("text/html;charset=UTF-8");
            response.setHeader("Cache-Control", "private, max-age=60");
            response.getWriter().write(html);
        } catch (Exception e) {
            log.warn("到料计划 Sheet 渲染失败 id={} sheet={}: {}", id, targetOrEmpty(sheetName),
                    e.getMessage());
            writeHtml(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "渲染失败：" + e.getMessage());
        }
    }

    private static String targetOrEmpty(String s) {
        return s == null ? "" : s;
    }

    /**
     * 上传后只预热采购分发视图（汇总 Sheet + 本人行）。
     *
     * <p>不再把 12 个 Sheet 逐个解析成 JSON/HTML。那一步要好几分钟，
     * 会和文档服务来下载的请求抢 CPU，下载超时后编辑器报 errorCode -4。</p>
     */
    private void warmupAsync(String archiveId) {
        warmupPool.submit(() -> {
            long t0 = System.currentTimeMillis();
            try {
                warmupOwnerViews(archiveId);
            } catch (Exception e) {
                log.warn("全量视图预热失败 id={}: {}", archiveId, e.getMessage());
            }
            try {
                int n = ownerViewService.warmAllProcurementDistributed(archiveId);
                log.info("上传后采购分发预热 id={} 人数={} 耗时={}ms",
                        archiveId, n, System.currentTimeMillis() - t0);
            } catch (Exception e) {
                log.warn("采购分发预热失败 id={}: {}", archiveId, e.getMessage());
            }
        });
    }

  /**
     * 预热管理员「全量视图」缓存。
     *
     * <p>必须走 {@code ensureOnlineViewEx}：它内部会做样式瘦身（14.5MB 死样式 → 几百 KB 量级
     * 的活样式），直接缓存原始文件会让管理员每次打开都解析那 14.5MB。</p>
     */
    private void warmupOwnerViews(String archiveId) {
        if (sheetCache.getOwnerView(archiveId, "_all") != null) {
            log.info("全量视图已存在，跳过 id={}", archiveId);
            return;
        }
        try {
            long t0 = System.currentTimeMillis();
            byte[] data = ownerViewService.ensureOnlineView(archiveId, "_admin", true);
            log.info("全量视图已缓存（含样式瘦身） id={} size={}KB 耗时={}ms",
                    archiveId, data.length / 1024, System.currentTimeMillis() - t0);
        } catch (Exception e) {
            log.warn("全量视图缓存失败 id={}: {}", archiveId, e.getMessage());
        }
    }

    private static void writeHtml(HttpServletResponse response, int status, String message) {
        try {
            response.setStatus(status);
            response.setContentType("text/html;charset=UTF-8");
            response.getWriter().write("<!DOCTYPE html><html><head><meta charset=\"utf-8\">"
                    + "<style>body{font-family:'Microsoft YaHei',sans-serif;padding:24px;color:#c0392b}"
                    + "</style></head><body><p>" + message + "</p></body></html>");
        } catch (IOException e) {
            log.warn("写 HTML 响应失败: {}", e.getMessage());
        }
    }

    private static void writeError(HttpServletResponse response, int status, String message) {
        try {
            response.setStatus(status);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"code\":" + status + ",\"message\":\""
                    + escapeJson(message) + "\"}");
        } catch (IOException e) {
            log.warn("写错误响应失败 status={} msg={}: {}", status, message, e.getMessage());
        }
    }

    private static String escapeJson(String raw) {
        if (!StringUtils.hasText(raw)) {
            return "";
        }
        return raw.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ");
    }
}