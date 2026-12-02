package com.pva.service;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 直接用字符串验证 XML 改写逻辑，不经过 zip/POI，便于定位。
 */
class ArrivalPlanHideRowsXmlTest {

    @Test
    void clearsCellValues() throws Exception {
        String xml = "<sheetData>"
                + "<row r=\"12\" spans=\"2:5\"><c r=\"B12\" s=\"1\" t=\"s\"><v>100</v></c>"
                + "<c r=\"C12\" s=\"2\"><v>42</v></c></row>"
                + "<row r=\"13\" spans=\"2:5\" hidden=\"1\"><c r=\"B13\" s=\"536\" t=\"s\"><v>1199</v></c>"
                + "<c r=\"C13\" s=\"508\" t=\"s\"><v>1210</v></c>"
                + "<c r=\"D13\" s=\"999\"/></row>"
                + "<row r=\"14\" spans=\"2:5\"><c r=\"B14\" s=\"1\"><v>7</v></c></row>"
                + "</sheetData>";

        Set<Integer> hide = new LinkedHashSet<Integer>();
        hide.add(13);

        String out = invokeHideRows(xml, hide);
        System.out.println("输入: " + xml);
        System.out.println("输出: " + out);

        // 13 行必须没有 <v>
        int r13 = out.indexOf("<row r=\"13\"");
        int r13end = out.indexOf("</row>", r13);
        String row13 = out.substring(r13, r13end);
        assertFalse(row13.contains("<v>"), "13 行不该还有值: " + row13);
        assertTrue(row13.contains("hidden=\"1\""), "13 行应被隐藏");
        // 样式索引必须保留
        assertTrue(row13.contains("s=\"536\""), "样式 s= 必须保留");
        assertTrue(row13.contains("s=\"508\""), "样式 s= 必须保留");

        // 12、14 行不受影响
        int r12 = out.indexOf("<row r=\"12\"");
        String row12 = out.substring(r12, out.indexOf("</row>", r12));
        assertTrue(row12.contains("<v>100</v>"), "12 行应保留值: " + row12);

        int r14 = out.indexOf("<row r=\"14\"");
        String row14 = out.substring(r14, out.indexOf("</row>", r14));
        assertTrue(row14.contains("<v>7</v>"), "14 行应保留值: " + row14);
    }

    /** 反射调用私有的 hideRows。 */
    private static String invokeHideRows(String xml, Set<Integer> hide) throws Exception {
        java.lang.reflect.Method m = ArrivalPlanFastViewService.class
                .getDeclaredMethod("hideRows", String.class, Set.class);
        m.setAccessible(true);
        return (String) m.invoke(null, xml, hide);
    }
}