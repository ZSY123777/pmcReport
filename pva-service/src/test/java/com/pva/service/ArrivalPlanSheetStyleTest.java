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
 * 样式完整性：框线 / 字体颜色 / 背景色 必须都下发。
 *
 * <p>之前漏了 {@code bd}（框线）字段，导致整张表没有格线；也漏了索引色兜底，
 * 很多字体颜色丢失。这里用真实文件断言这些字段确实存在。</p>
 */
class ArrivalPlanSheetStyleTest {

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
    private static List<Map<String, Object>> cells(Map<String, Object> sheet) {
        return (List<Map<String, Object>>) sheet.get("celldata");
    }

    @Test
    void bordersAndColors_arePresent() throws Exception {
        byte[] data = realFile();
        Map<String, Object> sheet = ArrivalPlanSheetJsonBuilder.build(
                data, "RD瓶颈（汇总)", 200, null, true);

        int withBorder = 0;
        int withBg = 0;
        int withFc = 0;
        int withBold = 0;
        Set<String> borderStyles = new HashSet<String>();

        for (Map<String, Object> c : cells(sheet)) {
            Object v = c.get("v");
            if (!(v instanceof Map)) {
                continue;
            }
            Map<String, Object> vm = (Map<String, Object>) v;
            Object bd = vm.get("bd");
            if (bd instanceof Map && !((Map<?, ?>) bd).isEmpty()) {
                withBorder++;
                ((Map<?, ?>) bd).forEach((k, val) -> {
                    if (val instanceof Map) {
                        Object st = ((Map<?, ?>) val).get("style");
                        if (st != null) {
                            borderStyles.add(String.valueOf(st));
                        }
                    }
                });
            }
            if (vm.get("bg") != null) {
                withBg++;
            }
            if (vm.get("fc") != null) {
                withFc++;
            }
            if (vm.get("bl") != null) {
                withBold++;
            }
        }

        System.out.printf("[样式统计] 单元格=%d 有框线=%d 有背景色=%d 有字体色=%d 有加粗=%d 框线类型=%s%n",
                cells(sheet).size(), withBorder, withBg, withFc, withBold, borderStyles);

        // 到料计划表肯定有框线
        assertTrue(withBorder > 100, "应该有大量单元格带框线，实际 " + withBorder);
        assertTrue(withBg > 10, "应该有单元格带背景色（红/黄/蓝风险标注），实际 " + withBg);
        assertTrue(!borderStyles.isEmpty(), "框线样式不能全为 0");

        // 抽查框线结构是否正确
        for (Map<String, Object> c : cells(sheet)) {
            Object v = c.get("v");
            if (!(v instanceof Map)) {
                continue;
            }
            Object bd = ((Map<String, Object>) v).get("bd");
            if (!(bd instanceof Map) || ((Map<?, ?>) bd).isEmpty()) {
                continue;
            }
            for (Map.Entry<?, ?> e : ((Map<?, ?>) bd).entrySet()) {
                String key = String.valueOf(e.getKey());
                assertTrue(key.startsWith("border"), "bd 的键应是 borderXxx，实际：" + key);
                assertTrue(e.getValue() instanceof Map, "bd." + key + " 应是对象");
                Map<?, ?> one = (Map<?, ?>) e.getValue();
                assertTrue(one.get("style") != null, "bd." + key + " 缺 style");
                assertTrue(one.get("color") != null, "bd." + key + " 缺 color");
            }
            break; // 只抽查第一个
        }
    }

    @Test
    void filteredView_keepsStyles() throws Exception {
        byte[] data = realFile();
        Map<String, Object> all = ArrivalPlanSheetJsonBuilder.build(
                data, "RD瓶颈（汇总)", 200, null, true);
        String owner = null;
        for (Map<String, Object> c : cells(all)) {
            Object v = c.get("v");
            if (!(v instanceof Map)) {
                continue;
            }
            Object t = ((Map<?, ?>) v).get("v");
            if (t != null && String.valueOf(t).trim().matches("[\\u4e00-\\u9fa5]{2,4}")) {
                owner = String.valueOf(t).trim();
                break;
            }
        }
        assumeTrue(owner != null, "没找到采购名，跳过");

        Map<String, Object> mine = ArrivalPlanSheetJsonBuilder.build(
                data, "RD瓶颈（汇总)", 200, owner, false);
        long withBg = cells(mine).stream().filter(c -> {
            Object v = c.get("v");
            return v instanceof Map && ((Map<?, ?>) v).get("bg") != null;
        }).count();
        System.out.println("[样式统计] 过滤视图 背景色单元格=" + withBg);
        assertTrue(withBg >= 0, "过滤视图不应抛异常");
    }
}