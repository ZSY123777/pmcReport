package com.poi.feishu;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.poi.entity.FeishuBot;
import com.poi.entity.FeishuBotChat;
import com.poi.entity.FeishuBotTemplate;
import com.poi.entity.FeishuChat;
import com.poi.entity.FileVaultUser;
import com.poi.mapper.FeishuBotChatMapper;
import com.poi.mapper.FeishuBotMapper;
import com.poi.mapper.FeishuBotTemplateMapper;
import com.poi.mapper.FeishuChatMapper;
import com.poi.mapper.FileVaultUserMapper;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import javax.annotation.PostConstruct;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 飞书机器人全配置：机器人 / 推送群 / 推送人 / 绑定 / 模板，全部落库。
 * 推送人库复用 file_vault_user，其中 userid 字段即为飞书 open_id。
 */
@Slf4j
@Service
public class FeishuPmcNotifyConfigService {

    public static final String BOT_APP = "app";
    public static final String BOT_PMC = "pmc";

    public static final String FEATURE_AGENT_EXPORT = "agent_export";
    public static final String FEATURE_OUTTH_FORM = "outth_form";

    public static final String EVENT_CREATED = "created";
    public static final String EVENT_STATUS = "status";
    public static final String EVENT_SPLIT = "split";
    public static final String EVENT_MERGE = "merge";
    public static final String EVENT_DELETED = "deleted";

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final Path LEGACY_NEW = Paths.get("./data/feishu-bot-notify.json");
    private static final Path LEGACY_OLD = Paths.get("./data/feishu-pmc-notify.json");

    @Autowired
    private FeishuProperties feishuProperties;
    @Autowired
    private FeishuOpenApiClient feishuOpenApiClient;
    @Autowired
    private FeishuBotMapper botMapper;
    @Autowired
    private FeishuChatMapper chatMapper;
    @Autowired
    private FeishuBotChatMapper botChatMapper;
    @Autowired
    private FeishuBotTemplateMapper templateMapper;
    @Autowired
    private FileVaultUserMapper fileVaultUserMapper;

    private final Object lock = new Object();

    @PostConstruct
    public void init() {
        try {
            ensureSeeded();
        } catch (Exception e) {
            log.warn("飞书机器人配置初始化跳过（表可能尚未创建）: {}", e.getMessage());
        }
    }

    /** 管理页总览 */
    public Map<String, Object> buildAdminView() {
        ensureSeeded();
        List<FeishuBot> bots = listBots();
        List<FeishuChat> chats = listChats();
        Map<Long, List<FeishuBotChat>> bindsByBot = listAllBinds().stream()
                .collect(Collectors.groupingBy(FeishuBotChat::getBotId, LinkedHashMap::new, Collectors.toList()));
        Map<Long, Map<String, String>> tplByBot = loadAllTemplates();

        List<Map<String, Object>> botViews = new ArrayList<>();
        for (FeishuBot bot : bots) {
            botViews.add(buildBotView(bot, chats, bindsByBot.getOrDefault(bot.getId(), List.of()),
                    tplByBot.getOrDefault(bot.getId(), Map.of())));
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("bots", botViews);
        out.put("chats", chats.stream().map(this::chatRow).collect(Collectors.toList()));
        out.put("persons", listPersons());
        out.put("featureOptions", featureOptions());
        out.put("events", eventMeta());
        out.put("placeholders", placeholderMeta(List.of()));

        // 兼容旧前端：摊开 outth 机器人详情
        FeishuBot pmcBot = findByFeature(FEATURE_OUTTH_FORM);
        if (pmcBot == null) {
            pmcBot = findByKey(BOT_PMC);
        }
        if (pmcBot != null) {
            final Long pmcId = pmcBot.getId();
            final String pmcKey = pmcBot.getBotKey();
            final String pmcName = pmcBot.getName();
            Map<String, Object> pmcView = botViews.stream()
                    .filter(b -> Objects.equals(b.get("id"), pmcId))
                    .findFirst()
                    .orElse(null);
            if (pmcView != null) {
                out.putAll(pmcView);
                out.put("botKey", pmcKey);
                out.put("botName", pmcName);
            }
        }
        return out;
    }

    public FeishuBot createBot(BotUpsertRequest req) {
        if (req == null) throw new IllegalArgumentException("参数不能为空");
        String key = normalizeKey(req.getBotKey());
        if (!StringUtils.hasText(key)) {
            throw new IllegalArgumentException("机器人标识 botKey 不能为空");
        }
        if (!StringUtils.hasText(req.getName())) {
            throw new IllegalArgumentException("机器人名称不能为空");
        }
        if (!StringUtils.hasText(req.getAppId()) || !StringUtils.hasText(req.getAppSecret())) {
            throw new IllegalArgumentException("App ID / Secret 不能为空");
        }
        synchronized (lock) {
            if (findByKey(key) != null) {
                throw new IllegalArgumentException("机器人标识已存在: " + key);
            }
            String feature = normalizeFeature(req.getFeatureCode());
            clearFeature(feature, null);
            FeishuBot bot = new FeishuBot();
            bot.setBotKey(key);
            bot.setName(req.getName().trim());
            bot.setPurpose(trimToNull(req.getPurpose()));
            bot.setAppId(req.getAppId().trim());
            bot.setAppSecret(req.getAppSecret().trim());
            bot.setFeatureCode(feature);
            bot.setEnabled(req.getEnabled() == null || req.getEnabled());
            bot.setSortOrder(req.getSortOrder() == null ? nextSort() : req.getSortOrder());
            if (req.getAtMentions() != null) {
                bot.setAtMentionsJson(serializeMentions(req.getAtMentions()));
            }
            LocalDateTime now = LocalDateTime.now();
            bot.setCreatedAt(now);
            bot.setUpdatedAt(now);
            botMapper.insert(bot);
            if (FEATURE_OUTTH_FORM.equals(feature)) {
                saveTemplates(bot.getId(), defaultTemplates());
            }
            if (req.getBoundChatIds() != null) {
                saveBindings(bot.getId(), req.getBoundChatIds(), req.getSelectedChatIds());
            }
            return bot;
        }
    }

    public FeishuBot updateBot(Long id, BotUpsertRequest req) {
        if (id == null) throw new IllegalArgumentException("id 不能为空");
        if (req == null) throw new IllegalArgumentException("参数不能为空");
        synchronized (lock) {
            FeishuBot bot = botMapper.selectById(id);
            if (bot == null) throw new IllegalArgumentException("机器人不存在");
            if (StringUtils.hasText(req.getBotKey())) {
                String key = normalizeKey(req.getBotKey());
                FeishuBot other = findByKey(key);
                if (other != null && !other.getId().equals(id)) {
                    throw new IllegalArgumentException("机器人标识已存在: " + key);
                }
                bot.setBotKey(key);
            }
            if (StringUtils.hasText(req.getName())) {
                bot.setName(req.getName().trim());
            }
            if (req.getPurpose() != null) {
                bot.setPurpose(trimToNull(req.getPurpose()));
            }
            if (StringUtils.hasText(req.getAppId())) {
                bot.setAppId(req.getAppId().trim());
            }
            if (StringUtils.hasText(req.getAppSecret())) {
                bot.setAppSecret(req.getAppSecret().trim());
            }
            if (req.getFeatureCode() != null) {
                String feature = normalizeFeature(req.getFeatureCode());
                clearFeature(feature, id);
                bot.setFeatureCode(feature);
            }
            if (req.getEnabled() != null) {
                bot.setEnabled(req.getEnabled());
            }
            if (req.getSortOrder() != null) {
                bot.setSortOrder(req.getSortOrder());
            }
            if (req.getAtMentions() != null) {
                bot.setAtMentionsJson(serializeMentions(req.getAtMentions()));
            }
            bot.setUpdatedAt(LocalDateTime.now());
            botMapper.updateById(bot);
            if (req.getBoundChatIds() != null || req.getSelectedChatIds() != null) {
                List<String> bound = req.getBoundChatIds();
                if (bound == null) {
                    bound = listBoundChatIds(id);
                }
                saveBindings(id, bound, req.getSelectedChatIds() != null
                        ? req.getSelectedChatIds()
                        : listSelectedChatIds(id));
            }
            if (req.getTemplates() != null) {
                saveTemplates(id, req.getTemplates());
            }
            return botMapper.selectById(id);
        }
    }

    public void deleteBot(Long id) {
        if (id == null) throw new IllegalArgumentException("id 不能为空");
        synchronized (lock) {
            FeishuBot bot = botMapper.selectById(id);
            if (bot == null) return;
            botChatMapper.delete(new LambdaQueryWrapper<FeishuBotChat>().eq(FeishuBotChat::getBotId, id));
            templateMapper.delete(new LambdaQueryWrapper<FeishuBotTemplate>().eq(FeishuBotTemplate::getBotId, id));
            botMapper.deleteById(id);
        }
    }

    public FeishuChat createChat(ChatUpsertRequest req) {
        if (req == null || !StringUtils.hasText(req.getChatId())) {
            throw new IllegalArgumentException("群 chatId 不能为空");
        }
        String chatId = req.getChatId().trim();
        synchronized (lock) {
            FeishuChat exist = findChatByOcId(chatId);
            if (exist != null) {
                throw new IllegalArgumentException("群已存在: " + chatId);
            }
            FeishuChat chat = new FeishuChat();
            chat.setChatId(chatId);
            chat.setName(StringUtils.hasText(req.getName()) ? req.getName().trim() : chatId);
            chat.setRemark(trimToNull(req.getRemark()));
            LocalDateTime now = LocalDateTime.now();
            chat.setCreatedAt(now);
            chat.setUpdatedAt(now);
            chatMapper.insert(chat);
            return chat;
        }
    }

    public FeishuChat updateChat(Long id, ChatUpsertRequest req) {
        if (id == null) throw new IllegalArgumentException("id 不能为空");
        synchronized (lock) {
            FeishuChat chat = chatMapper.selectById(id);
            if (chat == null) throw new IllegalArgumentException("群不存在");
            if (StringUtils.hasText(req.getChatId())) {
                String oc = req.getChatId().trim();
                FeishuChat other = findChatByOcId(oc);
                if (other != null && !other.getId().equals(id)) {
                    throw new IllegalArgumentException("群 chatId 已存在: " + oc);
                }
                chat.setChatId(oc);
            }
            if (req.getName() != null) {
                chat.setName(StringUtils.hasText(req.getName()) ? req.getName().trim() : chat.getChatId());
            }
            if (req.getRemark() != null) {
                chat.setRemark(trimToNull(req.getRemark()));
            }
            chat.setUpdatedAt(LocalDateTime.now());
            chatMapper.updateById(chat);
            return chat;
        }
    }

    public void deleteChat(Long id) {
        if (id == null) throw new IllegalArgumentException("id 不能为空");
        synchronized (lock) {
            botChatMapper.delete(new LambdaQueryWrapper<FeishuBotChat>().eq(FeishuBotChat::getChatPk, id));
            chatMapper.deleteById(id);
        }
    }

    /** 推送人库：file_vault_user，userid = 飞书 open_id */
    public List<Map<String, Object>> listPersons() {
        List<FileVaultUser> users = fileVaultUserMapper.selectList(
                new LambdaQueryWrapper<FileVaultUser>().orderByAsc(FileVaultUser::getUsername));
        List<Map<String, Object>> out = new ArrayList<>();
        for (FileVaultUser u : users) {
            if (u == null || !StringUtils.hasText(u.getUsername())) continue;
            out.add(personRow(u));
        }
        return out;
    }

    /**
     * 更新推送人 open_id（写入 file_vault_user.userid）。
     * openId 传空字符串可清空。
     */
    public Map<String, Object> updatePersonOpenId(Long id, PersonUpsertRequest req) {
        if (id == null) throw new IllegalArgumentException("id 不能为空");
        FileVaultUser user = fileVaultUserMapper.selectById(id);
        if (user == null) throw new IllegalArgumentException("推送人不存在");
        String openId = req == null ? null : req.getOpenId();
        String normalized = openId == null ? null : openId.trim();
        if (StringUtils.hasText(normalized) && !normalized.startsWith("ou_")) {
            throw new IllegalArgumentException("open_id 格式不正确，应以 ou_ 开头");
        }
        LambdaUpdateWrapper<FileVaultUser> uw = new LambdaUpdateWrapper<>();
        uw.eq(FileVaultUser::getId, id)
                .set(FileVaultUser::getUserid, StringUtils.hasText(normalized) ? normalized : null)
                .set(FileVaultUser::getUpdatedAt, LocalDateTime.now());
        fileVaultUserMapper.update(null, uw);
        FileVaultUser refreshed = fileVaultUserMapper.selectById(id);
        return personRow(refreshed != null ? refreshed : user);
    }

    private Map<String, Object> personRow(FileVaultUser u) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", u.getId());
        row.put("name", u.getUsername());
        row.put("openId", StringUtils.hasText(u.getUserid()) ? u.getUserid().trim() : "");
        row.put("remark", u.getRemark());
        row.put("enabled", u.getEnabled() == null || u.getEnabled());
        return row;
    }

    public String refreshChatName(Long chatPk, Long botId) {
        FeishuChat chat = chatMapper.selectById(chatPk);
        if (chat == null) throw new IllegalArgumentException("群不存在");
        FeishuBot bot = botId != null ? botMapper.selectById(botId) : null;
        if (bot == null) {
            bot = listBots().stream().findFirst().orElse(null);
        }
        if (bot == null) throw new IllegalStateException("请先配置至少一个机器人后再拉取群名");
        String name = feishuOpenApiClient.fetchChatName(bot.getAppId(), bot.getAppSecret(), chat.getChatId());
        if (StringUtils.hasText(name)) {
            chat.setName(name.trim());
            chat.setUpdatedAt(LocalDateTime.now());
            chatMapper.updateById(chat);
            return name.trim();
        }
        throw new IllegalStateException("未能获取群名称，请确认机器人已入群且凭证正确");
    }

    /** 兼容旧接口：按 botKey 保存开关/勾选群/模板 */
    public Map<String, Object> saveBotConfig(String botKey, BotSaveRequest req) {
        if (req == null) throw new IllegalArgumentException("配置不能为空");
        String key = StringUtils.hasText(botKey) ? normalizeKey(botKey) : BOT_PMC;
        synchronized (lock) {
            ensureSeeded();
            FeishuBot bot = findByKey(key);
            if (bot == null) {
                throw new IllegalArgumentException("未知机器人: " + key);
            }
            BotUpsertRequest up = new BotUpsertRequest();
            up.setEnabled(req.isEnabled());
            up.setBoundChatIds(req.getSelectedChatIds());
            up.setSelectedChatIds(req.getSelectedChatIds());
            up.setTemplates(req.getTemplates());
            updateBot(bot.getId(), up);
        }
        return buildAdminView();
    }

    public Map<String, Object> saveConfig(NotifyConfig incoming) {
        BotSaveRequest req = new BotSaveRequest();
        if (incoming != null) {
            req.setEnabled(incoming.isEnabled());
            req.setSelectedChatIds(incoming.getSelectedChatIds());
            req.setTemplates(incoming.getTemplates());
        }
        String key = incoming != null && StringUtils.hasText(incoming.getBotKey())
                ? incoming.getBotKey() : BOT_PMC;
        return saveBotConfig(key, req);
    }

    public String render(String eventKey, Map<String, String> vars) {
        FeishuBot bot = requireOutthBot();
        Map<String, String> templates = loadTemplates(bot.getId());
        String tpl = templates.get(eventKey);
        if (!StringUtils.hasText(tpl)) {
            tpl = defaultTemplates().get(eventKey);
        }
        if (!StringUtils.hasText(tpl)) return "";
        Map<String, String> all = new LinkedHashMap<>();
        if (vars != null) all.putAll(vars);
        all.putIfAbsent("时间", LocalDateTime.now().format(TIME_FMT));
        all.putIfAbsent("机器人", bot.getName());
        return renderTemplate(tpl, all, parseMentions(bot.getAtMentionsJson()));
    }

    /** 模板渲染：先替换艾特占位符，再替换普通字段 */
    private String renderTemplate(String tpl, Map<String, String> vars, List<AtMention> mentions) {
        String text = tpl == null ? "" : tpl;
        text = applyAtPlaceholders(text, vars, mentions);
        if (vars != null) {
            for (Map.Entry<String, String> e : vars.entrySet()) {
                text = text.replace("{" + e.getKey() + "}", e.getValue() == null ? "" : e.getValue());
            }
        }
        return text.replaceAll("\\{[^}]+\\}", "").trim();
    }

    private String applyAtPlaceholders(String text, Map<String, String> vars, List<AtMention> mentions) {
        if (!StringUtils.hasText(text)) return text;
        // {@所有人}
        text = text.replace("{@所有人}", "<at user_id=\"all\">所有人</at>");
        // {@操作人}：按姓名匹配已配置的艾特人；匹配不到则退回纯文本姓名
        String operator = vars == null ? null : vars.get("操作人");
        if (text.contains("{@操作人}")) {
            String atOp = resolveAtByName(mentions, operator);
            if (StringUtils.hasText(atOp)) {
                text = text.replace("{@操作人}", atOp);
            } else if (StringUtils.hasText(operator)) {
                text = text.replace("{@操作人}", operator.trim());
            } else {
                text = text.replace("{@操作人}", "");
            }
        }
        // {@配置的姓名}
        if (mentions != null) {
            for (AtMention m : mentions) {
                if (m == null || !StringUtils.hasText(m.getName()) || !StringUtils.hasText(m.getOpenId())) continue;
                String token = "{@" + m.getName().trim() + "}";
                text = text.replace(token, atTag(m.getOpenId().trim(), m.getName().trim()));
            }
        }
        return text;
    }

    private static String resolveAtByName(List<AtMention> mentions, String name) {
        if (!StringUtils.hasText(name) || mentions == null) return null;
        String n = name.trim();
        for (AtMention m : mentions) {
            if (m != null && n.equals(m.getName() == null ? "" : m.getName().trim())
                    && StringUtils.hasText(m.getOpenId())) {
                return atTag(m.getOpenId().trim(), n);
            }
        }
        return null;
    }

    private static String atTag(String openId, String name) {
        return "<at user_id=\"" + openId + "\">" + (name == null ? "" : name) + "</at>";
    }

    public boolean shouldNotify(String eventKey) {
        FeishuBot bot = findByFeature(FEATURE_OUTTH_FORM);
        if (bot == null || !Boolean.TRUE.equals(bot.getEnabled())) return false;
        if (listSelectedChatIds(bot.getId()).isEmpty()) return false;
        String tpl = loadTemplates(bot.getId()).get(eventKey);
        return StringUtils.hasText(tpl);
    }

    public List<String> selectedChatIds() {
        FeishuBot bot = findByFeature(FEATURE_OUTTH_FORM);
        if (bot == null) return List.of();
        return listSelectedChatIds(bot.getId());
    }

    public boolean isAppPushEnabled() {
        FeishuBot bot = findByFeature(FEATURE_AGENT_EXPORT);
        return bot != null && Boolean.TRUE.equals(bot.getEnabled());
    }

    public List<String> selectedAppChatIds() {
        FeishuBot bot = findByFeature(FEATURE_AGENT_EXPORT);
        if (bot == null) {
            FeishuProperties.App a = feishuProperties.getApp();
            return FeishuOpenApiClient.splitChatIds(a == null ? "" : a.getChatId());
        }
        List<String> selected = listSelectedChatIds(bot.getId());
        if (!selected.isEmpty()) return selected;
        FeishuProperties.App a = feishuProperties.getApp();
        return FeishuOpenApiClient.splitChatIds(a == null ? "" : a.getChatId());
    }

    /** 运行时凭证：按功能码取启用中的机器人 */
    public BotRuntime resolveFeatureBot(String featureCode) {
        FeishuBot bot = findByFeature(featureCode);
        if (bot == null || !Boolean.TRUE.equals(bot.getEnabled())) return null;
        if (!StringUtils.hasText(bot.getAppId()) || !StringUtils.hasText(bot.getAppSecret())) return null;
        BotRuntime rt = new BotRuntime();
        rt.setId(bot.getId());
        rt.setBotKey(bot.getBotKey());
        rt.setName(bot.getName());
        rt.setAppId(bot.getAppId());
        rt.setAppSecret(bot.getAppSecret());
        rt.setSelectedChatIds(listSelectedChatIds(bot.getId()));
        return rt;
    }

    public int sendRendered(String eventKey, Map<String, String> vars) {
        if (!shouldNotify(eventKey)) return 0;
        FeishuBot bot = requireOutthBot();
        String text = render(eventKey, vars);
        if (!StringUtils.hasText(text)) return 0;
        int sent = 0;
        for (String chatId : listSelectedChatIds(bot.getId())) {
            if (feishuOpenApiClient.sendTextToChat(bot.getAppId(), bot.getAppSecret(), chatId, text)) {
                sent++;
            }
        }
        return sent;
    }

    public int sendTest(String botKey, String eventKey, List<String> chatIdsOverride) {
        ensureSeeded();
        FeishuBot bot;
        if (StringUtils.hasText(botKey) && botKey.matches("\\d+")) {
            bot = botMapper.selectById(Long.parseLong(botKey.trim()));
        } else {
            String key = StringUtils.hasText(botKey) ? normalizeKey(botKey) : BOT_PMC;
            bot = findByKey(key);
        }
        if (bot == null) throw new IllegalArgumentException("机器人不存在");
        if (!StringUtils.hasText(bot.getAppId()) || !StringUtils.hasText(bot.getAppSecret())) {
            throw new IllegalStateException("机器人 App ID/Secret 未配置");
        }
        List<String> targets = chatIdsOverride != null && !chatIdsOverride.isEmpty()
                ? chatIdsOverride
                : listSelectedChatIds(bot.getId());
        if (targets == null || targets.isEmpty()) {
            throw new IllegalArgumentException("请先勾选至少一个推送群");
        }

        String text;
        if (FEATURE_OUTTH_FORM.equals(bot.getFeatureCode())) {
            String ek = StringUtils.hasText(eventKey) ? eventKey.trim() : EVENT_CREATED;
            Map<String, String> vars = sampleVars(bot.getName());
            Map<String, String> templates = loadTemplates(bot.getId());
            String tpl = templates.getOrDefault(ek, defaultTemplates().get(ek));
            if (!StringUtils.hasText(tpl)) {
                throw new IllegalArgumentException("该事件模板为空，请先填写文案");
            }
            text = renderTemplate(tpl, vars, parseMentions(bot.getAtMentionsJson()));
        } else {
            text = "【" + bot.getName() + "】测试消息\n时间：" + LocalDateTime.now().format(TIME_FMT)
                    + "\n用途：连通性测试";
        }
        int sent = 0;
        for (String chatId : targets) {
            if (feishuOpenApiClient.sendTextToChat(bot.getAppId(), bot.getAppSecret(), chatId, text)) {
                sent++;
            }
        }
        return sent;
    }

    public int sendTest(String eventKey, List<String> chatIdsOverride) {
        return sendTest(BOT_PMC, eventKey, chatIdsOverride);
    }

    public int sendTestById(Long botId, String eventKey, List<String> chatIdsOverride) {
        return sendTest(String.valueOf(botId), eventKey, chatIdsOverride);
    }

    // ---------- seed / migrate ----------

    private void ensureSeeded() {
        synchronized (lock) {
            Long count;
            try {
                count = botMapper.selectCount(new LambdaQueryWrapper<>());
            } catch (Exception e) {
                throw new IllegalStateException("飞书配置表不可用，请先执行 sql/feishu_bot_config.sql: " + e.getMessage(), e);
            }
            if (count != null && count > 0) return;
            seedFromYmlAndLegacyJson();
        }
    }

    private void seedFromYmlAndLegacyJson() {
        log.info("飞书机器人表为空，从 yml / 旧 JSON 初始化…");
        JSONObject legacyRoot = readLegacyJson();
        JSONObject appJson = legacyRoot != null ? legacyRoot.getJSONObject("app") : null;
        JSONObject pmcJson = legacyRoot != null ? legacyRoot.getJSONObject("pmc") : null;
        if (legacyRoot != null && appJson == null && pmcJson == null
                && (legacyRoot.containsKey("enabled") || legacyRoot.containsKey("templates"))) {
            pmcJson = legacyRoot;
        }

        FeishuProperties.App app = feishuProperties.getApp();
        FeishuProperties.Pmc pmc = feishuProperties.getPmc();

        Map<String, FeishuChat> chatIndex = new LinkedHashMap<>();
        seedChats(chatIndex, app == null ? "" : app.getChatId());
        seedChats(chatIndex, pmc == null ? "" : pmc.getChatId());
        if (appJson != null) seedChats(chatIndex, joinIds(appJson.getJSONArray("selectedChatIds")));
        if (pmcJson != null) seedChats(chatIndex, joinIds(pmcJson.getJSONArray("selectedChatIds")));

        for (FeishuChat c : chatIndex.values()) {
            chatMapper.insert(c);
        }
        // reload ids
        chatIndex.clear();
        for (FeishuChat c : listChats()) {
            chatIndex.put(c.getChatId(), c);
        }

        LocalDateTime now = LocalDateTime.now();
        FeishuBot appBot = new FeishuBot();
        appBot.setBotKey(BOT_APP);
        appBot.setName(app != null && StringUtils.hasText(app.getName()) ? app.getName().trim() : "导出推送机器人");
        appBot.setPurpose("Agent 导出成功后，把文件推到飞书群");
        appBot.setAppId(app == null ? "" : nz(app.getId()));
        appBot.setAppSecret(app == null ? "" : nz(app.getSecret()));
        appBot.setFeatureCode(FEATURE_AGENT_EXPORT);
        appBot.setEnabled(appJson == null || !appJson.containsKey("enabled") || appJson.getBooleanValue("enabled"));
        appBot.setSortOrder(10);
        appBot.setCreatedAt(now);
        appBot.setUpdatedAt(now);
        botMapper.insert(appBot);
        bindSelected(appBot.getId(), chatIndex,
                appJson != null ? jsonIds(appJson.getJSONArray("selectedChatIds"))
                        : FeishuOpenApiClient.splitChatIds(app == null ? "" : app.getChatId()));

        FeishuBot pmcBot = new FeishuBot();
        pmcBot.setBotKey(BOT_PMC);
        pmcBot.setName(pmc != null && StringUtils.hasText(pmc.getName()) ? pmc.getName().trim() : "PMC机器人");
        pmcBot.setPurpose("外发泰国单据新建 / 状态变更 / 拆合 / 删除提醒");
        pmcBot.setAppId(pmc == null ? "" : nz(pmc.getId()));
        pmcBot.setAppSecret(pmc == null ? "" : nz(pmc.getSecret()));
        pmcBot.setFeatureCode(FEATURE_OUTTH_FORM);
        pmcBot.setEnabled(pmcJson == null || !pmcJson.containsKey("enabled") || pmcJson.getBooleanValue("enabled"));
        pmcBot.setSortOrder(20);
        pmcBot.setCreatedAt(now);
        pmcBot.setUpdatedAt(now);
        botMapper.insert(pmcBot);
        bindSelected(pmcBot.getId(), chatIndex,
                pmcJson != null ? jsonIds(pmcJson.getJSONArray("selectedChatIds"))
                        : FeishuOpenApiClient.splitChatIds(pmc == null ? "" : pmc.getChatId()));

        Map<String, String> templates = defaultTemplates();
        if (pmcJson != null && pmcJson.getJSONObject("templates") != null) {
            for (Map.Entry<String, Object> e : pmcJson.getJSONObject("templates").entrySet()) {
                if (StringUtils.hasText(e.getKey()) && e.getValue() != null) {
                    templates.put(e.getKey().trim(), String.valueOf(e.getValue()));
                }
            }
        }
        saveTemplates(pmcBot.getId(), templates);
        log.info("飞书机器人配置已初始化：app + pmc");
    }

    private void seedChats(Map<String, FeishuChat> index, String raw) {
        for (String id : FeishuOpenApiClient.splitChatIds(raw)) {
            if (index.containsKey(id)) continue;
            FeishuChat c = new FeishuChat();
            c.setChatId(id);
            c.setName(id);
            LocalDateTime now = LocalDateTime.now();
            c.setCreatedAt(now);
            c.setUpdatedAt(now);
            index.put(id, c);
        }
    }

    private void bindSelected(Long botId, Map<String, FeishuChat> chatIndex, List<String> selectedOcIds) {
        Set<String> selected = new LinkedHashSet<>(selectedOcIds == null ? List.of() : selectedOcIds);
        for (String oc : selected) {
            FeishuChat chat = chatIndex.get(oc);
            if (chat == null) continue;
            FeishuBotChat bind = new FeishuBotChat();
            bind.setBotId(botId);
            bind.setChatPk(chat.getId());
            bind.setSelected(true);
            bind.setCreatedAt(LocalDateTime.now());
            botChatMapper.insert(bind);
        }
    }

    private JSONObject readLegacyJson() {
        try {
            Path path = Files.isRegularFile(LEGACY_NEW) ? LEGACY_NEW
                    : (Files.isRegularFile(LEGACY_OLD) ? LEGACY_OLD : null);
            if (path == null) return null;
            return JSON.parseObject(Files.readString(path, StandardCharsets.UTF_8));
        } catch (Exception e) {
            log.warn("读取旧飞书 JSON 配置失败: {}", e.getMessage());
            return null;
        }
    }

    // ---------- helpers ----------

    private Map<String, Object> buildBotView(FeishuBot bot, List<FeishuChat> allChats,
                                             List<FeishuBotChat> binds, Map<String, String> templates) {
        Map<Long, FeishuBotChat> bindMap = binds.stream()
                .collect(Collectors.toMap(FeishuBotChat::getChatPk, b -> b, (a, b) -> a));
        List<Map<String, Object>> chatRows = new ArrayList<>();
        List<String> selected = new ArrayList<>();
        List<String> boundOc = new ArrayList<>();
        for (FeishuChat chat : allChats) {
            FeishuBotChat bind = bindMap.get(chat.getId());
            boolean linked = bind != null;
            boolean sel = bind != null && Boolean.TRUE.equals(bind.getSelected());
            Map<String, Object> row = chatRow(chat);
            row.put("bound", linked);
            row.put("selected", sel);
            chatRows.add(row);
            if (linked) boundOc.add(chat.getChatId());
            if (sel) selected.add(chat.getChatId());
        }

        boolean outth = FEATURE_OUTTH_FORM.equals(bot.getFeatureCode());
        List<String> features = outth
                ? List.of("basic", "template", "vars")
                : List.of("basic");

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", bot.getId());
        out.put("key", bot.getBotKey());
        out.put("botKey", bot.getBotKey());
        out.put("name", bot.getName());
        out.put("purpose", bot.getPurpose());
        out.put("appId", bot.getAppId());
        out.put("appSecretMasked", maskSecret(bot.getAppSecret()));
        out.put("hasSecret", StringUtils.hasText(bot.getAppSecret()));
        out.put("featureCode", bot.getFeatureCode() == null ? "" : bot.getFeatureCode());
        out.put("enabled", Boolean.TRUE.equals(bot.getEnabled()));
        out.put("sortOrder", bot.getSortOrder());
        out.put("features", features);
        out.put("chats", chatRows);
        out.put("boundChatIds", boundOc);
        out.put("selectedChatIds", selected);
        List<AtMention> mentions = parseMentions(bot.getAtMentionsJson());
        out.put("atMentions", mentions);
        if (outth) {
            Map<String, String> tpl = new LinkedHashMap<>(defaultTemplates());
            tpl.putAll(templates);
            out.put("templates", tpl);
            out.put("events", eventMeta());
            out.put("placeholders", placeholderMeta(mentions));
        } else {
            out.put("templates", templates == null ? Map.of() : templates);
            out.put("placeholders", atPlaceholderMeta(mentions));
        }
        return out;
    }

    private Map<String, Object> chatRow(FeishuChat chat) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("id", chat.getId());
        row.put("chatId", chat.getChatId());
        row.put("name", StringUtils.hasText(chat.getName()) ? chat.getName() : chat.getChatId());
        row.put("remark", chat.getRemark());
        return row;
    }

    private void saveBindings(Long botId, List<String> boundOcIds, List<String> selectedOcIds) {
        botChatMapper.delete(new LambdaQueryWrapper<FeishuBotChat>().eq(FeishuBotChat::getBotId, botId));
        Set<String> bound = new LinkedHashSet<>();
        if (boundOcIds != null) {
            for (String id : boundOcIds) {
                if (StringUtils.hasText(id)) bound.add(id.trim());
            }
        }
        Set<String> selected = new LinkedHashSet<>();
        if (selectedOcIds != null) {
            for (String id : selectedOcIds) {
                if (StringUtils.hasText(id)) selected.add(id.trim());
            }
        }
        // 勾选的一定绑定
        bound.addAll(selected);
        Map<String, FeishuChat> byOc = listChats().stream()
                .collect(Collectors.toMap(FeishuChat::getChatId, c -> c, (a, b) -> a));
        for (String oc : bound) {
            FeishuChat chat = byOc.get(oc);
            if (chat == null) {
                // 自动建群
                ChatUpsertRequest cr = new ChatUpsertRequest();
                cr.setChatId(oc);
                chat = createChat(cr);
                byOc.put(oc, chat);
            }
            FeishuBotChat bind = new FeishuBotChat();
            bind.setBotId(botId);
            bind.setChatPk(chat.getId());
            bind.setSelected(selected.contains(oc));
            bind.setCreatedAt(LocalDateTime.now());
            botChatMapper.insert(bind);
        }
    }

    private void saveTemplates(Long botId, Map<String, String> templates) {
        if (templates == null) return;
        for (Map.Entry<String, String> e : templates.entrySet()) {
            if (!StringUtils.hasText(e.getKey())) continue;
            String eventKey = e.getKey().trim();
            FeishuBotTemplate exist = templateMapper.selectOne(new LambdaQueryWrapper<FeishuBotTemplate>()
                    .eq(FeishuBotTemplate::getBotId, botId)
                    .eq(FeishuBotTemplate::getEventKey, eventKey));
            if (exist == null) {
                FeishuBotTemplate t = new FeishuBotTemplate();
                t.setBotId(botId);
                t.setEventKey(eventKey);
                t.setContent(e.getValue() == null ? "" : e.getValue());
                t.setUpdatedAt(LocalDateTime.now());
                templateMapper.insert(t);
            } else {
                exist.setContent(e.getValue() == null ? "" : e.getValue());
                exist.setUpdatedAt(LocalDateTime.now());
                templateMapper.updateById(exist);
            }
        }
    }

    private Map<String, String> loadTemplates(Long botId) {
        List<FeishuBotTemplate> list = templateMapper.selectList(new LambdaQueryWrapper<FeishuBotTemplate>()
                .eq(FeishuBotTemplate::getBotId, botId));
        Map<String, String> m = new LinkedHashMap<>();
        for (FeishuBotTemplate t : list) {
            m.put(t.getEventKey(), t.getContent() == null ? "" : t.getContent());
        }
        return m;
    }

    private Map<Long, Map<String, String>> loadAllTemplates() {
        List<FeishuBotTemplate> list = templateMapper.selectList(new LambdaQueryWrapper<>());
        Map<Long, Map<String, String>> out = new LinkedHashMap<>();
        for (FeishuBotTemplate t : list) {
            out.computeIfAbsent(t.getBotId(), k -> new LinkedHashMap<>())
                    .put(t.getEventKey(), t.getContent() == null ? "" : t.getContent());
        }
        return out;
    }

    private List<String> listSelectedChatIds(Long botId) {
        List<FeishuBotChat> binds = botChatMapper.selectList(new LambdaQueryWrapper<FeishuBotChat>()
                .eq(FeishuBotChat::getBotId, botId)
                .eq(FeishuBotChat::getSelected, true));
        if (binds.isEmpty()) return new ArrayList<>();
        Set<Long> pks = binds.stream().map(FeishuBotChat::getChatPk).collect(Collectors.toSet());
        return listChats().stream()
                .filter(c -> pks.contains(c.getId()))
                .map(FeishuChat::getChatId)
                .collect(Collectors.toCollection(ArrayList::new));
    }

    private List<String> listBoundChatIds(Long botId) {
        List<FeishuBotChat> binds = botChatMapper.selectList(new LambdaQueryWrapper<FeishuBotChat>()
                .eq(FeishuBotChat::getBotId, botId));
        if (binds.isEmpty()) return new ArrayList<>();
        Set<Long> pks = binds.stream().map(FeishuBotChat::getChatPk).collect(Collectors.toSet());
        return listChats().stream()
                .filter(c -> pks.contains(c.getId()))
                .map(FeishuChat::getChatId)
                .collect(Collectors.toCollection(ArrayList::new));
    }

    private List<FeishuBot> listBots() {
        return botMapper.selectList(new LambdaQueryWrapper<FeishuBot>()
                .orderByAsc(FeishuBot::getSortOrder)
                .orderByAsc(FeishuBot::getId));
    }

    private List<FeishuChat> listChats() {
        return chatMapper.selectList(new LambdaQueryWrapper<FeishuChat>()
                .orderByAsc(FeishuChat::getId));
    }

    private List<FeishuBotChat> listAllBinds() {
        return botChatMapper.selectList(new LambdaQueryWrapper<>());
    }

    private FeishuBot findByKey(String key) {
        if (!StringUtils.hasText(key)) return null;
        return botMapper.selectOne(new LambdaQueryWrapper<FeishuBot>()
                .eq(FeishuBot::getBotKey, key.trim()));
    }

    private FeishuBot findByFeature(String feature) {
        if (!StringUtils.hasText(feature)) return null;
        List<FeishuBot> list = botMapper.selectList(new LambdaQueryWrapper<FeishuBot>()
                .eq(FeishuBot::getFeatureCode, feature.trim())
                .eq(FeishuBot::getEnabled, true)
                .orderByAsc(FeishuBot::getSortOrder)
                .orderByAsc(FeishuBot::getId));
        return list.isEmpty() ? null : list.get(0);
    }

    private FeishuBot requireOutthBot() {
        FeishuBot bot = findByFeature(FEATURE_OUTTH_FORM);
        if (bot == null) {
            bot = findByKey(BOT_PMC);
        }
        if (bot == null) throw new IllegalStateException("未配置外发单据提醒机器人（feature=outth_form）");
        return bot;
    }

    private FeishuChat findChatByOcId(String chatId) {
        return chatMapper.selectOne(new LambdaQueryWrapper<FeishuChat>()
                .eq(FeishuChat::getChatId, chatId));
    }

    private void clearFeature(String feature, Long keepId) {
        if (!StringUtils.hasText(feature)) return;
        List<FeishuBot> list = botMapper.selectList(new LambdaQueryWrapper<FeishuBot>()
                .eq(FeishuBot::getFeatureCode, feature));
        for (FeishuBot b : list) {
            if (keepId != null && keepId.equals(b.getId())) continue;
            b.setFeatureCode(null);
            b.setUpdatedAt(LocalDateTime.now());
            botMapper.updateById(b);
        }
    }

    private int nextSort() {
        List<FeishuBot> list = listBots();
        int max = 0;
        for (FeishuBot b : list) {
            if (b.getSortOrder() != null && b.getSortOrder() > max) max = b.getSortOrder();
        }
        return max + 10;
    }

    private static String normalizeKey(String key) {
        if (!StringUtils.hasText(key)) return "";
        return key.trim().toLowerCase().replaceAll("[^a-z0-9_-]", "_");
    }

    private static String normalizeFeature(String feature) {
        if (!StringUtils.hasText(feature)) return null;
        String f = feature.trim();
        if (FEATURE_AGENT_EXPORT.equals(f) || FEATURE_OUTTH_FORM.equals(f)) return f;
        return null;
    }

    private static String maskSecret(String secret) {
        if (!StringUtils.hasText(secret)) return "";
        String s = secret.trim();
        if (s.length() <= 4) return "****";
        return "****" + s.substring(s.length() - 4);
    }

    private static String trimToNull(String s) {
        if (!StringUtils.hasText(s)) return null;
        return s.trim();
    }

    private static String nz(String s) {
        return s == null ? "" : s.trim();
    }

    private static String joinIds(com.alibaba.fastjson.JSONArray arr) {
        if (arr == null || arr.isEmpty()) return "";
        List<String> ids = jsonIds(arr);
        return String.join(",", ids);
    }

    private static List<String> jsonIds(com.alibaba.fastjson.JSONArray arr) {
        List<String> ids = new ArrayList<>();
        if (arr == null) return ids;
        for (Object o : arr) {
            if (o != null && StringUtils.hasText(String.valueOf(o))) {
                ids.add(String.valueOf(o).trim());
            }
        }
        return ids;
    }

    private Map<String, String> sampleVars(String botName) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("单号", "OT-2026-001");
        m.put("原单号", "OT-2026-001");
        m.put("新单号", "OT-2026-001-S1、OT-2026-001-S2");
        m.put("来源单号", "OT-2026-001、OT-2026-002");
        m.put("目标单号", "OT-2026-010");
        m.put("单据列表", "OT-2026-001、OT-2026-002");
        m.put("状态前", "待办");
        m.put("状态后", "已外发");
        m.put("原因", "示例原因");
        m.put("操作人", "张三");
        m.put("行数", "3");
        m.put("时间", LocalDateTime.now().format(TIME_FMT));
        m.put("机器人", StringUtils.hasText(botName) ? botName : "PMC机器人");
        return m;
    }

    private List<Map<String, String>> featureOptions() {
        List<Map<String, String>> list = new ArrayList<>();
        list.add(opt(FEATURE_AGENT_EXPORT, "Agent 导出推文件"));
        list.add(opt(FEATURE_OUTTH_FORM, "外发泰国单据提醒"));
        list.add(opt("", "无（自定义机器人）"));
        return list;
    }

    private static Map<String, String> opt(String code, String label) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("code", code);
        m.put("label", label);
        return m;
    }

    private List<Map<String, String>> eventMeta() {
        List<Map<String, String>> list = new ArrayList<>();
        list.add(meta(EVENT_CREATED, "新建单据", "勾选物料创建单据时"));
        list.add(meta(EVENT_STATUS, "状态变更", "待办 / 已外发 / 结案 变更时"));
        list.add(meta(EVENT_SPLIT, "拆单", "拆出新单时"));
        list.add(meta(EVENT_MERGE, "合单", "多单合并时"));
        list.add(meta(EVENT_DELETED, "删除单据", "删除待办单据时"));
        return list;
    }

    private List<Map<String, String>> placeholderMeta(List<AtMention> mentions) {
        List<Map<String, String>> list = new ArrayList<>();
        list.add(ph("单号", "当前单据号"));
        list.add(ph("原单号", "拆单前原单号"));
        list.add(ph("新单号", "拆出的新单号，多个用顿号"));
        list.add(ph("来源单号", "合单来源单号"));
        list.add(ph("目标单号", "合单后新单号"));
        list.add(ph("单据列表", "删除等多单场景"));
        list.add(ph("状态前", "变更前状态"));
        list.add(ph("状态后", "变更后状态"));
        list.add(ph("原因", "变更/拆合原因"));
        list.add(ph("操作人", "操作人姓名（纯文本）"));
        list.add(ph("行数", "明细行数"));
        list.add(ph("时间", "推送时间"));
        list.add(ph("机器人", "机器人名称"));
        list.addAll(atPlaceholderMeta(mentions));
        return list;
    }

    private List<Map<String, String>> atPlaceholderMeta(List<AtMention> mentions) {
        List<Map<String, String>> list = new ArrayList<>();
        list.add(ph("@所有人", "飞书艾特群内所有人（群需允许@所有人）"));
        list.add(ph("@操作人", "按「艾特人」里同名配置转成真正的@；未匹配则显示姓名"));
        if (mentions != null) {
            for (AtMention m : mentions) {
                if (m == null || !StringUtils.hasText(m.getName())) continue;
                list.add(ph("@" + m.getName().trim(), "艾特 " + m.getName().trim()));
            }
        }
        return list;
    }

    private List<AtMention> parseMentions(String json) {
        List<AtMention> list = new ArrayList<>();
        if (!StringUtils.hasText(json)) return list;
        try {
            List<AtMention> parsed = JSON.parseArray(json, AtMention.class);
            if (parsed == null) return list;
            for (AtMention m : parsed) {
                if (m == null || !StringUtils.hasText(m.getName()) || !StringUtils.hasText(m.getOpenId())) continue;
                AtMention row = new AtMention();
                row.setName(m.getName().trim());
                row.setOpenId(m.getOpenId().trim());
                list.add(row);
            }
        } catch (Exception e) {
            log.warn("解析 at_mentions_json 失败: {}", e.getMessage());
        }
        return list;
    }

    private String serializeMentions(List<AtMention> mentions) {
        List<AtMention> clean = new ArrayList<>();
        if (mentions != null) {
            Set<String> seen = new LinkedHashSet<>();
            for (AtMention m : mentions) {
                if (m == null || !StringUtils.hasText(m.getName()) || !StringUtils.hasText(m.getOpenId())) continue;
                String name = m.getName().trim();
                String openId = m.getOpenId().trim();
                if (!seen.add(name + "|" + openId)) continue;
                AtMention row = new AtMention();
                row.setName(name);
                row.setOpenId(openId);
                clean.add(row);
            }
        }
        return JSON.toJSONString(clean);
    }

    private static Map<String, String> meta(String key, String title, String desc) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("key", key);
        m.put("title", title);
        m.put("desc", desc);
        return m;
    }

    private static Map<String, String> ph(String key, String desc) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("key", key);
        m.put("token", "{" + key + "}");
        m.put("desc", desc);
        return m;
    }

    public static Map<String, String> defaultTemplates() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put(EVENT_CREATED,
                "【{机器人}】外发泰国单据提醒\n时间：{时间}\n【新建单据】\n单据号：{单号} 已创建\n明细行：{行数} 行\n操作人：{操作人}");
        m.put(EVENT_STATUS,
                "【{机器人}】外发泰国单据提醒\n时间：{时间}\n【状态变更】\n单据号：{单号}\n状态：{状态前} → {状态后}\n原因：{原因}\n操作人：{操作人}");
        m.put(EVENT_SPLIT,
                "【{机器人}】外发泰国单据提醒\n时间：{时间}\n【拆单】\n原单：{原单号}\n新单：{新单号}\n原因：{原因}\n操作人：{操作人}");
        m.put(EVENT_MERGE,
                "【{机器人}】外发泰国单据提醒\n时间：{时间}\n【合单】\n来源：{来源单号}\n目标单：{目标单号}\n原因：{原因}\n操作人：{操作人}");
        m.put(EVENT_DELETED,
                "【{机器人}】外发泰国单据提醒\n时间：{时间}\n【删除单据】\n单据号：{单据列表}\n操作人：{操作人}");
        return m;
    }

    @Data
    public static class BotRuntime {
        private Long id;
        private String botKey;
        private String name;
        private String appId;
        private String appSecret;
        private List<String> selectedChatIds = new ArrayList<>();
    }

    @Data
    public static class BotUpsertRequest {
        private String botKey;
        private String name;
        private String purpose;
        private String appId;
        /** 留空表示不改密 */
        private String appSecret;
        private String featureCode;
        private Boolean enabled;
        private Integer sortOrder;
        private List<String> boundChatIds;
        private List<String> selectedChatIds;
        private Map<String, String> templates;
        private List<AtMention> atMentions;
    }

    @Data
    public static class AtMention {
        private String name;
        private String openId;
    }

    @Data
    public static class ChatUpsertRequest {
        private String chatId;
        private String name;
        private String remark;
    }

    @Data
    public static class PersonUpsertRequest {
        /** 飞书 open_id，对应 file_vault_user.userid */
        private String openId;
    }

    @Data
    public static class NotifyConfig {
        private boolean enabled = true;
        private List<String> selectedChatIds = new ArrayList<>();
        private Map<String, String> templates = new LinkedHashMap<>();
        private String botKey;
    }

    @Data
    public static class BotSaveRequest {
        private boolean enabled = true;
        private List<String> selectedChatIds = new ArrayList<>();
        private Map<String, String> templates = new LinkedHashMap<>();
    }
}
