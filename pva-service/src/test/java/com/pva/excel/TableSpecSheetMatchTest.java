package com.pva.excel;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TableSpecSheetMatchTest {

    @Test
    void rdConsumeOnlySheetsNamedBasePrefix() {
        TableSpec spec = PvaTableRegistry.require("rdConsume");
        assertTrue(spec.isSheetNamePrefixPattern());
        assertTrue(spec.matchesSheet("base-2026"));
        assertTrue(spec.matchesSheet("Base-2025"));
        assertFalse(spec.matchesSheet("透视汇总-明细"));
        assertFalse(spec.matchesSheet("汇总-分项目"));
        assertFalse(spec.matchesSheet("database"));
    }
}