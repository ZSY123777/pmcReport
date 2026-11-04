package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpPlanScopeYieldTest {

    @Test
    void yieldRowVisible_pcMatchOrLinkedProject() {
        Set<String> projects = Set.of("Sipho");
        assertTrue(PpPlanScope.yieldRowVisible("Alice", "Alice", "X", projects));
        assertTrue(PpPlanScope.yieldRowVisible("Alice", "", "Sipho", projects));
        assertTrue(PpPlanScope.yieldRowVisible("Alice", "Bob", "Sipho", projects));
        assertFalse(PpPlanScope.yieldRowVisible("Alice", "", "Other", projects));
    }

    @Test
    void appendYieldPcScope_sqlParenthesesBalanced() {
        StringBuilder sql = new StringBuilder("SELECT COUNT(1) FROM dbo.PP_Yield WHERE UploadUser=? AND VersionNo=?");
        List<Object> args = new ArrayList<>();
        PpPlanScope.appendYieldPcScope(sql, args, "海霞", Set.of("Sipho"), Set.of("550001"));
        String text = sql.toString();
        assertEquals(0, parenBalance(text), text);
        assertFalse(text.contains("PP_ProdDetail"));
        assertFalse(text.contains("EXISTS"));
        assertTrue(text.contains("ProjectName"));
        assertTrue(args.contains("550001"));
        assertTrue(args.contains("Sipho"));
    }

    /** 忽略单引号字符串内的括号，只校验 SQL 结构括号成对。 */
    private static int parenBalance(String sql) {
        int depth = 0;
        boolean inQuote = false;
        for (int i = 0; i < sql.length(); i++) {
            char c = sql.charAt(i);
            if (c == '\'') {
                if (inQuote && i + 1 < sql.length() && sql.charAt(i + 1) == '\'') {
                    i++;
                    continue;
                }
                inQuote = !inQuote;
                continue;
            }
            if (inQuote) {
                continue;
            }
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
            }
        }
        return depth;
    }
}
