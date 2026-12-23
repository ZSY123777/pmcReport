package com.poi.macroinject;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MacroInjectCatalogTest {

    @Test
    void listsValueExportWithoutBinPayload() {
        List<Map<String, Object>> packs = MacroInjectCatalog.listPublicPacks();
        assertFalse(packs.isEmpty());
        Map<String, Object> valueExport = packs.stream()
                .filter(row -> "valueExport".equals(row.get("id")))
                .findFirst()
                .orElseThrow();
        assertEquals("公式转数值", valueExport.get("title"));
        assertTrue(String.valueOf(valueExport.get("replaceWarning")).contains("同名"));
        assertFalse(valueExport.containsKey("bin"));
        assertFalse(valueExport.containsKey("customUi"));
        for (Map<String, Object> row : packs) {
            assertFalse(row.containsKey("bin"));
        }
    }

    @Test
    void valueExportBinResourceExists() {
        MacroInjectPack pack = MacroInjectCatalog.requirePack("valueExport");
        byte[] bin = MacroInjectCatalog.readResource(pack.getBinResource(), "missing bin");
        assertTrue(bin.length > 1000);
        byte[] ui = MacroInjectCatalog.readResource(pack.getCustomUiResource(), "missing ui");
        String xml = new String(ui, StandardCharsets.UTF_8);
        assertTrue(xml.contains("tabMpsValueExport"));
        assertTrue(xml.contains("导出数值版"));
        String rev = MacroInjectCatalog.revisionOf(pack);
        assertEquals(64, rev.length());
        byte[] source = MacroInjectCatalog.readResource(pack.getSourceResource(), "missing source");
        assertEquals(MacroInjectCatalog.sha256Hex(source), rev);
        String bas = new String(source, StandardCharsets.UTF_8);
        assertTrue(bas.contains("宏版本可用"));
        assertTrue(bas.contains("/macro-inject/version"));
    }

    @Test
    void suitePadPackListedAndCompiled() {
        List<Map<String, Object>> packs = MacroInjectCatalog.listPublicPacks();
        Map<String, Object> suitePad = packs.stream()
                .filter(row -> "suitePad".equals(row.get("id")))
                .findFirst()
                .orElseThrow();
        assertEquals("填供应商(提出人：王艳)", suitePad.get("title"));
        MacroInjectPack pack = MacroInjectCatalog.requirePack("suitePad");
        byte[] bin = MacroInjectCatalog.readResource(pack.getBinResource(), "missing bin");
        assertTrue(bin.length > 1000);
        byte[] ui = MacroInjectCatalog.readResource(pack.getCustomUiResource(), "missing ui");
        String xml = new String(ui, StandardCharsets.UTF_8);
        assertTrue(xml.contains("tabMiSuitePad"));
        assertTrue(xml.contains("填供应商(提出人：王艳)"));
        byte[] source = MacroInjectCatalog.readResource(pack.getSourceResource(), "missing source");
        assertEquals(MacroInjectCatalog.sha256Hex(source), MacroInjectCatalog.revisionOf(pack));
        String bas = new String(source, StandardCharsets.UTF_8);
        assertTrue(bas.contains("宏版本可用"));
        assertTrue(bas.contains("MiRev_suitePad"));
        assertTrue(bas.contains("套表补行指定表"));
        assertTrue(bas.contains("供应商名称"));
        assertTrue(bas.contains("Material CRD"));
        assertTrue(bas.contains("凭证日期"));
        assertTrue(bas.contains("仍要交货(数量)"));
        assertTrue(bas.contains("/macro-inject/source"));
        assertTrue(bas.contains("下载并换宏"));
        assertTrue(bas.contains("lstModify"));
        assertTrue(bas.contains("清除筛选"));
        assertTrue(bas.contains("连不上最新宏就继续用本次宏"));
        assertTrue(bas.contains("填供应商(提出人：王艳)"));
        assertTrue(bas.contains("匹配上了则不动"));
        assertTrue(bas.contains("按原供应商回填"));
    }
}
