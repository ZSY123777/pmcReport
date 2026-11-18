package com.pva.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PvaProjectTextTest {

    @Test
    void parseBracketProjectSplitsNoAndName() {
        String[] parsed = PvaProjectText.parseBracketProject("[400000-1]项目AAAAA");
        assertEquals("项目AAAAA", parsed[0]);
        assertEquals("400000-1", parsed[1]);
    }

    @Test
    void normalizeProjectNameNoSplitsBracketInNoColumn() {
        String[] parsed = PvaProjectText.normalizeProjectNameNo("", "[400000-1]项目AAAAA");
        assertEquals("项目AAAAA", parsed[0]);
        assertEquals("400000-1", parsed[1]);
    }

    @Test
    void sharedTypeUsesTwoProjectThreshold() {
        assertEquals("专用", PvaProjectText.sharedTypeForProjectCount(0));
        assertEquals("专用", PvaProjectText.sharedTypeForProjectCount(1));
        assertEquals("公用", PvaProjectText.sharedTypeForProjectCount(2));
        assertEquals("公用", PvaProjectText.sharedTypeForProjectCount(3));
    }

    @Test
    void canonicalProjectNoFallsBackToProjectCode() {
        assertEquals("500012345", PvaProjectText.canonicalProjectNo("", "500012345"));
        assertEquals("500631-2", PvaProjectText.canonicalProjectNo("500631-2", "500012345"));
    }

    @Test
    void normalizeProductGroupMapsChengYanToOther() {
        assertEquals("其他", PvaProjectText.normalizeProductGroup("成研"));
        assertEquals("其他", PvaProjectText.normalizeProductGroup("成研 汇总"));
        assertEquals("1.6T", PvaProjectText.normalizeProductGroup("1.6T"));
    }

    @Test
    void stripObProjectNoSuffix() {
        assertEquals("500491-1", PvaProjectText.stripObProjectNoSuffix("500491-1-OB"));
        assertEquals("500491-1", PvaProjectText.stripObProjectNoSuffix("500491-1-ob"));
        assertEquals("500491-1", PvaProjectText.stripObProjectNoSuffix("500491-1"));
    }
}
