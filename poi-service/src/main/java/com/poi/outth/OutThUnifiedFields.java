package com.poi.outth;

import com.poi.entity.OutThDetail;
import com.poi.entity.OutThTodo;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** OutTH 列表/待办统一业务字段读写 */
public final class OutThUnifiedFields {
    private OutThUnifiedFields() {}

    public static final List<String> URGENCY_OPTIONS = List.of("高", "中", "一般");
    public static final Set<String> CUSTOMS_OPTIONS = Set.of("有", "无");

    /** 必填业务字段（prop → 中文名）——扁平行 / 旧填写弹窗 */
    public static final String[][] REQUIRED_FIELDS = {
            {"warehouseLocation", "仓位"},
            {"actualSuzhouDate", "出苏州日期"},
            {"project", "项目"},
            {"projectNo", "项目号"},
            {"poSample", "PO&样品"},
            {"model", "料号"},
            {"version", "版本"},
            {"quantityPc", "数量（PC）"}
    };

    /** 单据明细行必填（出苏州日期在单头，不在行上；产品组等改扩展录入） */
    public static final String[][] REQUIRED_LINE_FIELDS = {
            {"project", "项目"},
            {"projectNo", "项目号"},
            {"poSample", "PO&样品"},
            {"model", "料号"},
            {"version", "版本"},
            {"quantityPc", "数量（PC）"}
    };

    public static final String[] CSV_HEADERS = {
            "状态", "紧急程度", "出苏州日期", "到泰国厂区日期", "运单号", "OA号", "结案流程同步通知MC", "报关资料", "项目", "项目号", "产品组",
            "PO&样品", "料号", "版本", "描述", "箱数", "数量（PC）",
            "接收人", "PMC", "外发人员", "备注", "类型", "季度", "创建人"
    };

    public static String s(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }

    public static String normalizeUrgency(Object raw) {
        String v = s(raw);
        if (v.isEmpty()) return "";
        if (URGENCY_OPTIONS.contains(v)) return v;
        if (v.contains("高") || "紧急".equals(v) || "加急".equals(v)) return "高";
        if (v.contains("中")) return "中";
        if (v.contains("一般") || "普通".equals(v) || "不急".equals(v) || "低".equals(v)) return "一般";
        return "";
    }

    public static String normalizeCustoms(Object raw) {
        String v = s(raw);
        if (v.isEmpty()) return "无";
        if (CUSTOMS_OPTIONS.contains(v)) return v;
        if (v.contains("有")) return "有";
        if (v.contains("无")) return "无";
        return "无";
    }

    /**
     * 料号规范化：去空白、转大写。
     * 支持「287-0134（东辉）」一类格式，匹配时再取核心料号。
     */
    public static String normalizeModelKey(String model) {
        String v = s(model).toUpperCase(java.util.Locale.ROOT).replace('　', ' ');
        return v.replaceAll("\\s+", " ").trim();
    }

    /**
     * 核心料号：去掉全角/半角括号及其中内容（如「287-0134（东辉）」→「287-0134」）。
     */
    public static String coreModelKey(String model) {
        String v = normalizeModelKey(model);
        if (v.isEmpty()) return "";
        int idxFull = v.indexOf('（');
        int idxHalf = v.indexOf('(');
        int idx = -1;
        if (idxFull >= 0 && idxHalf >= 0) idx = Math.min(idxFull, idxHalf);
        else if (idxFull >= 0) idx = idxFull;
        else if (idxHalf >= 0) idx = idxHalf;
        if (idx >= 0) v = v.substring(0, idx).trim();
        return v;
    }

    /** 把清单料号写入匹配集合：同时收录完整键与核心键，便于模糊匹配 */
    public static void addCustomsMatchKeys(java.util.Set<String> set, String model) {
        if (set == null) return;
        String full = normalizeModelKey(model);
        if (!full.isEmpty()) set.add(full);
        String core = coreModelKey(model);
        if (!core.isEmpty()) set.add(core);
    }

    /** 台账料号是否命中报关清单（精确或去掉括号后缀后的核心料号） */
    public static boolean matchesCustomsModel(String materialModel, java.util.Set<String> customsKeys) {
        if (customsKeys == null || customsKeys.isEmpty()) return false;
        String full = normalizeModelKey(materialModel);
        if (full.isEmpty()) return false;
        if (customsKeys.contains(full)) return true;
        String core = coreModelKey(materialModel);
        return !core.isEmpty() && customsKeys.contains(core);
    }

    public static String firstNonEmpty(String... values) {
        if (values == null) return "";
        for (String v : values) {
            String t = s(v);
            if (!t.isEmpty()) return t;
        }
        return "";
    }

    public static void validateRequired(Map<String, Object> row) {
        validateRequiredPairs(row, REQUIRED_FIELDS);
        validatePoSample(row == null ? null : row.get("poSample"));
    }

    public static void validateLineRequired(Map<String, Object> row) {
        validateRequiredPairs(row, REQUIRED_LINE_FIELDS);
        validatePoSample(row == null ? null : row.get("poSample"));
    }

    /** 大小写 po 规范成 PO，其余原样（校验只接受 PO / 样品） */
    public static String normalizePoSample(Object raw) {
        String t = s(raw);
        if (t.isEmpty()) return "";
        if ("po".equalsIgnoreCase(t)) return "PO";
        return t;
    }

    /** PO&样品：必填；只能是「PO」或「样品」 */
    public static void validatePoSample(Object raw) {
        String t = normalizePoSample(raw);
        if (t.isEmpty()) {
            throw new IllegalArgumentException("请填写必填项：「PO&样品」");
        }
        if ("PO".equals(t) || "样品".equals(t)) return;
        throw new IllegalArgumentException("「PO&样品」只能填「PO」或「样品」");
    }

    private static void validateRequiredPairs(Map<String, Object> row, String[][] pairs) {
        if (row == null) {
            throw new IllegalArgumentException("请填写业务数据");
        }
        for (String[] pair : pairs) {
            String val = s(row.get(pair[0]));
            // 数量：兼容旧字段 quantity
            if (val.isEmpty() && "quantityPc".equals(pair[0])) {
                val = s(row.get("quantity"));
            }
            if (val.isEmpty()) {
                throw new IllegalArgumentException("请填写必填项：「" + pair[1] + "」");
            }
        }
    }

    public static Map<String, Object> toRowMap(OutThDetail row, String status) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", row.getId());
        m.put("status", status);
        m.put("createdBy", s(row.getCreatedBy()));
        String suzhou = firstNonEmpty(row.getActualSuzhouDate(), row.getOutSendTime());
        String arrive = firstNonEmpty(row.getArriveThailandDate(), row.getDemandArriveTime());
        putBusiness(m, suzhou, arrive,
                row.getWaybillNo(), row.getOaNo(), row.getMcSyncNotice(),
                row.getCustomsInfo(), row.getProject(), row.getProjectNo(), row.getProductGroup(),
                row.getPoSample(), row.getModel(), row.getVersion(), row.getDescription(),
                row.getBoxCount(),
                firstNonEmpty(row.getQuantityPc(), row.getQuantity()),
                row.getReceiver(), row.getPmc(), row.getOutsourceStaff(),
                row.getRemark(), row.getTypeName(), row.getQuarter(),
                row.getUrgencyLevel());
        m.put("factoryCode", s(row.getFactoryArea()));
        m.put("warehouseLocation", s(row.getWarehouseType()));
        return m;
    }

    public static Map<String, Object> toRowMap(OutThTodo row, String status) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", row.getId());
        m.put("status", status);
        m.put("createdBy", s(row.getCreatedBy()));
        m.put("sourceDetailId", row.getSourceDetailId());
        putBusiness(m, s(row.getActualSuzhouDate()), s(row.getArriveThailandDate()),
                "", "", "",
                row.getCustomsInfo(), row.getProject(), row.getProjectNo(), row.getProductGroup(),
                row.getPoSample(), row.getModel(), row.getVersion(),
                firstNonEmpty(row.getDescription(), row.getDemandType()),
                row.getBoxCount(), row.getQuantityPc(),
                row.getReceiver(), row.getPmc(), row.getOutsourceStaff(),
                row.getRemark(), row.getTypeName(), row.getQuarter(),
                firstNonEmpty(row.getUrgencyLevel(), row.getUrgentFlag()));
        return m;
    }

    private static void putBusiness(Map<String, Object> m,
                                    String suzhou, String arrive,
                                    String waybillNo, String oaNo, String mcSyncNotice,
                                    String customs, String project, String projectNo, String productGroup,
                                    String poSample, String model, String version, String description,
                                    String boxCount, String quantityPc,
                                    String receiver, String pmc, String outsourceStaff,
                                    String remark, String typeName, String quarter,
                                    String urgencyLevel) {
        m.put("urgencyLevel", normalizeUrgency(urgencyLevel));
        m.put("actualSuzhouDate", s(suzhou));
        m.put("arriveThailandDate", s(arrive));
        m.put("waybillNo", s(waybillNo));
        m.put("oaNo", s(oaNo));
        m.put("mcSyncNotice", s(mcSyncNotice));
        m.put("customsInfo", normalizeCustoms(customs));
        m.put("project", s(project));
        m.put("projectNo", s(projectNo));
        m.put("productGroup", s(productGroup));
        m.put("poSample", s(poSample));
        m.put("model", s(model));
        m.put("version", s(version));
        m.put("description", s(description));
        m.put("boxCount", s(boxCount));
        m.put("quantityPc", s(quantityPc));
        m.put("receiver", s(receiver));
        m.put("pmc", s(pmc));
        m.put("outsourceStaff", s(outsourceStaff));
        m.put("remark", s(remark));
        m.put("typeName", s(typeName));
        m.put("quarter", s(quarter));
    }

    public static String[] toCsvCells(Map<String, Object> row) {
        return new String[]{
                s(row.get("status")), s(row.get("urgencyLevel")),
                s(row.get("actualSuzhouDate")), s(row.get("arriveThailandDate")),
                s(row.get("waybillNo")), s(row.get("oaNo")), s(row.get("mcSyncNotice")),
                s(row.get("customsInfo")), s(row.get("project")), s(row.get("projectNo")), s(row.get("productGroup")),
                s(row.get("poSample")), s(row.get("model")), s(row.get("version")), s(row.get("description")),
                s(row.get("boxCount")), s(row.get("quantityPc")),
                s(row.get("receiver")), s(row.get("pmc")), s(row.get("outsourceStaff")),
                s(row.get("remark")), s(row.get("typeName")), s(row.get("quarter")), s(row.get("createdBy"))
        };
    }

    public static void applyToDetail(OutThDetail e, Map<String, Object> row) {
        String suzhou = firstNonEmpty(s(row.get("actualSuzhouDate")), s(row.get("outSendTime")));
        String arrive = firstNonEmpty(s(row.get("arriveThailandDate")), s(row.get("demandArriveTime")));
        e.setActualSuzhouDate(suzhou);
        e.setOutSendTime(suzhou);
        e.setArriveThailandDate(arrive);
        e.setDemandArriveTime(arrive);
        e.setCustomsInfo(normalizeCustoms(row.get("customsInfo")));
        e.setProject(s(row.get("project")));
        e.setProjectNo(s(row.get("projectNo")));
        e.setPoSample(s(row.get("poSample")));
        e.setModel(s(row.get("model")));
        e.setVersion(s(row.get("version")));
        e.setDescription(s(row.get("description")));
        String qtyPc = firstNonEmpty(s(row.get("quantityPc")), s(row.get("quantity")));
        e.setQuantityPc(qtyPc);
        e.setQuantity(qtyPc);
        e.setPmc(s(row.get("pmc")));
        e.setRemark(s(row.get("remark")));
        e.setUrgencyLevel(normalizeUrgency(row.get("urgencyLevel")));
        // 扩展录入字段：未带键不覆盖
        if (row.containsKey("waybillNo")) e.setWaybillNo(s(row.get("waybillNo")));
        if (row.containsKey("oaNo")) e.setOaNo(s(row.get("oaNo")));
        if (row.containsKey("mcSyncNotice")) e.setMcSyncNotice(s(row.get("mcSyncNotice")));
        if (row.containsKey("productGroup")) e.setProductGroup(s(row.get("productGroup")));
        if (row.containsKey("boxCount")) e.setBoxCount(s(row.get("boxCount")));
        if (row.containsKey("receiver")) e.setReceiver(s(row.get("receiver")));
        if (row.containsKey("outsourceStaff")) e.setOutsourceStaff(s(row.get("outsourceStaff")));
        if (row.containsKey("typeName")) e.setTypeName(s(row.get("typeName")));
        if (row.containsKey("quarter")) e.setQuarter(s(row.get("quarter")));
        String factory = firstNonEmpty(s(row.get("factoryCode")), "1000");
        String sap = firstNonEmpty(s(row.get("warehouseLocation")), s(row.get("sapLocation")));
        if (!sap.isEmpty() || row.containsKey("warehouseLocation") || row.containsKey("factoryCode")) {
            e.setFactoryArea(factory);
            e.setWarehouseType(sap);
        }
    }

    public static void applyToTodo(OutThTodo e, Map<String, Object> row) {
        e.setActualSuzhouDate(s(row.get("actualSuzhouDate")));
        e.setArriveThailandDate(s(row.get("arriveThailandDate")));
        e.setCustomsInfo(normalizeCustoms(row.get("customsInfo")));
        e.setProject(s(row.get("project")));
        e.setProjectNo(s(row.get("projectNo")));
        e.setPoSample(s(row.get("poSample")));
        e.setModel(s(row.get("model")));
        e.setVersion(s(row.get("version")));
        e.setDescription(s(row.get("description")));
        e.setDemandType(s(row.get("description")));
        e.setQuantityPc(s(row.get("quantityPc")));
        e.setPmc(s(row.get("pmc")));
        e.setRemark(s(row.get("remark")));
        if (row.containsKey("productGroup")) e.setProductGroup(s(row.get("productGroup")));
        if (row.containsKey("boxCount")) e.setBoxCount(s(row.get("boxCount")));
        if (row.containsKey("receiver")) e.setReceiver(s(row.get("receiver")));
        if (row.containsKey("outsourceStaff")) e.setOutsourceStaff(s(row.get("outsourceStaff")));
        if (row.containsKey("typeName")) e.setTypeName(s(row.get("typeName")));
        if (row.containsKey("quarter")) e.setQuarter(s(row.get("quarter")));
        String urgency = normalizeUrgency(firstNonEmpty(s(row.get("urgencyLevel")), s(row.get("urgentFlag"))));
        e.setUrgencyLevel(urgency);
        e.setUrgentFlag(urgency);
    }

    public static void copyDetailToTodo(OutThDetail detail, OutThTodo e) {
        String suzhou = firstNonEmpty(detail.getActualSuzhouDate(), detail.getOutSendTime());
        String arrive = firstNonEmpty(detail.getArriveThailandDate(), detail.getDemandArriveTime());
        e.setActualSuzhouDate(suzhou);
        e.setArriveThailandDate(arrive);
        e.setCustomsInfo(normalizeCustoms(detail.getCustomsInfo()));
        e.setProject(s(detail.getProject()));
        e.setProjectNo(s(detail.getProjectNo()));
        e.setProductGroup(s(detail.getProductGroup()));
        e.setPoSample(s(detail.getPoSample()));
        e.setModel(s(detail.getModel()));
        e.setVersion(s(detail.getVersion()));
        e.setDescription(s(detail.getDescription()));
        e.setDemandType(s(detail.getDescription()));
        e.setBoxCount(s(detail.getBoxCount()));
        e.setQuantityPc(firstNonEmpty(detail.getQuantityPc(), detail.getQuantity()));
        e.setReceiver(s(detail.getReceiver()));
        e.setPmc(s(detail.getPmc()));
        e.setOutsourceStaff(s(detail.getOutsourceStaff()));
        e.setRemark(s(detail.getRemark()));
        e.setTypeName(s(detail.getTypeName()));
        e.setQuarter(s(detail.getQuarter()));
        String urgency = normalizeUrgency(detail.getUrgencyLevel());
        e.setUrgencyLevel(urgency);
        e.setUrgentFlag(urgency);
        e.setFactoryArea(s(detail.getFactoryArea()));
        e.setWarehouseType(s(detail.getWarehouseType()));
    }

    private static final java.time.format.DateTimeFormatter DT_FMT =
            java.time.format.DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm:ss");

    /** 统一日期时间：YYYY/MM/DD HH:mm:SS */
    public static String formatDateTime(java.time.LocalDateTime dt) {
        if (dt == null) return "";
        return dt.format(DT_FMT);
    }

    public static String formatDateTime(Object raw) {
        if (raw == null) return "";
        if (raw instanceof java.time.LocalDateTime) {
            return formatDateTime((java.time.LocalDateTime) raw);
        }
        if (raw instanceof java.sql.Timestamp) {
            return formatDateTime(((java.sql.Timestamp) raw).toLocalDateTime());
        }
        if (raw instanceof java.util.Date) {
            return formatDateTime(new java.sql.Timestamp(((java.util.Date) raw).getTime()).toLocalDateTime());
        }
        String text = String.valueOf(raw).trim();
        if (text.isEmpty()) return "";
        text = text.replace('T', ' ').replace('-', '/');
        // 去掉纳秒/毫秒
        int dot = text.indexOf('.');
        if (dot > 0) text = text.substring(0, dot);
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("^(\\d{4})/(\\d{1,2})/(\\d{1,2})(?:\\s+(\\d{1,2}):(\\d{1,2})(?::(\\d{1,2}))?)?")
                .matcher(text);
        if (!m.find()) return text;
        int y = Integer.parseInt(m.group(1));
        int mo = Integer.parseInt(m.group(2));
        int d = Integer.parseInt(m.group(3));
        int hh = m.group(4) == null ? 0 : Integer.parseInt(m.group(4));
        int mm = m.group(5) == null ? 0 : Integer.parseInt(m.group(5));
        int ss = m.group(6) == null ? 0 : Integer.parseInt(m.group(6));
        return String.format("%04d/%02d/%02d %02d:%02d:%02d", y, mo, d, hh, mm, ss);
    }
}
