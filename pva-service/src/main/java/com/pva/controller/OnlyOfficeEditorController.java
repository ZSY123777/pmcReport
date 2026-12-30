package com.pva.controller;

import com.pva.common.Result;
import com.pva.config.OnlyOfficeProperties;
import com.pva.config.PvaAuthInterceptor;
import com.pva.service.ArrivalPlanArchiveFilter;
import com.pva.service.ArrivalPlanArchiveStore;
import com.pva.service.ArrivalPlanEditorMergeService;
import com.pva.service.ArrivalPlanEditorPrepService;
import com.pva.service.ArrivalPlanSheetCacheStore;
import com.pva.service.OnlyOfficeTokenService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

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
 * 到料计划 · ONLYOFFICE 在线编辑（保留原格式、行/列折叠、按采购隔离）。
 *
 * <p>三方交互流程：</p>
 * <ol>
 *   <li>前端调 {@code GET /onlyoffice/{id}/config} 拿到 editorConfig（含签名 token 的
 *       downloadUrl / callbackUrl），用 api.js 打开编辑器；</li>
 *   <li>DS 用 downloadUrl 拉取 → 后端返回**个人视图**（别人的行已隐藏+清空）；</li>
 *   <li>用户编辑后点保存 → DS 把整份文件 POST 到 callbackUrl；</li>
 *   <li>后端把「自己那几行」合并回主文件，原文件被覆盖（并留版本备份）。</li>
 * </ol>
 *
 * <p>不带用户 session 的两个入口（download / callback）用 HMAC token 校验，见
 * {@link OnlyOfficeTokenService}。</p>
 */
@Slf4j
@RestController
@RequestMapping("/onlyoffice")
public class OnlyOfficeEditorController {

    /** callback 里 status=2 表示「所有用户关闭，可以保存了」 */
    private static final int STATUS_READY_FOR_SAVE = 2;
    /** status=6 表示「强制保存」（关闭连接时） */
    private static final int STATUS_FORCE_SAVE = 6;

    /**
     * 「本次 callback 是否对应用户显式保存」的标记。
     *
     * <p><b>为什么必须做这个闸门</b>：ONLYOFFICE 在协同模式下会自己把改动回传
     * （status=2）。如果无条件落盘，用户「插一行」就等于保存了一次总表 ——
     * 业务规则是<b>只有 点保存 / Ctrl+S / 导入 才回写</b>。</p>
     *
     * <p>放行条件：{@code /forcesave} 接口被调用过（顶栏保存或编辑器 Ctrl+S），
     * 且 DS 回传在 2 分钟内。单纯 status=2 一律忽略。</p>
     */
    private final java.util.concurrent.ConcurrentHashMap<String, Long> explicitSaveAt =
            new java.util.concurrent.ConcurrentHashMap<String, Long>();

    /** 显式保存的有效窗口：DS 回传一般 1～3 秒到，给足 2 分钟。 */
    private static final long EXPLICIT_SAVE_WINDOW_MS = 120_000L;

    /** 标记「接下来这次 callback 是用户保存」。 */
    private void markExplicitSave(String archiveId, String actor) {
        if (archiveId == null || archiveId.isEmpty()) {
            return;
        }
        explicitSaveAt.put(archiveId + "\0" + ArrivalPlanArchiveFilter.plainName(actor),
                System.currentTimeMillis());
    }

    /** 这次 callback 是否对应用户显式保存（并消费掉标记）。 */
    private boolean consumeExplicitSave(String archiveId, String actor) {
        String key = archiveId + "\0" + ArrivalPlanArchiveFilter.plainName(actor);
        Long at = explicitSaveAt.remove(key);
        return at != null && System.currentTimeMillis() - at <= EXPLICIT_SAVE_WINDOW_MS;
    }

    @Autowired
    private OnlyOfficeProperties props;

    @Autowired
    private OnlyOfficeTokenService tokenService;

    @Autowired
    private ArrivalPlanArchiveStore store;

    @Autowired
    private ArrivalPlanEditorPrepService prepService;

    @Autowired
    private ArrivalPlanEditorMergeService mergeService;

    @Autowired
    private ArrivalPlanSheetCacheStore sheetCache;

    @Autowired
    private com.pva.service.ArrivalPlanFastViewService fastViewService;

    @Autowired
    private com.pva.service.ArrivalPlanOwnerViewService ownerViewService;

    @Autowired
    private com.pva.service.OnlyOfficeDocumentCommandService documentCommandService;

    @Autowired
    private com.pva.service.OnlyOfficeJwtService jwtService;

    @Autowired
    private com.pva.service.XlsxStyleCompactor styleCompactor;

    @Autowired
    private com.pva.service.ArrivalPlanImportService importService;

    @Autowired
    private com.pva.service.ArrivalPlanLastSaveStore lastSaveStore;

    @Autowired
    private com.pva.service.ArrivalPlanSubmitLogStore submitLogStore;

    @Autowired
    private com.pva.service.ArrivalPlanSessionBaseStore sessionBaseStore;

    @Autowired
    private com.pva.service.ArrivalPlanMcMergeService mcMergeService;

    @Autowired
    private com.pva.service.ArrivalPlanMcOverlayStore mcOverlayStore;

    /** 编辑器是否可用（前端据此决定是否显示「在线编辑」按钮）。 */
    @GetMapping("/status")
    public Result<Map<String, Object>> status() {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("enabled", props.isEnabled() && StringUtils.hasText(props.getServerUrl()));
        out.put("serverUrl", props.getServerUrl());
        out.put("editing", props.isEditingEnabled());
        return Result.success(out);
    }

    /**
     * 顶栏「保存」：对当前编辑会话的 document.key 下发 DS forcesave（与编辑器内点保存同源）。
     */
    @PostMapping("/{id}/forcesave")
    public Result<Map<String, Object>> forceSave(@PathVariable("id") String id,
                                               @RequestBody Map<String, Object> body,
                                               HttpServletRequest request) {
        if (!props.isEnabled()) {
            return Result.error("ONLYOFFICE 未启用");
        }
        String actor = username(request);
        if (!StringUtils.hasText(actor)) {
            return Result.error("请先登录");
        }
        Map<String, Object> entry = store.findRaw(id);
        if (entry == null) {
            return Result.error("存档不存在或已被删除");
        }
        if (!ArrivalPlanArchiveStore.canView(entry, actor, isAdmin(actor))) {
            return Result.error("这份到料计划没有释放给你");
        }
        String docKey = body == null || body.get("documentKey") == null
                ? "" : String.valueOf(body.get("documentKey")).trim();
        // 前端拿到的 key 可能因为 iframe 尚未就绪而为空，也可能与后端算出的不一致
        // （bust/uploadedAt 参与运算）。**以后端为准**：后端用同样的输入重算，
        // 保证发给 DS 的 key 一定就是当前会话用的那个，否则 CommandService 会返回 error:1。
        String bust = body != null && body.get("bust") != null
                ? String.valueOf(body.get("bust")).trim() : "";
        Object personalRaw = body == null ? null : body.get("personal");
        Object mcRaw = body == null ? null : body.get("mc");
        boolean mcScope = isTruthy(mcRaw == null ? null : String.valueOf(mcRaw));
        boolean personalOnly = isPersonalScope(personalRaw == null ? null : String.valueOf(personalRaw)) || mcScope;
        boolean seeAll = !mcScope && seeAllForViewer(actor, entry, personalOnly);
        String canonical = documentKey(id, actor, bust, seeAll, mcScope);
        if (!StringUtils.hasText(docKey)) {
            docKey = canonical;
        } else if (!docKey.equals(canonical)) {
            // 编辑器里正在用的 key 才是 DS 认识的会话。重算的 key 对不上时命令会失败，按钮就一直转。
            log.info("ONLYOFFICE forcesave：使用编辑器会话 key={}（后端现算 {}）",
                    docKey, canonical);
        }
        boolean ok = documentCommandService.forceSave(docKey);
        if (ok) {
            // 只有用户主动保存才允许后续 callback 写总表（插行/改格不算保存）
            markExplicitSave(id, actor);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("documentKey", docKey);
        out.put("accepted", ok);
        if (!ok) {
            return new Result<Map<String, Object>>(500,
                    "无法向文档服务器下发保存命令，请在表格内按 Ctrl+S", out);
        }
        return Result.success("已下发强制保存", out);
    }

    /**
     * 生成编辑器配置（前端直接喂给 ONLYOFFICE 的 {@code DocsAPI.DocEditor}）。
     *
     * @param id   存档 id
     * @param mode edit=可编辑（默认），view=只读
     */
    @GetMapping("/{id}/config")
    public Result<Map<String, Object>> config(@PathVariable("id") String id,
                                              @RequestParam(value = "mode", required = false) String mode,
                                              @RequestParam(value = "v", required = false) String bust,
                                              @RequestParam(value = "personal", required = false) String personal,
                                              @RequestParam(value = "mc", required = false) String mc,
                                              HttpServletRequest request) {
        if (!props.isEnabled() || !StringUtils.hasText(props.getServerUrl())) {
            return Result.error("ONLYOFFICE 未启用，请检查 pva.onlyoffice.enabled / server-url");
        }
        String actor = username(request);
        if (!StringUtils.hasText(actor)) {
            return Result.error("请先登录");
        }
        Map<String, Object> entry = store.findRaw(id);
        if (entry == null) {
            return Result.error("存档不存在或已被删除");
        }
        if (!ArrivalPlanArchiveStore.canView(entry, actor, isAdmin(actor))) {
            return Result.error("这份到料计划没有释放给你，请联系上传人");
        }
        boolean mcScope = isTruthy(mc);
        boolean personalOnly = isPersonalScope(personal) || mcScope;
        boolean seeAll = !mcScope && seeAllForViewer(actor, entry, personalOnly);
        boolean viewOnly = "view".equalsIgnoreCase(mode);
        // 列/行大纲 +/- 在 DS 里属于「编辑类」交互；permissions.edit=false 时按钮会显示但点不动。
        // 「查看」也要能点大纲：仍用 edit 界面，且 edit 权限为 true（可与改格配置解耦，见下）。
        boolean allowCellEdit = props.isEditingEnabled();
        boolean allowOutlineUi = true;

        String base = trimSlash(props.getCallbackBaseUrl());
        if (!StringUtils.hasText(base)) {
            return Result.error("未配置 pva.onlyoffice.callback-base-url（DS 回访本服务的地址）");
        }
        String token = tokenService.sign(id, actor, tokenService.nextExpiry());
        String enc = URLEncoder.encode(token, StandardCharsets.UTF_8);

        String fileName = str(entry, "fileName");
        if (!seeAll) {
            fileName = withOwnerSuffix(fileName, actor);
        }

        Map<String, Object> document = new LinkedHashMap<String, Object>();
        document.put("fileType", fileTypeOf(fileName));
        document.put("key", documentKey(id, actor, bust, seeAll, mcScope));
        document.put("title", fileName);
        String scopeQ = mcScope ? "&mc=1" : (personalOnly ? "&personal=1" : "");
        String downloadUrl = base + "/pva-api/onlyoffice/" + id + "/download?t=" + enc + scopeQ;
        String callbackUrl = base + "/pva-api/onlyoffice/" + id + "/callback?t=" + enc + scopeQ;
        document.put("url", downloadUrl);
        // 权限两处都要给（ONLYOFFICE 7.x 的判定链路比较绕）：
        //   document.permissions.edit      —— 老版本读这里，缺了会被当作只读
        //   editorConfig.permissions.edit  —— 7.x 推荐位置
        // 只配一处时，7.5 实测会出现「工具栏可点但实际只读」或「全灰」。
        boolean docEdit = allowCellEdit || (allowOutlineUi && viewOnly);
        Map<String, Object> permissions = new LinkedHashMap<String, Object>();
        permissions.put("edit", docEdit);
        permissions.put("download", true);
        permissions.put("print", true);
        document.put("permissions", permissions);

        Map<String, Object> editorConfig = new LinkedHashMap<String, Object>();
        // mode=view 时列/行大纲 +/- 常常点不动；用 edit 界面 + 关闭写权限，保留折叠交互
        editorConfig.put("mode", "edit");
        editorConfig.put("lang", "zh-CN");
        editorConfig.put("callbackUrl", callbackUrl);
        // ONLYOFFICE 7.x 起，权限应放在 editorConfig.permissions。
        // 只配 document.permissions 在 7.5 上会导致工具栏全灰（只读）。
        Map<String, Object> ecPerm = new LinkedHashMap<String, Object>();
        ecPerm.put("edit", docEdit);
        ecPerm.put("download", true);
        ecPerm.put("print", true);
        ecPerm.put("review", false);
        ecPerm.put("comment", false);
        ecPerm.put("fillForms", allowCellEdit);
        // 只读查看也需点大纲、筛选项；与 edit 脱钩
        ecPerm.put("modifyFilter", true);
        ecPerm.put("modifyContentControl", allowCellEdit);
        ecPerm.put("copy", true);
        editorConfig.put("permissions", ecPerm);
        Map<String, Object> customization = new LinkedHashMap<String, Object>();
        // ── autosave 必须关 ────────────────────────────────────────────
        // 设 true 的后果（踩过）：折叠行/列、切 Sheet、调列宽这些「视图操作」
        // 也会让 DS 自动落盘并回调我们 → 用户什么都没改，却触发一次保存。
        // 关掉后 DS 只在收到 forcesave 命令时才回调，
        // 而 forcesave 只由「顶栏保存 / Ctrl+S」发起 —— 语义最干净。
        customization.put("autosave", false);
        customization.put("forcesave", true);
        // ── 单行固定高度工具栏（降低坐标偏移风险）───────────────────────
        // compactHeader=true  → 工具栏压成一行
        // toolbarNoTabs=true  → 去掉工具栏上方的「文件/开始/插入…」页签行
        //
        // 现象是「大屏正常、小屏偏移」，所以高度相关的因素优先排查。
        // compactHeader=false 时工具栏是多行、窗口变窄会换行，工具栏高度随之变化；
        // 表格区起点跟着下移，而编辑器内部的坐标缓存未必同步更新 ——
        // 这类「布局高度不稳定」正是坐标偏移的常见诱因
        // （项目里 Luckysheet 那次也是同样的机制）。
        // 压成单行后工具栏高度恒定，减少一个变量。
        customization.put("compactHeader", true);
        customization.put("toolbarNoTabs", true);
        customization.put("uiTheme", "theme-classic-light");
        // 隐藏底部状态栏 —— 那行「所有更改已保存」只是存到了文档服务器（DS），
        // 并不代表已写回 TOP7 汇总，会误导用户直接关页面。
        // 10.0 实测：customization.statusBar 已废弃（api.js 注释写着
        // "must be deprecated. use layout.statusBar instead"），
        // 必须写在 layout.statusBar 才生效。两处都写，兼容新旧版本。
        customization.put("statusBar", false);
        customization.put("hideStatusBar", true);
        // 首次加载不展开右侧「设置」面板 —— 采购只想看表格，不需要样式面板挡视线。
        // 这是旧参数名，仍有效；新版见下面 layout.rightMenu.mode。
        customization.put("hideRightMenu", true);
        // 注意：不要启用 customization.hideRulers。
        // 它是纯装饰参数（隐藏标尺），但标尺参与 ONLYOFFICE 内部「表格区起点」的
        // 计算。CSS 把标尺藏起来了，内部偏移却可能仍按有标尺算 —— 属于
        // 不必要的风险项。排查坐标偏移时先把这类装饰性开关摘掉，减少变量。
        editorConfig.put("customization", customization);

        // ── 新版 layout：控制各元素是否显示（比 customization 更细）──────
        // 注意：layout 是"隐藏入口"而不是"禁用功能"，用户仍可从菜单里打开。
        Map<String, Object> rightMenu = new LinkedHashMap<String, Object>();
        // 右侧面板初始不可见（用户按需自行打开）
        rightMenu.put("mode", false);
        Map<String, Object> leftMenu = new LinkedHashMap<String, Object>();
        // 左侧导航面板同理
        leftMenu.put("mode", false);
        Map<String, Object> layout = new LinkedHashMap<String, Object>();
        layout.put("rightMenu", rightMenu);
        layout.put("leftMenu", leftMenu);
        // ── 关掉底部「所有更改已保存」 ───────────────────────────────
        // 10.0 实测（api.js 注释）：
        //   statusBar: { textLang, docLang, actionStatus } / false / true
        // 其中 **actionStatus 就是「操作状态」那格**，也就是「所有更改已保存」。
        // 传 false 整条隐藏不生效（DS 只接受对象），但把 actionStatus 关掉
        // 就不会再显示那句话，正是我们要的效果。
        Map<String, Object> layoutStatusBar = new LinkedHashMap<String, Object>();
        layoutStatusBar.put("actionStatus", false);
        layoutStatusBar.put("textLang", false);
        layoutStatusBar.put("docLang", false);
        layout.put("statusBar", layoutStatusBar);
        editorConfig.put("layout", layout);
        Map<String, Object> user = new LinkedHashMap<String, Object>();
        user.put("id", ArrivalPlanArchiveFilter.plainName(actor));
        user.put("name", actor);
        editorConfig.put("user", user);
        // ── 协同模式：必须 fast ─────────────────────────────────────────
        // 7.5.x：fast 模式下 Excel 自带的列/行分组 +/- 会显示但点不动，
        //        当时的绕法是强制 strict（见 ArrivalPlanSheetOutlineMetaService）。
        // 8.0+：分组折叠已修复，反而是 **strict 模式下点击无响应**。
        // 现场 DS 已升到 10.0.0.169 —— 再写 strict 就会出现「折叠按钮点了动不了」。
        // 这里用 fast，并用 change=false 禁止用户切回（切换会重建会话）。
        Map<String, Object> coEditing = new LinkedHashMap<String, Object>();
        coEditing.put("mode", "fast");
        coEditing.put("change", false);
        editorConfig.put("coEditing", coEditing);

        Map<String, Object> cfg = new LinkedHashMap<String, Object>();
        cfg.put("document", document);
        cfg.put("documentType", "spreadsheet");
        cfg.put("editorConfig", editorConfig);
        // 刻意不传 width / height：让编辑器 100% 贴合占位 div（由 CSS 保证）。
        // 传 '100%' 会让 ONLYOFFICE 反复测量父容器，尺寸刚变的那一帧
        // 会测到中间值 → 内部坐标缓存偏一行，点击选中上面那个格子。
        cfg.put("type", "desktop");

        // ONLYOFFICE 8.0+ / 10.0：容器开了 JWT_ENABLED 就必须带签名，
        // 且 10.x 把 token 放在 config 顶层（不是 document.token）。
        // 容器 JWT 关着时 signConfig 返回 null，这里就不写字段 —— 两个版本共用一份代码。
        String jwt = jwtService.signConfig(document, editorConfig);
        if (StringUtils.hasText(jwt)) {
            cfg.put("token", jwt);
            log.info("ONLYOFFICE config 已附加 JWT（DS jwt-enabled=true）id={}", id);
        }

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("apiJs", trimSlash(props.getServerUrl()) + "/web-apps/apps/api/documents/api.js");
        out.put("config", cfg);
        out.put("editable", allowCellEdit);
        out.put("seeAll", seeAll);
        out.put("rowScope", mcScope
                ? "基表共享，仅本人填写行"
                : (seeAll ? "全部行" : "仅「采购 = " + ArrivalPlanArchiveFilter.plainName(actor) + "」的行"));

        // ── 诊断：把 DS 将要访问的地址 + 本机自检结果写日志 ──────────
        // 出问题时看这几条即可判断「地址配错」还是「网络不通」
        log.info("ONLYOFFICE config 生成: id={} viewer={} seeAll={} allowCellEdit={} viewOnly={}",
                id, actor, seeAll, allowCellEdit, viewOnly);
        log.info("ONLYOFFICE document.key = {}", document.get("key"));
        log.info("ONLYOFFICE downloadUrl = {}", downloadUrl);
        log.info("ONLYOFFICE callbackUrl = {}", callbackUrl);
        // 不要在这里再去 GET downloadUrl。那次自检读超时只有 8 秒，超时后会把
        // 正在写给文档服务的同一个下载掐断，编辑器就报 errorCode -4。
        // 记下打开时的视图：管理员稍后保存时，只把相对这份基线改过的格子写回总表。
        // MC 模式不需要：保存走 mc-view 基线。
        if (!mcScope) {
            try {
                byte[] opened = ownerViewService.openFromCache(id, actor, seeAll);
                sessionBaseStore.save(id, actor, seeAll, opened);
            } catch (Exception e) {
                log.warn("记录打开时基线失败 id={} viewer={}: {}", id, actor, e.getMessage());
            }
        }

        return Result.success(out);
    }

    /**
     * DS 拉取文件（**不走登录态，走 HMAC token**）。
     *
     * <p>返回**个人视图**：别人的行被隐藏并清空，本人行原样保留。</p>
     */
    @GetMapping("/{id}/download")
    public void download(@PathVariable("id") String id,
                         @RequestParam(value = "t", required = false) String token,
                         @RequestParam(value = "personal", required = false) String personal,
                         @RequestParam(value = "mc", required = false) String mc,
                         HttpServletResponse response) {
        String viewer = tokenService.verify(token, id);
        if (!StringUtils.hasText(viewer)) {
            log.warn("ONLYOFFICE 下载被拒绝 id={}（令牌无效）", id);
            writeText(response, HttpServletResponse.SC_FORBIDDEN, "链接已失效，请重新打开");
            return;
        }
        try {
            Map<String, Object> entry = store.findRaw(id);
            if (entry == null) {
                log.warn("ONLYOFFICE 下载 404 存档不存在 id={}", id);
                writeText(response, HttpServletResponse.SC_NOT_FOUND, "存档不存在");
                return;
            }
            boolean mcScope = isTruthy(mc);
            boolean personalOnly = isPersonalScope(personal);
            boolean seeAll = !mcScope && seeAllForViewer(viewer, entry, personalOnly);
            long t0 = System.currentTimeMillis();
            byte[] viewData;
            if (mcScope) {
                // MC 视图 = 基础包 + 本人增量，文件小，现场生成可接受（首次几秒）
                viewData = mcMergeService.personalView(id,
                        ArrivalPlanArchiveFilter.plainName(viewer));
            } else {
                // 只读上传/保存时已经生成好的缓存，不在 DS 下载这条请求里现场生成。
                viewData = ownerViewService.openFromCache(id, viewer, seeAll);
            }
            if (viewData == null) {
                log.info("ONLYOFFICE 下发跳过（缓存还没有） id={} viewer={} 耗时={}ms",
                        id, viewer, System.currentTimeMillis() - t0);
                writeText(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE,
                        "还没有这份视图。视图只在上传、本人保存到料计划、汇总页保存时生成");
                return;
            }
            log.info("ONLYOFFICE 下发缓存 id={} viewer={} {}KB 耗时={}ms",
                    id, viewer, viewData.length / 1024, System.currentTimeMillis() - t0);

            String name = str(entry, "fileName");
            if (!seeAll) {
                name = withOwnerSuffix(name, viewer);
            }
            String encoded = URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20");
            response.setContentType(
                    "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setContentLength(viewData.length);
            response.setHeader("Content-Disposition", "inline; filename*=UTF-8''" + encoded);
            response.setHeader("Cache-Control", "private, no-store");
            response.getOutputStream().write(viewData);
        } catch (FileNotFoundException e) {
            writeText(response, HttpServletResponse.SC_NOT_FOUND, e.getMessage());
        } catch (Exception e) {
            log.warn("ONLYOFFICE 下发失败 id={}: {}", id, e.getMessage());
            writeText(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "下发失败：" + e.getMessage());
        }
    }

    /**
     * DS 保存回调。
     *
     * <p>DS 在「所有用户关闭编辑器」或「强制保存」时，POST {@code {status, url, key}}，
     * {@code url} 指向 DS 上那份编辑后的文件，后端去下载再合并回主文件。</p>
     *
     * <p>必须返回 {@code {"error":0}}，否则 DS 会一直重试。</p>
     */
    @PostMapping("/{id}/callback")
    public void callback(@PathVariable("id") String id,
                         @RequestParam(value = "t", required = false) String token,
                         @RequestParam(value = "personal", required = false) String personal,
                         @RequestParam(value = "mc", required = false) String mc,
                         @RequestBody(required = false) Map<String, Object> body,
                         HttpServletResponse response) {
        Map<String, Object> ack = new LinkedHashMap<String, Object>();
        ack.put("error", 0);
        String viewer = tokenService.verify(token, id);
        if (!StringUtils.hasText(viewer)) {
            // 令牌无效时也要给 DS 回 0，否则它会无限重试；只是不落盘
            log.warn("ONLYOFFICE 回调令牌无效 id={}", id);
            writeJson(response, ack);
            return;
        }
        int status = body == null ? 0 : toInt(body.get("status"), 0);
        String fileUrl = body == null ? "" : String.valueOf(
                body.get("url") == null ? "" : body.get("url")).trim();
        // DS 开 JWT 时，回调体里会带 token。校验失败必须拒绝落盘
        // （否则任何人伪造 status=2 + url 就能改总表）。
        if (jwtService.isEnabled()) {
            String dsJwt = body == null || body.get("token") == null
                    ? "" : String.valueOf(body.get("token")).trim();
            if (!jwtService.verifyCallback(dsJwt)) {
                log.warn("ONLYOFFICE 回调 JWT 校验失败 id={} status={}", id, status);
                writeJson(response, ack);
                return;
            }
        }
        // 只有 forcesave（status=6）才写总表。
        // status=6 只由「右上角保存 / Ctrl+S」下发的 forcesave 命令产生。
        // status=2（关闭、缩放、折叠、DS 自己落盘）一律不校验、不写、不弹窗。
        if (status != STATUS_FORCE_SAVE) {
            if (status == STATUS_READY_FOR_SAVE) {
                log.info("ONLYOFFICE 忽略非主动保存回调 id={} actor={} status={}",
                        id, viewer, status);
            }
            writeJson(response, ack);
            return;
        }
        if (!StringUtils.hasText(fileUrl)) {
            log.warn("ONLYOFFICE 回调缺少 url id={} status={}", id, status);
            writeJson(response, ack);
            return;
        }
        long tCallback0 = System.currentTimeMillis();
        try {
            byte[] edited = fetch(fileUrl);
            // 诊断：把编辑器保存回来的原始文件留一份，用于排查「插行被当成改值」。
            // 设置 -Dpva.oo.debug=true 才写，平时零开销。
            if (Boolean.getBoolean("pva.oo.debug")) {
                try {
                    java.io.File dir = new java.io.File("data/arrival-plan-archive/debug");
                    if (dir.exists() || dir.mkdirs()) {
                        java.io.File f = new java.io.File(dir,
                                id + "__" + com.pva.util.PvaDateTimes.nowExportStamp() + ".xlsx");
                        try (java.io.FileOutputStream fo = new java.io.FileOutputStream(f)) {
                            fo.write(edited);
                        }
                        log.info("ONLYOFFICE 调试转储 saved={} size={}", f.getPath(), edited.length);
                    }
                } catch (Exception ignore) {
                    // 诊断失败不影响正常保存
                }
            }
            Map<String, Object> entry = store.findRaw(id);
            if (entry == null) {
                writeJson(response, ack);
                return;
            }
            // ── MC 保存：基表只读校验 + 增量文件，同步做完（增量小，秒级）──
            if (isTruthy(mc)) {
                writeJsonAndFlush(response, ack);
                String me = ArrivalPlanArchiveFilter.plainName(viewer);
                // 与管理员/采购保存共用同一把存档锁：MC 保存只写本人增量，
                // 合并时按锁顺序把各人的行叠上去，后保存的人不会覆盖先保存的人。
                java.util.concurrent.locks.ReentrantLock queue = store.writeLock(id);
                queue.lock();
                try {
                    rememberSave(id, viewer, "processing", 0, 0, null, null, null);
                    byte[] baseline = mcMergeService.personalView(id, me);
                    Map<String, Object> detail = mcMergeService.saveFromEditor(
                            id, me, edited, baseline);
                    int rows = detail.get("appendedRows") instanceof Number
                            ? ((Number) detail.get("appendedRows")).intValue() : 0;
                    List<Map<String, Object>> changes = new ArrayList<Map<String, Object>>();
                    Map<String, Object> hit = new LinkedHashMap<String, Object>();
                    hit.put("sheet", "我的填写区");
                    hit.put("message", "贴入/更新 " + rows + " 行");
                    changes.add(hit);
                    Object sheets = detail.get("sheets");
                    if (sheets instanceof List) {
                        for (Object s : (List<?>) sheets) {
                            Map<String, Object> sh = new LinkedHashMap<String, Object>();
                            sh.put("sheet", String.valueOf(s));
                            sh.put("message", "导入/更新 SHEET " + s);
                            changes.add(sh);
                        }
                    }
                    submitLogStore.append(id, viewer, "mc", "merged", rows, 0, "", changes);
                    // MC 行可能分给任意采购：必须按最新合并视图重做全部采购视图。
                    ownerViewService.refreshAfterMcSave(id, me);
                    rememberSave(id, viewer, "merged", rows, 0, null, null, null);
                } catch (IllegalArgumentException e) {
                    List<Map<String, Object>> blockedModel = new ArrayList<Map<String, Object>>();
                    Map<String, Object> hit = new LinkedHashMap<String, Object>();
                    hit.put("message", e.getMessage());
                    blockedModel.add(hit);
                    rememberSave(id, viewer, "modelRejected", 0, 0, null, blockedModel, null);
                    log.info("MC 保存被拒 id={} mc={} {}", id, me, e.getMessage());
                } catch (Exception e) {
                    log.warn("MC 保存失败 id={} mc={}: {}", id, me, e.getMessage(), e);
                    rememberSave(id, viewer, "error", 0, 0, null, null,
                            java.util.Collections.singletonList("保存失败：" + e.getMessage()));
                } finally {
                    queue.unlock();
                }
                return;
            }
            boolean personalOnly = isPersonalScope(personal);
            boolean seeAll = seeAllForViewer(viewer, entry, personalOnly);
            // 管理员/上传人可以新增到料行（维护整份权威数据）；
            // 采购只允许改已有到料行 —— 新增行会被拦下并记入 blockedInserts。
            boolean allowInsertRows = seeAll;
            ArrivalPlanArchiveStore.ArchiveFile raw = store.read(id);
            final byte[] fetched = edited;
            final long tAck = System.currentTimeMillis();

            // 同一次 Ctrl+S / 按钮可能让 DS 回调两次，8 秒内只处理第一笔。
            String gate = id + "|" + ArrivalPlanArchiveFilter.plainName(viewer);
            long nowMs = System.currentTimeMillis();
            boolean[] skipDup = new boolean[] { false };
            saveInflight.compute(gate, (k, prev) -> {
                if (prev != null && nowMs - prev < 8000L) {
                    skipDup[0] = true;
                    return prev;
                }
                return nowMs;
            });
            if (skipDup[0]) {
                log.info("忽略重复 forcesave id={} actor={}", id, viewer);
                writeJson(response, ack);
                return;
            }

            // ── 立即应答 DS，把合并丢到后台 ────────────────────────
            // 之前是在 callback 里同步跑完整个合并（大表 40~80 秒）才回复，
            // DS 一直等 → 编辑器一直转圈，前端还要再轮询几十秒。
            // 现在：先回 {"error":0}（DS 认为保存完成，编辑器立刻显示「已保存」），
            // 后台线程做合并/校验，结果写进 last-save 供前端极快查到。
            writeJsonAndFlush(response, ack);
            // 先落一个「处理中」状态：前端第一次轮询就能看到 saving=true，
            // 好立刻显示「正在写回总表」而不是傻等。
            // 「queued」= 已收到编辑器文件、排队等锁，不在页面上挂「提交中」。
            rememberSave(id, viewer, "queued", 0, 0, null, null, null);
            // 同一份存档进公平队列：上一个人把行写进总表并生成新视图之后，下一个人再合。
            savePool.submit(() -> {
                try {
                    rememberSave(id, viewer, "processing", 0, 0, null, null, null);
                    runMergeAndWrite(id, viewer, entry, raw, fetched,
                            seeAll, allowInsertRows, tAck);
                } catch (Exception e) {
                    log.warn("ONLYOFFICE 后台合并失败 id={} actor={}: {}",
                            id, viewer, e.getMessage(), e);
                    rememberSave(id, viewer, "error", 0, 0, null, null,
                            java.util.Collections.singletonList(
                                    "保存失败：" + e.getMessage()));
                }
            });
            return;
        } catch (Exception e) {
            log.warn("ONLYOFFICE 保存失败 id={} actor={}: {}", id, viewer, e.getMessage());
        }
        writeJson(response, ack);
    }

    /** 同一人 8 秒内的重复 forcesave 只处理一次。 */
    private final java.util.concurrent.ConcurrentHashMap<String, Long> saveInflight =
            new java.util.concurrent.ConcurrentHashMap<String, Long>();

    /** 后台合并线程池。同一份存档再由 {@link ArrivalPlanArchiveStore#writeLock} 排成一队。 */
    private final java.util.concurrent.ExecutorService savePool =
            java.util.concurrent.Executors.newFixedThreadPool(2, r -> {
                Thread t = new Thread(r, "aps-oo-save");
                t.setDaemon(true);
                return t;
            });

    /**
     * 真正的合并 + 写主文件（在后台线程里跑）。
     *
     * <p>结果一律写入 last-save，前端轮询即可「极快」拿到成功或校验失败，
     * 不再依赖 DS 的 callback 时序。</p>
     */
    private void runMergeAndWrite(String id, String viewer, Map<String, Object> entry,
                                  ArrivalPlanArchiveStore.ArchiveFile raw, byte[] edited,
                                  boolean seeAll, boolean allowInsertRows, long tStart) {
        byte[] next;
        int procWritten = -1;
        int procInserted = 0;
        java.util.concurrent.locks.ReentrantLock queue = store.writeLock(id);
        queue.lock();
        try {
            // 排队拿到锁之后再读总表。不能用回调刚进来时的快照，
            // 否则两个人同时保存会各写各的，后写完的把先写完的行盖掉。
            ArrivalPlanArchiveStore.ArchiveFile fresh = store.read(id);
            byte[] masterNow = fresh.getData() != null ? fresh.getData()
                    : (raw == null ? null : raw.getData());
            log.info("ONLYOFFICE 保存开始排队执行 id={} actor={} seeAll={}", id, viewer, seeAll);
            java.util.List<java.util.Map<String, Object>> cellChanges = null;
            // 有效总表 = 基表 + MC 增量（没有增量时就是总表本身）
            byte[] effective = mcMergeService == null ? masterNow
                    : mcMergeService.mergedOrRaw(id, masterNow);
            if (seeAll) {
                // 管理员打开汇总页后，采购/MC 可能已经把行写进共享层。
                // 只把相对「打开时基线」改过的格子写回当前有效总表，避免整表覆盖把别人的保存盖掉。
                // 管理员保存 = 固化：MC 增量随新总表并入基表，overlay 清空。
                byte[] openedBase = sessionBaseStore.load(id, viewer, true);
                if (openedBase == null) {
                    openedBase = sheetCache.getOwnerView(id, "_all");
                }
                if (openedBase == null) {
                    openedBase = effective;
                }
                com.pva.service.ArrivalPlanWorkbookDiff.ApplyResult applied =
                        com.pva.service.ArrivalPlanWorkbookDiff.applyAdminEdits(
                                effective, openedBase, edited);
                next = compactBeforeWrite(id, applied.bytes);
                cellChanges = applied.changes;
                procWritten = applied.changes == null ? 0 : applied.changes.size();
                log.info("ONLYOFFICE 保存（整表按格合并） id={} actor={} 改动格={} size={} -> {}",
                        id, viewer, procWritten, edited.length, next.length);
                rememberSave(id, viewer, "all", procWritten, 0, null, null, null);
            } else {
                ArrivalPlanEditorMergeService.MergeResult mr;
                String summarySheet = ArrivalPlanArchiveFilter.pickSummarySheetFromEntry(entry);
                try {
                    String sheet = summarySheet;
                    byte[] baseline = com.pva.service.ArrivalPlanProcurementRowGuard
                            .ownerBaseline(sheetCache, id, viewer, effective);
                    byte[] master = ownerViewService.compactionForMerge(id, effective);
                    java.util.List<java.util.Map<String, Object>> blocked =
                            importService.probeProcurementNewRows(
                                    baseline, master, edited, viewer, sheet);
                    if (!blocked.isEmpty()) {
                        java.util.Map<String, Object> hit = blocked.get(0);
                        rememberSave(id, viewer, "rejected", 0, 0,
                                blocked, null,
                                java.util.Collections.singletonList(String.valueOf(hit.get("message"))));
                        log.info("保存被排队后的校验拦截（新增行） id={} actor={} {}",
                                id, viewer, hit.get("message"));
                        return;
                    }
                    // 编辑器打开的是瘦身视图；主表也先瘦身，两边样式索引体系才一致
                    mr = mergeService.merge(master, edited, viewer, allowInsertRows, summarySheet);
                } catch (com.pva.service.ArrivalPlanRowCountChangedException ex) {
                    // 采购新增行 → 整次保存取消，主文件不动；把明细记下来给前端弹窗
                    log.warn("ONLYOFFICE 保存被拒（行数变动） id={} actor={}: {}",
                            id, viewer, ex.getMessage());
                    rememberSave(id, viewer, "rejected", 0, 0,
                            ex.getBlockedInserts(), null, null);
                    return;
                } catch (com.pva.service.ArrivalPlanModelEditRejectedException ex) {
                    // 改了「非到料计划行」→ 整次保存取消，弹窗说明是哪一行
                    log.warn("ONLYOFFICE 保存被拒（改动非到料行） id={} actor={}: {}",
                            id, viewer, ex.getMessage());
                    rememberSave(id, viewer, "modelRejected", 0, 0,
                            null, ex.getBlockedModelEdits(), null);
                    return;
                }
                next = mr.bytes;
                procWritten = mr.written;
                procInserted = mr.insertedRows;
                log.info("ONLYOFFICE 保存（按行合并） id={} actor={} 写入={} 新增行={} 拦截新增={} sheets={}",
                        id, viewer, mr.written, mr.insertedRows,
                        mr.detail == null ? 0 : mr.detail.blockedInserts.size(),
                        mr.writtenBySheet);
                rememberSave(id, viewer, "merged", mr.written, mr.insertedRows,
                        mr.detail == null ? null : mr.detail.blockedInserts,
                        mr.detail == null ? null : mr.detail.blockedModelEdits,
                        mr.detail == null ? null : mr.detail.skipped);
                cellChanges = mr.detail == null ? null : mr.detail.cellChanges;
            }
            log.info("ONLYOFFICE merge 完成 id={} actor={} 后台耗时={}ms",
                    id, viewer, System.currentTimeMillis() - tStart);
            boolean touchMaster = seeAll || procWritten > 0 || procInserted > 0;
            if (touchMaster) {
                if (seeAll) {
                    // 管理员基于合并视图保存 = 固化：MC 增量已并入新总表，清空增量。
                    mcMergeService.foldIntoMaster(id);
                } else {
                    // 采购保存基于合并视图合并，但只把「相对合并视图的格子改动」写回
                    // 总表基表 —— MC 行留在增量里，不固化。
                    next = mcMergeService.applyCellChangesToMaster(
                            id, masterNow, effective, next);
                }
                String backup = sheetCache.replaceArchive(id, next);
                log.info("ONLYOFFICE 已覆盖主文件 id={} backup={} 总耗时={}ms",
                        id, backup, System.currentTimeMillis() - tStart);
                submitLogStore.append(id, viewer, "online", seeAll ? "all" : "merged",
                        procWritten < 0 ? 0 : procWritten, procInserted, backup, cellChanges);
                // 锁还没放：先把汇总视图和本人视图生成完，队列里的下一个人读到的才是这份新总表。
                ownerViewService.refreshAfterSaveNow(id, viewer, seeAll);
                try {
                    byte[] refreshed = ownerViewService.openFromCache(id, viewer, seeAll);
                    sessionBaseStore.save(id, viewer, seeAll, refreshed);
                } catch (Exception ignore) {
                    // 基线刷新失败不影响本次保存
                }
            } else if (!seeAll) {
                log.info("ONLYOFFICE 采购保存无改动，跳过写主文件 id={}", id);
            }
        } catch (Exception e) {
            log.warn("ONLYOFFICE 合并写入失败 id={} actor={}: {}", id, viewer, e.getMessage(), e);
            rememberSave(id, viewer, "error", 0, 0, null, null,
                    java.util.Collections.singletonList("保存失败：" + e.getMessage()));
        } finally {
            queue.unlock();
        }
    }

    /**
     * 最近一次编辑器保存的合并结果（含被拒绝的改动）。
     *
     * <p>为什么需要这个接口：ONLYOFFICE 的保存是 <b>文档服务器回调</b>我们的
     * {@code /callback}，浏览器端完全不知道保存成功与否，更不知道哪些行被
     * 业务规则拒绝了（采购新增行 / 改坏机种格）。所以把最近一次结果缓存起来，
     * 前端保存后轮询这里，把拒绝明细弹给用户。</p>
     */
    @GetMapping("/{id}/last-save")
    public Result<Map<String, Object>> lastSave(@PathVariable("id") String id,
                                                HttpServletRequest request) {
        String actor = username(request);
        Map<String, Object> entry = store.findRaw(id);
        if (entry == null) {
            return Result.error("存档不存在或已被删除");
        }
        if (!ArrivalPlanArchiveStore.canView(entry, actor, isAdmin(actor))) {
            return Result.error("这份到料计划没有释放给你");
        }
        String saveKey = id + "\0" + ArrivalPlanArchiveFilter.plainName(actor);
        Map<String, Object> last = lastSaveByArchive.get(saveKey);
        if (last == null) {
            last = lastSaveStore.get(id, actor);
        }
        if (last == null) {
            return Result.success(null);
        }
        // 只给「本人那次保存」的结果：别人保存的明细跟他无关，也不该外泄。
        String owner = String.valueOf(last.get("viewer") == null ? "" : last.get("viewer"));
        if (!ArrivalPlanArchiveFilter.plainName(owner)
                .equalsIgnoreCase(ArrivalPlanArchiveFilter.plainName(actor))) {
            Map<String, Object> empty = new LinkedHashMap<String, Object>();
            empty.put("mine", false);
            return Result.success(empty);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>(last);
        out.put("mine", true);
        return Result.success(out);
    }

    /** 存档 id -> 最近一次保存结果（内存即可，重启丢失无影响）。 */
    private final java.util.concurrent.ConcurrentHashMap<String, Map<String, Object>> lastSaveByArchive =
            new java.util.concurrent.ConcurrentHashMap<String, Map<String, Object>>();

    /**
     * 记录一次保存结果，供 {@link #lastSave} 查询。
     *
     * @param blockedInserts   被拒绝的新增行（含 sheet / partNo）
     * @param blockedModelEdits 被拒绝的机种格改动
     */
    private void rememberSave(String id, String viewer, String type,
                              int written, int insertedRows,
                              List<Map<String, Object>> blockedInserts,
                              List<Map<String, Object>> blockedModelEdits,
                              List<String> skipped) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("viewer", viewer);
        m.put("type", type);
        m.put("written", written);
        m.put("insertedRows", insertedRows);
        m.put("blockedInserts", blockedInserts == null ? new ArrayList<>() : blockedInserts);
        m.put("blockedModelEdits", blockedModelEdits == null ? new ArrayList<>() : blockedModelEdits);
        m.put("skipped", skipped == null ? new ArrayList<String>() : skipped);
        m.put("at", System.currentTimeMillis());
        lastSaveByArchive.put(id + "\0" + ArrivalPlanArchiveFilter.plainName(viewer), m);
        // 排队/落盘中的握手状态不落盘，避免重启后永远显示「处理中」。
        if ("processing".equals(type) || "saving".equals(type)) {
            return;
        }
        try {
            lastSaveStore.put(id, m);
        } catch (IOException e) {
            log.warn("last-save 落盘失败 id={}: {}", id, e.getMessage());
        }
    }

    // ── 工具 ──────────────────────────────────────────────

    /**
     * 写回前瘦身：只删 styles.xml 里没人引用的命名样式，显示效果不变。
     * 失败就原样返回，绝不让「优化」把保存搞失败。
     */
    private byte[] compactBeforeWrite(String id, byte[] bytes) {
        try {
            return styleCompactor.compact(bytes).data;
        } catch (Exception e) {
            log.warn("保存前样式瘦身失败 id={}，按原样写回: {}", id, e.getMessage());
            return bytes;
        }
    }

    private static String username(HttpServletRequest request) {
        Object u = request == null ? null : request.getAttribute(PvaAuthInterceptor.ATTR_USERNAME);
        return u == null ? "" : String.valueOf(u).trim();
    }

    private static boolean isPersonalScope(String personal) {
        if (personal == null) {
            return false;
        }
        String p = personal.trim();
        return "1".equals(p) || "true".equalsIgnoreCase(p);
    }

    private static boolean isTruthy(String v) {
        if (v == null) {
            return false;
        }
        String p = v.trim();
        return "1".equals(p) || "true".equalsIgnoreCase(p);
    }

    /** 个人页 {@code personal=1}：即便管理员也只下发明细行并按采购合并。 */
    private static boolean seeAllForViewer(String viewer, Map<String, Object> entry,
                                          boolean personalOnly) {
        if (personalOnly) {
            return false;
        }
        return isAdmin(viewer) || isUploader(entry, viewer);
    }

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

    private static boolean isUploader(Map<String, Object> entry, String actor) {
        if (entry == null) {
            return false;
        }
        String uploader = str(entry, "uploadedBy");
        return !uploader.isEmpty() && ArrivalPlanArchiveFilter.plainName(uploader)
                .equalsIgnoreCase(ArrivalPlanArchiveFilter.plainName(actor));
    }

    private static String str(Map<String, Object> map, String key) {
        if (map == null || map.get(key) == null) {
            return "";
        }
        return String.valueOf(map.get(key)).trim();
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

    private static String trimSlash(String s) {
        if (!StringUtils.hasText(s)) {
            return "";
        }
        String t = s.trim();
        while (t.endsWith("/")) {
            t = t.substring(0, t.length() - 1);
        }
        return t;
    }

    private static String fileTypeOf(String name) {
        int dot = name == null ? -1 : name.lastIndexOf('.');
        if (dot < 0 || dot >= name.length() - 1) {
            return "xlsx";
        }
        return name.substring(dot + 1).toLowerCase(java.util.Locale.ROOT);
    }

    /**
     * 文档 key：DS 用它判断「是不是同一份在用文档」。
     *
     * <p>同一个人、同一视角要固定（协同编辑依赖它），但**换版本时必须变**，
     * 否则用户看不到最新内容。{@code bust} 是前端传入的缓存穿透参数，调试期用它
     * 强制 DS 重新拉取。</p>
     *
     * <p>汇总页（{@code seeAll}，整本）和个人到料计划（按采购裁行）必须是两把 key。
     * 以前两页都用「登录人名 + 个人缓存时间」，DS 会复用先打开的那份。
     * 上传人不是采购时，个人页是空表；再开汇总在线编辑仍是那份空表。</p>
     */
    private String documentKey(String id, String viewer, String bust, boolean seeAll) {
        return documentKey(id, viewer, bust, seeAll, false);
    }

    private String documentKey(String id, String viewer, String bust, boolean seeAll, boolean mc) {
        Map<String, Object> entry = store.findRaw(id);
        String uploadedAt = str(entry, "uploadedAt");
        String size = str(entry, "size");
        String who = ArrivalPlanArchiveFilter.plainName(viewer);
        String scope = mc ? "mc" : (seeAll ? "all" : "mine");
        String cacheKey = seeAll ? "_all" : who;
        long viewMtime = sheetCache.ownerViewModifiedMs(id, cacheKey);
        if (mc) {
            // MC 视图文件在 mc-view 目录，mtime 直接取文件（没有增量时=基础包时间）
            viewMtime = mcMergeService.viewMtime(id, who);
        }
        // s1：发版后让文档服务器丢掉「上次下载失败」的旧钥匙，重新来取磁盘上的现成文件。
        // 不改视图内容，只换钥匙。
        String raw = id + "|" + who + "|" + scope
                + "|" + uploadedAt + "|" + size
                + "|" + viewMtime
                + "|s2"
                + (StringUtils.hasText(bust) ? "|" + bust.trim() : "");
        return java.util.UUID.nameUUIDFromBytes(
                raw.getBytes(StandardCharsets.UTF_8)).toString().replace("-", "").substring(0, 20);
    }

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

    /** 从 DS 下载编辑后的文件（内网直连，超时给足）。 */
    private static byte[] fetch(String url) throws IOException {
        java.net.HttpURLConnection conn = null;
        try {
            conn = (java.net.HttpURLConnection) new java.net.URL(url).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(120000);
            int code = conn.getResponseCode();
            if (code < 200 || code >= 300) {
                throw new IOException("从文档服务器下载失败 HTTP " + code);
            }
            try (java.io.InputStream in = conn.getInputStream()) {
                return readAll(in);
            }
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static byte[] readAll(java.io.InputStream in) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(1 << 20);
        byte[] buf = new byte[65536];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private static void writeJson(HttpServletResponse response, Object body) {
        writeJsonAndFlush(response, body);
    }

    /** DS 回调：写完立刻 flush，避免 merge 之后还被同步任务拖住 HTTP 收尾。 */
    private static void writeJsonAndFlush(HttpServletResponse response, Object body) {
        try {
            response.setContentType("application/json;charset=UTF-8");
            response.setStatus(HttpServletResponse.SC_OK);
            response.getOutputStream().write(
                    new com.fasterxml.jackson.databind.ObjectMapper()
                            .writeValueAsBytes(body));
            response.flushBuffer();
        } catch (Exception e) {
            log.debug("写回 JSON 失败: {}", e.getMessage());
        }
    }

    private static void writeText(HttpServletResponse response, int status, String message) {
        try {
            response.setStatus(status);
            response.setContentType("text/plain;charset=UTF-8");
            response.getOutputStream().write(message.getBytes(StandardCharsets.UTF_8));
        } catch (Exception e) {
            log.debug("写回错误信息失败: {}", e.getMessage());
        }
    }
}