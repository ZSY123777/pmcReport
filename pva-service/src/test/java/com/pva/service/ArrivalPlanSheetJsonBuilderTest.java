package com.pva.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 后端 JSON 构建器：用真实 8.8MB 存档验证「解析 → Luckysheet JSON」可用且够快。
 */
class ArrivalPlanSheetJsonBuilderTest {

    private static final String CACHE_DIR = "data/arrival-plan-archive";

    /** 动态找最新的那份存档（文件名随上传变化）。 */
    private static byte[] realFile() throws Exception {
        Path dir = Paths.get(CACHE_DIR);
        assumeTrue(Files.isDirectory(dir), "没有存档目录，跳过");
        Path newest = null;
        try (java.util.stream.Stream<Path> s = Files.list(dir)) {
            newest = s.filter(p -> p.toString().endsWith(".xlsx"))
                    .max(java.util.Comparator.comparingLong(p -> p.toFile().lastModified()))
                    .orElse(null);
        }
        assumeTrue(newest != null, "目录里没有 xlsx，跳过");
        return Files.readAllBytes(newest);
    }

    @Test
    void index_listsAllSheets() throws Exception {
        Map<String, Object> idx = ArrivalPlanSheetJsonBuilder.index(realFile());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> sheets = (List<Map<String, Object>>) idx.get("sheets");
        assertEquals(13, sheets.size());
        assertTrue(sheets.stream().anyMatch(s -> "RD瓶颈（汇总)".equals(s.get("name"))));
    }

    @Test
    void build_producesCellsWithStyleAndTiming() throws Exception {
        byte[] data = realFile();

        long t0 = System.currentTimeMillis();
        Map<String, Object> sheet = ArrivalPlanSheetJsonBuilder.build(data, "RD瓶颈（汇总)", 0);
        long elapsed = System.currentTimeMillis() - t0;

        @SuppressWarnings("unchecked")
        List<Map<String, Object>> cells = (List<Map<String, Object>>) sheet.get("celldata");
        assertFalse(cells.isEmpty(), "应该有单元格数据");

        // 表头必须在（第 8 行 / row index 7）
        boolean hasHeader = cells.stream().anyMatch(c -> {
            Object v = c.get("v");
            if (!(v instanceof Map)) {
                return false;
            }
            Object text = ((Map<?, ?>) v).get("v");
            return text != null && String.valueOf(text).contains("采购");
        });
        assertTrue(hasHeader, "应包含「采购」表头");

        // 至少有一个单元格带底色（到料计划有红/黄风险底色）
        boolean hasBg = cells.stream().anyMatch(c -> {
            Object v = c.get("v");
            return v instanceof Map && ((Map<?, ?>) v).get("bg") != null;
        });
        assertTrue(hasBg, "应保留单元格底色");

        Map<String, Object> config = (Map<String, Object>) sheet.get("config");
        assertTrue(config != null, "应输出 config（合并/列宽）");
        Object mergeObj = config.get("merge");
        // Luckysheet 要求 merge 是「r_c → {r,c,rs,cs}」的对象，不是数组。
        // 写成数组时首次渲染还能撑住，但一点筛选/排序就会整页白屏。
        assertTrue(mergeObj instanceof Map,
                "config.merge 必须是对象（Map），实际是 " +
                        (mergeObj == null ? "null" : mergeObj.getClass().getSimpleName()));
        @SuppressWarnings("unchecked")
        Map<String, Object> merges = (Map<String, Object>) mergeObj;
        assertFalse(merges.isEmpty(), "应保留合并单元格");
        // 每个合并项都必须是完整四元组
        for (Map.Entry<String, Object> e : merges.entrySet()) {
            assertTrue(e.getKey().matches("\\d+_\\d+"), "merge 的键应是 r_c：" + e.getKey());
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) e.getValue();
            assertTrue(m.get("r") != null && m.get("c") != null
                    && m.get("rs") != null && m.get("cs") != null,
                    "merge 项缺少 r/c/rs/cs：" + e.getKey());
            assertTrue(((Number) m.get("rs")).intValue() >= 1, "rs 应 >= 1");
            assertTrue(((Number) m.get("cs")).intValue() >= 1, "cs 应 >= 1");
        }

        // 合并锚点必须带 mc，筛选时 Luckysheet 靠它重算
        long anchors = cells.stream().filter(c -> {
            Object v = c.get("v");
            return v instanceof Map && ((Map<?, ?>) v).get("mc") != null;
        }).count();
        assertTrue(anchors > 0, "合并锚点单元格应带 mc 标记，实际 " + anchors + " 个");

        String json = ArrivalPlanSheetJsonBuilder.buildJson(data, "RD瓶颈（汇总)", 0);
        double mb = json.getBytes("UTF-8").length / 1024.0 / 1024.0;
        System.out.printf("[性能] 解析+序列化耗时 %d ms，JSON 大小 %.2f MB，单元格 %d 个%n",
                elapsed, mb, cells.size());

        // 首次解析允许慢（3~10 秒），但不应该到「卡死」级别
        assertTrue(elapsed < 30000, "首次解析不应超过 30 秒，实际 " + elapsed + "ms");
        assertTrue(mb < 30, "JSON 不应超过 30MB，实际 " + mb + "MB");
    }

    @Test
    void build_respectsMaxRows() throws Exception {
        Map<String, Object> sheet = ArrivalPlanSheetJsonBuilder.build(realFile(), "RD瓶颈（汇总)", 50);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> cells = (List<Map<String, Object>>) sheet.get("celldata");
        for (Map<String, Object> c : cells) {
            assertTrue(((Number) c.get("r")).intValue() < 50, "不应导出第 50 行之后的数据");
        }
    }
}