package com.pva.feishu;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

@Service
public class FeishuWorkOrderService {

    private static final Pattern TOKEN_SPLIT = Pattern.compile("[,，;；\\s]+");
    private static final Pattern ORDER_NO = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9._\\-]{2,63}$");
    private final JdbcTemplate jdbcTemplate;
    private final ObjectMapper objectMapper;

    public FeishuWorkOrderService(JdbcTemplate jdbcTemplate, ObjectMapper objectMapper) {
        this.jdbcTemplate = jdbcTemplate;
        this.objectMapper = objectMapper;
    }

    public List<String> saveFromEvent(JsonNode payload) {
        JsonNode event = payload.path("event");
        if (event.isMissingNode() || event.isNull()) {
            event = payload;
        }
        JsonNode message = event.path("message");
        String content = message.path("content").asText("");
        if (!StringUtils.hasText(content)) {
            content = event.path("text").asText("");
        }
        if (content.trim().startsWith("{")) {
            try {
                JsonNode contentJson = objectMapper.readTree(content);
                content = contentJson.path("text").asText(content);
            } catch (Exception ignored) {
                // 按纯文本继续解析
            }
        }
        return saveFromText(content);
    }

    public List<String> saveFromText(String text) {
        List<String> orderNos = parseOrderNos(text);
        for (String orderNo : orderNos) {
            jdbcTemplate.update(
                    "IF NOT EXISTS (SELECT 1 FROM dbo.WorkOrder WHERE OrderNo = ?) "
                            + "INSERT INTO dbo.WorkOrder (OrderNo) VALUES (?)",
                    orderNo, orderNo);
        }
        return orderNos;
    }

    public List<String> listAll() {
        return jdbcTemplate.queryForList(
                "SELECT OrderNo FROM dbo.WorkOrder ORDER BY OrderNo", String.class);
    }

    static List<String> parseOrderNos(String text) {
        Set<String> result = new LinkedHashSet<String>();
        if (!StringUtils.hasText(text)) {
            return new ArrayList<String>(result);
        }
        int command = text.indexOf("查询工单");
        if (command < 0) {
            return new ArrayList<String>(result);
        }
        String[] tokens = TOKEN_SPLIT.split(
                text.substring(command + 4).replaceFirst("^[\\s:：]+", ""));
        for (String token : tokens) {
            if (ORDER_NO.matcher(token).matches()) {
                result.add(token);
            }
        }
        return new ArrayList<String>(result);
    }
}
