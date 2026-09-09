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
 * file_vault_user.userid 存的是「人」的配置，机器人 AppID/Secret 在 application.yml。
 */
@Repository
public class PvaFeishuUserIdRepository {

    private static final Logger log = LoggerFactory.getLogger(PvaFeishuUserIdRepository.class);

    private final JdbcTemplate jdbcTemplate;

    public PvaFeishuUserIdRepository(@Qualifier("jdbcTemplate") JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public String findOpenIdByUsername(String username) {
        if (username == null || username.trim().isEmpty()) {
            return "";
        }
        try {
            List<String> rows = jdbcTemplate.query(
                    "SELECT TOP 1 LTRIM(RTRIM(userid)) "
                            + "FROM dbo.file_vault_user "
                            + "WHERE LTRIM(RTRIM(username)) COLLATE Chinese_PRC_CI_AS = "
                            + "      LTRIM(RTRIM(?)) COLLATE Chinese_PRC_CI_AS "
                            + "  AND userid IS NOT NULL AND LTRIM(RTRIM(userid)) <> N'' "
                            + "  AND enabled = 1",
                    (rs, rowNum) -> rs.getString(1),
                    username.trim());
            if (rows.isEmpty() || rows.get(0) == null) {
                return "";
            }
            return rows.get(0).trim();
        } catch (Exception ex) {
            log.warn("读取 file_vault_user.userid 失败 username={}: {}", username, ex.getMessage());
            return "";
        }
    }

    public Map<String, String> withDbOpenId(Map<String, String> mentions, String username) {
        Map<String, String> merged = new LinkedHashMap<String, String>();
        if (mentions != null) {
            merged.putAll(mentions);
        }
        String openId = findOpenIdByUsername(username);
        if (!openId.isEmpty()) {
            merged.put(username.trim().toLowerCase(Locale.ROOT), openId);
        }
        return merged;
    }
}
