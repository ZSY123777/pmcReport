package com.pva.dataclean;

import com.pva.common.Result;
import com.pva.config.PvaAuthInterceptor;
import com.pva.service.ArrivalPlanArchiveFilter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.FileNotFoundException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 数据清洗：上传 Excel → 公式断链转成纯值（样式全保留）→ 下载。
 *
 * <p>与「TOP7瓶颈明细汇总」的区别：那边是原样存档 + 按采购释放可见行，公式必须留着；
 * 这边是一次性清洗工具，产物只用来下载/转交，所以不留公式、不做行级释放、
 * 只保留 {@code pva.data-clean.retention-days} 天。</p>
 *
 * <p>可见性：每人只看自己上传的（管理员看全部）。</p>
 *
 * <p><b>大文件必须全程流式</b>：{@code MultipartFile#getBytes()} 会把 587MB 一次性读进堆，
 * 再加上清洗过程的副本，直接把 JVM 压到 GC 卡死、连接被重置，
 * 前端只看到 {@code Network Error}。这里先 copy 到磁盘临时文件，再流式清洗。</p>
 */
@RestController
@RequestMapping("/data-clean")
public class DataCleanController {

    private static final Logger log = LoggerFactory.getLogger(DataCleanController.class);

    @Autowired
    private DataCleanXlsxService cleanService;

    @Autowired
    private DataCleanArchiveStore store;

    @Autowired
    private DataCleanMpDemandDiffService demandDiffService;

    @Autowired
    private DataCleanRdPostCleanService rdPostCleanService;

    /** 权限摘要 + 保留策略。{@code canUpload} 直接来自权限矩阵。 */
    @GetMapping("/scope")
    public Result<Map<String, Object>> scope(HttpServletRequest request) {
        String actor = username(request);
        boolean allowed = DataCleanAccess.allowed(actor);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("mc", ArrivalPlanArchiveFilter.plainName(actor));
        out.put("canUpload", Boolean.valueOf(allowed));
        out.put("viewAll", Boolean.valueOf(isAdmin(actor)));
        out.put("retentionDays", Integer.valueOf(store.retentionDays()));
        out.put("usedText", DataCleanArchiveStore.humanSize(store.usedBytes()));
        return Result.success(out);
    }

    /** 存档列表：普通用户只看自己上传的，管理员看全部。 */
    @GetMapping("/list")
    public Result<List<Map<String, Object>>> list(HttpServletRequest request) {
        String actor = username(request);
        String me = ArrivalPlanArchiveFilter.plainName(actor);
        boolean admin = isAdmin(actor);
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> item : store.list()) {
            String uploader = ArrivalPlanArchiveFilter.plainName(
                    item.get("uploadedBy") == null ? "" : String.valueOf(item.get("uploadedBy")));
            boolean mine = !me.isEmpty() && uploader.equalsIgnoreCase(me);
            if (!admin && !mine) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<String, Object>(item);
            row.put("mine", Boolean.valueOf(mine));
            row.put("canDelete", Boolean.valueOf(admin || mine));
            out.add(row);
        }
        return Result.success(out);
    }

    /** 上传并清洗（一次请求里做完「落盘 → 清洗 → 存档」）。 */
    @PostMapping("/upload")
    public Result<Map<String, Object>> upload(@RequestParam("file") MultipartFile file,
                                             HttpServletRequest request) {
        String actor = username(request);
        // 真正的权限关卡：没被授权「数据清洗」页面的账号，直接调接口也会被拒
        // （前端藏菜单只是体验，不能当作安全边界）
        if (!DataCleanAccess.allowed(actor)) {
            return Result.error("没有「数据清洗」权限：请在 系统与权限 → 权限矩阵 里给该账号勾选「数据清洗」页面");
        }
        Path rawTmp = null;
        Path cleanTmp = null;
        try {
            store.validateUpload(file);
            long srcBytes = file.getSize();
            log.info("数据清洗开始：file={} size={} by={}",
                    file.getOriginalFilename(), DataCleanArchiveStore.humanSize(srcBytes), actor);

            // ① 上传流 → 磁盘临时文件（绝不整读进堆）
            rawTmp = store.newTempFile("raw-", ".xlsx");
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, rawTmp, StandardCopyOption.REPLACE_EXISTING);
            }
            if (Files.size(rawTmp) < 4) {
                return Result.error("文件是空的");
            }
            if (!isZip(rawTmp)) {
                return Result.error("上传内容不是 ZIP/xlsx 文件头（应以 PK 开头）。"
                        + "若源文件在加密盘（如 D:\\h），请在浏览器里用「选择文件」上传，"
                        + "不要让服务端直接读加密路径；也可先用 Excel 另存后再传。");
            }

            // ② 流式清洗 → 另一个临时文件
            cleanTmp = store.newTempFile("clean-", ".xlsx");
            DataCleanXlsxService.Result cleaned = cleanService.cleanToFile(rawTmp, cleanTmp);

            String sourceName = file.getOriginalFilename();
            boolean rdWorkbook = DataCleanRdDemandWorkbook.isRdDemandFileName(sourceName);

            // ②b 仅 RD 物料总需求整包：光学投产汇总 vs 上一版 → 插入「光学投产汇总变更」（与清洗同请求完成）
            Map<String, Object> demandDiff = null;
            if (rdWorkbook) {
                demandDiff = demandDiffService.appendChangeSheet(
                        cleanTmp, actor, sourceName, cleaned.stats);
            }

            // ③ 存档（move，不复制）
            Map<String, Object> item = store.saveFromFile(
                    sourceName, cleanTmp, cleaned.stats.toMap(), actor);
            cleanTmp = null;   // 已被 store 移走

            // ②c 同一份 RD 清洗档：后台同步大替代组 + BN_DemandSummary（不改下载文件）
            if (rdWorkbook) {
                String archiveId = strItemId(item.get("id"));
                if (archiveId != null) {
                    try {
                        rdPostCleanService.scheduleAfterClean(
                                store.filePath(archiveId), actor, sourceName);
                    } catch (Exception syncEx) {
                        log.warn("调度 RD 后台同步失败 id={}: {}", archiveId, syncEx.toString());
                    }
                }
            }

            Map<String, Object> out = new LinkedHashMap<String, Object>();
            out.put("item", item);
            out.put("stats", cleaned.stats.toMap());
            if (demandDiff != null) {
                out.put("demandDiff", demandDiff);
            }
            out.put("sourceSizeText", DataCleanArchiveStore.humanSize(srcBytes));

            String msg;
            if (cleaned.stats.blankedCells > 0) {
                msg = "清洗完成，但有 " + cleaned.stats.blankedCells
                        + " 个公式格没有缓存值，已变为空白（断链无法还原）";
            } else if (cleaned.stats.formulaCells == 0) {
                msg = "清洗完成：这张表没有公式，已原样另存一份";
            } else {
                msg = "清洗完成：" + cleaned.stats.formulaCells + " 个公式格已转为纯值，样式保持不变";
            }
            msg = appendDemandDiffHint(msg, demandDiff);
            return Result.success(msg, out);
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (OutOfMemoryError e) {
            long mb = file.getSize() / 1024 / 1024;
            log.error("数据清洗内存不足 file={} size={}MB", file.getOriginalFilename(), mb);
            return Result.error("文件太大，清洗时内存不足（" + mb
                    + "MB）。请拆分后再传，或联系管理员调大 pva 的 -Xmx。");
        } catch (Exception e) {
            log.warn("数据清洗失败 actor={} file={} size={}: {}", actor,
                    file.getOriginalFilename(),
                    DataCleanArchiveStore.humanSize(file.getSize()), e.getMessage(), e);
            return Result.error("清洗失败：" + e.getMessage());
        } finally {
            deleteQuietly(rawTmp);
            deleteQuietly(cleanTmp);
        }
    }

    /** 下载清洗后的文件（流式，不整读进内存）。 */
    @GetMapping("/{id}/download")
    public void download(@PathVariable("id") String id,
                         HttpServletRequest request,
                         HttpServletResponse response) {
        String actor = username(request);
        Map<String, Object> item = store.findItem(id);
        if (item == null) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, "存档不存在或已过期被清理");
            return;
        }
        if (!canAccess(item, actor)) {
            writeError(response, HttpServletResponse.SC_FORBIDDEN, "这份清洗结果不是你的，无法下载");
            return;
        }
        try {
            Path path = store.filePath(id);
            String name = String.valueOf(item.get("fileName") == null
                    ? "数据清洗.xlsx" : item.get("fileName"));
            String encoded = URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20");
            response.setContentType(
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setContentLengthLong(Files.size(path));
            response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + encoded);
            response.setHeader("Cache-Control", "private, no-store");
            try (InputStream in = Files.newInputStream(path)) {
                byte[] buf = new byte[65536];
                int n;
                OutputStream os = response.getOutputStream();
                while ((n = in.read(buf)) > 0) {
                    os.write(buf, 0, n);
                }
                os.flush();
            }
        } catch (FileNotFoundException e) {
            writeError(response, HttpServletResponse.SC_NOT_FOUND, e.getMessage());
        } catch (Exception e) {
            log.warn("数据清洗下载失败 id={}: {}", id, e.getMessage());
            writeError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "下载失败：" + e.getMessage());
        }
    }

    /** 删除一份清洗结果（上传人 / 管理员）。 */
    @DeleteMapping("/{id}")
    public Result<Map<String, Object>> delete(@PathVariable("id") String id,
                                              HttpServletRequest request) {
        String actor = username(request);
        Map<String, Object> item = store.findItem(id);
        if (item == null) {
            return Result.error("存档不存在或已被清理");
        }
        if (!canAccess(item, actor)) {
            return Result.error("只有上传人或管理员可以删除");
        }
        try {
            return Result.success("已删除：" + store.delete(id), null);
        } catch (FileNotFoundException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            return Result.error("删除失败：" + e.getMessage());
        }
    }

    /** 手动触发过期清理（管理员）。 */
    @PostMapping("/purge")
    public Result<Map<String, Object>> purge(HttpServletRequest request) {
        if (!isAdmin(username(request))) {
            return Result.error("只有管理员可以手动清理");
        }
        int removed = store.purgeExpired();
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("removed", Integer.valueOf(removed));
        out.put("retentionDays", Integer.valueOf(store.retentionDays()));
        return Result.success(removed > 0
                ? "已清理 " + removed + " 份超过 " + store.retentionDays() + " 天的文件"
                : "没有超过 " + store.retentionDays() + " 天的文件需要清理", out);
    }

    // ============================================================ 工具

    private boolean canAccess(Map<String, Object> item, String actor) {
        if (isAdmin(actor)) {
            return true;
        }
        String uploader = ArrivalPlanArchiveFilter.plainName(
                item.get("uploadedBy") == null ? "" : String.valueOf(item.get("uploadedBy")));
        String me = ArrivalPlanArchiveFilter.plainName(actor);
        return !me.isEmpty() && uploader.equalsIgnoreCase(me);
    }

    /** 只看文件头 2 字节是不是 PK，避免把几百 MB 读进内存判断。 */
    private static boolean isZip(Path file) {
        try (InputStream in = Files.newInputStream(file)) {
            return in.read() == 'P' && in.read() == 'K';
        } catch (Exception e) {
            return false;
        }
    }

    private static String strItemId(Object id) {
        if (id == null) {
            return null;
        }
        String s = String.valueOf(id).trim();
        return s.isEmpty() ? null : s;
    }

    private static void deleteQuietly(Path p) {
        if (p == null) {
            return;
        }
        try {
            Files.deleteIfExists(p);
        } catch (Exception ignore) {
            // 临时文件删不掉不阻塞主流程，由过期清理兜底
        }
    }

    private static String username(HttpServletRequest request) {
        Object u = request == null ? null : request.getAttribute(PvaAuthInterceptor.ATTR_USERNAME);
        return u == null ? "" : String.valueOf(u).trim();
    }

    private static boolean isAdmin(String actor) {
        String me = ArrivalPlanArchiveFilter.plainName(actor);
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

    private static String appendDemandDiffHint(String baseMsg, Map<String, Object> demandDiff) {
        if (demandDiff == null || baseMsg == null) {
            return baseMsg;
        }
        if (Boolean.TRUE.equals(demandDiff.get("compared"))) {
            return baseMsg;
        }
        Object reason = demandDiff.get("reason");
        if (!"no_previous".equals(reason)) {
            return baseMsg;
        }
        Object detail = demandDiff.get("message");
        String tail = detail != null ? String.valueOf(detail).trim() : "";
        if (tail.isEmpty()) {
            tail = "库内暂无上一份 RD 物料总需求清洗档，未生成「光学投产汇总变更」";
        }
        if (baseMsg.contains("光学投产汇总变更") || baseMsg.contains("尚无上一份")) {
            return baseMsg;
        }
        return baseMsg + "。" + tail;
    }

    private static void writeError(HttpServletResponse response, int status, String message) {
        try {
            response.setStatus(status);
            response.setContentType("text/plain;charset=" + StandardCharsets.UTF_8.name());
            response.getOutputStream().write(message.getBytes(StandardCharsets.UTF_8));
        } catch (Exception ignore) {
            // 响应已提交时无法再写
        }
    }
}
