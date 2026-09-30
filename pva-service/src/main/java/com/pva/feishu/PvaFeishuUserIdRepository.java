package com.pva.feishu;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 按人员姓名读取飞书 open_id。
 * file_vault_user.userid 须为私信机器人应用下的 open_id（ou_ 开头），与 feishu.inventory-notify 应用一致。
 */
@Repository
public class PvaFeishuUserIdRepository {

    private static final Logger log = LoggerFactory.getLogger(PvaFeishuUserIdRepository.class);

    private final JdbcTemplate jdbcTemplate;

    public PvaFeishuUserIdRepository(@Qualifier("jdbcTemplate") JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public static final class OpenIdLookup {
        public final String openId;
        /** 为空表示成功；否则为跳过原因（便于排查「userid 填了但收不到」） */
        public final String skipReason;

        private OpenIdLookup(String openId, String skipReason) {
            this.openId = openId == null ? "" : openId;
            this.skipReason = skipReason == null ? "" : skipReason;
        }

        public static OpenIdLookup ok(String openId) {
            return new OpenIdLookup(openId, "");
        }

        public static OpenIdLookup skip(String reason) {
            return new OpenIdLookup("", reason);
        }

        public boolean isOk() {
            return !openId.isEmpty();
        }
    }

    public OpenIdLookup lookupOpenId(String username) {
        if (username == null || username.trim().isEmpty()) {
            return OpenIdLookup.skip("姓名为空");
        }
        String name = username.trim();
        if (name.matches("\\d+")) {
            return OpenIdLookup.skip("PC/MC 为纯数字工号「" + name
                    + "」，人员库按 username 中文名匹配，请在项目清单维护 PC/MC 姓名或在 file_vault_user 增加对应姓名");
        }
        try {
            List<String> rows = jdbcTemplate.query(
                    "SELECT TOP 1 LTRIM(RTRIM(userid)) "
                            + "FROM dbo.file_vault_user "
                            + "WHERE LTRIM(RTRIM(username)) COLLATE Chinese_PRC_CI_AS = "
                            + "      LTRIM(RTRIM(?)) COLLATE Chinese_PRC_CI_AS "
                            + "  AND userid IS NOT NULL AND LTRIM(RTRIM(userid)) <> N'' "
                            + "  AND enabled = 1 "
                            + "ORDER BY id ASC",
                    (rs, rowNum) -> rs.getString(1),
                    name);
            if (rows.isEmpty() || rows.get(0) == null || rows.get(0).trim().isEmpty()) {
                return OpenIdLookup.skip("file_vault_user 无此 username 或未启用(enabled=0)/userid 为空：「" + name + "」");
            }
            String raw = rows.get(0).trim();
            if (raw.startsWith("ou_")) {
                return OpenIdLookup.ok(raw);
            }
            if (raw.startsWith("on_")) {
                return OpenIdLookup.skip("userid 为 union_id(on_) 不能发私信，须改为该私信机器人下的 open_id(ou_)：username="
                        + name);
            }
            return OpenIdLookup.skip("userid 格式无效（须 ou_ 开头的 open_id）：username=" + name + " userid=" + raw);
        } catch (Exception ex) {
            log.warn("读取 file_vault_user.userid 失败 username={}: {}", name, ex.getMessage());
            return OpenIdLookup.skip("读取人员库异常: " + ex.getMessage());
        }
    }

    public String findOpenIdByUsername(String username) {
        OpenIdLookup lookup = lookupOpenId(username);
        return lookup.openId;
    }

    public Map<String, String> withDbOpenId(Map<String, String> mentions, String username) {
        Map<String, String> merged = new LinkedHashMap<String, String>();
        if (mentions != null) {
            merged.putAll(mentions);
        }
        OpenIdLookup lookup = lookupOpenId(username);
        if (lookup.isOk()) {
            merged.put(username.trim().toLowerCase(Locale.ROOT), lookup.openId);
        }
        return merged;
    }
}
