package com.poi.feishu;

import com.poi.entity.FileVaultUser;
import com.poi.mapper.FileVaultUserMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 登录失败、飞书身份异常、代码报错时私信固定收件人。发送失败不影响原业务。
 */
@Slf4j
@Service
public class FeishuLoginAlertService {

    static final List<String> ALERT_USERNAMES = Collections.unmodifiableList(
            Arrays.asList("赖金荣", "战思宇"));
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    /** 同一处代码报错的私信间隔，避免一次故障刷屏 */
    private static final long CODE_ERROR_COOLDOWN_MS = 60_000L;

    private final ConcurrentHashMap<String, Long> codeErrorSentAt = new ConcurrentHashMap<>();

    @Autowired
    private FeishuPmcNotifyConfigService notifyConfigService;
    @Autowired
    private FeishuOpenApiClient feishuOpenApiClient;
    @Autowired
    private FileVaultUserMapper fileVaultUserMapper;

    public void notifyLoginError(String username, String message) {
        String who = StringUtils.hasText(username) ? username.trim() : "未知";
        String reason = abbreviate(message, "未提供原因");
        log.warn("登录报错，准备私信{}：账号={} 原因={}", ALERT_USERNAMES, who, reason);
        send("【登录报错】", "账号：" + who + "\n原因：" + reason);
    }

    public void notifyCodeError(String path, String message) {
        String where = StringUtils.hasText(path) ? path.trim() : "未知";
        String reason = abbreviate(message, "未提供原因");
        String key = where + "\n" + reason;
        long now = System.currentTimeMillis();
        Long last = codeErrorSentAt.get(key);
        if (last != null && now - last < CODE_ERROR_COOLDOWN_MS) {
            return;
        }
        codeErrorSentAt.put(key, now);
        log.warn("代码报错，准备私信{}：位置={} 原因={}", ALERT_USERNAMES, where, reason);
        send("【代码报错】", "位置：" + where + "\n原因：" + reason);
    }

    private void send(String title, String body) {
        try {
            String[] cred = notifyConfigService.resolveDmCredentials(null);
            if (cred == null) {
                log.warn("{}私信跳过：未配置 feishu.dm", title);
                return;
            }
            String text = title + "\n"
                    + "时间：" + LocalDateTime.now().format(TIME) + "\n"
                    + body;
            for (String name : ALERT_USERNAMES) {
                sendOne(cred[0], cred[1], name, text, title);
            }
        } catch (Exception e) {
            log.warn("{}私信失败: {}", title, e.getMessage());
        }
    }

    private void sendOne(String appId, String appSecret, String name, String text, String title) {
        try {
            FileVaultUser target = fileVaultUserMapper.selectByUsername(name);
            if (target == null || !StringUtils.hasText(target.getUserid())) {
                log.warn("{}私信跳过：{} 没有可用 open_id", title, name);
                return;
            }
            boolean sent = feishuOpenApiClient.sendTextToOpenId(
                    appId, appSecret, target.getUserid().trim(), text);
            if (!sent) {
                log.warn("{}私信未送达 {}", title, name);
            }
        } catch (Exception e) {
            log.warn("{}私信{}失败: {}", title, name, e.getMessage());
        }
    }

    private static String abbreviate(String message, String fallback) {
        String reason = StringUtils.hasText(message) ? message.trim() : fallback;
        if (reason.length() > 400) {
            reason = reason.substring(0, 400);
        }
        return reason;
    }
}
