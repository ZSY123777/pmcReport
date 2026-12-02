package com.pva.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * HTML 渲染器：拿真实上传的到料计划文件验证。
 * 文件不存在时跳过，避免在没有存档的机器上失败。
 */
class ArrivalPlanSheetHtmlRendererTest {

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
    void sheetNames_readsAllSheetsInOrder() throws Exception {
        byte[] data = realFile();
        java.util.List<String> names = ArrivalPlanSheetHtmlRenderer.sheetNames(data);
        // 不同版本的上传文件 sheet 数会不同，不能硬编码数量
        assertTrue(names.size() >= 10, "应有 10 个以上 sheet，实际 " + names.size());
        assertFalse(names.isEmpty(), "不能为空");
        assertTrue(names.contains("RD瓶颈（汇总)") || names.contains("RD瓶颈汇总-CW"),
                "应包含已知的业务 sheet，实际：" + names);
    }

    @Test
    void render_keepsFormattingAndMerges() throws Exception {
        byte[] data = realFile();
        String html = ArrivalPlanSheetHtmlRenderer.render(data, "RD瓶颈（汇总)", null);

        assertTrue(html.startsWith("<!DOCTYPE html>"), "应是完整 HTML 文档");
        assertTrue(html.contains("colgroup"), "应输出列宽");
        assertTrue(html.contains("colspan") || html.contains("rowspan"), "应保留合并单元格");
        // 表头文字必须在
        assertTrue(html.contains("采购"), "表头「采购」应出现");
        assertTrue(html.contains("料号"), "表头「料号」应出现");
        // 样式必须带出来（至少出现背景色或边框或字号之一）
        boolean hasStyle = html.contains("background:")
                || html.contains("border-top:")
                || html.contains("font-size:");
        assertTrue(hasStyle, "应渲染出单元格样式");
        // 内容必须转义，不能把 < > 直接吐出去
        assertFalse(html.contains("<script"), "不应包含 script 标签");
    }

    @Test
    void render_reportsMissingSheet() throws Exception {
        String html = ArrivalPlanSheetHtmlRenderer.render(realFile(), "不存在的表", null);
        assertTrue(html.contains("找不到这个 Sheet"), "应给出可读的错误页");
    }

    @Test
    void render_skipsHiddenRows() throws Exception {
        byte[] data = realFile();
        String all = ArrivalPlanSheetHtmlRenderer.render(data, "RD瓶颈（汇总)", null);
        java.util.Set<Integer> hide = new java.util.HashSet<Integer>();
        hide.add(9);
        hide.add(10);
        String cut = ArrivalPlanSheetHtmlRenderer.render(data, "RD瓶颈（汇总)", hide);
        int rowsAll = countRows(all);
        int rowsCut = countRows(cut);
        assertEquals(rowsAll - 2, rowsCut, "隐藏 2 行后行数应减少 2");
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