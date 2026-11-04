package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BnModelSheetGroupsTest {

    @Test
    void sameSheetTitleMergesIntoOneGroup() {
        Map<String, String> titles = Map.of(
                "1.6T FR4+", "PCBA",
                "1.6FR4", "PCBA",
                "134FR4", "PCBA",
                "Solo", "Other");
        List<BnModelSheetGroups.Group> groups = BnModelSheetGroups.group(
                List.of("1.6T FR4+", "1.6FR4", "134FR4", "Solo"), titles::get);
        assertEquals(2, groups.size());
        assertEquals("PCBA", groups.get(0).sheetBase);
        assertEquals(List.of("1.6T FR4+", "1.6FR4", "134FR4"), groups.get(0).models);
        assertEquals("Other", groups.get(1).sheetBase);
        assertEquals(List.of("Solo"), groups.get(1).models);
    }

    @Test
    void emptySheetTitleKeepsOwnSheet() {
        List<BnModelSheetGroups.Group> groups = BnModelSheetGroups.group(
                List.of("A", "B"), m -> "");
        assertEquals(2, groups.size());
        assertEquals("A", groups.get(0).sheetBase);
        assertEquals(List.of("A"), groups.get(0).models);
        assertEquals("B", groups.get(1).sheetBase);
    }
}
