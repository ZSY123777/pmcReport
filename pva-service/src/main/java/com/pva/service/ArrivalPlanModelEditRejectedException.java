package com.pva.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 「采购改动了非到料计划行」的硬失败异常。
 *
 * <p><b>为什么用异常整次取消</b>：用户改了不该改的行，如果只是跳过、其余照常落盘，
 * 他会看到「保存成功」但改动没生效，非常容易误判。这里直接抛出去，
 * 整次保存不落盘，并明确告诉他是哪一行、哪条规则。</p>
 *
 * <p>与 {@link ArrivalPlanRowCountChangedException} 的区别：那个是「新增行」，
 * 这个是「改了不允许改的行」。前端弹窗文案与处理分支不同，所以分开。</p>
 */
public class ArrivalPlanModelEditRejectedException extends RuntimeException {

    /** 被拒绝的改动明细：{@code {sheet, partNo, rowNo, message}}。 */
    private final List<Map<String, Object>> blockedModelEdits;

    public ArrivalPlanModelEditRejectedException(List<Map<String, Object>> blockedModelEdits) {
        super(buildMessage(blockedModelEdits));
        this.blockedModelEdits = blockedModelEdits == null
                ? new ArrayList<Map<String, Object>>() : blockedModelEdits;
    }

    public List<Map<String, Object>> getBlockedModelEdits() {
        return blockedModelEdits;
    }

    private static String buildMessage(List<Map<String, Object>> list) {
        if (list == null || list.isEmpty()) {
            return "只能修改「到料计划」行，本次保存已取消。";
        }
        StringBuilder sb = new StringBuilder();
        int n = Math.min(list.size(), 5);
        for (int i = 0; i < n; i++) {
            Map<String, Object> hit = list.get(i);
            if (i > 0) {
                sb.append("；");
            }
            Object msg = hit.get("message");
            sb.append(msg == null ? "" : String.valueOf(msg));
        }
        if (list.size() > n) {
            sb.append("；…共 ").append(list.size()).append(" 处");
        }
        sb.append(" 本次保存已取消，总表未改动。");
        return sb.toString();
    }

    /** 转成给前端的结构。 */
    public Map<String, Object> toPayload() {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("code", "ARRIVAL_PLAN_MODEL_EDIT_REJECTED");
        out.put("message", getMessage());
        out.put("blockedModelEdits", blockedModelEdits);
        return out;
    }
}
