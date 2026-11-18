package com.poi.controller;

import com.poi.common.Result;
import com.poi.entity.FeishuBot;
import com.poi.entity.FeishuChat;
import com.poi.feishu.FeishuPmcNotifyConfigService;
import com.poi.feishu.FeishuPmcNotifyConfigService.BotSaveRequest;
import com.poi.feishu.FeishuPmcNotifyConfigService.BotUpsertRequest;
import com.poi.feishu.FeishuPmcNotifyConfigService.ChatUpsertRequest;
import com.poi.feishu.FeishuPmcNotifyConfigService.NotifyConfig;
import com.poi.feishu.FeishuPmcNotifyConfigService.PersonUpsertRequest;
import com.poi.feishu.FeishuPushOutboxService;
import com.poi.feishu.OutThFormChangeNotifyService;
import com.poi.portal.PortalPageAuth;
import com.poi.util.ApiMessageUtils;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;

/**
 * 飞书机器人全配置管理（数据库）：机器人 / 推送群 / 推送人 / 模板
 */
@Slf4j
@RestController
@RequestMapping({"/feishu/bot-admin", "/feishu/pmc-notify"})
public class FeishuPmcNotifyController {

    @Autowired
    private FeishuPmcNotifyConfigService configService;

    @Autowired
    private FeishuPushOutboxService outboxService;

    @Autowired
    private OutThFormChangeNotifyService outThFormChangeNotifyService;

    @Autowired
    private PortalPageAuth portalPageAuth;

    /** 私信 / 群通知推送记录（Outbox 审计） */
    @GetMapping("/outbox")
    public Result<Map<String, Object>> listOutbox(
            @RequestParam(value = "channel", required = false) String channel,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "formNo", required = false) String formNo,
            @RequestParam(value = "eventKey", required = false) String eventKey,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "size", defaultValue = "20") int size,
            HttpServletRequest request) {
        try {
            requireManager(request);
            return Result.success("查询成功",
                    outboxService.listHistory(channel, status, formNo, eventKey, page, size));
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "加载推送记录失败", log);
        }
    }

    @GetMapping("/config")
    public Result<Map<String, Object>> getConfig(HttpServletRequest request) {
        try {
            requireManager(request);
            return Result.success("查询成功", configService.buildAdminView());
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "加载机器人推送配置失败", log);
        }
    }

    /** 兼容旧接口：按 botKey 保存开关/群/模板 */
    @PutMapping("/config")
    public Result<Map<String, Object>> saveConfig(@RequestBody NotifyConfig body, HttpServletRequest request) {
        try {
            requireManager(request);
            String botKey = body != null && StringUtils.hasText(body.getBotKey())
                    ? body.getBotKey()
                    : FeishuPmcNotifyConfigService.BOT_PMC;
            BotSaveRequest req = new BotSaveRequest();
            if (body != null) {
                req.setEnabled(body.isEnabled());
                req.setSelectedChatIds(body.getSelectedChatIds());
                req.setTemplates(body.getTemplates());
            }
            return Result.success("已保存", configService.saveBotConfig(botKey, req));
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "保存机器人推送配置失败", log);
        }
    }

    /** Agent 导出文件推送（独立于外发泰国） */
    @PutMapping("/agent-push")
    public Result<Map<String, Object>> saveAgentPush(
            @RequestBody FeishuPmcNotifyConfigService.AgentPushSaveRequest body,
            HttpServletRequest request) {
        try {
            requireManager(request);
            return Result.success("Agent推送已保存", configService.saveAgentPushConfig(body));
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "保存 Agent 推送配置失败", log);
        }
    }

    @PostMapping("/bots")
    public Result<Map<String, Object>> createBot(@RequestBody BotUpsertRequest body, HttpServletRequest request) {
        try {
            requireManager(request);
            rejectOutThFromFramework(body, null);
            FeishuBot bot = configService.createBot(body);
            Map<String, Object> view = configService.buildAdminView();
            view.put("createdBotId", bot.getId());
            return Result.success("机器人已创建", view);
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "创建机器人失败", log);
        }
    }

    @PutMapping("/bots/{id}")
    public Result<Map<String, Object>> updateBot(@PathVariable("id") Long id,
                                                 @RequestBody BotUpsertRequest body,
                                                 HttpServletRequest request) {
        try {
            requireManager(request);
            rejectOutThFromFramework(body, id);
            configService.updateBot(id, body);
            return Result.success("已保存", configService.buildAdminView());
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "更新机器人失败", log);
        }
    }

    @DeleteMapping("/bots/{id}")
    public Result<Map<String, Object>> deleteBot(@PathVariable("id") Long id, HttpServletRequest request) {
        try {
            requireManager(request);
            rejectOutThFromFramework(null, id);
            configService.deleteBot(id);
            return Result.success("已删除", configService.buildAdminView());
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "删除机器人失败", log);
        }
    }

    @PostMapping("/chats")
    public Result<Map<String, Object>> createChat(@RequestBody ChatUpsertRequest body, HttpServletRequest request) {
        try {
            requireManager(request);
            FeishuChat chat = configService.createChat(body);
            Map<String, Object> view = configService.buildAdminView();
            view.put("createdChatId", chat.getId());
            return Result.success("推送群已添加", view);
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "添加推送群失败", log);
        }
    }

    @PutMapping("/chats/{id}")
    public Result<Map<String, Object>> updateChat(@PathVariable("id") Long id,
                                                  @RequestBody ChatUpsertRequest body,
                                                  HttpServletRequest request) {
        try {
            requireManager(request);
            configService.updateChat(id, body);
            return Result.success("已保存", configService.buildAdminView());
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "更新推送群失败", log);
        }
    }

    @DeleteMapping("/chats/{id}")
    public Result<Map<String, Object>> deleteChat(@PathVariable("id") Long id, HttpServletRequest request) {
        try {
            requireManager(request);
            configService.deleteChat(id);
            return Result.success("已删除", configService.buildAdminView());
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "删除推送群失败", log);
        }
    }

    @PostMapping("/chats/{id}/refresh-name")
    public Result<?> refreshChatName(@PathVariable("id") Long id,
                                     @RequestParam(value = "botId", required = false) Long botId,
                                     HttpServletRequest request) {
        try {
            requireManager(request);
            String name = configService.refreshChatName(id, botId);
            return Result.success("已更新群名", Map.of("name", name, "view", configService.buildAdminView()));
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "拉取群名失败", log);
        }
    }

    /** 更新推送人 open_id（写入 file_vault_user.userid） */
    @PutMapping("/persons/{id}")
    public Result<Map<String, Object>> updatePerson(@PathVariable("id") Long id,
                                                    @RequestBody PersonUpsertRequest body,
                                                    HttpServletRequest request) {
        try {
            requireManager(request);
            configService.updatePersonOpenId(id, body);
            return Result.success("已保存", configService.buildAdminView());
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "更新推送人失败", log);
        }
    }

    @PostMapping("/test")
    public Result<?> sendTest(@RequestBody(required = false) TestRequest body, HttpServletRequest request) {
        try {
            requireManager(request);
            String botKey = body == null ? null : body.getBotKey();
            if (!StringUtils.hasText(botKey) && body != null && body.getBotId() != null) {
                botKey = String.valueOf(body.getBotId());
            }
            String event = body == null ? null : body.getEventKey();
            List<String> chats = body == null ? null : body.getChatIds();
            int sent = configService.sendTest(botKey, event, chats);
            int total = chats != null && !chats.isEmpty()
                    ? chats.size()
                    : configService.selectedChatIds().size();
            String recipients = configService.describeGroupRecipients();
            boolean ok = sent > 0 && (total <= 0 || sent >= total);
            outboxService.recordDirect(
                    FeishuPushOutboxService.BIZ_OUTTH_FORM,
                    StringUtils.hasText(event) ? event : "test",
                    null,
                    FeishuPushOutboxService.CHANNEL_GROUP_TEXT,
                    FeishuPushOutboxService.MSG_TEXT,
                    "【群测试】sent=" + sent + (total > 0 ? "/" + total : ""),
                    null,
                    recipients,
                    ok,
                    "群测试 sent=" + sent + (total > 0 ? "/" + total : ""));
            return Result.success("测试消息已发送到 " + sent + " 个群", Map.of("sent", sent));
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "发送测试消息失败", log);
        }
    }

    /** 仅测私信：不发群，按 openId / 已勾选推送人发 */
    @PostMapping("/test-dm")
    public Result<?> sendDmTest(@RequestBody(required = false) TestRequest body, HttpServletRequest request) {
        try {
            requireManager(request);
            String botKey = body == null ? null : body.getBotKey();
            if (!StringUtils.hasText(botKey) && body != null && body.getBotId() != null) {
                botKey = String.valueOf(body.getBotId());
            }
            String event = body == null ? null : body.getEventKey();
            List<String> openIds = body == null ? null : body.getOpenIds();
            Map<String, Object> result = configService.sendDmTest(botKey, event, openIds);
            int sent = result.get("sent") instanceof Number ? ((Number) result.get("sent")).intValue() : 0;
            int total = result.get("total") instanceof Number ? ((Number) result.get("total")).intValue() : 0;
            @SuppressWarnings("unchecked")
            List<String> okNames = result.get("ok") instanceof List
                    ? (List<String>) result.get("ok")
                    : java.util.Collections.emptyList();
            String recipients = okNames.isEmpty() ? "" : String.join("、", okNames);
            Object failObj = result.get("fail");
            if (failObj instanceof List && !((List<?>) failObj).isEmpty()) {
                String failPart = ((List<?>) failObj).stream()
                        .map(String::valueOf)
                        .collect(java.util.stream.Collectors.joining("、"));
                recipients = (StringUtils.hasText(recipients) ? recipients + "；失败：" : "失败：") + failPart;
            }
            boolean ok = sent > 0 && sent >= total;
            outboxService.recordDirect(
                    FeishuPushOutboxService.BIZ_OUTTH_FORM,
                    StringUtils.hasText(event) ? event : "test",
                    null,
                    FeishuPushOutboxService.CHANNEL_DM,
                    FeishuPushOutboxService.MSG_TEXT,
                    "【私信测试】sent=" + sent + "/" + total,
                    null,
                    recipients,
                    ok,
                    "私信测试 sent=" + sent + "/" + total);
            return Result.success("私信测试已发送到 " + sent + " 人", result);
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "私信测试失败", log);
        }
    }

    /** 临时联调：把 7 类私信卡片示例逐一发给指定创建人，肉眼核对样式。 */
    @PostMapping("/test-dm-cards")
    public Result<?> testDmCards(@RequestParam(value = "username", defaultValue = "赖金荣") String username,
                                 HttpServletRequest request) {
        try {
            requireManager(request);
            Map<String, Object> result = outThFormChangeNotifyService.previewDmCards(username);
            return Result.success("已逐类私信到 " + username, result);
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "私信卡片联调失败", log);
        }
    }

    /**
     * 按单号补发建单物料表图片（群 / 私信）。
     * 用于失败告警后人工补发，例如 formNo=260918001。
     */
    @PostMapping("/resend-created-image")
    public Result<?> resendCreatedImage(@RequestBody(required = false) ResendImageRequest body,
                                        HttpServletRequest request) {
        try {
            requireManager(request);
            if (body == null || !StringUtils.hasText(body.getFormNo())) {
                throw new IllegalArgumentException("formNo 不能为空");
            }
            boolean toGroup = body.getToGroup() == null || Boolean.TRUE.equals(body.getToGroup());
            boolean toDm = body.getToDm() == null || Boolean.TRUE.equals(body.getToDm());
            FeishuPmcNotifyConfigService.ImageSendOutcome out =
                    configService.resendCreatedMaterialImage(body.getFormNo().trim(), toGroup, toDm);
            Map<String, Object> data = Map.of(
                    "ok", out.isOk(),
                    "sent", out.getSent(),
                    "expected", out.getExpected(),
                    "message", out.getMessage() == null ? "" : out.getMessage()
            );
            if (out.isOk()) {
                return Result.success(out.getMessage(), data);
            }
            Result<Map<String, Object>> fail = Result.error(
                    out.getMessage() == null ? "图片补发失败" : out.getMessage());
            fail.setData(data);
            return fail;
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "补发建单图片失败", log);
        }
    }

    private void requireManager(HttpServletRequest request) {
        portalPageAuth.requirePage(request, "botNotify");
    }

    /** 外发泰国发信应用只在外发泰国页面维护，框架机器人接口不能新建、改写或删除。 */
    private void rejectOutThFromFramework(BotUpsertRequest body, Long id) {
        boolean feature = body != null
                && FeishuPmcNotifyConfigService.FEATURE_OUTTH_FORM.equals(
                body.getFeatureCode() == null ? "" : body.getFeatureCode().trim());
        if (feature || configService.isOutThFeatureBot(id)) {
            throw new IllegalArgumentException("外发泰国发信应用请在外发泰国页面左侧「飞书通知」里配置");
        }
    }

    @Data
    public static class TestRequest {
        private Long botId;
        private String botKey;
        private String eventKey;
        private List<String> chatIds;
        /** 私信测试指定收件人 open_id；为空则用机器人已勾选的艾特人 */
        private List<String> openIds;
    }

    @Data
    public static class ResendImageRequest {
        private String formNo;
        /** 默认 true */
        private Boolean toGroup;
        /** 默认 true */
        private Boolean toDm;
    }
}
