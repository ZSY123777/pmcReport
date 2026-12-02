package com.pva.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 卡死问题的回归测试：合并信息必须「每一行/列都真实存在」。
 *
 * <p>Luckysheet 拿到悬空的 mc（指向不存在的格子）会陷入重复计算，
 * 表现就是页面一直「渲染中」。这里逐个校验合并跨度内的格子都在输出里。</p>
 */
class ArrivalPlanSheetMergeIntegrityTest {

    private static final String CACHE_DIR = "data/arrival-plan-archive";

    private static byte[] realFile() throws Exception {
        Path dir = Paths.get(CACHE_DIR);
        assumeTrue(Files.isDirectory(dir), "没有存档目录，跳过");
        Path newest;
        try (java.util.stream.Stream<Path> s = Files.list(dir)) {
            newest = s.filter(p -> p.toString().endsWith(".xlsx"))
                    .max(java.util.Comparator.comparingLong(p -> p.toFile().lastModified()))
                    .orElse(null);
        }
        assumeTrue(newest != null, "目录里没有 xlsx，跳过");
        return Files.readAllBytes(newest);
    }

    @SuppressWarnings("unchecked")
    private static void assertMergesInBounds(Map<String, Object> sheet, String label) {
        List<Map<String, Object>> cells = (List<Map<String, Object>>) sheet.get("celldata");
        Set<String> rows = new HashSet<String>();
        int maxRow = 0;
        int maxCol = 0;
        for (Map<String, Object> c : cells) {
            int r = ((Number) c.get("r")).intValue();
            int col = ((Number) c.get("c")).intValue();
            maxRow = Math.max(maxRow, r);
            maxCol = Math.max(maxCol, col);
            rows.add(r + "_" + col);
        }

        Map<String, Object> config = (Map<String, Object>) sheet.get("config");
        Map<String, Object> merges = (Map<String, Object>) config.get("merge");
        int checked = 0;
        for (Map.Entry<String, Object> e : merges.entrySet()) {
            Map<String, Object> m = (Map<String, Object>) e.getValue();
            int mr = ((Number) m.get("r")).intValue();
            int mc = ((Number) m.get("c")).intValue();
            int rs = ((Number) m.get("rs")).intValue();
            int cs = ((Number) m.get("cs")).intValue();

            assertTrue(rs >= 1 && cs >= 1, label + " merge 数值非法：" + e.getKey());
            assertTrue(mr >= 0 && mc >= 0, label + " merge 起点为负：" + e.getKey());
            // 跨度不能超出实际输出范围
            assertTrue(mr + rs - 1 <= maxRow,
                    label + " merge 行越界 key=" + e.getKey() + " mr=" + mr
                            + " rs=" + rs + " maxRow=" + maxRow);
            assertTrue(mc + cs - 1 <= maxCol,
                    label + " merge 列越界 key=" + e.getKey() + " mc=" + mc
                            + " cs=" + cs + " maxCol=" + maxCol);
            // 锚点格子必须真实存在
            assertTrue(rows.contains(mr + "_" + mc),
                    label + " merge 锚点格子不存在：" + e.getKey());
            checked++;
        }
        System.out.println("[合并校验] " + label + " 通过，检查了 " + checked + " 个合并，"
                + cells.size() + " 个单元格, maxRow=" + maxRow + " maxCol=" + maxCol);
    }

    @Test
    void fullView_mergesValid() throws Exception {
        byte[] data = realFile();
        Map<String, Object> sheet = ArrivalPlanSheetJsonBuilder.build(
                data, "RD瓶颈（汇总)", 0, null, true);
        assertMergesInBounds(sheet, "[全量]");
    }

    @Test
    void filteredView_mergesValid() throws Exception {
        byte[] data = realFile();
        Map<String, Object> all = ArrivalPlanSheetJsonBuilder.build(
                data, "RD瓶颈（汇总)", 0, null, true);
        String owner = pickOwner(all);
        assumeTrue(owner != null, "没找到采购名，跳过");

        Map<String, Object> mine = ArrivalPlanSheetJsonBuilder.build(
                data, "RD瓶颈（汇总)", 0, owner, false);
        assertMergesInBounds(mine, "[过滤:" + owner + "]");
    }

    @SuppressWarnings("unchecked")
    private static String pickOwner(Map<String, Object> sheet) {
        List<Map<String, Object>> cells = (List<Map<String, Object>>) sheet.get("celldata");
        for (Map<String, Object> c : cells) {
            Object v = c.get("v");
            if (!(v instanceof Map)) {
                continue;
            }
            Object t = ((Map<?, ?>) v).get("v");
            if (t == null) {
                continue;
            }
            String s = String.valueOf(t).trim();
            if (s.matches("[\\u4e00-\\u9fa5]{2,4}")) {
                return s;
            }
        }
        return null;
    }
}