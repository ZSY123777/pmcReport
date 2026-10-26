package com.pva.proddemand;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 投产明细差异表：项目属性列（与 Excel 表头一致）。 */
public final class PpProdDetailDiffMeta {

    public static final class Field {
        private final String key;
        private final String label;
        private final boolean numeric;

        public Field(String key, String label, boolean numeric) {
            this.key = key;
            this.label = label;
            this.numeric = numeric;
        }

        public String key() {
            return key;
        }

        public String label() {
            return label;
        }

        public boolean numeric() {
            return numeric;
        }
    }

    /** 顺序与投产明细（填写）表头一致。 */
    public static final List<Field> FIELDS = List.of(
            new Field("PC", "PC", false),
            new Field("ProductFamily", "产品组", false),
            new Field("PM", "PM", false),
            new Field("ProjectName", "项目名称", false),
            new Field("ProjectCode", "项目代码", false),
            new Field("BatchQty", "厂区", true),
            new Field("LineType", "线别", false),
            new Field("ProcessStage", "制程", false),
            new Field("ProcessSub", "制程周期", false),
            new Field("PriorityLevel", "优先级", false),
            new Field("Item", "Item", false)
    );

    private PpProdDetailDiffMeta() {
    }

    public static List<Map<String, Object>> fieldMetaForApi() {
        List<Map<String, Object>> list = new ArrayList<>();
        for (Field f : FIELDS) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("key", f.key());
            m.put("label", f.label());
            m.put("numeric", f.numeric());
            list.add(m);
        }
        return list;
    }

    public static Map<String, Map<String, Object>> buildCells(Map<String, Object> cur, Map<String, Object> prev) {
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        for (Field f : FIELDS) {
            Object cv = cur == null ? null : cur.get(f.key());
            Object pv = prev == null ? null : prev.get(f.key());
            Map<String, Object> cell = new LinkedHashMap<>();
            cell.put("prev", format(pv, f));
            cell.put("cur", format(cv, f));
            if (f.numeric()) {
                BigDecimal c = dec(cv);
                BigDecimal p = dec(pv);
                BigDecimal d = (c == null ? BigDecimal.ZERO : c).subtract(p == null ? BigDecimal.ZERO : p);
                cell.put("diff", d.setScale(4, RoundingMode.HALF_UP));
                cell.put("changed", d.compareTo(BigDecimal.ZERO) != 0);
            } else {
                boolean changed = !str(cv).equals(str(pv));
                cell.put("diff", changed ? "变更" : "");
                cell.put("changed", changed);
            }
            out.put(f.key(), cell);
        }
        return out;
    }

    public static boolean anyChanged(Map<String, Map<String, Object>> metaCells) {
        for (Map<String, Object> c : metaCells.values()) {
            if (Boolean.TRUE.equals(c.get("changed"))) {
                return true;
            }
        }
        return false;
    }

    public static boolean anyChanged(Map<String, Object> cur, Map<String, Object> prev) {
        for (Field f : FIELDS) {
            if (fieldChanged(cur, prev, f)) {
                return true;
            }
        }
        return false;
    }

    /** 仅含发生变化的字段（供 API，减小 JSON）。 */
    public static Map<String, Map<String, Object>> buildChangedCells(Map<String, Object> cur,
                                                                     Map<String, Object> prev) {
        Map<String, Map<String, Object>> out = new LinkedHashMap<>();
        for (Field f : FIELDS) {
            if (!fieldChanged(cur, prev, f)) {
                continue;
            }
            Object cv = cur == null ? null : cur.get(f.key());
            Object pv = prev == null ? null : prev.get(f.key());
            Map<String, Object> cell = new LinkedHashMap<>();
            cell.put("prev", format(pv, f));
            cell.put("cur", format(cv, f));
            if (f.numeric()) {
                BigDecimal c = dec(cv);
                BigDecimal p = dec(pv);
                BigDecimal d = (c == null ? BigDecimal.ZERO : c).subtract(p == null ? BigDecimal.ZERO : p);
                cell.put("diff", d.setScale(4, RoundingMode.HALF_UP));
            } else {
                cell.put("diff", "变更");
            }
            cell.put("changed", true);
            out.put(f.key(), cell);
        }
        return out;
    }

    public static Map<String, Object> snapshot(Map<String, Object> row) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Field f : FIELDS) {
            out.put(f.key(), format(row == null ? null : row.get(f.key()), f));
        }
        return out;
    }

    private static boolean fieldChanged(Map<String, Object> cur, Map<String, Object> prev, Field f) {
        Object cv = cur == null ? null : cur.get(f.key());
        Object pv = prev == null ? null : prev.get(f.key());
        if (f.numeric()) {
            BigDecimal c = dec(cv);
            BigDecimal p = dec(pv);
            BigDecimal d = (c == null ? BigDecimal.ZERO : c).subtract(p == null ? BigDecimal.ZERO : p);
            return d.compareTo(BigDecimal.ZERO) != 0;
        }
        return !str(cv).equals(str(pv));
    }

    static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    /** 同一项目代码下，向下补齐合并单元格未展开的空字段（与 Excel 视觉一致）。 */
    public static void fillDownProjectMeta(List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        String blockKey = null;
        Map<String, Object> blockMeta = null;
        for (Map<String, Object> row : rows) {
            @SuppressWarnings("unchecked")
            Map<String, Object> meta = (Map<String, Object>) row.get("meta");
            if (meta == null) {
                continue;
            }
            String key = projectBlockKey(meta);
            if (!key.equals(blockKey)) {
                blockKey = key;
                blockMeta = copyMeta(meta);
            } else if (blockMeta != null) {
                for (Field f : FIELDS) {
                    if ("Item".equals(f.key()) || "PriorityLevel".equals(f.key()) || "ProcessSub".equals(f.key())) {
                        continue;
                    }
                    if (isEmptyMetaValue(meta.get(f.key()), f)) {
                        meta.put(f.key(), blockMeta.get(f.key()));
                    }
                }
            }
            if (blockMeta != null) {
                for (Field f : FIELDS) {
                    if (!"Item".equals(f.key()) && !"PriorityLevel".equals(f.key())
                            && !"ProcessSub".equals(f.key())) {
                        blockMeta.put(f.key(), meta.get(f.key()));
                    }
                }
            }
        }
    }

    static String projectBlockKey(Map<String, Object> meta) {
        String code = str(meta.get("ProjectCode"));
        if (!code.isEmpty()) {
            return "C|" + code;
        }
        return "N|" + str(meta.get("ProjectName")) + "|" + str(meta.get("PC"));
    }

    /** Excel 竖向合并：同一制程块（含厂区/线别/制程顺序等），不含 Item。 */
    static String excelMergeBlockKey(Map<String, Object> meta) {
        if (meta == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Field f : FIELDS) {
            if ("Item".equals(f.key())) {
                continue;
            }
            if (sb.length() > 0) {
                sb.append('\u0001');
            }
            sb.append(str(meta.get(f.key())));
        }
        return sb.toString();
    }

    private static Map<String, Object> copyMeta(Map<String, Object> meta) {
        Map<String, Object> copy = new LinkedHashMap<>();
        for (Field f : FIELDS) {
            copy.put(f.key(), meta.get(f.key()));
        }
        return copy;
    }

    private static boolean isEmptyMetaValue(Object v, Field f) {
        if (v == null) {
            return true;
        }
        if (f.numeric()) {
            if (v instanceof BigDecimal) {
                return ((BigDecimal) v).compareTo(BigDecimal.ZERO) == 0;
            }
            return str(v).isEmpty();
        }
        return str(v).isEmpty();
    }

    private static Object format(Object v, Field f) {
        if (v == null) {
            return f.numeric() ? BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP) : "";
        }
        if (f.numeric()) {
            BigDecimal d = dec(v);
            return d == null ? BigDecimal.ZERO.setScale(4, RoundingMode.HALF_UP) : d.setScale(4, RoundingMode.HALF_UP);
        }
        return str(v);
    }

    private static BigDecimal dec(Object o) {
        if (o == null) {
            return null;
        }
        if (o instanceof BigDecimal) {
            return (BigDecimal) o;
        }
        if (o instanceof Number) {
            return BigDecimal.valueOf(((Number) o).doubleValue());
        }
        try {
            return new BigDecimal(str(o));
        } catch (Exception e) {
            return null;
        }
    }
}
