package com.poi.service;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.poi.config.DeployVersionProperties;
import com.poi.deploy.LocalDeployVersionReader;
import com.poi.entity.FileVaultUser;
import com.poi.feishu.FeishuOpenApiClient;
import com.poi.feishu.FeishuPmcNotifyConfigService;
import com.poi.mapper.FileVaultUserMapper;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 版本中控 → Ubuntu 正式环境部署私信通知。
 * 收件人可配置（人员库 username，须有飞书 open_id）；
 * 落盘 {@code {deploy-dir}/data/deploy-notify.json}（不再依赖 JVM cwd）。
 */
@Slf4j
@Service
public class DeployNotifyConfigService {

    private static final String CONFIG_FILE_NAME = "deploy-notify.json";
    private static final String PENDING_FILE_NAME = "deploy-notify-pending.json";
    private static final ZoneId ZONE_BEIJING = ZoneId.of("Asia/Shanghai");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ExecutorService notifyExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "deploy-notify-dm");
        t.setDaemon(true);
        return t;
    });

    @Autowired
    private FileVaultUserMapper fileVaultUserMapper;
    @Autowired
    private FeishuOpenApiClient feishuOpenApiClient;
    @Autowired
    private FeishuPmcNotifyConfigService pmcNotifyConfigService;
    @Autowired
    private LocalDeployVersionReader localDeployVersionReader;
    @Autowired
    private DeployVersionService deployVersionService;
    @Autowired
    private DeployVersionProperties deployVersionProperties;

    public Map<String, Object> getConfigView() {
        NotifyConfig cfg = load();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("enabled", cfg.isEnabled());
        out.put("recipientUsernames", new ArrayList<>(cfg.getRecipientUsernames()));
        out.put("ubuntuOnly", true);
        out.put("environmentIsUbuntuProd", isUbuntuProdEnvironment());
        out.put("dmReady", resolveDmCredentials() != null);
        out.put("dmSender", pmcNotifyConfigService.dmSenderInfo());
        out.put("persons", listCandidatePersons());
        out.put("resolvedRecipients", describeResolved(cfg.getRecipientUsernames()));
        return out;
    }

    public Map<String, Object> saveConfig(NotifyConfig incoming) {
        if (incoming == null) {
            throw new IllegalArgumentException("配置不能为空");
        }
        NotifyConfig cfg = load();
        cfg.setEnabled(incoming.isEnabled());
        cfg.setRecipientUsernames(normalizeNames(incoming.getRecipientUsernames()));
        save(cfg);
        return getConfigView();
    }

    /**
     * 部署完成私信（仅 Ubuntu 正式环境；Windows 本地中控跳过）。
     * 异步发送，不阻塞切换接口。
     * @param fromBuiltAt 上个版本构建/更新时间；空则按 fromVersion 从 releases 反查
     * @param gitFilesUploaded 本次文件是否已全部上传 git；空则按目标版本 manifest 反查
     */
    public Map<String, Object> notifyDeployedAsync(String action, String version,
                                                    String fromVersion, String fromBuiltAt,
                                                    Boolean gitFilesUploaded,
                                                    String operator) {
        Map<String, Object> out = new LinkedHashMap<>();
        if (!isUbuntuProdEnvironment()) {
            out.put("skipped", true);
            out.put("reason", "非 Ubuntu 正式环境（本地 Windows 中控不发）");
            return out;
        }
        NotifyConfig cfg = load();
        if (!cfg.isEnabled()) {
            out.put("skipped", true);
            out.put("reason", "部署私信已关闭");
            log.info("部署私信跳过：已关闭 action={} version={}", action, version);
            return out;
        }
        if (cfg.getRecipientUsernames().isEmpty()) {
            out.put("skipped", true);
            out.put("reason", "未配置收件人（请检查 " + resolveConfigPath() + "）");
            log.warn("部署私信跳过：未配置收件人 path={} action={} version={}",
                    resolveConfigPath(), action, version);
            return out;
        }
        String previousBuiltAt = resolvePreviousBuiltAt(fromVersion, fromBuiltAt);
        Boolean gitUploaded = resolveGitFilesUploaded(version, gitFilesUploaded);
        String text = buildText(action, previousBuiltAt, gitUploaded, operator);
        out.put("queued", true);
        out.put("recipients", cfg.getRecipientUsernames());
        out.put("previousBuiltAt", previousBuiltAt);
        out.put("gitFilesUploaded", gitUploaded);
        notifyExecutor.execute(() -> {
            try {
                Map<String, Object> result = sendToConfigured(text, cfg.getRecipientUsernames());
                log.info("部署私信完成 action={} version={} gitUploaded={} result={}",
                        action, version, gitUploaded, result);
            } catch (Exception e) {
                log.warn("部署私信异常 action={} version={}: {}", action, version, e.getMessage());
            }
        });
        return out;
    }

    /**
     * 启动时消费 ubuntu-run 落盘的 pending（仅 Ubuntu 正式环境）。
     * 成功发送后删除 pending，避免重复。
     */
    public Map<String, Object> consumePendingNotifyIfAny() {
        Map<String, Object> out = new LinkedHashMap<>();
        if (!isUbuntuProdEnvironment()) {
            out.put("skipped", true);
            out.put("reason", "非 Ubuntu 正式环境");
            return out;
        }
        Path pending = resolvePendingPath();
        if (!Files.isRegularFile(pending)) {
            out.put("skipped", true);
            out.put("reason", "无 pending");
            return out;
        }
        try {
            String raw = Files.readString(pending, StandardCharsets.UTF_8);
            JSONObject json = JSON.parseObject(raw);
            if (json == null || json.isEmpty()) {
                Files.deleteIfExists(pending);
                out.put("skipped", true);
                out.put("reason", "pending 为空");
                return out;
            }
            String action = textOr(json, "action", "switch");
            String version = textOr(json, "version", "");
            String fromVersion = textOr(json, "fromVersion", "");
            String fromBuiltAt = textOr(json, "fromBuiltAt", "");
            String operator = textOr(json, "operator", "ubuntu-run");
            Boolean gitUploaded = null;
            if (json.containsKey("gitFilesUploaded") && json.get("gitFilesUploaded") != null) {
                gitUploaded = json.getBoolean("gitFilesUploaded");
            }
            // 先挪走，避免启动重试重复发
            Path done = pending.resolveSibling(PENDING_FILE_NAME + ".done");
            try {
                Files.move(pending, done, StandardCopyOption.REPLACE_EXISTING);
            } catch (Exception moveEx) {
                Files.deleteIfExists(pending);
                done = null;
            }
            Map<String, Object> queued = notifyDeployedAsync(
                    action, version, fromVersion, fromBuiltAt, gitUploaded, operator);
            out.putAll(queued);
            out.put("consumedPending", true);
            out.put("version", version);
            if (done != null) {
                try {
                    Files.deleteIfExists(done);
                } catch (Exception ignored) {
                }
            }
            log.info("已消费部署私信 pending version={} queued={}", version, queued);
            return out;
        } catch (Exception e) {
            log.warn("消费部署私信 pending 失败 path={}: {}", pending, e.getMessage());
            out.put("error", e.getMessage());
            return out;
        }
    }

    private Path resolveDataDir() {
        if (deployVersionProperties != null && StringUtils.hasText(deployVersionProperties.getDeployDir())) {
            return Paths.get(deployVersionProperties.getDeployDir().trim(), "data");
        }
        return Paths.get("./data");
    }

    private Path resolveConfigPath() {
        return resolveDataDir().resolve(CONFIG_FILE_NAME);
    }

    private Path resolvePendingPath() {
        return resolveDataDir().resolve(PENDING_FILE_NAME);
    }

    /** 兼容旧版相对 cwd 的 ./data/deploy-notify.json */
    private Path resolveLegacyConfigPath() {
        return Paths.get("./data", CONFIG_FILE_NAME);
    }

    private static String textOr(JSONObject json, String key, String fallback) {
        if (json == null || !json.containsKey(key) || json.get(key) == null) {
            return fallback;
        }
        String v = json.getString(key);
        return StringUtils.hasText(v) ? v.trim() : fallback;
    }

    /**
     * 端口保活私信。发给「部署私信通知」里已启用的收件人。
     * 探测可以跑在开发机上，告警对象是正式环境，所以不按操作系统跳过。
     */
    public Map<String, Object> notifyPortAlert(String text) {
        Map<String, Object> out = new LinkedHashMap<>();
        NotifyConfig cfg = load();
        if (!cfg.isEnabled()) {
            out.put("skipped", true);
            out.put("reason", "部署私信已关闭");
            return out;
        }
        if (cfg.getRecipientUsernames().isEmpty()) {
            out.put("skipped", true);
            out.put("reason", "未配置部署私信收件人");
            return out;
        }
        Map<String, Object> sent = sendToConfigured(text, cfg.getRecipientUsernames());
        out.put("skipped", false);
        out.putAll(sent);
        log.info("端口保活私信 result={}", sent);
        return out;
    }

    /** 测试私信：发给当前配置的收件人（不限环境，便于本地联调）。 */
    public Map<String, Object> sendTest(String operator) {
        NotifyConfig cfg = load();
        if (cfg.getRecipientUsernames().isEmpty()) {
            throw new IllegalArgumentException("请先配置至少一名收件人");
        }
        String text = "【系统部署通知】\n"
                + "类型：连通性测试\n"
                + "操作人：" + (StringUtils.hasText(operator) ? operator : "—") + "\n"
                + "时间：" + LocalDateTime.now(ZONE_BEIJING).format(TIME_FMT) + "\n"
                + "Git：本次文件已全部上传git（测试样例）\n"
                + "说明：正式切换时仅在 Ubuntu 环境发送；正式私信会标明是否已上传 git。";
        return sendToConfigured(text, cfg.getRecipientUsernames());
    }

    public boolean isUbuntuProdEnvironment() {
        if (localDeployVersionReader != null && localDeployVersionReader.isEnabled()) {
            return false;
        }
        String os = System.getProperty("os.name", "").toLowerCase();
        return os.contains("linux");
    }

    private Map<String, Object> sendToConfigured(String text, List<String> usernames) {
        String[] cred = resolveDmCredentials();
        if (cred == null) {
            throw new IllegalStateException("私信凭证未配置：请配置 feishu.dm.app-id / app-secret");
        }
        List<Map<String, Object>> details = new ArrayList<>();
        int sent = 0;
        int expected = 0;
        for (String name : usernames) {
            FileVaultUser user = findUser(name);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("username", name);
            if (user == null) {
                row.put("ok", false);
                row.put("error", "人员库无此人");
                details.add(row);
                continue;
            }
            String openId = user.getUserid() == null ? "" : user.getUserid().trim();
            if (!openId.startsWith("ou_")) {
                row.put("ok", false);
                row.put("error", "未绑定飞书 open_id");
                details.add(row);
                continue;
            }
            expected++;
            boolean ok = feishuOpenApiClient.sendTextToOpenId(cred[0], cred[1], openId, text);
            row.put("ok", ok);
            if (!ok) {
                row.put("error", "发送失败");
            } else {
                sent++;
            }
            details.add(row);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sent", sent);
        out.put("expected", expected);
        out.put("details", details);
        return out;
    }

    private String buildText(String action, String previousBuiltAt, Boolean gitFilesUploaded, String operator) {
        String act = "rollback".equalsIgnoreCase(action) ? "回滚" : "切换";
        StringBuilder sb = new StringBuilder();
        sb.append("【系统部署通知】\n");
        sb.append("环境：Ubuntu 正式\n");
        sb.append("动作：已").append(act).append("\n");
        sb.append("上个版本更新时间：")
                .append(StringUtils.hasText(previousBuiltAt) ? previousBuiltAt.trim() : "—")
                .append("\n");
        sb.append("操作人：").append(StringUtils.hasText(operator) ? operator.trim() : "—").append("\n");
        sb.append("时间：").append(LocalDateTime.now(ZONE_BEIJING).format(TIME_FMT)).append("\n");
        sb.append("Git：").append(formatGitUploadReminder(gitFilesUploaded));
        return sb.toString();
    }

    private static String formatGitUploadReminder(Boolean gitFilesUploaded) {
        if (Boolean.TRUE.equals(gitFilesUploaded)) {
            return "本次文件已全部上传git";
        }
        if (Boolean.FALSE.equals(gitFilesUploaded)) {
            return "本次部署文件未上传git";
        }
        return "本次部署文件未上传git（未确认）";
    }

    private Boolean resolveGitFilesUploaded(String version, Boolean fromRequest) {
        if (fromRequest != null) {
            return fromRequest;
        }
        if (!StringUtils.hasText(version)) {
            return null;
        }
        try {
            Map<String, Object> overview = deployVersionService.overview();
            Object releasesObj = overview == null ? null : overview.get("releases");
            if (!(releasesObj instanceof List)) {
                return null;
            }
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> releases = (List<Map<String, Object>>) releasesObj;
            String want = version.trim();
            for (Map<String, Object> row : releases) {
                if (row == null) {
                    continue;
                }
                Object ver = row.get("version");
                if (ver == null || !want.equals(String.valueOf(ver).trim())) {
                    continue;
                }
                Object flag = row.get("gitFilesUploaded");
                if (flag instanceof Boolean) {
                    return (Boolean) flag;
                }
                if (flag != null && StringUtils.hasText(String.valueOf(flag))) {
                    String t = String.valueOf(flag).trim();
                    if ("true".equalsIgnoreCase(t) || "1".equals(t) || "yes".equalsIgnoreCase(t)) {
                        return true;
                    }
                    if ("false".equalsIgnoreCase(t) || "0".equals(t) || "no".equalsIgnoreCase(t)) {
                        return false;
                    }
                }
                return null;
            }
        } catch (Exception e) {
            log.warn("反查 gitFilesUploaded 失败 version={}: {}", version, e.getMessage());
        }
        return null;
    }

    private String resolvePreviousBuiltAt(String fromVersion, String fromBuiltAt) {
        if (StringUtils.hasText(fromBuiltAt)) {
            return fromBuiltAt.trim();
        }
        if (!StringUtils.hasText(fromVersion)) {
            return "";
        }
        try {
            Map<String, Object> overview = deployVersionService.overview();
            Object releasesObj = overview == null ? null : overview.get("releases");
            if (!(releasesObj instanceof List)) {
                return "";
            }
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> releases = (List<Map<String, Object>>) releasesObj;
            String want = fromVersion.trim();
            for (Map<String, Object> row : releases) {
                if (row == null) {
                    continue;
                }
                Object ver = row.get("version");
                if (ver != null && want.equals(String.valueOf(ver).trim())) {
                    Object builtAt = row.get("builtAt");
                    return builtAt == null ? "" : String.valueOf(builtAt).trim();
                }
            }
        } catch (Exception e) {
            log.warn("反查上个版本更新时间失败 fromVersion={}: {}", fromVersion, e.getMessage());
        }
        return "";
    }

    private List<Map<String, Object>> listCandidatePersons() {
        List<Map<String, Object>> out = new ArrayList<>();
        List<FileVaultUser> users = fileVaultUserMapper.selectList(
                new LambdaQueryWrapper<FileVaultUser>().orderByAsc(FileVaultUser::getUsername));
        if (users == null) {
            return out;
        }
        for (FileVaultUser u : users) {
            if (u == null || !StringUtils.hasText(u.getUsername())) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", u.getId());
            row.put("username", u.getUsername());
            String oid = u.getUserid() == null ? "" : u.getUserid().trim();
            row.put("openId", oid);
            row.put("hasOpenId", oid.startsWith("ou_"));
            out.add(row);
        }
        return out;
    }

    private List<Map<String, Object>> describeResolved(List<String> names) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (String name : names) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("username", name);
            FileVaultUser u = findUser(name);
            if (u == null) {
                row.put("status", "missing");
                row.put("hint", "人员库无此人");
            } else if (!StringUtils.hasText(u.getUserid()) || !u.getUserid().trim().startsWith("ou_")) {
                row.put("status", "no_openid");
                row.put("hint", "未绑定飞书");
            } else {
                row.put("status", "ok");
                row.put("hint", "可私信");
            }
            out.add(row);
        }
        return out;
    }

    private FileVaultUser findUser(String name) {
        if (!StringUtils.hasText(name)) {
            return null;
        }
        FileVaultUser user = fileVaultUserMapper.selectByUsernameIgnoreCase(name.trim());
        if (user == null) {
            user = fileVaultUserMapper.selectByUsername(name.trim());
        }
        return user;
    }

    private String[] resolveDmCredentials() {
        return pmcNotifyConfigService.resolveDmCredentials(null);
    }

    private NotifyConfig load() {
        NotifyConfig cfg = new NotifyConfig();
        Path path = resolveConfigPath();
        Path legacy = resolveLegacyConfigPath();
        try {
            if (!Files.isRegularFile(path) && Files.isRegularFile(legacy)
                    && !path.toAbsolutePath().normalize().equals(legacy.toAbsolutePath().normalize())) {
                // 旧 cwd 相对路径有配置、deploy-dir 下没有：迁移一份，避免正式环境读不到收件人
                try {
                    Path parent = path.getParent();
                    if (parent != null && !Files.isDirectory(parent)) {
                        Files.createDirectories(parent);
                    }
                    Files.copy(legacy, path, StandardCopyOption.REPLACE_EXISTING);
                    log.info("已迁移部署私信配置 {} -> {}", legacy.toAbsolutePath(), path.toAbsolutePath());
                } catch (Exception migrateEx) {
                    log.warn("迁移部署私信配置失败，回退读旧路径: {}", migrateEx.getMessage());
                    path = legacy;
                }
            } else if (!Files.isRegularFile(path) && Files.isRegularFile(legacy)) {
                path = legacy;
            }
            if (!Files.isRegularFile(path)) {
                return cfg;
            }
            String raw = Files.readString(path, StandardCharsets.UTF_8);
            JSONObject json = JSON.parseObject(raw);
            if (json == null) {
                return cfg;
            }
            if (json.containsKey("enabled")) {
                cfg.setEnabled(json.getBooleanValue("enabled"));
            }
            JSONArray arr = json.getJSONArray("recipientUsernames");
            if (arr != null) {
                List<String> names = new ArrayList<>();
                for (int i = 0; i < arr.size(); i++) {
                    String n = arr.getString(i);
                    if (StringUtils.hasText(n)) {
                        names.add(n.trim());
                    }
                }
                cfg.setRecipientUsernames(normalizeNames(names));
            }
        } catch (Exception e) {
            log.warn("读取部署私信配置失败 path={}: {}", path, e.getMessage());
        }
        return cfg;
    }

    private void save(NotifyConfig cfg) {
        Path path = resolveConfigPath();
        try {
            Path parent = path.getParent();
            if (parent != null && !Files.isDirectory(parent)) {
                Files.createDirectories(parent);
            }
            JSONObject json = new JSONObject(true);
            json.put("enabled", cfg.isEnabled());
            json.put("recipientUsernames", cfg.getRecipientUsernames());
            json.put("updatedAt", LocalDateTime.now(ZONE_BEIJING).format(TIME_FMT));
            Files.writeString(path, JSON.toJSONString(json, true), StandardCharsets.UTF_8);
            log.info("已保存部署私信配置 path={} recipients={}", path.toAbsolutePath(), cfg.getRecipientUsernames());
        } catch (Exception e) {
            throw new IllegalStateException("保存部署私信配置失败 (" + path + "): " + e.getMessage(), e);
        }
    }

    private static List<String> normalizeNames(List<String> raw) {
        Set<String> set = new LinkedHashSet<>();
        if (raw != null) {
            for (String n : raw) {
                if (StringUtils.hasText(n)) {
                    set.add(n.trim());
                }
            }
        }
        return new ArrayList<>(set);
    }

    @Data
    public static class NotifyConfig {
        /** 总开关；仅 Ubuntu 正式环境发送 */
        private boolean enabled = true;
        private List<String> recipientUsernames = new ArrayList<>();
    }
}
