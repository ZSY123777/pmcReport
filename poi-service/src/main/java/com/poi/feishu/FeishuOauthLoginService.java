package com.poi.feishu;

import com.alibaba.fastjson.JSONObject;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.poi.auth.FileVaultAuthCookies;
import com.poi.entity.FeishuOauthUser;
import com.poi.entity.FileVaultUser;
import com.poi.mapper.FeishuOauthUserMapper;
import com.poi.mapper.FileVaultUserMapper;
import com.poi.service.FileVaultAuthService;
import com.poi.service.PortalAccessService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.util.UriComponentsBuilder;

import javax.servlet.http.HttpServletRequest;
import java.net.URI;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 飞书授权码登录：换 token → 落档案 → <b>对齐已有系统账号</b> → 签发与密码登录同一套会话。
 * <p>不自动建号。同一人按飞书工号（user_id，如 E259C4）和姓名一起判定，不按 open_id。
 * 姓名前的 ★ 忽略，与系统本名视为同一人。
 * 工号和姓名对不上时仍然放行，把异常写入登录日志并私信赖金荣。
 * 对不上任何人时仍允许登录，不分配角色，因此看不到任何页面。</p>
 */
@Slf4j
@Service
public class FeishuOauthLoginService {

    private static final long STATE_TTL_MS = 10 * 60 * 1000L;
    private static final long TICKET_TTL_MS = 2 * 60 * 1000L;
    private static final SecureRandom RANDOM = new SecureRandom();

    @Autowired
    private FeishuProperties feishuProperties;
    @Autowired
    private FeishuOauthClient oauthClient;
    @Autowired
    private FeishuOauthUserMapper feishuOauthUserMapper;
    @Autowired
    private FileVaultUserMapper fileVaultUserMapper;
    @Autowired
    private FileVaultAuthService fileVaultAuthService;
    @Autowired
    private PortalAccessService portalAccessService;

    private final ConcurrentHashMap<String, StatePayload> pendingStates = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, TicketPayload> pendingTickets = new ConcurrentHashMap<>();

    public boolean isEnabled() {
        FeishuProperties.Oauth cfg = oauthConfig();
        return cfg.isEnabled() && StringUtils.hasText(resolveAppId()) && StringUtils.hasText(resolveAppSecret());
    }

    public Map<String, Object> status() {
        Map<String, Object> out = new LinkedHashMap<>();
        FeishuProperties.Oauth cfg = oauthConfig();
        out.put("enabled", cfg.isEnabled());
        out.put("configured", StringUtils.hasText(resolveAppId()) && StringUtils.hasText(resolveAppSecret()));
        out.put("redirectUri", resolveRedirectUri());
        out.put("frontendSuccessUrl", resolveFrontendSuccessUrl());
        out.put("appName", resolveAppName());
        return out;
    }

    /**
     * 开始授权。带有效 Cookie 时直接回 {@code return_to}，不再跳飞书。
     * {@code return_to} 用于登录后回到发起页同源（避免 localhost 与 127.0.0.1 分源丢 token）。
     */
    public String beginAuthorize(String returnTo, HttpServletRequest request) {
        if (!isEnabled()) {
            throw new IllegalStateException("飞书登录未启用或未配置 App ID/Secret（feishu.oauth 或 feishu.dm）");
        }
        String safeReturn = sanitizeReturnTo(returnTo);
        if (hasLiveSession(request)) {
            log.info("飞书授权跳过：浏览器已有有效会话，直接回 {}", safeReturn);
            return safeReturn;
        }
        purgeExpired();
        String state = randomHex(16);
        pendingStates.put(state, new StatePayload(System.currentTimeMillis() + STATE_TTL_MS, safeReturn));
        return oauthClient.buildAuthorizeUrl(resolveAppId(), resolveRedirectUri(), state);
    }

    /** Cookie 或专用请求头里已有本系统登录，就不再去飞书。 */
    private boolean hasLiveSession(HttpServletRequest request) {
        if (request == null) {
            return false;
        }
        String cookieToken = FileVaultAuthCookies.readToken(request);
        if (StringUtils.hasText(cookieToken)
                && StringUtils.hasText(fileVaultAuthService.validateToken(cookieToken.trim(), request))) {
            return true;
        }
        String headerToken = request.getHeader(FileVaultAuthCookies.AUTH_HEADER);
        return StringUtils.hasText(headerToken)
                && StringUtils.hasText(fileVaultAuthService.validateToken(headerToken.trim(), request));
    }

    /** @deprecated 兼容旧调用；请用 {@link #beginAuthorize(String, HttpServletRequest)} */
    public String beginAuthorize() {
        return beginAuthorize(null, null);
    }

    @Transactional(rollbackFor = Exception.class)
    public String completeLogin(String code, String state, HttpServletRequest request) {
        long t0 = System.currentTimeMillis();
        if (!isEnabled()) {
            throw new IllegalStateException("飞书登录未启用或未配置");
        }
        if (!StringUtils.hasText(code)) {
            throw new IllegalArgumentException("缺少授权码 code");
        }
        StatePayload statePayload = consumeState(state);
        if (statePayload == null) {
            throw new IllegalArgumentException("登录状态已失效，请重新点击飞书登录");
        }
        JSONObject tokenJson = oauthClient.exchangeCode(
                resolveAppId(), resolveAppSecret(), code.trim(), resolveRedirectUri());
        String accessToken = tokenJson.getString("access_token");
        if (!StringUtils.hasText(accessToken)) {
            accessToken = tokenJson.getString("accessToken");
        }
        JSONObject info = oauthClient.fetchUserInfo(accessToken);
        FeishuOauthUser profile = upsertProfile(info);
        StringBuilder remark = new StringBuilder("飞书授权登录成功");
        StringBuilder alert = new StringBuilder();
        FileVaultUser vaultUser = resolveAlignedVaultUser(profile, remark, alert);
        if (alert.length() > 0) {
            String who = vaultUser != null ? vaultUser.getUsername() : unboundSessionName(profile);
            try {
                fileVaultAuthService.recordLoginFailure(who, request, "飞书登录异常：" + alert);
            } catch (Exception e) {
                log.warn("飞书登录异常记日志失败: {}", e.getMessage());
            }
        }
        Map<String, Object> auth;
        if (vaultUser == null) {
            String unboundName = unboundSessionName(profile);
            log.info("飞书登录未匹配系统用户，签发无角色会话：{}", unboundName);
            auth = fileVaultAuthService.issueSessionForUnboundIdentity(
                    unboundName, request, "飞书登录未匹配系统用户，无角色");
        } else {
            auth = fileVaultAuthService.issueSessionForUser(vaultUser, request, remark.toString(), false);
        }
        // 门户角色查询延后到 consume，加快飞书回调 302 回前端
        enrichAuthPayload(auth, profile, vaultUser, true);
        String ticket = randomHex(24);
        pendingTickets.put(ticket, new TicketPayload(
                System.currentTimeMillis() + TICKET_TTL_MS,
                auth
        ));
        log.info("飞书登录回调完成 {}ms → {}", System.currentTimeMillis() - t0, statePayload.returnTo);
        return buildSuccessRedirect(ticket, statePayload.returnTo);
    }

    private void enrichAuthPayload(Map<String, Object> auth, FeishuOauthUser profile, FileVaultUser vaultUser) {
        enrichAuthPayload(auth, profile, vaultUser, false);
    }

    private void enrichAuthPayload(Map<String, Object> auth, FeishuOauthUser profile, FileVaultUser vaultUser,
                                    boolean deferPortalAccess) {
        if (auth == null) {
            return;
        }
        boolean manager = Boolean.TRUE.equals(auth.get("isManager"));
        auth.put("loginMethod", "feishu");
        auth.put("roleCode", manager ? "manager" : "user");
        if (profile != null) {
            if (StringUtils.hasText(profile.getAvatarUrl())) {
                auth.put("avatarUrl", profile.getAvatarUrl());
            }
            if (StringUtils.hasText(profile.getName())) {
                auth.put("displayName", profile.getName().trim());
            }
            if (StringUtils.hasText(profile.getOpenId())) {
                auth.put("feishuOpenId", profile.getOpenId());
            }
        }
        if (vaultUser != null && vaultUser.getId() != null) {
            auth.put("userId", vaultUser.getId());
        }
        String uname = vaultUser != null ? vaultUser.getUsername() : String.valueOf(auth.get("username"));
        if (deferPortalAccess) {
            if (!auth.containsKey("roleLabel")) {
                auth.put("roleLabel", manager ? "超级管理员" : "普通用户");
            }
        } else {
            enrichPortalAccess(auth, uname, manager);
        }
    }

    private void enrichPortalAccess(Map<String, Object> auth, String uname, boolean manager) {
        if (auth == null || !StringUtils.hasText(uname)) {
            if (auth != null && !auth.containsKey("roleLabel")) {
                auth.put("roleLabel", manager ? "超级管理员" : "普通用户");
            }
            return;
        }
        try {
            Map<String, Object> access = portalAccessService.sessionAccessSummary(uname.trim());
            if (access != null) {
                auth.put("pageKeys", access.get("pageKeys"));
                auth.put("roleIds", access.get("roleIds"));
                auth.put("roleNames", access.get("roleNames"));
                auth.put("accessMode", access.get("mode"));
                Object label = access.get("roleLabel");
                if (label != null && StringUtils.hasText(String.valueOf(label))) {
                    auth.put("roleLabel", String.valueOf(label));
                }
            }
        } catch (Exception e) {
            log.warn("飞书登录附带门户角色失败 user={}: {}", uname, e.getMessage());
        }
        if (!auth.containsKey("roleLabel")) {
            auth.put("roleLabel", manager ? "超级管理员" : "普通用户");
        }
    }

    public Map<String, Object> consumeTicket(String ticket) {
        if (!StringUtils.hasText(ticket)) {
            throw new IllegalArgumentException("缺少登录票据");
        }
        TicketPayload payload = pendingTickets.remove(ticket.trim());
        if (payload == null || payload.expireAtMs < System.currentTimeMillis()) {
            throw new IllegalArgumentException("登录票据无效或已过期，请重新飞书登录");
        }
        Map<String, Object> auth = payload.auth;
        if (auth != null && !auth.containsKey("pageKeys")) {
            boolean manager = Boolean.TRUE.equals(auth.get("isManager"));
            String uname = auth.get("username") == null ? null : String.valueOf(auth.get("username"));
            enrichPortalAccess(auth, uname, manager);
        }
        return auth;
    }

    private FeishuOauthUser upsertProfile(JSONObject info) {
        String openId = text(info, "open_id", "openId");
        String unionId = text(info, "union_id", "unionId");
        if (!StringUtils.hasText(openId)) {
            throw new IllegalStateException("飞书未返回 open_id，请检查应用权限与可用范围");
        }
        LocalDateTime now = LocalDateTime.now();
        String employeeNo = text(info, "user_id", "userId");
        String feishuName = text(info, "name");
        FeishuOauthUser row = null;
        if (StringUtils.hasText(unionId)) {
            row = feishuOauthUserMapper.selectByUnionId(unionId);
        }
        if (row == null) {
            row = feishuOauthUserMapper.selectByOpenId(openId);
        }
        if (row == null && StringUtils.hasText(employeeNo)) {
            FeishuOauthUser byJob = feishuOauthUserMapper.selectByUserId(employeeNo.trim());
            if (byJob != null && (samePersonName(feishuName, byJob.getName())
                    || !StringUtils.hasText(byJob.getName()))) {
                row = byJob;
            }
        }
        boolean inserting = row == null;
        if (inserting) {
            row = new FeishuOauthUser();
            row.setCreatedAt(now);
        }
        row.setOpenId(openId);
        if (StringUtils.hasText(unionId)) {
            row.setUnionId(unionId);
        }
        row.setUserId(employeeNo);
        row.setName(feishuName);
        row.setEnName(text(info, "en_name", "enName"));
        row.setAvatarUrl(firstNonBlank(
                text(info, "avatar_url", "avatarUrl"),
                text(info, "avatar_big"),
                text(info, "avatar_middle"),
                text(info, "avatar_thumb")));
        row.setEmail(text(info, "email"));
        row.setEnterpriseEmail(text(info, "enterprise_email", "enterpriseEmail"));
        row.setMobile(text(info, "mobile"));
        row.setEmployeeNo(firstNonBlank(
                text(info, "employee_no", "employeeNo"),
                text(info, "job_number", "jobNumber")));
        row.setRawJson(info.toJSONString());
        row.setLastLoginAt(now);
        row.setUpdatedAt(now);
        if (inserting) {
            feishuOauthUserMapper.insert(row);
        } else {
            feishuOauthUserMapper.updateById(row);
        }
        return row;
    }

    /**
     * 飞书身份 → 系统账号。工号和姓名一致才改绑定。
     * 不一致时仍返回可登录的账号（优先姓名），不拒绝，异常写入 {@code alert}。
     * open_id 只在工号和姓名都对上之后写回，供推送使用。
     */
    private FileVaultUser resolveAlignedVaultUser(FeishuOauthUser profile, StringBuilder remark,
                                                  StringBuilder alert) {
        String jobNo = employeeNoOf(profile);
        String feishuName = profile.getName();
        if (!StringUtils.hasText(feishuName)) {
            note(alert, "飞书未返回姓名");
        }
        if (!StringUtils.hasText(jobNo)) {
            note(alert, "飞书未返回工号，已按姓名放行");
        }
        FileVaultUser byName = StringUtils.hasText(feishuName)
                ? FeishuVaultNameMatch.findVaultUserByFeishuName(fileVaultUserMapper, feishuName)
                : null;
        FileVaultUser byJob = null;
        if (StringUtils.hasText(jobNo)) {
            FeishuOauthUser jobOwner = feishuOauthUserMapper.selectByUserId(jobNo);
            if (jobOwner != null && jobOwner.getVaultUserId() != null) {
                byJob = fileVaultUserMapper.selectById(jobOwner.getVaultUserId());
            }
        }
        boolean bind = true;
        FileVaultUser matched;
        if (byName != null && byJob != null && byJob.getId() != null && !byJob.getId().equals(byName.getId())) {
            note(alert, "工号「" + jobNo + "」已绑定系统账号「" + byJob.getUsername()
                    + "」，本次飞书姓名「" + feishuName.trim() + "」对上「" + byName.getUsername()
                    + "」，已按姓名放行且未改绑定");
            matched = byName;
            bind = false;
        } else if (byJob != null && StringUtils.hasText(feishuName)
                && !samePersonName(feishuName, byJob.getUsername())) {
            note(alert, "工号「" + jobNo + "」已对应系统账号「" + byJob.getUsername()
                    + "」，与本次飞书姓名「" + feishuName.trim() + "」不一致，已放行且未改绑定");
            matched = byName;
            bind = false;
        } else {
            matched = byName != null ? byName : byJob;
        }
        if (matched != null && bind) {
            FileVaultUser upgraded = FeishuVaultNameMatch.preferCanonicalAccount(
                    fileVaultUserMapper, matched, feishuName);
            if (upgraded != null && upgraded.getId() != null
                    && !upgraded.getId().equals(matched.getId())) {
                log.info("飞书登录从重复号升级到本名：「{}」(id={}) →「{}」(id={})",
                        matched.getUsername(), matched.getId(),
                        upgraded.getUsername(), upgraded.getId());
                releaseDuplicateOpenId(matched, profile.getOpenId(), upgraded.getId());
                matched = upgraded;
            }
        }
        if (matched == null) {
            return null;
        }
        if (Boolean.FALSE.equals(matched.getEnabled())) {
            note(alert, "系统账号「" + matched.getUsername() + "」已禁用，飞书登录已放行");
        }
        if (bind && StringUtils.hasText(feishuName) && !samePersonName(feishuName, matched.getUsername())) {
            note(alert, "飞书姓名「" + feishuName.trim() + "」与系统账号「" + matched.getUsername()
                    + "」不一致，已放行且未改绑定");
            bind = false;
        }
        if (bind && StringUtils.hasText(jobNo)) {
            FeishuOauthUser bound = feishuOauthUserMapper.selectByVaultUserId(matched.getId());
            if (bound != null && (profile.getId() == null || !bound.getId().equals(profile.getId()))) {
                String boundJob = employeeNoOf(bound);
                if (StringUtils.hasText(boundJob) && !boundJob.equalsIgnoreCase(jobNo)) {
                    note(alert, "系统账号「" + matched.getUsername() + "」已绑定工号「" + boundJob
                            + "」，本次飞书工号是「" + jobNo + "」，已放行且未改绑定");
                    bind = false;
                }
            }
        }
        if (!bind) {
            if (remark != null) {
                remark.setLength(0);
                remark.append("飞书授权登录成功，身份不一致已放行");
            }
            log.warn("飞书登录放行但不改绑定：{}", alert);
            return matched;
        }
        log.info("飞书登录按工号和姓名对齐：工号 {} 姓名「{}」→ 系统「{}」",
                StringUtils.hasText(jobNo) ? jobNo : "-",
                feishuName == null ? "" : feishuName.trim(),
                matched.getUsername());
        if (StringUtils.hasText(matched.getUserid())
                && StringUtils.hasText(profile.getOpenId())
                && !matched.getUserid().trim().equals(profile.getOpenId().trim())) {
            log.info("飞书登录写回本次 open_id：账号「{}」(id={}) 旧 …{} → 本次 …{}",
                    matched.getUsername(), matched.getId(),
                    tail(matched.getUserid()), tail(profile.getOpenId()));
            if (remark != null) {
                remark.setLength(0);
                remark.append("飞书授权登录成功，按工号和姓名对齐，已写回本次 open_id");
            }
        }
        bindProfileToVault(profile, matched);
        return matched;
    }

    private static void note(StringBuilder alert, String message) {
        if (alert == null || !StringUtils.hasText(message)) {
            return;
        }
        if (alert.length() > 0) {
            alert.append('；');
        }
        alert.append(message.trim());
    }

    /** 正式环境工号在 user_id；employee_no 作为缺 user_id 时的备用。 */
    private static String employeeNoOf(FeishuOauthUser profile) {
        if (profile == null) {
            return "";
        }
        if (StringUtils.hasText(profile.getUserId())) {
            return profile.getUserId().trim();
        }
        if (StringUtils.hasText(profile.getEmployeeNo())) {
            return profile.getEmployeeNo().trim();
        }
        return "";
    }

    private static boolean samePersonName(String feishuName, String username) {
        String left = FeishuVaultNameMatch.canonicalName(feishuName);
        String right = FeishuVaultNameMatch.canonicalName(username);
        return StringUtils.hasText(left) && left.equalsIgnoreCase(right);
    }

    /** 未匹配系统用户时的会话名：飞书姓名（去掉历史 #hex），没有姓名则用 open_id。不写入用户表。 */
    private static String unboundSessionName(FeishuOauthUser profile) {
        String canon = profile == null ? "" : FeishuVaultNameMatch.canonicalName(profile.getName());
        if (StringUtils.hasText(canon)) {
            return canon;
        }
        if (profile != null && StringUtils.hasText(profile.getOpenId())) {
            return profile.getOpenId().trim();
        }
        return "飞书用户";
    }

    private void bindProfileToVault(FeishuOauthUser profile, FileVaultUser vault) {
        LocalDateTime now = LocalDateTime.now();
        boolean profileDirty = false;
        if (profile.getVaultUserId() == null || !profile.getVaultUserId().equals(vault.getId())) {
            profile.setVaultUserId(vault.getId());
            profileDirty = true;
        }
        if (profileDirty) {
            profile.setUpdatedAt(now);
            feishuOauthUserMapper.updateById(profile);
        }
        // 写入 open_id，供推送/@人/私信复用（不改系统登录名）
        if (StringUtils.hasText(profile.getOpenId())
                && !profile.getOpenId().equals(vault.getUserid())) {
            vault.setUserid(profile.getOpenId());
            vault.setUpdatedAt(now);
            fileVaultUserMapper.updateById(vault);
        }
        // 同一个飞书身份只留在这一人身上。updateById 会跳过 null，必须用 set 显式清空。
        releaseOpenIdFromOthers(profile.getOpenId(), vault.getId());
    }

    /** 升级到本名后，清掉重复号上同 open_id，避免下次仍按 userid 命中重复号。 */
    private void releaseDuplicateOpenId(FileVaultUser duplicate, String openId, Long keepId) {
        if (duplicate == null || duplicate.getId() == null || keepId == null) {
            return;
        }
        if (!StringUtils.hasText(openId) || !StringUtils.hasText(duplicate.getUserid())) {
            return;
        }
        if (!openId.trim().equals(duplicate.getUserid().trim())) {
            return;
        }
        if (duplicate.getId().equals(keepId)) {
            return;
        }
        clearUserid(duplicate);
        log.info("已清除重复账号「{}」(id={}) 上的 open_id，保留 id={}",
                duplicate.getUsername(), duplicate.getId(), keepId);
    }

    /** 同一 open_id 若还挂在别的系统账号上，清空那些账号，避免下次按 userid 命中错人。 */
    private void releaseOpenIdFromOthers(String openId, Long keepId) {
        if (!StringUtils.hasText(openId) || keepId == null) {
            return;
        }
        List<FileVaultUser> holders = fileVaultUserMapper.selectList(
                new LambdaQueryWrapper<FileVaultUser>().eq(FileVaultUser::getUserid, openId.trim()));
        if (holders == null || holders.isEmpty()) {
            return;
        }
        for (FileVaultUser other : holders) {
            if (other == null || other.getId() == null || keepId.equals(other.getId())) {
                continue;
            }
            clearUserid(other);
            log.info("飞书 open_id 只保留在 id={}，已从账号「{}」(id={}) 解除",
                    keepId, other.getUsername(), other.getId());
        }
    }

    /** MyBatis-Plus 的 updateById 默认不写 null，清空 userid 必须走 UpdateWrapper。 */
    private void clearUserid(FileVaultUser user) {
        if (user == null || user.getId() == null) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        fileVaultUserMapper.update(null, new LambdaUpdateWrapper<FileVaultUser>()
                .eq(FileVaultUser::getId, user.getId())
                .set(FileVaultUser::getUserid, null)
                .set(FileVaultUser::getUpdatedAt, now));
        user.setUserid(null);
        user.setUpdatedAt(now);
    }

    private static String tail(String value) {
        if (!StringUtils.hasText(value)) {
            return "";
        }
        String trimmed = value.trim();
        return trimmed.length() <= 6 ? trimmed : trimmed.substring(trimmed.length() - 6);
    }

    private StatePayload consumeState(String state) {
        if (!StringUtils.hasText(state)) {
            return null;
        }
        purgeExpired();
        StatePayload payload = pendingStates.remove(state.trim());
        if (payload == null || payload.expireAtMs < System.currentTimeMillis()) {
            return null;
        }
        return payload;
    }

    private void purgeExpired() {
        long now = System.currentTimeMillis();
        pendingStates.entrySet().removeIf(e -> e.getValue().expireAtMs < now);
        pendingTickets.entrySet().removeIf(e -> e.getValue().expireAtMs < now);
    }

    private String buildSuccessRedirect(String ticket, String returnTo) {
        String base = sanitizeReturnTo(returnTo);
        String sep = base.contains("?") ? "&" : "?";
        return base + sep + "feishu_ticket=" + ticket;
    }

    /**
     * 校验并清洗 return_to：须与配置的 frontend-success-url 同端口/协议；
     * localhost 与 127.0.0.1 视为互通，避免分源导致网页 token 存到另一主机名。
     */
    String sanitizeReturnTo(String returnTo) {
        String fallback = resolveFrontendSuccessUrl();
        if (!StringUtils.hasText(returnTo)) {
            return fallback;
        }
        try {
            URI candidate = URI.create(returnTo.trim());
            URI allowed = URI.create(fallback);
            if (!isAllowedReturnOrigin(candidate, allowed)) {
                log.warn("拒绝飞书 return_to（与配置不同源）: {}", returnTo);
                return fallback;
            }
            UriComponentsBuilder b = UriComponentsBuilder.fromUri(candidate);
            b.replaceQueryParam("feishu_ticket");
            b.replaceQueryParam("feishu_error");
            String cleaned = b.build(true).toUriString();
            return StringUtils.hasText(cleaned) ? cleaned : fallback;
        } catch (Exception e) {
            log.warn("非法飞书 return_to，回退默认: {} ({})", returnTo, e.toString());
            return fallback;
        }
    }

    private static boolean isAllowedReturnOrigin(URI candidate, URI allowed) {
        if (candidate == null || allowed == null) {
            return false;
        }
        String scheme = candidate.getScheme();
        if (!StringUtils.hasText(scheme)
                || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))) {
            return false;
        }
        if (!scheme.equalsIgnoreCase(allowed.getScheme())) {
            return false;
        }
        String ch = candidate.getHost();
        String ah = allowed.getHost();
        if (!StringUtils.hasText(ch) || !StringUtils.hasText(ah)) {
            return false;
        }
        ch = ch.toLowerCase(Locale.ROOT);
        ah = ah.toLowerCase(Locale.ROOT);
        if (portOf(candidate) != portOf(allowed)) {
            return false;
        }
        if (ch.equals(ah)) {
            return true;
        }
        // 本地开发：localhost 与 127.0.0.1 互通
        return isLoopbackHost(ch) && isLoopbackHost(ah);
    }

    private static int portOf(URI uri) {
        int p = uri.getPort();
        if (p > 0) {
            return p;
        }
        return "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
    }

    private static boolean isLoopbackHost(String host) {
        return "localhost".equals(host)
                || "127.0.0.1".equals(host)
                || "::1".equals(host)
                || "[::1]".equals(host);
    }

    private FeishuProperties.Oauth oauthConfig() {
        FeishuProperties.Oauth oauth = feishuProperties.getOauth();
        return oauth == null ? new FeishuProperties.Oauth() : oauth;
    }

    private String resolveAppId() {
        FeishuProperties.Oauth oauth = oauthConfig();
        if (StringUtils.hasText(oauth.getAppId())) {
            return oauth.getAppId().trim();
        }
        FeishuProperties.Dm dm = feishuProperties.getDm();
        return dm != null && StringUtils.hasText(dm.getId()) ? dm.getId().trim() : "";
    }

    private String resolveAppSecret() {
        FeishuProperties.Oauth oauth = oauthConfig();
        if (StringUtils.hasText(oauth.getAppSecret())) {
            return oauth.getAppSecret().trim();
        }
        FeishuProperties.Dm dm = feishuProperties.getDm();
        return dm != null && StringUtils.hasText(dm.getSecret()) ? dm.getSecret().trim() : "";
    }

    private String resolveAppName() {
        FeishuProperties.Oauth oauth = oauthConfig();
        if (StringUtils.hasText(oauth.getAppName())) {
            return oauth.getAppName().trim();
        }
        FeishuProperties.Dm dm = feishuProperties.getDm();
        return dm != null && StringUtils.hasText(dm.getName()) ? dm.getName().trim() : "飞书";
    }

    private String resolveRedirectUri() {
        FeishuProperties.Oauth oauth = oauthConfig();
        if (StringUtils.hasText(oauth.getRedirectUri())) {
            return oauth.getRedirectUri().trim();
        }
        throw new IllegalStateException("请配置 feishu.oauth.redirect-uri（须与飞书开发者后台完全一致）");
    }

    private String resolveFrontendSuccessUrl() {
        FeishuProperties.Oauth oauth = oauthConfig();
        if (StringUtils.hasText(oauth.getFrontendSuccessUrl())) {
            return oauth.getFrontendSuccessUrl().trim();
        }
        return "/main/";
    }

    private static String text(JSONObject obj, String... keys) {
        if (obj == null) {
            return null;
        }
        for (String key : keys) {
            String v = obj.getString(key);
            if (StringUtils.hasText(v)) {
                return v.trim();
            }
        }
        return null;
    }

    private static String firstNonBlank(String... values) {
        if (values == null) {
            return null;
        }
        for (String v : values) {
            if (StringUtils.hasText(v)) {
                return v.trim();
            }
        }
        return null;
    }

    private static String randomHex(int bytes) {
        byte[] buf = new byte[bytes];
        RANDOM.nextBytes(buf);
        StringBuilder sb = new StringBuilder(bytes * 2);
        for (byte b : buf) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    private static final class StatePayload {
        final long expireAtMs;
        final String returnTo;

        StatePayload(long expireAtMs, String returnTo) {
            this.expireAtMs = expireAtMs;
            this.returnTo = returnTo;
        }
    }

    private static final class TicketPayload {
        final long expireAtMs;
        final Map<String, Object> auth;

        TicketPayload(long expireAtMs, Map<String, Object> auth) {
            this.expireAtMs = expireAtMs;
            this.auth = auth;
        }
    }
}
