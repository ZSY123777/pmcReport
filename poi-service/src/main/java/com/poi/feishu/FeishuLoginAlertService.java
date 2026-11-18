package com.poi.feishu;

import com.poi.entity.FileVaultUser;
import com.poi.mapper.FileVaultUserMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 登录失败或飞书身份异常时，写日志之外再私信赖金荣。发送失败不影响登录。
 */
@Slf4j
@Service
public class FeishuLoginAlertService {

    static final String ALERT_USERNAME = "赖金荣";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Autowired
    private FeishuPmcNotifyConfigService notifyConfigService;
    @Autowired
    private FeishuOpenApiClient feishuOpenApiClient;
    @Autowired
    private FileVaultUserMapper fileVaultUserMapper;

    public void notifyLoginError(String username, String message) {
        String who = StringUtils.hasText(username) ? username.trim() : "未知";
        String reason = StringUtils.hasText(message) ? message.trim() : "未提供原因";
        if (reason.length() > 400) {
            reason = reason.substring(0, 400);
        }
        log.warn("登录报错，准备私信{}：账号={} 原因={}", ALERT_USERNAME, who, reason);
        try {
            String[] cred = notifyConfigService.resolveDmCredentials(null);
            if (cred == null) {
                log.warn("登录报错私信跳过：未配置 feishu.dm");
                return;
            }
            FileVaultUser target = fileVaultUserMapper.selectByUsername(ALERT_USERNAME);
            if (target == null || !StringUtils.hasText(target.getUserid())) {
                log.warn("登录报错私信跳过：{} 没有可用 open_id", ALERT_USERNAME);
                return;
            }
            String text = "【登录报错】\n"
                    + "时间：" + LocalDateTime.now().format(TIME) + "\n"
                    + "账号：" + who + "\n"
                    + "原因：" + reason;
            boolean sent = feishuOpenApiClient.sendTextToOpenId(
                    cred[0], cred[1], target.getUserid().trim(), text);
            if (!sent) {
                log.warn("登录报错私信未送达 {}", ALERT_USERNAME);
            }
        } catch (Exception e) {
            log.warn("登录报错私信失败: {}", e.getMessage());
        }
    }
}
