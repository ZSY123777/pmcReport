package com.poi.workorder;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.poi.entity.WorkOrderMapping;
import com.poi.mapper.WorkOrderMappingMapper;
import com.poi.webfetch.WebFetchRequest;
import com.poi.webfetch.WebFetchResult;
import com.poi.webfetch.WebFetchService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.URLEncoder;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
public class WorkOrderResolveService {

    private static final String GET_ORDER_INFO_URL =
            "https://rdcs.innolight.com:20080/WorkOrder/WorkOrderController/getOrderInfo.ashx";

    private static final String ORDER_LIST_FORM_BODY =
            "info=OrderList&OrderNo=&OrderType=-1&Factory=-1&LineType=-1&LineID=-1&WO_Status=-2"
                    + "&UserID=0&ProdName=ALL&ProdID=-1&ProjStID=-1&Mtr=&InputTimeStart=&InputTimeEnd="
                    + "&ConfigRmk=&PMUserID=0&FAISt=-1&txtPreCode=&ReqUserDep=-1&ReqUserID=0&ProjTeamID=-1";

    private static final String QUERY_REFERER =
            "https://rdcs.innolight.com:20080/WorkOrder/QueryWorkOrder.htm";

    @Autowired
    private WorkOrderMappingMapper workOrderMappingMapper;

    @Autowired
    private WebFetchService webFetchService;

    @Autowired
    private ObjectMapper objectMapper;

    public List<WorkOrderResolveItem> resolve(WorkOrderResolveRequest request) {
        List<String> orderNos = normalizeOrderNos(request != null ? request.getOrderNos() : null);
        if (orderNos.isEmpty()) {
            throw new IllegalArgumentException("请填写至少一个工单号");
        }

        List<WorkOrderResolveItem> results = new ArrayList<>();
        List<String> missing = new ArrayList<>();

        for (String orderNo : orderNos) {
            WorkOrderMapping cached = workOrderMappingMapper.selectOne(
                    new LambdaQueryWrapper<WorkOrderMapping>().eq(WorkOrderMapping::getOrderNo, orderNo));
            if (cached != null) {
                results.add(buildItem(orderNo, cached.getFormId(), "cache", true));
            } else {
                missing.add(orderNo);
            }
        }

        if (!missing.isEmpty()) {
            if (!StringUtils.hasText(request.getCookies())) {
                throw new IllegalArgumentException("未缓存的工单号需要 Cookies 才能从远端查询");
            }
            Map<String, Long> remoteMap = fetchRemoteOrderMap(request.getCookies().trim(), missing);
            for (String orderNo : missing) {
                Long formId = findFormId(remoteMap, orderNo);
                if (formId != null) {
                    results.add(buildItem(orderNo, formId, "api", true));
                } else {
                    results.add(buildItem(orderNo, null, null, false));
                }
            }
        }

        Map<String, WorkOrderResolveItem> byOrderNo = new LinkedHashMap<>();
        for (WorkOrderResolveItem item : results) {
            byOrderNo.put(item.getOrderNo(), item);
        }
        List<WorkOrderResolveItem> ordered = new ArrayList<>();
        for (String orderNo : orderNos) {
            ordered.add(byOrderNo.get(orderNo));
        }
        return ordered;
    }

    public List<WorkOrderResolveItem> listCached() {
        List<WorkOrderMapping> rows = workOrderMappingMapper.selectList(
                new LambdaQueryWrapper<WorkOrderMapping>().orderByDesc(WorkOrderMapping::getUpdatedAt));
        List<WorkOrderResolveItem> items = new ArrayList<>();
        for (WorkOrderMapping row : rows) {
            items.add(buildItem(row.getOrderNo(), row.getFormId(), "cache", true));
        }
        return items;
    }

    private List<String> normalizeOrderNos(List<String> orderNos) {
        if (orderNos == null) {
            return new ArrayList<>();
        }
        Set<String> set = new LinkedHashSet<>();
        for (String raw : orderNos) {
            if (!StringUtils.hasText(raw)) {
                continue;
            }
            String trimmed = raw.trim();
            if (!trimmed.isEmpty()) {
                set.add(trimmed);
            }
        }
        return new ArrayList<>(set);
    }

    private WorkOrderResolveItem buildItem(String orderNo, Long formId, String source, boolean found) {
        WorkOrderResolveItem item = new WorkOrderResolveItem();
        item.setOrderNo(orderNo);
        item.setFormId(formId);
        item.setSource(source);
        item.setFound(found);
        return item;
    }

    /** 将 getOrderInfo 返回的全部工单写入缓存（不仅限于本次查询的工单号） */
    private void saveAllMappings(Map<String, Long> orderMap) {
        if (orderMap == null || orderMap.isEmpty()) {
            return;
        }
        int saved = 0;
        for (Map.Entry<String, Long> entry : orderMap.entrySet()) {
            if (StringUtils.hasText(entry.getKey()) && entry.getValue() != null) {
                saveMapping(entry.getKey().trim(), entry.getValue());
                saved++;
            }
        }
        log.info("getOrderInfo 批量缓存工单映射 {} 条", saved);
    }

    private void saveMapping(String orderNo, Long formId) {
        WorkOrderMapping existing = workOrderMappingMapper.selectOne(
                new LambdaQueryWrapper<WorkOrderMapping>().eq(WorkOrderMapping::getOrderNo, orderNo));
        LocalDateTime now = LocalDateTime.now();
        if (existing != null) {
            existing.setFormId(formId);
            existing.setUpdatedAt(now);
            workOrderMappingMapper.updateById(existing);
            return;
        }
        WorkOrderMapping row = new WorkOrderMapping();
        row.setOrderNo(orderNo);
        row.setFormId(formId);
        row.setCreatedAt(now);
        row.setUpdatedAt(now);
        workOrderMappingMapper.insert(row);
    }

    private Map<String, Long> fetchRemoteOrderMap(String cookies, List<String> targetOrderNos) {
        Set<String> targets = targetOrderNos.stream()
                .map(s -> s.toUpperCase(Locale.ROOT))
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<String, Long> found = new HashMap<>();

        Map<String, Long> fromList = fetchOrderList(cookies);
        for (String target : targets) {
            Long formId = findFormId(fromList, target);
            if (formId != null) {
                found.put(target, formId);
            }
        }

        List<String> stillMissing = targets.stream()
                .filter((key) -> !found.containsKey(key))
                .collect(Collectors.toList());

        for (String orderNo : stillMissing) {
            Long formId = fetchSingleOrderNo(cookies, orderNo);
            if (formId != null) {
                found.put(orderNo.toUpperCase(Locale.ROOT), formId);
            }
        }
        return found;
    }

    private Map<String, Long> fetchOrderList(String cookies) {
        WebFetchResult result = callGetOrderInfo(cookies, ORDER_LIST_FORM_BODY);
        Map<String, Long> map = parseOrderMap(result);
        saveAllMappings(map);
        return map;
    }

    private Long fetchSingleOrderNo(String cookies, String orderNo) {
        String encoded;
        try {
            encoded = URLEncoder.encode(orderNo, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            encoded = orderNo;
        }
        String body = ORDER_LIST_FORM_BODY.replace("OrderNo=", "OrderNo=" + encoded);
        WebFetchResult result = callGetOrderInfo(cookies, body);
        Map<String, Long> map = parseOrderMap(result);
        saveAllMappings(map);
        return findFormId(map, orderNo);
    }

    private Long findFormId(Map<String, Long> map, String orderNo) {
        if (map == null || !StringUtils.hasText(orderNo)) {
            return null;
        }
        String trimmed = orderNo.trim();
        Long direct = map.get(trimmed);
        if (direct != null) {
            return direct;
        }
        String upper = trimmed.toUpperCase(Locale.ROOT);
        for (Map.Entry<String, Long> entry : map.entrySet()) {
            if (entry.getKey() != null && entry.getKey().toUpperCase(Locale.ROOT).equals(upper)) {
                return entry.getValue();
            }
        }
        return null;
    }

    private WebFetchResult callGetOrderInfo(String cookies, String body) {
        WebFetchRequest request = new WebFetchRequest();
        request.setUrl(GET_ORDER_INFO_URL);
        request.setMethod("POST");
        request.setCookies(cookies);
        request.setBody(body);
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8");
        headers.put("Accept", "*/*");
        headers.put("Origin", "https://rdcs.innolight.com:20080");
        headers.put("Referer", QUERY_REFERER);
        headers.put("X-Requested-With", "XMLHttpRequest");
        request.setHeaders(headers);
        return webFetchService.fetch(request);
    }

    private Map<String, Long> parseOrderMap(WebFetchResult result) {
        Map<String, Long> map = new HashMap<>();
        if (result == null || !result.isSuccess() || !StringUtils.hasText(result.getBody())) {
            String msg = result != null && StringUtils.hasText(result.getErrorMessage())
                    ? result.getErrorMessage()
                    : "getOrderInfo 返回为空";
            throw new IllegalStateException(msg);
        }
        try {
            JsonNode root = objectMapper.readTree(result.getBody());
            if (!"ok".equalsIgnoreCase(text(root.get("msg")))) {
                throw new IllegalStateException("getOrderInfo 失败: " + text(root.get("msg")));
            }
            JsonNode lstInfo = root.get("lstInfo");
            if (lstInfo == null || !lstInfo.isArray()) {
                return map;
            }
            for (JsonNode node : lstInfo) {
                String orderNo = text(node.get("OrderNo"));
                Long formId = longValue(node.get("ID"));
                if (StringUtils.hasText(orderNo) && formId != null) {
                    map.put(orderNo, formId);
                }
            }
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            log.error("解析 getOrderInfo 响应失败", e);
            throw new IllegalStateException("解析 getOrderInfo 响应失败: " + e.getMessage());
        }
        return map;
    }

    private static String text(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        String value = node.asText();
        return StringUtils.hasText(value) ? value.trim() : null;
    }

    private static Long longValue(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (node.isNumber()) {
            return node.longValue();
        }
        String text = node.asText();
        if (!StringUtils.hasText(text)) {
            return null;
        }
        try {
            return Long.parseLong(text.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
