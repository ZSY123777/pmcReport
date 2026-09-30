package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnOfficeOpenXmlPackagingTest {

    @Test
    void injectsThemeRelsAndContentType() {
        byte[] rels = BnOfficeOpenXmlPackaging.patchWorkbookRels(
                "<Relationships></Relationships>".getBytes(StandardCharsets.UTF_8), true, false);
        assertNotNull(rels);
        assertTrue(new String(rels, StandardCharsets.UTF_8).contains("theme/theme1.xml"));

        byte[] ct = BnOfficeOpenXmlPackaging.patchContentTypes(
                "<Types></Types>".getBytes(StandardCharsets.UTF_8), true, false);
        assertNotNull(ct);
        assertTrue(new String(ct, StandardCharsets.UTF_8).contains("/xl/theme/theme1.xml"));

        assertTrue(BnOfficeOpenXmlPackaging.themePartBytes().length > 1000);
    }

    @Test
    void dropsCalcChainRefsWhenRemovingPart() {
        String relIn = "<Relationships>"
                + "<Relationship Target=\"calcChain.xml\" Type=\"calc\" Id=\"rId9\"/>"
                + "</Relationships>";
        byte[] rels = BnOfficeOpenXmlPackaging.patchWorkbookRels(
                relIn.getBytes(StandardCharsets.UTF_8), false, true);
        assertNotNull(rels);
        assertFalse(new String(rels, StandardCharsets.UTF_8).contains("calcChain"));

        String ctIn = "<Types><Override PartName=\"/xl/calcChain.xml\" ContentType=\"application/xml\"/></Types>";
        byte[] ct = BnOfficeOpenXmlPackaging.patchContentTypes(
                ctIn.getBytes(StandardCharsets.UTF_8), false, true);
        assertNotNull(ct);
        assertFalse(new String(ct, StandardCharsets.UTF_8).contains("calcChain"));
    }
}
