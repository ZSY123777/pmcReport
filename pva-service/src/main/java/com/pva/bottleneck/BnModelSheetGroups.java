package com.pva.bottleneck;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * 投产计划 Sheet 名称相同的机种合并为一张分机种表；未填 Sheet 名称的机种各自一表。
 */
public final class BnModelSheetGroups {

    public static final class Group {
        /** 用于生成 Excel Sheet 名的基底（SheetTitle 或机种名）。 */
        public final String sheetBase;
        /** 本组机种，保持投产计划导出顺序。 */
        public final List<String> models;

        public Group(String sheetBase, List<String> models) {
            this.sheetBase = sheetBase == null ? "" : sheetBase;
            this.models = List.copyOf(models);
        }
    }

    private BnModelSheetGroups() {
    }

    public static List<Group> group(List<String> models, Function<String, String> sheetTitleForModel) {
        Map<String, List<String>> titled = new LinkedHashMap<>();
        List<Group> out = new ArrayList<>();
        if (models == null) {
            return out;
        }
        for (String model : models) {
            if (model == null || model.isEmpty()) {
                continue;
            }
            String title = sheetTitleForModel == null ? "" : str(sheetTitleForModel.apply(model));
            if (title.isEmpty()) {
                out.add(new Group(model, List.of(model)));
                continue;
            }
            titled.computeIfAbsent(title, k -> new ArrayList<>()).add(model);
        }
        for (Map.Entry<String, List<String>> e : titled.entrySet()) {
            out.add(new Group(e.getKey(), e.getValue()));
        }
        return out;
    }

    private static String str(String v) {
        return v == null ? "" : v.trim();
    }
}
