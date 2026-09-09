package com.poi.bottleneck.integrate;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 解析前端勾选的机种列表。
 * <p>机种名常含英文逗号（如 {@code 6.4T NPO 4DR8 ILS Gen1, Sipho, 655}），
 * Spring {@code List<String>} 绑定会按逗号拆段，故前端应传 {@code selected_models_json} JSON 数组。
 */
public final class BottleneckSelectedModelsParam {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private BottleneckSelectedModelsParam() {
    }

    /**
     * @param selectedModelsJson JSON 字符串数组，优先
     * @param selectedModels     兼容旧参；若疑似被逗号拆段则丢弃，避免误过滤
     */
    public static List<String> resolve(String selectedModelsJson, List<String> selectedModels) {
        List<String> fromJson = parseJsonArray(selectedModelsJson);
        if (!fromJson.isEmpty()) {
            return fromJson;
        }
        if (selectedModels == null || selectedModels.isEmpty()) {
            return List.of();
        }
        // 单段且无逗号拆开痕迹：可用
        if (selectedModels.size() == 1) {
            String only = selectedModels.get(0);
            return only == null || only.isBlank() ? List.of() : List.of(only.trim());
        }
        // 多段：可能是真多选，也可能是「一个带逗号的机种」被 Spring 拆开。
        // 有 JSON 时已在上面返回；无 JSON 时保守原样返回（多选无逗号机种仍可用）。
        List<String> out = new ArrayList<>();
        for (String s : selectedModels) {
            if (s != null && !s.isBlank()) {
                out.add(s.trim());
            }
        }
        return out;
    }

    private static List<String> parseJsonArray(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            List<String> raw = MAPPER.readValue(json.trim(), new TypeReference<List<String>>() {
            });
            if (raw == null || raw.isEmpty()) {
                return List.of();
            }
            List<String> out = new ArrayList<>(raw.size());
            for (String s : raw) {
                if (s != null && !s.isBlank()) {
                    out.add(s.trim());
                }
            }
            return out;
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }
}
