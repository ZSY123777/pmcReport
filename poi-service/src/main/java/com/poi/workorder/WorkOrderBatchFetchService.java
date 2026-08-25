package com.poi.workorder;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.poi.webfetch.WebFetchRequest;
import com.poi.webfetch.WebFetchResult;
import com.poi.webfetch.WebFetchService;
import lombok.Data;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class WorkOrderBatchFetchService {

    private static final String DEFAULT_ORIGIN = "https://rdcs.innolight.com:20080";
    private static final String PAGE_PATH = "/WorkOrder/WoDataInfo/FailureAnalysis2.html";
    private static final String API_PATH = "/WorkOrder/WoDataInfo/FailureAnalysisController/FailureAnalysisController.ashx?OpType=GetWoStatisticData";

    @Autowired
    private WebFetchService webFetchService;

    @Autowired
    private ObjectMapper objectMapper;

    public FetchOrderResult fetchOrder(String pageType, Long formId, String orderNo, String cookies) {
        if (formId == null) {
            throw new IllegalArgumentException("缺少 FormID");
        }
        String pageUrl = buildPageUrl(formId);
        String effectiveCookies = normalizeCookieInput(cookies);
        if (!hasCookie(effectiveCookies, "ASP.NET_SessionId") || !hasCookie(effectiveCookies, "token_ICORD_api")) {
            WebFetchResult bootstrap = bootstrapSession(pageUrl, effectiveCookies);
            assertHttpOk(bootstrap, "建立 Session");
            effectiveCookies = mergeCookies(effectiveCookies, bootstrap.getHeaders());
        }

        WebFetchRequest request = new WebFetchRequest();
        request.setUrl(DEFAULT_ORIGIN + API_PATH);
        request.setMethod("POST");
        request.setCookies(effectiveCookies);
        request.setBody("{\"FormID\":" + formId + ",\"prcsAlone\":true}");
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Content-Type", "application/x-www-form-urlencoded");
        headers.put("Accept", "application/json, text/plain, */*");
        headers.put("X-Requested-With", "XMLHttpRequest");
        headers.put("Origin", DEFAULT_ORIGIN);
        headers.put("Referer", pageUrl);
        request.setHeaders(headers);

        WebFetchResult result = webFetchService.fetch(request);
        assertHttpOk(result, "拉取统计数据");
        if (result.isTruncated()) {
            throw new IllegalStateException("接口响应过大已被代理截断");
        }
        if (!StringUtils.hasText(result.getBody())) {
            throw new IllegalStateException("接口返回空内容");
        }

        try {
            JsonNode root = objectMapper.readTree(result.getBody());
            if (!isSuccessPayload(root)) {
                throw new IllegalStateException(extractError(root));
            }
            FetchOrderResult out = new FetchOrderResult();
            out.setOrderNo(StringUtils.hasText(orderNo) ? orderNo : text(root.get("data").get("OrderNO")));
            out.setFormId(formId);
            out.setPageUrl(pageUrl);
            if ("webFetch2".equalsIgnoreCase(pageType)) {
                out.setRows(extractProcessSummaryRows(root));
            } else {
                out.setRows(extractPitTimeRows(root));
            }
            return out;
        } catch (IllegalStateException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("解析统计结果失败: " + e.getMessage(), e);
        }
    }

    private WebFetchResult bootstrapSession(String pageUrl, String cookies) {
        WebFetchRequest request = new WebFetchRequest();
        request.setUrl(pageUrl);
        request.setMethod("GET");
        request.setCookies(cookies);
        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("Referer", pageUrl);
        request.setHeaders(headers);
        return webFetchService.fetch(request);
    }

    private void assertHttpOk(WebFetchResult result, String label) {
        if (result == null || !result.isSuccess()) {
            throw new IllegalStateException(label + "失败: " + (result != null ? result.getErrorMessage() : "返回为空"));
        }
        if (result.getStatusCode() >= 400) {
            throw new IllegalStateException(label + "失败: HTTP " + result.getStatusCode());
        }
    }

    private boolean isSuccessPayload(JsonNode root) {
        if (root == null || root.isNull()) {
            return false;
        }
        if (root.path("status").asInt(-1) == 0) {
            return true;
        }
        if ("ok".equalsIgnoreCase(root.path("msg").asText())) {
            return true;
        }
        JsonNode flowList = readFlowList(root);
        return flowList != null && flowList.isArray() && flowList.size() > 0;
    }

    private String extractError(JsonNode root) {
        if (root == null || root.isNull()) {
            return "响应不是有效 JSON";
        }
        if (root.has("status") && root.path("status").asInt(0) != 0) {
            JsonNode statusInfo = root.get("statusInfo");
            return text(statusInfo) != null ? text(statusInfo) : ("接口 status=" + root.path("status").asInt());
        }
        if (StringUtils.hasText(root.path("msg").asText()) && !"ok".equalsIgnoreCase(root.path("msg").asText())) {
            return root.path("msg").asText();
        }
        return "接口失败";
    }

    private List<Map<String, Object>> extractPitTimeRows(JsonNode root) {
        List<Map<String, Object>> rows = new ArrayList<>();
        JsonNode flowList = readFlowList(root);
        if (flowList == null || !flowList.isArray()) {
            return rows;
        }
        for (JsonNode flow : flowList) {
            String process = firstText(flow, "IPQC", "label");
            String type = firstText(flow, "Type");
            JsonNode procs = flow.get("Procs");
            if (procs == null || !procs.isArray()) {
                continue;
            }
            for (JsonNode proc : procs) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("process", process);
                row.put("type", type);
                row.put("subProcess", firstText(proc, "ProcName"));
                row.put("pitTime", firstValue(proc, "PitTime"));
                row.put("outbound", firstValue(proc, "Outbound"));
                row.put("input", firstValue(proc, "Input"));
                row.put("finalOutPut", firstValue(proc, "FinalOutPut"));
                row.put("firstYield", firstValue(proc, "FirstYield"));
                row.put("finalYield", firstValue(proc, "FinalYield"));
                rows.add(row);
            }
        }
        return rows;
    }

    private List<Map<String, Object>> extractProcessSummaryRows(JsonNode root) {
        List<Map<String, Object>> rows = new ArrayList<>();
        JsonNode flowList = readFlowList(root);
        if (flowList == null || !flowList.isArray()) {
            return rows;
        }
        for (JsonNode flow : flowList) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("process", firstText(flow, "IPQC", "label", "Process"));
            row.put("type", firstText(flow, "Type"));
            row.put("input", firstValue(flow, "Input"));
            row.put("output", firstValue(flow, "OutPut", "Output", "FinalOutPut"));
            row.put("firstYield", firstValue(flow, "FirstYield", "FirstYid"));
            row.put("finalYield", firstValue(flow, "FinalYield"));
            row.put("online", firstValue(flow, "Online", "CHeckOut"));
            row.put("ipr", firstValue(flow, "InIPR", "IPR"));
            row.put("ngOffline", firstValue(flow, "Invalid", "NGOffline", "NgOffline"));
            row.put("excOutput", firstValue(flow, "ExcAdoptedOutPut", "ExcOutPut", "ExcOutput"));
            rows.add(row);
        }
        return rows;
    }

    private JsonNode readFlowList(JsonNode root) {
        JsonNode data = root.path("data");
        JsonNode list = data.get("prcsFlowDataLst");
        if (list == null || list.isNull()) {
            list = data.get("prcsFlowDataLstAlone");
        }
        return list;
    }

    private String buildPageUrl(Long formId) {
        return DEFAULT_ORIGIN + PAGE_PATH + "?FormID=" + formId;
    }

    private String normalizeCookieInput(String cookies) {
        return cookies == null ? "" : cookies.trim();
    }

    private boolean hasCookie(String cookies, String name) {
        if (!StringUtils.hasText(cookies) || !StringUtils.hasText(name)) {
            return false;
        }
        String[] parts = cookies.split(";");
        for (String part : parts) {
            String item = part.trim();
            int idx = item.indexOf('=');
            if (idx <= 0) {
                continue;
            }
            if (name.equals(item.substring(0, idx).trim())) {
                return true;
            }
        }
        return false;
    }

    private String mergeCookies(String baseCookies, Map<String, List<String>> headers) {
        Map<String, String> merged = new LinkedHashMap<>();
        if (StringUtils.hasText(baseCookies)) {
            String[] parts = baseCookies.split(";");
            for (String part : parts) {
                String item = part.trim();
                int idx = item.indexOf('=');
                if (idx <= 0) {
                    continue;
                }
                merged.put(item.substring(0, idx).trim(), item.substring(idx + 1).trim());
            }
        }
        if (headers != null) {
            for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
                if (entry.getKey() == null || !"set-cookie".equalsIgnoreCase(entry.getKey())) {
                    continue;
                }
                for (String value : entry.getValue()) {
                    if (!StringUtils.hasText(value)) {
                        continue;
                    }
                    String item = value.split(";", 2)[0].trim();
                    int idx = item.indexOf('=');
                    if (idx <= 0) {
                        continue;
                    }
                    merged.putIfAbsent(item.substring(0, idx).trim(), item.substring(idx + 1).trim());
                }
            }
        }
        List<String> out = new ArrayList<>();
        for (Map.Entry<String, String> entry : merged.entrySet()) {
            out.add(entry.getKey() + "=" + entry.getValue());
        }
        return String.join("; ", out);
    }

    private String firstText(JsonNode node, String... names) {
        Object value = firstValue(node, names);
        return value == null ? "" : String.valueOf(value);
    }

    private Object firstValue(JsonNode node, String... names) {
        if (node == null || node.isNull() || names == null) {
            return "";
        }
        for (String name : names) {
            JsonNode child = node.get(name);
            if (child != null && !child.isNull() && StringUtils.hasText(text(child))) {
                if (child.isNumber()) {
                    return child.numberValue();
                }
                return child.asText();
            }
        }
        Map<String, JsonNode> normalized = new LinkedHashMap<>();
        node.fieldNames().forEachRemaining((field) ->
                normalized.put(field.toLowerCase(Locale.ROOT).replaceAll("\\s+", ""), node.get(field)));
        for (String name : names) {
            JsonNode child = normalized.get(name.toLowerCase(Locale.ROOT).replaceAll("\\s+", ""));
            if (child != null && !child.isNull() && StringUtils.hasText(text(child))) {
                if (child.isNumber()) {
                    return child.numberValue();
                }
                return child.asText();
            }
        }
        return "";
    }

    private String text(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        String value = node.asText();
        return value != null ? value.trim() : null;
    }

    @Data
    public static class FetchOrderResult {
        private String orderNo;
        private Long formId;
        private String pageUrl;
        private List<Map<String, Object>> rows = new ArrayList<>();
    }
}
