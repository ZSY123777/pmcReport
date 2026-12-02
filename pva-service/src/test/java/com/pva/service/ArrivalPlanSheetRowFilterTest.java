package com.pva.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 核心需求验证：**每个 Sheet 都可见，但采购只能看到「采购列 = 本人」的行**。
 */
class ArrivalPlanSheetRowFilterTest {

    private static final String CACHE_DIR = "data/arrival-plan-archive";

    /** 动态找最新的那份存档（文件名会随重新上传变化，不能硬编码）。 */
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
        System.out.println("[验证] 用文件：" + newest.getFileName());
        return Files.readAllBytes(newest);
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> cells(Map<String, Object> sheet) {
        return (List<Map<String, Object>>) sheet.get("celldata");
    }

    @Test
    void filteredByOwner_onlySeeOwnRows() throws Exception {
        byte[] data = realFile();
        String sheetName = "RD瓶颈（汇总)";

        Map<String, Object> all = ArrivalPlanSheetJsonBuilder.build(data, sheetName, 0, null, true);
        int allRows = distinctRows(cells(all));
        assertTrue(allRows > 100, "管理员应看到很多行，实际 " + allRows);

        String owner = pickOwner(data, sheetName);
        assumeTrue(owner != null && !owner.isEmpty(), "没找到采购名，跳过");
        System.out.println("[验证] 用采购名：「" + owner + "」");

        Map<String, Object> mine = ArrivalPlanSheetJsonBuilder.build(data, sheetName, 0, owner, false);
        int mineRows = distinctRows(cells(mine));
        System.out.println("[验证] 全部行=" + allRows + "  该采购可见行=" + mineRows);

        assertTrue(mineRows > 0, "采购应该至少能看到自己的行");
        assertTrue(mineRows < allRows, "采购可见行必须少于全部行");

        boolean hasHeader = cells(mine).stream().anyMatch(c -> {
            Object v = c.get("v");
            return v instanceof Map && String.valueOf(((Map<?, ?>) v).get("v")).contains("采购");
        });
        assertTrue(hasHeader, "过滤后表头「采购」必须仍然存在");

        assertEquals(owner, mine.get("filteredBy"));
        assertEquals(mineRows, ((Number) mine.get("keptRows")).intValue());
    }

    @Test
    void filteredByOwner_doesNotLeakOtherOwners() throws Exception {
        byte[] data = realFile();
        String sheetName = "RD瓶颈（汇总)";
        String owner = pickOwner(data, sheetName);
        assumeTrue(owner != null && !owner.isEmpty(), "没找到采购名，跳过");

        Map<String, Object> all = ArrivalPlanSheetJsonBuilder.build(data, sheetName, 0, null, true);
        Map<String, Object> mine = ArrivalPlanSheetJsonBuilder.build(data, sheetName, 0, owner, false);

        Set<String> allOwners = collectChineseNames(all);
        Set<String> myOwners = collectChineseNames(mine);

        assertFalse(myOwners.isEmpty(), "过滤结果里应能看到自己的采购名");
        for (String other : allOwners) {
            if (other.equalsIgnoreCase(owner)) {
                continue;
            }
            assertFalse(myOwners.contains(other),
                    "「" + other + "」不应该出现在「" + owner + "」的视图里");
        }
    }

    @Test
    void filtered_mergesStayInBounds() throws Exception {
        byte[] data = realFile();
        String sheetName = "RD瓶颈（汇总)";
        String owner = pickOwner(data, sheetName);
        assumeTrue(owner != null && !owner.isEmpty(), "跳过");

        Map<String, Object> mine = ArrivalPlanSheetJsonBuilder.build(data, sheetName, 0, owner, false);
        @SuppressWarnings("unchecked")
        Map<String, Object> config = (Map<String, Object>) mine.get("config");
        @SuppressWarnings("unchecked")
        Map<String, Object> merges = (Map<String, Object>) config.get("merge");

        int maxRow = 0;
        for (Object v : cells(mine)) {
            maxRow = Math.max(maxRow, ((Number) ((Map<?, ?>) v).get("r")).intValue());
        }

        for (Map.Entry<String, Object> e : merges.entrySet()) {
            assertTrue(e.getKey().matches("\\d+_\\d+"), "merge 键应为 r_c：" + e.getKey());
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) e.getValue();
            int r = ((Number) m.get("r")).intValue();
            int rs = ((Number) m.get("rs")).intValue();
            int cs = ((Number) m.get("cs")).intValue();
            assertTrue(r >= 0 && rs >= 1 && cs >= 1, "merge 数值非法：" + e.getKey());
            assertTrue(r <= maxRow + 50, "merge 超出数据范围：" + e.getKey());
        }
    }

    // ── 工具 ──────────────────────────────────────────

    private static int distinctRows(List<Map<String, Object>> cells) {
        Set<Integer> rows = new HashSet<Integer>();
        for (Map<String, Object> c : cells) {
            rows.add(((Number) c.get("r")).intValue());
        }
        return rows.size();
    }

    /** 挑一个真实采购名（2~4 个中文字符，排除 B12/C34 这种编码）。 */
    private static String pickOwner(byte[] data, String sheetName) throws Exception {
        Map<String, Object> all = ArrivalPlanSheetJsonBuilder.build(data, sheetName, 0, null, true);
        for (String o : collectChineseNames(all)) {
            if (o.length() >= 2 && o.length() <= 4 && !o.matches("^[A-Z]\\d+$")) {
                return o;
            }
        }
        return null;
    }

    /** 收集所有「2~4 个中文字符」的短串（采购名特征）。 */
    private static Set<String> collectChineseNames(Map<String, Object> sheet) {
        Set<String> out = new HashSet<String>();
        for (Map<String, Object> c : cells(sheet)) {
            Object v = c.get("v");
            if (!(v instanceof Map)) {
                continue;
            }
            Object text = ((Map<?, ?>) v).get("v");
            if (text == null) {
                continue;
            }
            String s = String.valueOf(text).trim();
            if (s.matches("[\\u4e00-\\u9fa5]{2,4}")) {
                out.add(s);
            }
        }
        return out;
    }
}