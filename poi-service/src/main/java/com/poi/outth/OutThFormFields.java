package com.poi.outth;

import com.poi.entity.OutThForm;
import com.poi.entity.OutThFormLine;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** OutTH 单据头/明细字段读写 */
public final class OutThFormFields {
    private OutThFormFields() {}

    public static String s(Object v) {
        return OutThUnifiedFields.s(v);
    }

    public static Map<String, Object> toFormMap(OutThForm form, List<OutThFormLine> lines, boolean inTodo) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (form == null) return m;
        m.put("id", form.getId());
        m.put("formNo", s(form.getFormNo()));
        m.put("status", normalizeFormStatus(form.getStatus()));
        m.put("monthKey", s(form.getMonthKey()));
        // 表单展示日期不读表头，后续由首条物料 overlay
        m.put("actualSuzhouDate", "");
        m.put("arriveThailandDate", s(form.getArriveThailandDate()));
        m.put("remark", s(form.getRemark()));
        m.put("createdBy", s(form.getCreatedBy()));
        m.put("updatedBy", s(form.getUpdatedBy()));
        m.put("createdAt", OutThUnifiedFields.formatDateTime(form.getCreatedAt()));
        m.put("updatedAt", OutThUnifiedFields.formatDateTime(form.getUpdatedAt()));
        m.put("inTodo", inTodo);
        m.put("lineCount", lines == null ? 0 : lines.size());
        m.put("customsSummary", summarizeCustoms(lines));
        m.put("urgencyLevel", summarizeUrgency(lines));
        List<Map<String, Object>> lineMaps = new java.util.ArrayList<>();
        if (lines != null) {
            for (OutThFormLine line : lines) {
                lineMaps.add(toLineMap(line, form));
            }
        }
        m.put("lines", lineMaps);
        return m;
    }

    /** 按明细行报关资料汇总：全有 / 部分有 / 全无 */
    public static String summarizeCustoms(List<OutThFormLine> lines) {
        if (lines == null || lines.isEmpty()) return "全无";
        int has = 0;
        for (OutThFormLine line : lines) {
            if ("有".equals(OutThUnifiedFields.normalizeCustoms(line == null ? null : line.getCustomsInfo()))) {
                has++;
            }
        }
        if (has <= 0) return "全无";
        if (has >= lines.size()) return "全有";
        return "部分有";
    }

    /** 按明细行紧急程度取最高：高 > 中 > 一般 */
    public static String summarizeUrgency(List<OutThFormLine> lines) {
        if (lines == null || lines.isEmpty()) return "一般";
        int maxRank = 0;
        for (OutThFormLine line : lines) {
            String u = OutThUnifiedFields.normalizeUrgency(line == null ? null : line.getUrgencyLevel());
            if (u.isEmpty()) u = "一般";
            int rank = urgencyRank(u);
            if (rank > maxRank) maxRank = rank;
        }
        return urgencyFromRank(maxRank);
    }

    private static int urgencyRank(String urgency) {
        if ("高".equals(urgency)) return 2;
        if ("中".equals(urgency)) return 1;
        return 0;
    }

    private static String urgencyFromRank(int rank) {
        if (rank >= 2) return "高";
        if (rank >= 1) return "中";
        return "一般";
    }

    public static Map<String, Object> toLineMap(OutThFormLine line, OutThForm form) {
        Map<String, Object> m = new LinkedHashMap<>();
        if (line == null) return m;
        String status = form == null ? "待办" : normalizeFormStatus(form.getStatus());
        m.put("id", line.getId());
        m.put("formId", line.getFormId());
        m.put("lineNo", line.getLineNo());
        m.put("formNo", form == null ? "" : s(form.getFormNo()));
        m.put("status", status);
        m.put("monthKey", form == null ? "" : s(form.getMonthKey()));
        // 物料台账日期以后续 overlay 的 legacy detail 为准
        m.put("actualSuzhouDate", "");
        m.put("arriveThailandDate", "");
        m.put("remark", "");
        m.put("waybillNo", s(line.getWaybillNo()));
        m.put("oaNo", s(line.getOaNo()));
        m.put("mcSyncNotice", s(line.getMcSyncNotice()));
        m.put("project", s(line.getProject()));
        m.put("projectNo", s(line.getProjectNo()));
        m.put("productGroup", s(line.getProductGroup()));
        m.put("poSample", s(line.getPoSample()));
        m.put("model", s(line.getModel()));
        m.put("version", s(line.getVersion()));
        m.put("description", s(line.getDescription()));
        m.put("boxCount", s(line.getBoxCount()));
        m.put("quantityPc", s(line.getQuantityPc()));
        m.put("receiver", s(line.getReceiver()));
        m.put("pmc", s(line.getPmc()));
        m.put("outsourceStaff", s(line.getOutsourceStaff()));
        m.put("customsInfo", OutThUnifiedFields.normalizeCustoms(line.getCustomsInfo()));
        m.put("urgencyLevel", OutThUnifiedFields.normalizeUrgency(line.getUrgencyLevel()));
        m.put("typeName", s(line.getTypeName()));
        m.put("quarter", s(line.getQuarter()));
        m.put("createdBy", form == null ? "" : s(form.getCreatedBy()));
        m.put("legacyDetailId", line.getLegacyDetailId());
        return m;
    }

    public static Map<String, Object> toLedgerRow(OutThForm form, OutThFormLine line, boolean inTodo, Long todoId) {
        Map<String, Object> m = toLineMap(line, form);
        m.put("inTodo", inTodo);
        if (todoId != null) m.put("todoId", todoId);
        m.put("hasForm", true);
        m.put("formBound", "有表单");
        return m;
    }

    public static void applyHeader(OutThForm form, Map<String, Object> payload) {
        if (form == null || payload == null) return;
        if (payload.containsKey("arriveThailandDate")) form.setArriveThailandDate(s(payload.get("arriveThailandDate")));
        if (payload.containsKey("remark")) form.setRemark(s(payload.get("remark")));
        if (payload.containsKey("monthKey")) form.setMonthKey(s(payload.get("monthKey")));
    }

    public static void applyLine(OutThFormLine line, Map<String, Object> row) {
        if (line == null || row == null) return;
        OutThUnifiedFields.validateLineRequired(row);
        line.setProject(s(row.get("project")));
        line.setProjectNo(s(row.get("projectNo")));
        line.setPoSample(OutThUnifiedFields.normalizePoSample(row.get("poSample")));
        line.setModel(s(row.get("model")));
        line.setVersion(s(row.get("version")));
        line.setDescription(s(row.get("description")));
        line.setQuantityPc(OutThUnifiedFields.firstNonEmpty(s(row.get("quantityPc")), s(row.get("quantity"))));
        line.setPmc(s(row.get("pmc")));
        line.setCustomsInfo(OutThUnifiedFields.normalizeCustoms(row.get("customsInfo")));
        line.setUrgencyLevel(OutThUnifiedFields.normalizeUrgency(row.get("urgencyLevel")));
        // 扩展录入字段：payload 未带键时不覆盖（避免表单/物料编辑清空）
        if (row.containsKey("productGroup")) line.setProductGroup(s(row.get("productGroup")));
        if (row.containsKey("boxCount")) line.setBoxCount(s(row.get("boxCount")));
        if (row.containsKey("receiver")) line.setReceiver(s(row.get("receiver")));
        if (row.containsKey("outsourceStaff")) line.setOutsourceStaff(s(row.get("outsourceStaff")));
        if (row.containsKey("typeName")) line.setTypeName(s(row.get("typeName")));
        if (row.containsKey("quarter")) line.setQuarter(s(row.get("quarter")));
        if (row.containsKey("waybillNo")) line.setWaybillNo(s(row.get("waybillNo")));
        if (row.containsKey("oaNo")) line.setOaNo(s(row.get("oaNo")));
        if (row.containsKey("mcSyncNotice")) line.setMcSyncNotice(s(row.get("mcSyncNotice")));
    }

    /** 明细行必填通过后，校验版本须在 Vw_MtrBasicInfo.Rev 中 */
    public static void assertLineVersionInRevs(Map<String, Object> row, com.poi.mtrpart.MtrPartQueryService mtr) {
        if (row == null || mtr == null) return;
        mtr.assertVersionInRevs(s(row.get("model")), s(row.get("version")));
    }

    public static void applyCustomsFromRegistry(OutThFormLine line, Set<String> customsModels) {
        if (line == null) return;
        String info = OutThUnifiedFields.matchesCustomsModel(line.getModel(), customsModels) ? "有" : "无";
        line.setCustomsInfo(info);
    }

    public static String normalizeFormStatus(String status) {
        String v = s(status);
        if (v.isEmpty()) return "待办";
        if ("待处理".equals(v) || "待办".equals(v)) return "待办";
        if ("处理中".equals(v) || "报关反馈".equals(v) || "进行中".equals(v) || "已办".equals(v) || "已外发".equals(v)) return "已外发";
        if ("结案".equals(v) || "已完成".equals(v) || "已关闭".equals(v) || "结办".equals(v)) return "结案";
        return Set.of("待办", "已外发", "结案").contains(v) ? v : "待办";
    }
}
