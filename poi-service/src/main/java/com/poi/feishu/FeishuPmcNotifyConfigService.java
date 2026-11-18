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
import com.poi.entity.OutThDetail;
import com.poi.entity.OutThForm;
import com.poi.entity.OutThFormLine;
import com.poi.entity.OutThFormTodo;
import com.poi.entity.OutThPageAdmin;
import com.poi.mapper.FeishuBotChatMapper;
import com.poi.mapper.FeishuBotMapper;
import com.poi.mapper.FeishuBotTemplateMapper;
import com.poi.mapper.FeishuChatMapper;
import com.poi.mapper.FileVaultUserMapper;
import com.poi.mapper.OutThDetailMapper;
import com.poi.mapper.OutThFormLineMapper;
import com.poi.mapper.OutThFormMapper;
import com.poi.mapper.OutThFormTodoMapper;
import com.poi.mapper.OutThPageAdminMapper;
import com.poi.outth.OutThFormFields;
import com.poi.outth.OutThUnifiedFields;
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
import java.time.ZoneId;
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

    /** Agent 推送模块：选用哪套机器人凭证（存在 agent_export 机器人的模板表，不占用业务事件） */
    public static final String META_AGENT_SENDER_BOT_KEY = "__agent_sender_bot_key__";

    public static final String EVENT_CREATED = "created";
    public static final String EVENT_CREATED_IMAGE = "created_image";
    public static final String EVENT_STATUS = "status";
    public static final String EVENT_EXTENDED = "extended";
    public static final String EVENT_ADMIN_REMARK = "admin_remark";
    public static final String EVENT_SPLIT = "split";
    public static final String EVENT_MERGE = "merge";
    public static final String EVENT_DELETED = "deleted";

    /** 推送内容通道：文字消息 */
    public static final String CHANNEL_TEXT = "text";
    /** 推送内容通道：建单物料表图片 */
    public static final String CHANNEL_IMAGE = "image";
    /** 推送内容通道：私信个人（收件人为勾选的艾特人） */
    public static final String CHANNEL_DM = "dm";

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    /** 推送文案里的「时间」用北京时间，避免服务器默认时区（UTC）偏 8 小时 */
    private static final ZoneId ZONE_BEIJING = ZoneId.of("Asia/Shanghai");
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
    @Autowired
    private OutThPageAdminMapper outThPageAdminMapper;
    @Autowired
    private OutThFormMapper outThFormMapper;
    @Autowired
    private OutThFormLineMapper outThFormLineMapper;
    @Autowired
    private OutThFormTodoMapper outThFormTodoMapper;
    @Autowired
    private OutThDetailMapper outThDetailMapper;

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
        out.put("dmEventMeta", dmEventMeta());
        out.put("placeholders", placeholderMeta(List.of()));
        out.put("dmSender", dmSenderInfo());
        out.put("dmRecipientMode", "creator_and_material_admin");
        out.put("dmRecipientHint", "自动私信：单据创建人 + 全部物料管理员（人员库须有 open_id）");
        out.put("materialAdmins", listMaterialAdminPersonViews());
        out.put("agentPush", buildAgentPushView(bots, chats, bindsByBot, tplByBot));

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

    /**
     * 外发泰国页内「飞书通知」：只返回这一用途的群推送 / 文案 / 私信开关，不含其它机器人凭证。
     */
    public Map<String, Object> buildOutThNotifyView() {
        ensureSeeded();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("events", eventMeta());
        out.put("dmEventMeta", dmEventMeta());
        out.put("materialAdmins", listMaterialAdminPersonViews());
        Map<String, Object> sender = dmSenderInfo();
        Map<String, Object> senderSafe = new LinkedHashMap<>();
        senderSafe.put("name", sender.get("name") == null ? "" : sender.get("name"));
        senderSafe.put("source", sender.get("source") == null ? "" : sender.get("source"));
        out.put("dmSender", senderSafe);
        List<Map<String, Object>> persons = new ArrayList<>();
        for (Map<String, Object> p : listPersons()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", p.get("id"));
            row.put("name", p.get("name"));
            row.put("openId", p.get("openId"));
            row.put("remark", p.get("remark"));
            row.put("enabled", p.get("enabled"));
            persons.add(row);
        }
        out.put("persons", persons);
        List<FeishuChat> chats = listChats();
        out.put("chats", chats.stream().map(this::chatRow).collect(Collectors.toList()));

        FeishuBot bot = findOutthBotAnyState();
        if (bot == null) {
            out.put("configured", false);
            return out;
        }
        List<FeishuBotChat> binds = listAllBinds().stream()
                .filter(b -> b != null && bot.getId().equals(b.getBotId()))
                .collect(Collectors.toList());
        Map<String, String> templates = loadAllTemplates().getOrDefault(bot.getId(), Map.of());
        Map<String, Object> view = buildBotView(bot, chats, binds, templates);
        out.put("configured", true);
        out.put("bot", view);
        return out;
    }

    /**
     * 外发泰国页内保存：发信应用、群勾选、文案、私信开关都在这一处。
     * 尚无机器人时，用 App ID / Secret 新建并固定用途 outth_form。
     */
    public Map<String, Object> saveOutThNotify(BotUpsertRequest req) {
        ensureSeeded();
        FeishuBot bot = findOutthBotAnyState();
        if (bot == null) {
            if (req == null || !StringUtils.hasText(req.getAppId()) || !StringUtils.hasText(req.getAppSecret())) {
                throw new IllegalArgumentException("请先填写发信应用的 App ID 和 App Secret");
            }
            BotUpsertRequest create = new BotUpsertRequest();
            create.setBotKey(freeOutThBotKey(req.getBotKey()));
            create.setName(StringUtils.hasText(req.getName()) ? req.getName().trim() : "外发泰国单据提醒");
            create.setPurpose(req.getPurpose());
            create.setAppId(req.getAppId().trim());
            create.setAppSecret(req.getAppSecret().trim());
            create.setFeatureCode(FEATURE_OUTTH_FORM);
            create.setEnabled(req.getEnabled() == null || req.getEnabled());
            bot = createBot(create);
        }
        BotUpsertRequest safe = new BotUpsertRequest();
        if (req != null) {
            safe.setName(req.getName());
            safe.setPurpose(req.getPurpose());
            if (StringUtils.hasText(req.getAppId())) safe.setAppId(req.getAppId());
            if (StringUtils.hasText(req.getAppSecret())) safe.setAppSecret(req.getAppSecret());
            safe.setEnabled(req.getEnabled());
            if (req.getPushChannels() != null || req.getDmEvents() != null || req.getDmAdminEvents() != null) {
                List<String> channels = req.getPushChannels() == null
                        ? new ArrayList<>()
                        : new ArrayList<>(req.getPushChannels());
                boolean dmOn = (req.getDmEvents() != null && !req.getDmEvents().isEmpty())
                        || (req.getDmAdminEvents() != null && !req.getDmAdminEvents().isEmpty());
                channels.remove(CHANNEL_DM);
                if (dmOn) channels.add(CHANNEL_DM);
                safe.setPushChannels(channels);
                safe.setDmEvents(req.getDmEvents());
                safe.setDmAdminEvents(req.getDmAdminEvents());
            }
            if (req.getSelectedChatIds() != null) safe.setSelectedChatIds(req.getSelectedChatIds());
            if (req.getTemplates() != null && !req.getTemplates().isEmpty()) safe.setTemplates(req.getTemplates());
        }
        updateBot(bot.getId(), safe);
        return buildOutThNotifyView();
    }

    public boolean isOutThFeatureBot(Long id) {
        if (id == null) return false;
        FeishuBot bot = botMapper.selectById(id);
        return bot != null && FEATURE_OUTTH_FORM.equals(bot.getFeatureCode());
    }

    public String refreshOutThChatName(Long chatPk) {
        ensureSeeded();
        FeishuBot bot = findOutthBotAnyState();
        if (bot == null) throw new IllegalArgumentException("请先保存外发泰国发信应用");
        return refreshChatName(chatPk, bot.getId());
    }

    private String freeOutThBotKey(String preferred) {
        String key = StringUtils.hasText(preferred) ? normalizeKey(preferred) : "outth";
        if (findByKey(key) == null) return key;
        if (findByKey("outth_form") == null) return "outth_form";
        for (int i = 2; i < 20; i++) {
            String next = "outth" + i;
            if (findByKey(next) == null) return next;
        }
        throw new IllegalArgumentException("发信应用标识已被占用，请换一个 botKey");
    }

    public int sendOutThGroupTest(String eventKey) {
        ensureSeeded();
        FeishuBot bot = findOutthBotAnyState();
        if (bot == null) {
            throw new IllegalArgumentException("尚未配置「外发泰国单据提醒」机器人");
        }
        return sendTest(bot.getBotKey(), eventKey, null);
    }

    public Map<String, Object> sendOutThDmTest(String eventKey, List<String> openIds) {
        ensureSeeded();
        FeishuBot bot = findOutthBotAnyState();
        if (bot == null) {
            throw new IllegalArgumentException("尚未配置「外发泰国单据提醒」机器人");
        }
        return sendDmTest(bot.getBotKey(), eventKey, openIds);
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
            if (FEATURE_OUTTH_FORM.equals(feature)) {
                bot.setPushChannelsJson(serializePushChannels(
                        req.getPushChannels() != null ? req.getPushChannels() : defaultPushChannels()));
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
            if (req.getPushChannels() != null) {
                if (FEATURE_OUTTH_FORM.equals(bot.getFeatureCode())) {
                    bot.setPushChannelsJson(serializePushChannels(req.getPushChannels()));
                } else {
                    bot.setPushChannelsJson(null);
                    bot.setDmEventsJson(null);
                }
            }
            if (req.getDmEvents() != null || req.getDmAdminEvents() != null) {
                if (FEATURE_OUTTH_FORM.equals(bot.getFeatureCode())) {
                    List<String> creator = req.getDmEvents() != null
                            ? req.getDmEvents() : effectiveDmEvents(bot);
                    List<String> admin = req.getDmAdminEvents() != null
                            ? req.getDmAdminEvents() : effectiveDmAdminEvents(bot);
                    bot.setDmEventsJson(serializeDmEvents(creator, admin));
                } else {
                    bot.setDmEventsJson(null);
                }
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
        String now = LocalDateTime.now(ZONE_BEIJING).format(TIME_FMT);
        all.putIfAbsent("时间", now);
        all.putIfAbsent("操作时间", all.get("时间"));
        all.putIfAbsent("机器人", bot.getName());
        String text = renderTemplate(tpl, all, parseMentions(bot.getAtMentionsJson()));
        // 已落库的旧模板可能没有 {链接}：有地址时自动补一行，避免漏链
        String link = all.get("链接");
        if (StringUtils.hasText(link) && tpl != null && !tpl.contains("{链接}")
                && text != null && !text.contains(link.trim())) {
            text = text + "\n打开单据：" + link.trim();
        }
        // 旧模板若既无 {时间} 也无 {操作时间}，自动补操作时间行
        if (tpl != null && !tpl.contains("{时间}") && !tpl.contains("{操作时间}")
                && text != null && !text.contains(all.get("时间"))) {
            text = text + "\n操作时间：" + all.get("时间");
        }
        return text;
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
        if (!hasOutthTemplate(eventKey)) return false;
        return shouldPushText() || shouldDmEvent(eventKey);
    }

    /** 是否推送文字消息到群（总开关 + 勾选群 + 勾选「推送文字」） */
    public boolean shouldPushText() {
        return outthChannelEnabled(CHANNEL_TEXT);
    }

    /** 是否推送建单物料表图片（总开关 + 勾选群 + 勾选「推送图片」） */
    public boolean shouldPushImage() {
        return outthChannelEnabled(CHANNEL_IMAGE);
    }

    /** 外发单据提醒机器人已启用（群推送 / 「私信事项」通道） */
    public boolean isOutthBotEnabled() {
        try {
            FeishuBot bot = findByFeature(FEATURE_OUTTH_FORM);
            if (bot == null) bot = findByKey(BOT_PMC);
            return bot != null && Boolean.TRUE.equals(bot.getEnabled());
        } catch (Exception e) {
            return false;
        }
    }

    /** 私信凭证可用（不看某一类开关） */
    public boolean canSendCreatorDm() {
        return outthFormNotifyEnabled() && resolveDmCredentials(findOutthBotAnyState()) != null;
    }

    /** 某一类私信开关是否打开。不看群推送开关。 */
    public boolean isDmEventOn(String eventKey) {
        if (!canSendCreatorDm() || !StringUtils.hasText(eventKey)) return false;
        String key = eventKey.trim().toLowerCase();
        if (!knownDmEventKeys().contains(key)) return false;
        FeishuBot bot = findOutthBotAnyState();
        if (bot == null) return false;
        return effectiveDmEvents(bot).contains(key);
    }

    /** 某一类私信是否单独发给物料管理员（独立开关，与创建人解耦）。 */
    public boolean isDmAdminEventOn(String eventKey) {
        if (!canSendCreatorDm() || !StringUtils.hasText(eventKey)) return false;
        String key = eventKey.trim().toLowerCase();
        if (!knownDmEventKeys().contains(key)) return false;
        FeishuBot bot = findOutthBotAnyState();
        if (bot == null) return false;
        return effectiveDmAdminEvents(bot).contains(key);
    }

    /** 不能发这类私信时返回原因；可以发则返回空串 */
    public String creatorDmBlockReason(String creatorUsername, String eventKey) {
        if (!outthFormNotifyEnabled()) return "外发单据提醒未开启";
        if (resolveDmCredentials(findOutthBotAnyState()) == null) return "私信凭证未配置";
        String key = eventKey == null ? "" : eventKey.trim().toLowerCase();
        FeishuBot bot = findOutthBotAnyState();
        if (bot == null || !effectiveDmEvents(bot).contains(key)) {
            return dmEventTitle(key) + "私信已关闭";
        }
        if (!StringUtils.hasText(creatorUsername)) return "单据没有创建人";
        AtMention m = resolveCreatorMention(creatorUsername);
        if (m == null || !StringUtils.hasText(m.getOpenId())) {
            return "创建人「" + creatorUsername.trim() + "」未绑定飞书";
        }
        return "";
    }

    private boolean outthFormNotifyEnabled() {
        try {
            FeishuProperties.OutthForm cfg = feishuProperties.getNotify() == null
                    ? null : feishuProperties.getNotify().getOutthForm();
            return cfg == null || cfg.isEnabled();
        } catch (Exception e) {
            return false;
        }
    }

    /** 外发单据机器人，含已关闭「推送开关」的记录 */
    public FeishuBot findOutthBotAnyState() {
        try {
            List<FeishuBot> list = botMapper.selectList(new LambdaQueryWrapper<FeishuBot>()
                    .eq(FeishuBot::getFeatureCode, FEATURE_OUTTH_FORM)
                    .orderByAsc(FeishuBot::getSortOrder)
                    .orderByAsc(FeishuBot::getId));
            if (list != null && !list.isEmpty()) return list.get(0);
        } catch (Exception e) {
            log.warn("查找外发单据机器人失败: {}", e.getMessage());
        }
        return findByKey(BOT_PMC);
    }

    /** 只解析单据创建人（须有 open_id） */
    public AtMention resolveCreatorMention(String creatorUsername) {
        LinkedHashMap<String, AtMention> byOpenId = new LinkedHashMap<>();
        addRecipientByUsername(byOpenId, creatorUsername, "创建人");
        if (byOpenId.isEmpty()) return null;
        return byOpenId.values().iterator().next();
    }

    public String describeCreatorRecipient(String creatorUsername) {
        AtMention m = resolveCreatorMention(creatorUsername);
        if (m == null) return "";
        return StringUtils.hasText(m.getName()) ? m.getName().trim() : m.getOpenId();
    }

    /** 私信文本只发给单据创建人 */
    public int sendTextToCreatorOnly(String text, String creatorUsername) {
        if (!StringUtils.hasText(text) || !canSendCreatorDm()) return 0;
        FeishuBot bot = findOutthBotAnyState();
        String body = stripAtTagsForDm(text);
        if (!StringUtils.hasText(body)) return 0;
        String[] cred = resolveDmCredentials(bot);
        if (cred == null) {
            log.warn("私信凭证未配置，跳过创建人私信");
            return 0;
        }
        AtMention m = resolveCreatorMention(creatorUsername);
        if (m == null || !StringUtils.hasText(m.getOpenId())) return 0;
        return deliverTexts(body, List.of(m)).getSent();
    }

    /** 私信卡片（互动卡片 JSON）只发给单据创建人 */
    public int sendCardToCreatorOnly(String cardJson, String creatorUsername) {
        if (!StringUtils.hasText(cardJson) || !canSendCreatorDm()) return 0;
        FeishuBot bot = findOutthBotAnyState();
        String[] cred = resolveDmCredentials(bot);
        if (cred == null) {
            log.warn("私信凭证未配置，跳过创建人卡片私信");
            return 0;
        }
        AtMention m = resolveCreatorMention(creatorUsername);
        if (m == null || !StringUtils.hasText(m.getOpenId())) return 0;
        return deliverCards(cardJson, List.of(m)).getSent();
    }

    /** 私信卡片（互动卡片 JSON）给创建人 + 物料管理员 */
    public int sendCardToDmRecipients(String cardJson, String creatorUsername) {
        return deliverCards(cardJson, resolveBizDmRecipients(creatorUsername)).getSent();
    }

    /**
     * 按已解析的收件人发卡片。没有 open_id 的人应在解析阶段剔除；
     * open_id 不属于当前应用的人在这里剔除并记日志，不计入失败。
     */
    public DmFanout deliverCards(String cardJson, List<AtMention> recipients) {
        if (!StringUtils.hasText(cardJson)) {
            return DmFanout.hardFail(recipients, "卡片内容为空");
        }
        if (!canSendCreatorDm()) {
            return DmFanout.hardFail(recipients, "私信通道未开启");
        }
        String[] cred = resolveDmCredentials(findOutthBotAnyState());
        if (cred == null) {
            log.warn("私信凭证未配置，跳过单据卡片私信");
            return DmFanout.hardFail(recipients, "私信凭证未配置");
        }
        String appId = cred[0];
        String appSecret = cred[1];
        return fanout(recipients, openId ->
                feishuOpenApiClient.sendCardToOpenIdDetailed(appId, appSecret, openId, cardJson));
    }

    /** 按已解析的收件人发文本。不可用 open_id 剔除，不影响其余人。 */
    public DmFanout deliverTexts(String text, List<AtMention> recipients) {
        String body = stripAtTagsForDm(text);
        if (!StringUtils.hasText(body)) {
            return DmFanout.hardFail(recipients, "私信正文为空");
        }
        String[] cred = resolveDmCredentials(findOutthBotAnyState());
        if (cred == null) {
            log.warn("私信凭证未配置，跳过私信");
            return DmFanout.hardFail(recipients, "私信凭证未配置");
        }
        String appId = cred[0];
        String appSecret = cred[1];
        return fanout(recipients, openId ->
                feishuOpenApiClient.sendTextToOpenIdDetailed(appId, appSecret, openId, body));
    }

    private DmFanout fanout(List<AtMention> recipients, OpenIdSender sender) {
        DmFanout fan = new DmFanout();
        if (recipients == null || recipients.isEmpty()) return fan;
        List<String> dropped = new ArrayList<>();
        List<String> failed = new ArrayList<>();
        for (AtMention m : recipients) {
            if (m == null || !StringUtils.hasText(m.getOpenId())) {
                String name = m == null || !StringUtils.hasText(m.getName()) ? "未知" : m.getName().trim();
                log.warn("飞书推送剔除：「{}」没有 open_id，已从本次推送列表移除", name);
                dropped.add(name + "没有 open_id");
                continue;
            }
            String name = StringUtils.hasText(m.getName()) ? m.getName().trim() : m.getOpenId();
            FeishuOpenApiClient.SendResult result;
            try {
                result = sender.send(m.getOpenId().trim());
            } catch (Exception e) {
                failed.add(name + ":" + e.getMessage());
                log.warn("飞书私信发送异常 username={}: {}", name, e.getMessage());
                continue;
            }
            if (result != null && result.isOk()) {
                fan.sent++;
                continue;
            }
            String err = result == null ? "无返回" : result.getError();
            if (FeishuOpenApiClient.unusableOpenIdError(err)) {
                log.warn("飞书推送剔除：「{}」的 open_id 不属于当前私信应用，已从本次推送列表移除 err={}",
                        name, err);
                dropped.add(name + "的 open_id 不属于当前私信应用");
                continue;
            }
            failed.add(name + ":" + (StringUtils.hasText(err) ? err : "发送失败"));
            log.warn("飞书私信发送失败 username={} err={}", name, err);
        }
        fan.dropped = dropped.size();
        fan.failed = failed.size();
        fan.droppedDetail = String.join("；", dropped);
        fan.failedDetail = String.join("；", failed);
        return fan;
    }

    @FunctionalInterface
    private interface OpenIdSender {
        FeishuOpenApiClient.SendResult send(String openId);
    }

    /** 该事项是否私信给单据创建人 + 物料管理员（按该类开关，不看群推送开关） */
    public boolean shouldDmEvent(String eventKey) {
        if (!isDmEventOn(eventKey)) return false;
        return hasOutthTemplateAnyState(eventKey);
    }

    /** 按创建人解析业务私信收件人数（创建人 + 物料管理员，去重且须有 open_id） */
    public int dmRecipientCount(String creatorUsername) {
        return resolveBizDmRecipients(creatorUsername).size();
    }

    /** 推送记录用：私信收件人姓名摘要 */
    public String describeDmRecipients(String creatorUsername) {
        List<AtMention> list = resolveBizDmRecipients(creatorUsername);
        if (list.isEmpty()) return "";
        return list.stream()
                .map(m -> StringUtils.hasText(m.getName()) ? m.getName().trim() : m.getOpenId())
                .filter(StringUtils::hasText)
                .collect(Collectors.joining("、"));
    }

    /** 推送记录用：已勾选推送群名称摘要 */
    public String describeGroupRecipients() {
        FeishuBot bot = findByFeature(FEATURE_OUTTH_FORM);
        if (bot == null) bot = findByKey(BOT_PMC);
        if (bot == null) return "";
        List<String> names = new ArrayList<>();
        for (String chatId : listSelectedChatIds(bot.getId())) {
            if (!StringUtils.hasText(chatId)) continue;
            FeishuChat chat = findChatByOcId(chatId.trim());
            if (chat != null && StringUtils.hasText(chat.getName())) {
                names.add(chat.getName().trim());
            } else {
                names.add(chatId.trim());
            }
        }
        return String.join("、", names);
    }

    /** @deprecated 无创建人时仅统计物料管理员 */
    public int dmRecipientCount() {
        return dmRecipientCount(null);
    }

    /** 按单号查创建人（重试用；单据已删则返回 null） */
    public String findFormCreator(String formNo) {
        if (!StringUtils.hasText(formNo)) return null;
        try {
            OutThForm form = outThFormMapper.selectByFormNo(formNo.trim());
            return form == null ? null : trimToNull(form.getCreatedBy());
        } catch (Exception e) {
            log.warn("按单号查创建人失败 formNo={}: {}", formNo, e.getMessage());
            return null;
        }
    }

    /** 按单号查料号列表（去重、非空、保序）。单据不存在/已删返回空列表。 */
    public List<String> findMaterialModels(String formNo) {
        if (!StringUtils.hasText(formNo)) return List.of();
        final OutThForm form;
        try {
            form = outThFormMapper.selectByFormNo(formNo.trim());
        } catch (Exception e) {
            log.warn("按单号查料号失败 formNo={}: {}", formNo, e.getMessage());
            return List.of();
        }
        if (form == null || form.getId() == null) return List.of();
        return findMaterialModels(form.getId());
    }

    /** 按表单 id 查料号列表（去重、非空、保序）。 */
    public List<String> findMaterialModels(Long formId) {
        if (formId == null || formId <= 0) return List.of();
        final List<OutThFormLine> lines;
        try {
            lines = outThFormLineMapper.selectByFormId(formId);
        } catch (Exception e) {
            log.warn("查表单料号失败 formId={}: {}", formId, e.getMessage());
            return List.of();
        }
        if (lines == null || lines.isEmpty()) return List.of();
        LinkedHashSet<String> set = new LinkedHashSet<>();
        for (OutThFormLine line : lines) {
            String model = line == null ? "" : OutThUnifiedFields.s(line.getModel());
            if (!model.isEmpty()) set.add(model);
        }
        return new ArrayList<>(set);
    }

    private boolean hasOutthTemplate(String eventKey) {
        FeishuBot bot = findByFeature(FEATURE_OUTTH_FORM);
        if (bot == null || !Boolean.TRUE.equals(bot.getEnabled())) return false;
        return templatePresent(bot, eventKey);
    }

    private boolean hasOutthTemplateAnyState(String eventKey) {
        FeishuBot bot = findOutthBotAnyState();
        if (bot == null) return false;
        return templatePresent(bot, eventKey);
    }

    private boolean templatePresent(FeishuBot bot, String eventKey) {
        if (bot == null || bot.getId() == null) return false;
        String tpl = loadTemplates(bot.getId()).get(eventKey);
        if (!StringUtils.hasText(tpl)) {
            tpl = defaultTemplates().get(eventKey);
        }
        return StringUtils.hasText(tpl);
    }

    private boolean outthChannelEnabled(String channel) {
        FeishuBot bot = findByFeature(FEATURE_OUTTH_FORM);
        if (bot == null || !Boolean.TRUE.equals(bot.getEnabled())) return false;
        if (listSelectedChatIds(bot.getId()).isEmpty()) return false;
        return parsePushChannels(bot.getPushChannelsJson()).contains(channel);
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

    /**
     * Agent 导出推文件运行时凭证：
     * 开关与推送群取自 feature=agent_export 配置；
     * App 凭证优先用「Agent推送」模块选定的机器人（默认 PMC），与外发泰国开关互不干扰。
     */
    public BotRuntime resolveAgentExportBot() {
        if (!isAppPushEnabled()) {
            return null;
        }
        FeishuBot cfg = findByFeature(FEATURE_AGENT_EXPORT);
        List<String> chatIds = selectedAppChatIds();
        String senderKey = resolveAgentSenderBotKey(cfg);
        FeishuBot sender = StringUtils.hasText(senderKey) ? findByKey(senderKey) : null;
        if (sender == null || !StringUtils.hasText(sender.getAppId()) || !StringUtils.hasText(sender.getAppSecret())) {
            // 回退：配置机器人自身凭证
            sender = cfg;
        }
        if (sender == null || !StringUtils.hasText(sender.getAppId()) || !StringUtils.hasText(sender.getAppSecret())) {
            return null;
        }
        BotRuntime rt = new BotRuntime();
        rt.setId(sender.getId());
        rt.setBotKey(sender.getBotKey());
        rt.setName(sender.getName());
        rt.setAppId(sender.getAppId());
        rt.setAppSecret(sender.getAppSecret());
        rt.setSelectedChatIds(chatIds == null ? List.of() : chatIds);
        return rt;
    }

    /** 保存「Agent推送」独立模块：是否推送 / 凭证机器人 / 推送群 */
    public Map<String, Object> saveAgentPushConfig(AgentPushSaveRequest req) {
        if (req == null) {
            throw new IllegalArgumentException("参数不能为空");
        }
        ensureSeeded();
        synchronized (lock) {
            FeishuBot cfg = findByFeature(FEATURE_AGENT_EXPORT);
            if (cfg == null) {
                cfg = findByKey(BOT_APP);
            }
            if (cfg == null) {
                throw new IllegalStateException("未找到 Agent 推送配置机器人，请先在「机器人」页新增并绑定用途「Agent 导出推文件」");
            }
            String senderKey = normalizeKey(req.getSenderBotKey());
            if (!StringUtils.hasText(senderKey)) {
                senderKey = BOT_PMC;
            }
            FeishuBot sender = findByKey(senderKey);
            if (sender == null) {
                throw new IllegalArgumentException("推送机器人不存在: " + senderKey);
            }
            if (!StringUtils.hasText(sender.getAppId()) || !StringUtils.hasText(sender.getAppSecret())) {
                throw new IllegalArgumentException("所选机器人未配置 App ID/Secret: " + sender.getName());
            }
            cfg.setEnabled(req.getEnabled() == null || Boolean.TRUE.equals(req.getEnabled()));
            // 确保用途仍是 agent_export（避免被误改）
            if (!FEATURE_AGENT_EXPORT.equals(cfg.getFeatureCode())) {
                clearFeature(FEATURE_AGENT_EXPORT, cfg.getId());
                cfg.setFeatureCode(FEATURE_AGENT_EXPORT);
            }
            cfg.setUpdatedAt(LocalDateTime.now());
            botMapper.updateById(cfg);
            saveBindings(cfg.getId(), req.getSelectedChatIds(), req.getSelectedChatIds());
            Map<String, String> meta = new LinkedHashMap<>();
            meta.put(META_AGENT_SENDER_BOT_KEY, senderKey);
            saveTemplates(cfg.getId(), meta);
            log.info("Agent推送配置已保存 enabled={} sender={} chats={}",
                    cfg.getEnabled(), senderKey,
                    req.getSelectedChatIds() == null ? 0 : req.getSelectedChatIds().size());
            return buildAdminView();
        }
    }

    /** 运行时凭证：按功能码取启用中的机器人 */
    public BotRuntime resolveFeatureBot(String featureCode) {
        if (FEATURE_AGENT_EXPORT.equals(featureCode)) {
            return resolveAgentExportBot();
        }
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
        if (!shouldPushText()) return 0;
        FeishuBot bot = requireOutthBot();
        String text = render(eventKey, vars);
        if (!StringUtils.hasText(text)) return 0;
        return sendOutthGroupText(text);
    }

    /** 向外发单据提醒机器人已勾选群发送已渲染文本（失败重试用） */
    public int sendOutthGroupText(String text) {
        if (!StringUtils.hasText(text)) return 0;
        FeishuBot bot = requireOutthBot();
        if (!StringUtils.hasText(bot.getAppId()) || !StringUtils.hasText(bot.getAppSecret())) {
            log.warn("外发单据提醒机器人未配置 App，跳过群文本");
            return 0;
        }
        int sent = 0;
        for (String chatId : listSelectedChatIds(bot.getId())) {
            if (feishuOpenApiClient.sendTextToChat(bot.getAppId(), bot.getAppSecret(), chatId, text)) {
                sent++;
            }
        }
        return sent;
    }

    /** 向勾选私信人发送已渲染文本（失败重试用；自动去掉 at 标签） */
    public int sendOutthDmText(String text) {
        return sendOutthDmText(text, null);
    }

    /** 私信文本给创建人 + 物料管理员 */
    public int sendOutthDmText(String text, String creatorUsername) {
        if (!StringUtils.hasText(text)) return 0;
        requireOutthBot();
        return deliverTexts(text, resolveBizDmRecipients(creatorUsername)).getSent();
    }

    /** 按模板把该事项私信给创建人 + 物料管理员（凭证用 feishu.dm） */
    public int sendRenderedToPersons(String eventKey, Map<String, String> vars) {
        return sendRenderedToPersons(eventKey, vars, null);
    }

    public int sendRenderedToPersons(String eventKey, Map<String, String> vars, String creatorUsername) {
        if (!shouldDmEvent(eventKey)) return 0;
        requireOutthBot();
        String text = stripAtTagsForDm(render(eventKey, vars));
        if (!StringUtils.hasText(text)) return 0;
        return deliverTexts(text, resolveBizDmRecipients(creatorUsername)).getSent();
    }

    /**
     * 私信发信凭证：优先 feishu.dm（与 PVA 库存私聊 / 人员库 open_id 同源），
     * 未配时再退回外发单据机器人 App（易触发 open_id cross app）。
     */
    public String[] resolveDmCredentials(FeishuBot fallbackBot) {
        FeishuProperties.Dm dm = feishuProperties.getDm();
        if (dm != null && StringUtils.hasText(dm.getId()) && StringUtils.hasText(dm.getSecret())) {
            return new String[]{dm.getId().trim(), dm.getSecret().trim()};
        }
        if (fallbackBot != null
                && StringUtils.hasText(fallbackBot.getAppId())
                && StringUtils.hasText(fallbackBot.getAppSecret())) {
            return new String[]{fallbackBot.getAppId().trim(), fallbackBot.getAppSecret().trim()};
        }
        FeishuProperties.Pmc pmc = feishuProperties.getPmc();
        if (pmc != null && StringUtils.hasText(pmc.getId()) && StringUtils.hasText(pmc.getSecret())) {
            return new String[]{pmc.getId().trim(), pmc.getSecret().trim()};
        }
        return null;
    }

    public Map<String, Object> dmSenderInfo() {
        Map<String, Object> out = new LinkedHashMap<>();
        FeishuProperties.Dm dm = feishuProperties.getDm();
        if (dm != null && StringUtils.hasText(dm.getId())) {
            out.put("name", StringUtils.hasText(dm.getName()) ? dm.getName() : "私信机器人");
            out.put("appId", dm.getId().trim());
            out.put("source", "feishu.dm");
            return out;
        }
        FeishuBot bot = findByFeature(FEATURE_OUTTH_FORM);
        if (bot == null) bot = findByKey(BOT_PMC);
        if (bot != null && StringUtils.hasText(bot.getAppId())) {
            out.put("name", bot.getName());
            out.put("appId", bot.getAppId());
            out.put("source", "outth_bot");
            return out;
        }
        out.put("name", "");
        out.put("appId", "");
        out.put("source", "none");
        return out;
    }

    private static String stripAtTagsForDm(String text) {
        if (!StringUtils.hasText(text)) return text;
        return text.replaceAll("<at user_id=\"[^\"]+\">", "@").replace("</at>", "");
    }

    private List<AtMention> listDmRecipients(FeishuBot bot) {
        List<AtMention> out = new ArrayList<>();
        if (bot == null) return out;
        for (AtMention m : parseMentions(bot.getAtMentionsJson())) {
            if (m == null || !StringUtils.hasText(m.getOpenId())) continue;
            AtMention copy = new AtMention();
            copy.setName(m.getName());
            copy.setOpenId(m.getOpenId().trim());
            out.add(copy);
        }
        return out;
    }

    /**
     * 业务私信收件人：单据创建人 + 全部物料管理员。
     * 按 open_id 去重；人员库无 open_id 的跳过并打日志。
     */
    public List<AtMention> resolveBizDmRecipients(String creatorUsername) {
        return resolveBizDmRecipients(creatorUsername, null);
    }

    /** 追加 skippedOut 用于记录被跳过（未绑定飞书/open_id 非法）的收件人，供推送记录如实说明。 */
    public List<AtMention> resolveBizDmRecipients(String creatorUsername, List<String> skippedOut) {
        return resolveDmRecipientsTo(creatorUsername, true, true, skippedOut);
    }

    /** 按开关组合解析收件人：创建人 / 物料管理员各自独立开启，按 open_id 去重。 */
    public List<AtMention> resolveDmRecipientsTo(String creatorUsername, boolean includeCreator,
                                                 boolean includeAdmins, List<String> skippedOut) {
        LinkedHashMap<String, AtMention> byOpenId = new LinkedHashMap<>();
        if (includeCreator) {
            addRecipientByUsername(byOpenId, skippedOut, creatorUsername, "创建人");
        }
        if (includeAdmins) {
            try {
                List<OutThPageAdmin> admins = outThPageAdminMapper.selectMaterialAdmins();
                if (admins != null) {
                    for (OutThPageAdmin admin : admins) {
                        if (admin == null) continue;
                        addRecipientByUsername(byOpenId, skippedOut, admin.getUsername(), "物料管理员");
                    }
                }
            } catch (Exception e) {
                log.warn("加载物料管理员私信收件人失败: {}", e.getMessage());
            }
        }
        return new ArrayList<>(byOpenId.values());
    }

    /** 只解析全部物料管理员（不含创建人）。 */
    public List<AtMention> resolveAdminRecipients(List<String> skippedOut) {
        return resolveDmRecipientsTo(null, false, true, skippedOut);
    }

    /** 私信收件人被跳过的说明（创建人/物料管理员缺 open_id 等），空串表示无人被跳过。 */
    public String describeDmSkipNote(String creatorUsername) {
        List<String> skipped = new ArrayList<>();
        resolveBizDmRecipients(creatorUsername, skipped);
        return skipped.isEmpty() ? "" : String.join("；", skipped);
    }

    /** 按开关组合解析私信收件人数。 */
    public int dmRecipientCountFor(String creatorUsername, boolean includeCreator, boolean includeAdmins) {
        return resolveDmRecipientsTo(creatorUsername, includeCreator, includeAdmins, null).size();
    }

    /** 推送记录用：按开关组合的收件人姓名摘要。 */
    public String describeDmRecipientsFor(String creatorUsername, boolean includeCreator, boolean includeAdmins) {
        List<AtMention> list = resolveDmRecipientsTo(creatorUsername, includeCreator, includeAdmins, null);
        if (list.isEmpty()) return "";
        return list.stream()
                .map(m -> StringUtils.hasText(m.getName()) ? m.getName().trim() : m.getOpenId())
                .filter(StringUtils::hasText)
                .collect(Collectors.joining("、"));
    }

    public int adminRecipientCount() {
        return resolveAdminRecipients(null).size();
    }

    public String describeAdminRecipients() {
        List<AtMention> list = resolveAdminRecipients(null);
        if (list.isEmpty()) return "";
        return list.stream()
                .map(m -> StringUtils.hasText(m.getName()) ? m.getName().trim() : m.getOpenId())
                .filter(StringUtils::hasText)
                .collect(Collectors.joining("、"));
    }

    public String describeAdminSkipNote() {
        List<String> skipped = new ArrayList<>();
        resolveAdminRecipients(skipped);
        return skipped.isEmpty() ? "" : String.join("；", skipped);
    }

    /** 私信卡片只发给全部物料管理员。 */
    public int sendCardToAdminsOnly(String cardJson) {
        if (!StringUtils.hasText(cardJson) || !canSendCreatorDm()) return 0;
        return deliverCards(cardJson, resolveAdminRecipients(null)).getSent();
    }

    /** 不能单独私信物料管理员时返回原因；可以则返回空串。 */
    public String adminDmBlockReason(String eventKey) {
        if (!outthFormNotifyEnabled()) return "外发单据提醒未开启";
        if (resolveDmCredentials(findOutthBotAnyState()) == null) return "私信凭证未配置";
        String key = eventKey == null ? "" : eventKey.trim().toLowerCase();
        FeishuBot bot = findOutthBotAnyState();
        if (bot == null || !effectiveDmAdminEvents(bot).contains(key)) {
            return dmEventTitle(key) + "私信（物料管理员）已关闭";
        }
        if (resolveAdminRecipients(null).isEmpty()) return "无物料管理员（缺 open_id）";
        return "";
    }

    private void addRecipientByUsername(Map<String, AtMention> byOpenId, String username, String roleHint) {
        addRecipientByUsername(byOpenId, null, username, roleHint);
    }

    private void addRecipientByUsername(Map<String, AtMention> byOpenId, List<String> skippedOut,
                                        String username, String roleHint) {
        if (!StringUtils.hasText(username) || byOpenId == null) return;
        String name = username.trim();
        try {
            FileVaultUser user = fileVaultUserMapper.selectByUsernameIgnoreCase(name);
            if (user == null) {
                user = fileVaultUserMapper.selectByUsername(name);
            }
            if (user == null || !StringUtils.hasText(user.getUserid())) {
                log.warn("飞书推送剔除：{}「{}」没有 open_id，已从本次推送列表移除", roleHint, name);
                noteSkip(skippedOut, roleHint, name, "没有 open_id");
                return;
            }
            String openId = user.getUserid().trim();
            if (!openId.startsWith("ou_")) {
                log.warn("飞书私信跳过{}：open_id 非法 username={} oid={}", roleHint, name, openId);
                noteSkip(skippedOut, roleHint, name, "open_id 非法");
                return;
            }
            if (byOpenId.containsKey(openId)) return;
            AtMention m = new AtMention();
            m.setName(StringUtils.hasText(user.getUsername()) ? user.getUsername().trim() : name);
            m.setOpenId(openId);
            byOpenId.put(openId, m);
        } catch (Exception e) {
            log.warn("解析私信收件人失败 role={} username={}: {}", roleHint, name, e.getMessage());
            noteSkip(skippedOut, roleHint, name, "解析失败");
        }
    }

    private static void noteSkip(List<String> skippedOut, String roleHint, String name, String why) {
        if (skippedOut == null) return;
        String label = StringUtils.hasText(name) ? name.trim() : "未知";
        skippedOut.add(roleHint + "「" + label + "」" + why);
    }

    private List<Map<String, Object>> listMaterialAdminPersonViews() {
        List<Map<String, Object>> out = new ArrayList<>();
        try {
            List<OutThPageAdmin> admins = outThPageAdminMapper.selectMaterialAdmins();
            if (admins == null) return out;
            for (OutThPageAdmin admin : admins) {
                if (admin == null || !StringUtils.hasText(admin.getUsername())) continue;
                String name = admin.getUsername().trim();
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("username", name);
                row.put("roleCode", "material_admin");
                FileVaultUser user = fileVaultUserMapper.selectByUsernameIgnoreCase(name);
                String openId = user != null && StringUtils.hasText(user.getUserid())
                        ? user.getUserid().trim() : "";
                row.put("openId", openId);
                row.put("hasOpenId", StringUtils.hasText(openId));
                out.add(row);
            }
        } catch (Exception e) {
            log.warn("列出物料管理员失败: {}", e.getMessage());
        }
        return out;
    }

    /**
     * 向外发单据提醒机器人已勾选群发送 PNG 图片（先上传拿 image_key）。
     * @return 成功发送的群数；未启用/未配置返回 0
     */
    public int sendPngToOutthChats(byte[] pngBytes, String filename) {
        if (pngBytes == null || pngBytes.length == 0) return 0;
        if (!shouldPushImage()) return 0;
        FeishuBot bot = requireOutthBot();
        if (!StringUtils.hasText(bot.getAppId()) || !StringUtils.hasText(bot.getAppSecret())) {
            log.warn("外发单据提醒机器人未配置 App，跳过图片推送");
            return 0;
        }
        List<String> chats = listSelectedChatIds(bot.getId());
        if (chats == null || chats.isEmpty()) return 0;
        String imageKey = feishuOpenApiClient.uploadImage(
                bot.getAppId(), bot.getAppSecret(), pngBytes,
                StringUtils.hasText(filename) ? filename : "out-th-form.png");
        if (!StringUtils.hasText(imageKey)) {
            log.warn("外发建单物料表图片上传失败，跳过图片推送");
            return 0;
        }
        int sent = 0;
        for (String chatId : chats) {
            if (feishuOpenApiClient.sendImageToChat(bot.getAppId(), bot.getAppSecret(), chatId, imageKey)) {
                sent++;
            }
        }
        return sent;
    }

    /**
     * 用私信应用上传并私信 PNG 给创建人 + 物料管理员。
     * @return 成功私信人数
     */
    public int sendPngToOutthDmPersons(byte[] pngBytes, String filename, String creatorUsername) {
        ImageSendOutcome out = sendPngToOutthDmPersonsDetailed(pngBytes, filename, creatorUsername);
        return out.sent;
    }

    /**
     * 按单号从库重渲染建单物料表 PNG（预览/重发共用，不依赖落库二进制）。
     * @return PNG 字节；失败抛 IllegalArgumentException / IllegalStateException
     */
    public byte[] renderCreatedMaterialImagePng(String formNo) {
        if (!StringUtils.hasText(formNo)) {
            throw new IllegalArgumentException("单号为空");
        }
        OutThForm form;
        try {
            form = outThFormMapper.selectByFormNo(formNo.trim());
        } catch (Exception e) {
            throw new IllegalStateException("查单失败: " + e.getMessage(), e);
        }
        if (form == null || form.getId() == null) {
            throw new IllegalArgumentException("单据不存在或已删除 formNo=" + formNo.trim());
        }
        List<OutThFormLine> lines;
        try {
            lines = outThFormLineMapper.selectByFormId(form.getId());
        } catch (Exception e) {
            throw new IllegalStateException("查明细失败: " + e.getMessage(), e);
        }
        if (lines == null) lines = List.of();
        boolean inTodo = false;
        try {
            OutThFormTodo todo = outThFormTodoMapper.selectByFormId(form.getId());
            inTodo = todo != null;
        } catch (Exception ignore) {
            /* ignore */
        }
        Map<String, Object> formRow = OutThFormFields.toFormMap(form, lines, inTodo);
        overlayLegacyFieldsForImage(formRow, lines);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> materialRows = formRow.get("lines") instanceof List
                ? (List<Map<String, Object>>) formRow.get("lines")
                : List.of();
        if (materialRows.isEmpty() && formRow.isEmpty()) {
            throw new IllegalStateException("单据无表头/明细，无法渲染图片");
        }
        byte[] png;
        try {
            png = OutThFormMaterialTableImage.renderPng(
                    form.getFormNo(), form.getCreatedBy(), formRow, materialRows);
        } catch (Exception e) {
            throw new IllegalStateException("渲染 PNG 失败: " + e.getMessage(), e);
        }
        if (png == null || png.length == 0) {
            throw new IllegalStateException("物料表 PNG 渲染为空");
        }
        return png;
    }

    /**
     * 失败重试（兼容旧调用）：按单号从库重渲染建单物料表 PNG，再发群/私信。
     * 私信侧等价于「创建人 + 物料管理员」都发。
     */
    public ImageSendOutcome resendCreatedMaterialImage(String formNo, boolean toGroup, boolean toDm) {
        return resendCreatedMaterialImage(formNo, toGroup, toDm, toDm);
    }

    /** 按单号从库重渲染建单物料表 PNG，再发群/私信；私信侧按创建人、物料管理员两组开关独立投递。 */
    public ImageSendOutcome resendCreatedMaterialImage(String formNo, boolean toGroup,
                                                       boolean toDmCreator, boolean toDmAdmin) {
        if (!StringUtils.hasText(formNo)) {
            return ImageSendOutcome.fail(0, 0, "单号为空");
        }
        if (!toGroup && !toDmCreator && !toDmAdmin) {
            return ImageSendOutcome.fail(0, 0, "未指定重发通道");
        }
        byte[] png;
        String creator;
        try {
            OutThForm form = outThFormMapper.selectByFormNo(formNo.trim());
            if (form == null || form.getId() == null) {
                return ImageSendOutcome.fail(0, 0, "单据不存在或已删除 formNo=" + formNo.trim());
            }
            creator = trimToNull(form.getCreatedBy());
            png = renderCreatedMaterialImagePng(formNo);
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ImageSendOutcome.fail(0, 0, e.getMessage());
        } catch (Exception e) {
            return ImageSendOutcome.fail(0, 0, "渲染失败: " + e.getMessage());
        }
        String fileName = "out-th-" + formNo.trim().replaceAll("[^A-Za-z0-9_-]", "_") + ".png";
        int expected = 0;
        int sent = 0;
        int hardFailed = 0;
        List<String> parts = new ArrayList<>();
        if (toGroup) {
            int groupExpected = selectedChatIds().size();
            expected += groupExpected;
            if (groupExpected <= 0) {
                parts.add("群:无勾选推送群");
            } else if (!shouldPushImage()) {
                parts.add("群:图片通道未启用");
                hardFailed += groupExpected;
            } else {
                int groupSent = sendPngToOutthChats(png, fileName);
                sent += groupSent;
                if (groupSent < groupExpected) hardFailed += groupExpected - groupSent;
                parts.add("群:" + groupSent + "/" + groupExpected);
            }
        }
        if (toDmCreator || toDmAdmin) {
            int dmExpected = dmRecipientCountFor(creator, toDmCreator, toDmAdmin);
            expected += dmExpected;
            if (dmExpected <= 0) {
                parts.add("私信:无收件人(该私信接收方没有 open_id)");
            } else {
                ImageSendOutcome dm = sendPngToOutthDmPersonsDetailed(png, fileName, creator, toDmCreator, toDmAdmin);
                sent += dm.sent;
                hardFailed += dm.hardFailed;
                parts.add("私信:" + (StringUtils.hasText(dm.message) ? dm.message : (dm.sent + "/" + dmExpected)));
            }
        }
        String summary = String.join("; ", parts);
        if (hardFailed == 0 && sent > 0) {
            return ImageSendOutcome.ok(sent, expected, "图片重发成功 " + summary);
        }
        if (hardFailed == 0) {
            return ImageSendOutcome.unusable("无可发送目标: " + summary);
        }
        return ImageSendOutcome.fail(sent, expected, "图片重发未全部成功 " + summary);
    }

    /** 私信发图明细结果（含上传失败原因）；兼容旧调用：创建人 + 物料管理员都发。 */
    public ImageSendOutcome sendPngToOutthDmPersonsDetailed(byte[] pngBytes, String filename,
                                                            String creatorUsername) {
        return sendPngToOutthDmPersonsDetailed(pngBytes, filename, creatorUsername, true, true);
    }

    public ImageSendOutcome sendPngToOutthDmPersonsDetailed(byte[] pngBytes, String filename,
                                                            String creatorUsername,
                                                            boolean includeCreator, boolean includeAdmins) {
        if (pngBytes == null || pngBytes.length == 0) {
            return ImageSendOutcome.fail(0, 0, "PNG 为空");
        }
        FeishuBot bot;
        try {
            bot = requireOutthBot();
        } catch (Exception e) {
            return ImageSendOutcome.fail(0, 0, e.getMessage());
        }
        String[] cred = resolveDmCredentials(bot);
        if (cred == null) {
            log.warn("私信凭证未配置，跳过建单图片私信");
            return ImageSendOutcome.fail(0, 0, "私信凭证未配置(feishu.dm)");
        }
        List<AtMention> recipients = resolveDmRecipientsTo(creatorUsername, includeCreator, includeAdmins, null);
        if (recipients.isEmpty()) {
            log.warn("建单图片私信无收件人（创建人/物料管理员没有 open_id）");
            return ImageSendOutcome.unusable("无私信收件人(没有 open_id)");
        }
        int expected = recipients.size();
        String imageKey = feishuOpenApiClient.uploadImage(
                cred[0], cred[1], pngBytes,
                StringUtils.hasText(filename) ? filename : "out-th-form.png");
        if (!StringUtils.hasText(imageKey)) {
            log.warn("建单物料表图片上传失败（私信应用），跳过图片私信");
            ImageSendOutcome uploadFail = ImageSendOutcome.fail(0, expected, "私信应用上传图片失败(检查 im:resource 权限)");
            uploadFail.hardFailed = expected;
            return uploadFail;
        }
        int sent = 0;
        List<String> failNames = new ArrayList<>();
        List<String> dropped = new ArrayList<>();
        for (AtMention m : recipients) {
            String name = StringUtils.hasText(m.getName()) ? m.getName() : m.getOpenId();
            FeishuOpenApiClient.SendResult result =
                    feishuOpenApiClient.sendImageToOpenIdDetailed(cred[0], cred[1], m.getOpenId(), imageKey);
            if (result != null && result.isOk()) {
                sent++;
                continue;
            }
            String err = result == null ? "无返回" : result.getError();
            if (FeishuOpenApiClient.unusableOpenIdError(err)) {
                log.warn("飞书推送剔除：「{}」的 open_id 不属于当前私信应用，已从本次图片推送列表移除 err={}",
                        name, err);
                dropped.add(name);
                continue;
            }
            failNames.add(name);
        }
        String dropHint = dropped.isEmpty() ? "" : (" 剔除=" + String.join(",", dropped));
        if (failNames.isEmpty() && sent > 0) {
            return ImageSendOutcome.ok(sent, expected, "私信图片成功 sent=" + sent + dropHint);
        }
        if (failNames.isEmpty()) {
            return ImageSendOutcome.unusable("私信图片无可投递收件人" + dropHint);
        }
        ImageSendOutcome bad = ImageSendOutcome.fail(sent, expected,
                "私信图片未全部成功 sent=" + sent + "/" + expected
                        + " 失败人=" + String.join(",", failNames) + dropHint);
        bad.hardFailed = failNames.size();
        return bad;
    }

    /** 重渲染用：把 legacy 物料的仓位/日期叠到明细行（与台账 overlay 同源字段） */
    private void overlayLegacyFieldsForImage(Map<String, Object> formRow, List<OutThFormLine> lines) {
        if (formRow == null || lines == null || lines.isEmpty()) return;
        Object raw = formRow.get("lines");
        if (!(raw instanceof List<?>)) return;
        List<?> rawList = (List<?>) raw;
        int size = Math.min(lines.size(), rawList.size());
        for (int i = 0; i < size; i++) {
            Object item = rawList.get(i);
            if (!(item instanceof Map<?, ?>)) continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> row = (Map<String, Object>) item;
            OutThFormLine line = lines.get(i);
            if (line == null || line.getLegacyDetailId() == null || line.getLegacyDetailId() <= 0) continue;
            OutThDetail detail;
            try {
                detail = outThDetailMapper.selectById(line.getLegacyDetailId());
            } catch (Exception e) {
                continue;
            }
            if (detail == null) continue;
            String suzhou = OutThUnifiedFields.firstNonEmpty(
                    OutThUnifiedFields.s(detail.getActualSuzhouDate()),
                    OutThUnifiedFields.s(detail.getOutSendTime()));
            String arrive = OutThUnifiedFields.firstNonEmpty(
                    OutThUnifiedFields.s(detail.getArriveThailandDate()),
                    OutThUnifiedFields.s(detail.getDemandArriveTime()));
            if (!suzhou.isEmpty()) row.put("actualSuzhouDate", suzhou);
            if (!arrive.isEmpty()) row.put("arriveThailandDate", arrive);
            String remark = OutThUnifiedFields.s(detail.getRemark());
            if (!remark.isEmpty()) row.put("remark", remark);
            String sap = OutThUnifiedFields.s(detail.getWarehouseType());
            if (!sap.isEmpty()) row.put("warehouseLocation", sap);
        }
        // 表单头出苏州日期取首条物料
        Object firstSuzhou = null;
        for (Object item : rawList) {
            if (item instanceof Map<?, ?>) {
                Object v = ((Map<?, ?>) item).get("actualSuzhouDate");
                if (v != null && StringUtils.hasText(String.valueOf(v))) {
                    firstSuzhou = v;
                    break;
                }
            }
        }
        if (firstSuzhou != null) {
            formRow.put("actualSuzhouDate", firstSuzhou);
        }
    }

    @Data
    public static class ImageSendOutcome {
        private boolean ok;
        /** 没有可投递的人（没有 open_id / open_id 不属于当前应用），不是发送失败 */
        private boolean unusableOnly;
        private int sent;
        private int expected;
        /** 真正发送失败的人数；没有 open_id 或跨应用 open_id 不计入 */
        private int hardFailed;
        private String message;

        public static ImageSendOutcome ok(int sent, int expected, String message) {
            ImageSendOutcome o = new ImageSendOutcome();
            o.ok = true;
            o.sent = sent;
            o.expected = expected;
            o.message = message;
            return o;
        }

        public static ImageSendOutcome fail(int sent, int expected, String message) {
            ImageSendOutcome o = new ImageSendOutcome();
            o.ok = false;
            o.sent = sent;
            o.expected = expected;
            o.hardFailed = Math.max(expected - sent, 1);
            o.message = message;
            return o;
        }

        public static ImageSendOutcome unusable(String message) {
            ImageSendOutcome o = new ImageSendOutcome();
            o.ok = false;
            o.unusableOnly = true;
            o.message = message;
            return o;
        }
    }

    @Data
    public static class DmFanout {
        private int sent;
        private int dropped;
        private int failed;
        private String droppedDetail = "";
        private String failedDetail = "";

        static DmFanout hardFail(List<AtMention> recipients, String reason) {
            DmFanout fan = new DmFanout();
            int n = recipients == null ? 0 : (int) recipients.stream().filter(m -> m != null).count();
            fan.failed = Math.max(n, 1);
            fan.failedDetail = reason == null ? "" : reason;
            return fan;
        }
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
            String tpl = resolveOutthTemplate(bot, ek);
            if (!StringUtils.hasText(tpl)) {
                throw new IllegalArgumentException("该事件模板为空，请先填写文案");
            }
            text = renderTemplate(tpl, vars, parseMentions(bot.getAtMentionsJson()));
        } else {
            text = "【" + bot.getName() + "】测试消息\n时间：" + LocalDateTime.now(ZONE_BEIJING).format(TIME_FMT)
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

    /**
     * 仅测私信：不依赖推送内容是否勾选 dm，也不发群。
     * openIds 为空时用机器人已配置的艾特人。
     */
    public Map<String, Object> sendDmTest(String botKey, String eventKey, List<String> openIdsOverride) {
        ensureSeeded();
        FeishuBot bot;
        if (StringUtils.hasText(botKey) && botKey.matches("\\d+")) {
            bot = botMapper.selectById(Long.parseLong(botKey.trim()));
        } else {
            String key = StringUtils.hasText(botKey) ? normalizeKey(botKey) : BOT_PMC;
            bot = findByKey(key);
        }
        if (bot == null) throw new IllegalArgumentException("机器人不存在");
        String[] cred = resolveDmCredentials(bot);
        if (cred == null) {
            throw new IllegalStateException("私信凭证未配置：请配置 feishu.dm.app-id/secret（与人员库 open_id 同源）");
        }

        List<AtMention> recipients = new ArrayList<>();
        if (openIdsOverride != null && !openIdsOverride.isEmpty()) {
            Map<String, String> nameByOpenId = new LinkedHashMap<>();
            for (AtMention m : parseMentions(bot.getAtMentionsJson())) {
                if (m != null && StringUtils.hasText(m.getOpenId())) {
                    nameByOpenId.put(m.getOpenId().trim(), m.getName());
                }
            }
            for (Map<String, Object> p : listPersons()) {
                Object oid = p.get("openId");
                Object name = p.get("name");
                if (oid != null && StringUtils.hasText(String.valueOf(oid))) {
                    nameByOpenId.putIfAbsent(String.valueOf(oid).trim(),
                            name == null ? null : String.valueOf(name));
                }
            }
            LinkedHashSet<String> seen = new LinkedHashSet<>();
            for (String raw : openIdsOverride) {
                if (!StringUtils.hasText(raw)) continue;
                String oid = raw.trim();
                if (!seen.add(oid)) continue;
                AtMention m = new AtMention();
                m.setOpenId(oid);
                m.setName(nameByOpenId.getOrDefault(oid, oid));
                recipients.add(m);
            }
        } else {
            recipients.addAll(listDmRecipients(bot));
        }
        if (recipients.isEmpty()) {
            throw new IllegalArgumentException("请先勾选推送人，或指定要私信的 open_id");
        }

        String ek = StringUtils.hasText(eventKey) ? eventKey.trim().toLowerCase() : EVENT_CREATED;
        Map<String, String> vars = sampleVars(bot.getName());
        vars.put("原因", "私信连通性测试");
        String text;
        String plain = outthDmTestPlainText(ek);
        if (plain != null) {
            text = plain;
        } else if (FEATURE_OUTTH_FORM.equals(bot.getFeatureCode())) {
            String tpl = resolveOutthTemplate(bot, ek);
            if (!StringUtils.hasText(tpl)) {
                throw new IllegalArgumentException("该事件模板为空，请先填写文案");
            }
            text = stripAtTagsForDm(renderTemplate(tpl, vars, parseMentions(bot.getAtMentionsJson())));
        } else {
            text = "【" + bot.getName() + "】私信测试\n时间：" + LocalDateTime.now(ZONE_BEIJING).format(TIME_FMT)
                    + "\n用途：连通性测试";
        }
        if (!StringUtils.hasText(text)) {
            throw new IllegalArgumentException("测试文案为空");
        }
        text = "【私信测试】\n" + text;

        int sent = 0;
        List<String> okNames = new ArrayList<>();
        List<String> failNames = new ArrayList<>();
        for (AtMention m : recipients) {
            FeishuOpenApiClient.SendResult result = feishuOpenApiClient.sendTextToOpenIdDetailed(
                    cred[0], cred[1], m.getOpenId(), text);
            String label = StringUtils.hasText(m.getName()) ? m.getName() : m.getOpenId();
            if (result != null && result.isOk()) {
                sent++;
                okNames.add(label);
            } else {
                String err = result == null ? "未知错误" : result.getError();
                failNames.add(label + (StringUtils.hasText(err) ? "（" + err + "）" : ""));
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sent", sent);
        out.put("total", recipients.size());
        out.put("ok", okNames);
        out.put("fail", failNames);
        out.put("eventKey", ek);
        out.put("senderAppId", cred[0]);
        out.put("hint", "私信走 feishu.dm（与人员库 open_id 同源）；群消息仍走外发单据机器人");
        return out;
    }

    /** 扩展录入、表单备注、建单图片没有群文案，私信测试用与正式通知同结构的示例。 */
    private static String outthDmTestPlainText(String eventKey) {
        String now = LocalDateTime.now(ZONE_BEIJING).format(TIME_FMT);
        if (EVENT_EXTENDED.equals(eventKey)) {
            return "【外发泰国】扩展录入\n操作时间：" + now
                    + "\n单据号：TEST\n操作人：测试\n状态：—\n内容：\n私信连通性测试";
        }
        if (EVENT_ADMIN_REMARK.equals(eventKey)) {
            return "【外发泰国】物料管理员备注\n操作时间：" + now
                    + "\n单据号：TEST\n操作人：测试\n表单备注：私信连通性测试";
        }
        if (EVENT_CREATED_IMAGE.equals(eventKey)) {
            return "【外发泰国】新建单据·图片\n正式发送时是物料表图片。这是私信连通性测试。";
        }
        return null;
    }

    private String resolveOutthTemplate(FeishuBot bot, String eventKey) {
        String tpl = loadTemplates(bot.getId()).get(eventKey);
        if (!StringUtils.hasText(tpl)) {
            tpl = defaultTemplates().get(eventKey);
        }
        return tpl;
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
        appBot.setPurpose("Agent 导出成功后推飞书的配置载体（是否推送/群 在「Agent推送」模块；凭证默认可选 PMC）");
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
        pmcBot.setPushChannelsJson(serializePushChannels(defaultPushChannels()));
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
            out.put("pushChannels", parsePushChannels(bot.getPushChannelsJson()));
            out.put("dmEvents", effectiveDmEvents(bot));
            out.put("dmAdminEvents", effectiveDmAdminEvents(bot));
            Map<String, String> tpl = new LinkedHashMap<>(defaultTemplates());
            tpl.putAll(templates);
            out.put("templates", tpl);
            out.put("events", eventMeta());
            out.put("placeholders", placeholderMeta(mentions));
        } else {
            out.put("pushChannels", List.of());
            out.put("dmEvents", List.of());
            out.put("dmAdminEvents", List.of());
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
        m.put("链接", "http://localhost:8091/main/?formId=1&formNo=OT-2026-001");
        m.put("时间", LocalDateTime.now(ZONE_BEIJING).format(TIME_FMT));
        m.put("机器人", StringUtils.hasText(botName) ? botName : "PMC机器人");
        return m;
    }

    private Map<String, Object> buildAgentPushView(List<FeishuBot> bots,
                                                   List<FeishuChat> chats,
                                                   Map<Long, List<FeishuBotChat>> bindsByBot,
                                                   Map<Long, Map<String, String>> tplByBot) {
        FeishuBot cfg = null;
        for (FeishuBot b : bots) {
            if (FEATURE_AGENT_EXPORT.equals(b.getFeatureCode())) {
                cfg = b;
                break;
            }
        }
        if (cfg == null) {
            for (FeishuBot b : bots) {
                if (BOT_APP.equals(b.getBotKey())) {
                    cfg = b;
                    break;
                }
            }
        }
        String senderKey = resolveAgentSenderBotKey(cfg, tplByBot);
        FeishuBot sender = null;
        for (FeishuBot b : bots) {
            if (senderKey.equals(b.getBotKey())) {
                sender = b;
                break;
            }
        }
        List<String> selected = cfg == null
                ? List.of()
                : listSelectedFromBinds(bindsByBot.getOrDefault(cfg.getId(), List.of()), chats);

        List<Map<String, Object>> botOptions = new ArrayList<>();
        for (FeishuBot b : bots) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("id", b.getId());
            row.put("botKey", b.getBotKey());
            row.put("name", b.getName());
            row.put("featureCode", b.getFeatureCode() == null ? "" : b.getFeatureCode());
            row.put("hasSecret", StringUtils.hasText(b.getAppSecret()));
            row.put("enabled", Boolean.TRUE.equals(b.getEnabled()));
            botOptions.add(row);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("enabled", cfg != null && Boolean.TRUE.equals(cfg.getEnabled()));
        out.put("configBotId", cfg == null ? null : cfg.getId());
        out.put("configBotKey", cfg == null ? "" : cfg.getBotKey());
        out.put("configBotName", cfg == null ? "" : cfg.getName());
        out.put("senderBotKey", senderKey);
        out.put("senderBotId", sender == null ? null : sender.getId());
        out.put("senderBotName", sender == null ? senderKey : sender.getName());
        out.put("selectedChatIds", selected);
        out.put("botOptions", botOptions);
        out.put("hint", "Agent 导出成功后的文件推送（工单/外发泰国/SAP 等共用）。开关与外发泰国单据提醒互不影响；默认凭证用 PMC 机器人。");
        return out;
    }

    private List<String> listSelectedFromBinds(List<FeishuBotChat> binds, List<FeishuChat> chats) {
        if (binds == null || binds.isEmpty() || chats == null || chats.isEmpty()) return List.of();
        Map<Long, String> idToOc = chats.stream()
                .collect(Collectors.toMap(FeishuChat::getId, FeishuChat::getChatId, (a, b) -> a));
        List<String> selected = new ArrayList<>();
        for (FeishuBotChat bind : binds) {
            if (bind == null || !Boolean.TRUE.equals(bind.getSelected())) continue;
            String oc = idToOc.get(bind.getChatPk());
            if (StringUtils.hasText(oc)) selected.add(oc);
        }
        return selected;
    }

    private String resolveAgentSenderBotKey(FeishuBot cfg) {
        return resolveAgentSenderBotKey(cfg, null);
    }

    private String resolveAgentSenderBotKey(FeishuBot cfg, Map<Long, Map<String, String>> tplByBot) {
        if (cfg == null) return BOT_PMC;
        Map<String, String> tpl = tplByBot != null
                ? tplByBot.getOrDefault(cfg.getId(), Map.of())
                : loadAllTemplates().getOrDefault(cfg.getId(), Map.of());
        String key = tpl.get(META_AGENT_SENDER_BOT_KEY);
        if (StringUtils.hasText(key)) {
            return normalizeKey(key);
        }
        // 历史默认：未配置时优先 PMC
        return BOT_PMC;
    }

    private List<Map<String, String>> featureOptions() {
        List<Map<String, String>> list = new ArrayList<>();
        list.add(opt(FEATURE_AGENT_EXPORT, "Agent 导出推文件（见「Agent推送」模块）"));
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
        list.add(meta(EVENT_CREATED, "新建单据", "勾选物料创建单据时；图片是否推群看「推送内容」"));
        list.add(meta(EVENT_STATUS, "状态变更", "待办 / 已外发 / 结案 变更时"));
        list.add(meta(EVENT_SPLIT, "拆单", "拆出新单时"));
        list.add(meta(EVENT_MERGE, "合单", "多单合并时"));
        list.add(meta(EVENT_DELETED, "删除单据", "删除待办单据时"));
        return list;
    }

    private static Set<String> knownEventKeys() {
        return Set.of(EVENT_CREATED, EVENT_STATUS, EVENT_SPLIT, EVENT_MERGE, EVENT_DELETED);
    }

    private static Set<String> knownDmEventKeys() {
        return Set.of(
                EVENT_CREATED, EVENT_CREATED_IMAGE, EVENT_STATUS, EVENT_EXTENDED, EVENT_ADMIN_REMARK,
                EVENT_SPLIT, EVENT_MERGE, EVENT_DELETED);
    }

    /** 创建人侧生效的私信事项（独立开关，与物料管理员解耦） */
    private List<String> effectiveDmEvents(FeishuBot bot) {
        return dmEventGroups(bot).get("creator");
    }

    /** 物料管理员侧生效的私信事项（独立开关） */
    private List<String> effectiveDmAdminEvents(FeishuBot bot) {
        return dmEventGroups(bot).get("admin");
    }

    /**
     * 仅用于旧版 dm_events_json 迁移，以及未保存配置时的初始开关。
     * 已保存的 v3 配置以「发给创建人 / 发给物料管理员」两组开关为准，发送时不再套这张表。
     */
    private static final Set<String> DM_BOTH_EVENT_KEYS = Set.of(
            EVENT_CREATED, EVENT_CREATED_IMAGE, EVENT_SPLIT, EVENT_MERGE, EVENT_DELETED);

    /** 一次性解析 dm_events_json：v3 存 creator/admin 两组；v2/旧格式按历史语义拆出两组。 */
    private Map<String, List<String>> dmEventGroups(FeishuBot bot) {
        Map<String, List<String>> out = new LinkedHashMap<>();
        if (bot == null) {
            out.put("creator", new ArrayList<>(defaultDmEvents()));
            out.put("admin", new ArrayList<>(defaultDmAdminEvents()));
            return out;
        }
        String json = bot.getDmEventsJson();
        if (!StringUtils.hasText(json)) {
            out.put("creator", new ArrayList<>(defaultDmEvents()));
            out.put("admin", new ArrayList<>(defaultDmAdminEvents()));
            return out;
        }
        String text = json.trim();
        if (text.startsWith("{")) {
            try {
                JSONObject obj = JSON.parseObject(text);
                if (obj != null && obj.getIntValue("v") >= 3) {
                    out.put("creator", parseDmEventList(JSON.toJSONString(obj.getJSONArray("creator"))));
                    out.put("admin", parseDmEventList(JSON.toJSONString(obj.getJSONArray("admin"))));
                    return out;
                }
            } catch (Exception ignore) {
                /* fallthrough 到历史格式 */
            }
        }
        LinkedHashSet<String> creator;
        LinkedHashSet<String> admin = new LinkedHashSet<>();
        if (text.startsWith("{")) {
            // v2 单列表：整表即创建人侧生效项；旧「双发」事项同时默认给物料管理员
            List<String> parsed = parseDmEventList(text);
            creator = new LinkedHashSet<>(parsed);
            for (String key : parsed) {
                if (DM_BOTH_EVENT_KEYS.contains(key)) admin.add(key);
            }
        } else {
            // v1 纯数组：旧 dm 总开关决定双发是否生效；创建人三类历史默认开
            List<String> legacy = parseDmEventList(text);
            boolean masterOn = parsePushChannels(bot.getPushChannelsJson()).contains(CHANNEL_DM);
            creator = new LinkedHashSet<>();
            creator.add(EVENT_STATUS);
            creator.add(EVENT_EXTENDED);
            creator.add(EVENT_ADMIN_REMARK);
            if (masterOn) {
                for (String key : legacy) {
                    if (DM_BOTH_EVENT_KEYS.contains(key) && !EVENT_CREATED_IMAGE.equals(key)) {
                        creator.add(key);
                        admin.add(key);
                    }
                }
                if (creator.contains(EVENT_CREATED)) {
                    creator.add(EVENT_CREATED_IMAGE);
                    admin.add(EVENT_CREATED_IMAGE);
                }
            }
        }
        out.put("creator", new ArrayList<>(creator));
        out.put("admin", new ArrayList<>(admin));
        return out;
    }

    private static List<String> defaultDmEvents() {
        return List.of(
                EVENT_STATUS, EVENT_EXTENDED, EVENT_ADMIN_REMARK,
                EVENT_CREATED, EVENT_CREATED_IMAGE, EVENT_SPLIT, EVENT_MERGE, EVENT_DELETED);
    }

    private static List<String> defaultDmAdminEvents() {
        return List.of(EVENT_CREATED, EVENT_CREATED_IMAGE, EVENT_SPLIT, EVENT_MERGE, EVENT_DELETED);
    }

    private List<String> parseDmEventList(String json) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        if (!StringUtils.hasText(json)) return new ArrayList<>();
        try {
            String text = json.trim();
            List<String> parsed;
            if (text.startsWith("{")) {
                JSONObject obj = JSON.parseObject(text);
                parsed = obj == null ? List.of() : JSON.parseArray(obj.getString("events"), String.class);
            } else {
                parsed = JSON.parseArray(text, String.class);
            }
            Set<String> known = knownDmEventKeys();
            if (parsed != null) {
                for (String c : parsed) {
                    if (!StringUtils.hasText(c)) continue;
                    String key = c.trim().toLowerCase();
                    if (known.contains(key)) set.add(key);
                }
            }
        } catch (Exception e) {
            log.warn("解析 dm_events_json 失败: {}", e.getMessage());
        }
        return new ArrayList<>(set);
    }

    private List<String> parseDmEvents(String json) {
        return parseDmEventList(json);
    }

    private String serializeDmEvents(List<String> creatorEvents, List<String> adminEvents) {
        JSONObject obj = new JSONObject(true);
        obj.put("v", 3);
        obj.put("creator", parseDmEventList(JSON.toJSONString(creatorEvents == null ? List.of() : creatorEvents)));
        obj.put("admin", parseDmEventList(JSON.toJSONString(adminEvents == null ? List.of() : adminEvents)));
        return obj.toJSONString();
    }

    private List<Map<String, String>> dmEventMeta() {
        List<Map<String, String>> list = new ArrayList<>();
        list.add(dmMeta(EVENT_STATUS, "状态变更", "待办、已外发、结案变更时提醒"));
        list.add(dmMeta(EVENT_EXTENDED, "扩展录入", "保存扩展录入内容时提醒"));
        list.add(dmMeta(EVENT_ADMIN_REMARK, "表单备注", "物料管理员改表单备注时提醒"));
        list.add(dmMeta(EVENT_CREATED, "新建单据·文本", "勾选物料创建单据时发文字"));
        list.add(dmMeta(EVENT_CREATED_IMAGE, "新建单据·图片", "创建单据时发物料表图片"));
        list.add(dmMeta(EVENT_SPLIT, "拆单", "拆出新单时发文字"));
        list.add(dmMeta(EVENT_MERGE, "合单", "多单合并时发文字"));
        list.add(dmMeta(EVENT_DELETED, "删除单据", "删除待办单据时发文字"));
        return list;
    }

    private static Map<String, String> dmMeta(String key, String title, String detail) {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("key", key);
        m.put("title", title);
        m.put("detail", detail);
        return m;
    }

    private String dmEventTitle(String key) {
        for (Map<String, String> row : dmEventMeta()) {
            if (row.get("key").equals(key)) return row.get("title");
        }
        return "该类";
    }

    private static List<String> defaultPushChannels() {
        return List.of(CHANNEL_TEXT, CHANNEL_IMAGE);
    }

    private List<String> parsePushChannels(String json) {
        if (!StringUtils.hasText(json)) {
            return new ArrayList<>(defaultPushChannels());
        }
        try {
            List<String> parsed = JSON.parseArray(json, String.class);
            LinkedHashSet<String> set = new LinkedHashSet<>();
            if (parsed != null) {
                for (String c : parsed) {
                    if (!StringUtils.hasText(c)) continue;
                    String key = c.trim().toLowerCase();
                    if (CHANNEL_TEXT.equals(key) || CHANNEL_IMAGE.equals(key) || CHANNEL_DM.equals(key)) {
                        set.add(key);
                    }
                }
            }
            // 显式空数组 = 都不推
            if (parsed != null && parsed.isEmpty()) {
                return new ArrayList<>();
            }
            // 无法识别的内容时回退默认，避免误关
            if (set.isEmpty()) {
                return new ArrayList<>(defaultPushChannels());
            }
            return new ArrayList<>(set);
        } catch (Exception e) {
            log.warn("解析 push_channels_json 失败: {}", e.getMessage());
            return new ArrayList<>(defaultPushChannels());
        }
    }

    private String serializePushChannels(List<String> channels) {
        LinkedHashSet<String> set = new LinkedHashSet<>();
        if (channels != null) {
            for (String c : channels) {
                if (!StringUtils.hasText(c)) continue;
                String key = c.trim().toLowerCase();
                if (CHANNEL_TEXT.equals(key) || CHANNEL_IMAGE.equals(key) || CHANNEL_DM.equals(key)) {
                    set.add(key);
                }
            }
        }
        return JSON.toJSONString(new ArrayList<>(set));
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
        list.add(ph("链接", "浏览器打开该单的地址（可点击）"));
        list.add(ph("时间", "操作时间（北京时间）"));
        list.add(ph("操作时间", "同 {时间}，北京时间"));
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
                "【{机器人}】外发泰国单据提醒\n操作时间：{时间}\n【新建单据】\n单据号：{单号} 已创建\n明细行：{行数} 行\n操作人：{操作人}\n打开单据：{链接}");
        m.put(EVENT_STATUS,
                "【{机器人}】外发泰国单据提醒\n操作时间：{时间}\n【状态变更】\n单据号：{单号}\n状态：{状态前} → {状态后}\n原因：{原因}\n操作人：{操作人}\n打开单据：{链接}");
        m.put(EVENT_SPLIT,
                "【{机器人}】外发泰国单据提醒\n操作时间：{时间}\n【拆单】\n原单：{原单号}\n新单：{新单号}\n原因：{原因}\n操作人：{操作人}\n打开单据：{链接}");
        m.put(EVENT_MERGE,
                "【{机器人}】外发泰国单据提醒\n操作时间：{时间}\n【合单】\n来源：{来源单号}\n目标单：{目标单号}\n原因：{原因}\n操作人：{操作人}\n打开单据：{链接}");
        m.put(EVENT_DELETED,
                "【{机器人}】外发泰国单据提醒\n操作时间：{时间}\n【删除单据】\n单据号：{单据列表}\n操作人：{操作人}");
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
        /** 外发单据：推送内容多选 text / image / dm */
        private List<String> pushChannels;
        /** 外发单据：勾选「私信创建人」后要私信的事项 created/status/split/merge/deleted */
        private List<String> dmEvents;
        /** 外发单据：单独私信物料管理员的事项（与 dmEvents 创建人侧解耦） */
        private List<String> dmAdminEvents;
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

    @Data
    public static class AgentPushSaveRequest {
        /** 是否推送 Agent 导出文件 */
        private Boolean enabled;
        /** 用哪套机器人 App 凭证发文件，默认 pmc */
        private String senderBotKey;
        /** 推送到哪些群（chat_id 列表） */
        private List<String> selectedChatIds;
    }
}
