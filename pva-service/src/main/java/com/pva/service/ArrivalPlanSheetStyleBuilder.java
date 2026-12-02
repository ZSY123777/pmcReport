package com.pva.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 飞书单元格样式无法批量读取时，按表格内容还原 RD瓶颈(汇总) 的常见配色（与在线表一致）。
 */
final class ArrivalPlanSheetStyleBuilder {

    static final int HDR = ArrivalPlanSheetService.HEADER_ROW;
    static final int COL_RISK = 12;

    private ArrivalPlanSheetStyleBuilder() {
    }

    static List<Map<String, Object>> build(
            List<List<Object>> rows,
            List<Integer> rowNos,
            int colCount) {
        List<Map<String, Object>> out = new ArrayList<>();

        for (int ci = 0; ci < colCount; ci++) {
            out.add(cellStyle(HDR, ci, "hdr"));
        }

        for (int i = 0; i < rows.size(); i++) {
            int row1 = rowNos.get(i);
            List<Object> line = rows.get(i);
            String rowStyle = rowStyleKey(rowKind(line));
            for (int ci = 0; ci < colCount; ci++) {
                String style = rowStyle;
                if (ci == COL_RISK) {
                    String risk = ArrivalPlanSheetService.cellAt(line, COL_RISK);
                    if (risk.contains("高风险") || risk.contains("预警")) {
                        style = "risk_high";
                    } else if (risk.contains("紧急") || risk.contains("停线")) {
                        style = "risk_emergency";
                    }
                }
                if (ci >= 20) {
                    String v = ArrivalPlanSheetService.cellAt(line, ci);
                    Double n = tryNum(v);
                    if (n != null && n < 0) {
                        style = "num_neg";
                    }
                }
                out.add(cellStyle(row1, ci, style));
            }
        }
        return out;
    }

    static Map<String, Object> styleCatalog() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("hdr", Map.of("bg", "#0070C0", "color", "#FFFFFF", "bold", true, "align", "center"));
        m.put("row_data", Map.of("bg", "#FFFFFF", "align", "left", "fontSize", 10));
        m.put("col_project", Map.of("bg", "#FFFFFF", "align", "center", "fontSize", 12));
        m.put("row_total_demand", Map.of("bg", "#EDEDED"));
        m.put("row_total_gap", Map.of("bg", "#FFFF99"));
        m.put("row_order_gap", Map.of("bg", "#C6E0B4"));
        m.put("risk_high", Map.of("bg", "#FFFF00", "color", "#C00000", "bold", true));
        m.put("risk_emergency", Map.of("bg", "#FF0000", "color", "#FFFFFF", "bold", true));
        m.put("num_neg", Map.of("bg", "#FFC7CE", "color", "#9C0006"));
        return m;
    }

    private static String rowStyleKey(String kind) {
        if ("total_gap".equals(kind)) {
            return "row_total_gap";
        }
        if ("order_gap".equals(kind)) {
            return "row_order_gap";
        }
        if ("total_demand".equals(kind)) {
            return "row_total_demand";
        }
        return "row_data";
    }

    private static String rowKind(List<Object> line) {
        if (line == null) {
            return "data";
        }
        int mi = ArrivalPlanSheetService.MODEL_COL_INDEX;
        if (mi < line.size() && ArrivalPlanSheetService.isArrivalPlanModel(
                ArrivalPlanSheetService.cellAt(line, mi))) {
            return "data";
        }
        int width = line.size();
        for (int c = 0; c < width; c++) {
            String t = ArrivalPlanSheetService.cellAt(line, c);
            if (t.contains("总缺口")) {
                return "total_gap";
            }
            if (t.contains("订单缺口")) {
                return "order_gap";
            }
        }
        String bType = ArrivalPlanSheetService.cellAt(line, ArrivalPlanSheetService.TYPE_COL_INDEX);
        if (!bType.isEmpty() && !bType.contains("总缺口") && !bType.contains("订单缺口")) {
            if (bType.contains("总需求") || bType.contains("净需求")) {
                return "total_demand";
            }
        }
        return "data";
    }

    private static Map<String, Object> cellStyle(int row1, int col0, String styleKey) {
        Map<String, Object> cell = new LinkedHashMap<>();
        cell.put("r", row1);
        cell.put("c", col0);
        cell.put("style", styleKey);
        return cell;
    }

    private static Double tryNum(String s) {
        String t = s.replace(",", "").trim();
        if (t.isEmpty()) {
            return null;
        }
        try {
            return Double.valueOf(t);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}