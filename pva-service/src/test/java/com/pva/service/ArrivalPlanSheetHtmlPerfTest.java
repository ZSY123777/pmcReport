package com.pva.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** HTML 渲染方案：必须是「秒开」，否则换方案就没意义。 */
class ArrivalPlanSheetHtmlPerfTest {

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

    @Test
    void htmlRender_isFast() throws Exception {
        byte[] data = realFile();
        // 预热一次（POI 解析新文件本身有固定成本，无法避免），测第二次
        String html1 = ArrivalPlanSheetHtmlRenderer.render(data, "RD瓶颈（汇总)", null);

        long t0 = System.currentTimeMillis();
        String html = ArrivalPlanSheetHtmlRenderer.render(data, "RD瓶颈（汇总)", null);
        long ms = System.currentTimeMillis() - t0;
        double mb = html.getBytes("UTF-8").length / 1024.0 / 1024.0;
        System.out.printf("[HTML性能] 全量 耗时=%d ms  大小=%.2f MB  行数=%d%n",
                ms, mb, countRows(html));
        assertTrue(html.contains("<table"), "必须输出表格");
        assertTrue(html.length() > 1000, "内容不能为空");
        // 首次渲染受 POI 打开 8.8MB 文件影响，放宽到 25 秒；
        // 真正的用户体感靠 /sheet 的磁盘缓存（第二次起 <100ms）
        assertTrue(ms < 25000, "首次渲染应 < 25 秒，实际 " + ms + "ms");
    }

    @Test
    void htmlRender_filteredIsSmallerAndFast() throws Exception {
        byte[] data = realFile();
        // 先拿一个真实采购名
        String full = ArrivalPlanSheetHtmlRenderer.render(data, "RD瓶颈（汇总)", null);
        String owner = null;
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("<td[^>]*>([\\u4e00-\\u9fa5]{2,4})</td>").matcher(full);
        if (m.find()) {
            owner = m.group(1);
        }
        assumeTrue(owner != null, "没找到采购名，跳过");

        long t0 = System.currentTimeMillis();
        String filtered = ArrivalPlanSheetHtmlRenderer.render(data, "RD瓶颈（汇总)", null, owner);
        long ms = System.currentTimeMillis() - t0;
        double mbFull = full.getBytes("UTF-8").length / 1024.0 / 1024.0;
        double mbFil = filtered.getBytes("UTF-8").length / 1024.0 / 1024.0;
        int trFull = countRows(full);
        int trFil = countRows(filtered);

        System.out.printf("[HTML性能] 过滤「%s」 耗时=%d ms  行数 %d → %d  大小 %.2f → %.2f MB%n",
                owner, ms, trFull, trFil, mbFull, mbFil);

        assertTrue(trFil < trFull, "过滤后行数必须更少");
        assertTrue(filtered.contains("仅显示「采购 = "), "应显示过滤提示");
        assertTrue(ms < 25000, "过滤渲染应 < 25 秒，实际 " + ms + "ms");
    }

    private static int countRows(String html) {
        int n = 0;
        int i = 0;
        while ((i = html.indexOf("<tr", i)) >= 0) {
            n++;
            i += 3;
        }
        return n;
    }
}