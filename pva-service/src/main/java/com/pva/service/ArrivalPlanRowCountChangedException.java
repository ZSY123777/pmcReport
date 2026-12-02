package com.pva.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 「采购不允许新增行」的硬失败异常。
 *
 * <p><b>为什么是异常而不是「跳过并提示」</b>：需求是「只要新增行、行数有变动，
 * 页面上直接报错」。如果只是跳过被拒绝的行、其它改动照常落盘，用户看到的是
 * 「保存成功但少了几行」，很容易以为系统漏了数据。这里直接抛出去，让整次
 * 保存<b>不落盘</b>，用户必须删掉自己加的行再来一次 —— 语义最明确。</p>
 *
 * <p>异常里带着结构化的明细（SHEET 名 + 料号），供控制器转成 JSON 给前端弹窗。</p>
 */
public class ArrivalPlanRowCountChangedException extends RuntimeException {

    /** 被拒绝的新增行明细：{@code {sheet, partNo, rowNo, message}}。 */
    private final List<Map<String, Object>> blockedInserts;

    public ArrivalPlanRowCountChangedException(List<Map<String, Object>> blockedInserts) {
        super(buildMessage(blockedInserts));
        this.blockedInserts = blockedInserts == null
                ? new ArrayList<Map<String, Object>>() : blockedInserts;
    }

    public List<Map<String, Object>> getBlockedInserts() {
        return blockedInserts;
    }

    /**
     * 单条「禁止插行」提示（采购侧统一口径）。
     *
     * @param sheet  工作表名
     * @param partNo 主料号 / 料号；可空
     */
    public static String formatBlockedInsertMessage(String sheet, String partNo) {
        String pn = partNo == null ? "" : partNo.trim();
        if (!pn.isEmpty()) {
            return "料号" + pn + " 禁止新增到料行，请联系管理员添加";
        }
        return "禁止新增到料行，请联系管理员添加";
    }

    /** 拼一句人能看懂的话：带 SHEET 名与主料号。 */
    private static String buildMessage(List<Map<String, Object>> list) {
        if (list == null || list.isEmpty()) {
            return "检测到新增到料行，请删掉后重新保存。新增行请联系管理员添加！";
        }
        StringBuilder sb = new StringBuilder();
        int n = Math.min(list.size(), 5);
        for (int i = 0; i < n; i++) {
            Map<String, Object> hit = list.get(i);
            if (i > 0) {
                sb.append("；");
            }
            Object msg = hit.get("message");
            if (msg != null && !String.valueOf(msg).isEmpty()) {
                sb.append(msg);
                continue;
            }
            sb.append(formatBlockedInsertMessage(
                    String.valueOf(hit.get("sheet")),
                    String.valueOf(hit.get("partNo"))));
        }
        if (list.size() > n) {
            sb.append("；…共 ").append(list.size()).append(" 处");
        }
        sb.append(" 本次保存已取消。");
        return sb.toString();
    }

    /** 转成给前端的结构，便于弹窗逐条展示。 */
    public Map<String, Object> toPayload() {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("code", "ARRIVAL_PLAN_ROW_COUNT_CHANGED");
        out.put("message", getMessage());
        out.put("blockedInserts", blockedInserts);
        return out;
    }
}