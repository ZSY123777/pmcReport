package com.pva.service;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 王楠楠等 PC 账号「提交修改 0 行」：原 import-json 路径用库内裸值比对且未打标；
 * 提交修改须用与列表一致的 enriched 基准，并在无落库差异时仍写提交标。
 */
class PvaInventorySubmitModifiedContractTest {

    @Test
    void submitModifiedUsesEnrichedBaselineNotBulkImportJson() throws Exception {
        Path java = Path.of("src", "main", "java", "com", "pva", "service", "PvaInventoryEditService.java");
        if (!Files.isRegularFile(java)) {
            java = Path.of("..", "src", "main", "java", "com", "pva", "service", "PvaInventoryEditService.java")
                    .normalize();
        }
        String text = Files.readString(java, StandardCharsets.UTF_8);
        int method = text.indexOf("public Map<String, Object> submitModifiedRows(String viewer, String versionNo,");
        assertTrue(method > 0, "submitModifiedRows missing");
        int next = text.indexOf("public Map<String, Object> markAllSubmitted(String viewer", method);
        String body = text.substring(method, next > method ? next : text.length());
        assertTrue(!body.contains("importJsonRows(viewer, versionNo, rows, false"),
                "submitModified must not use bulk importJsonRows unchanged-skip path");
        assertTrue(body.contains("buildEnrichedEditableDbCache"),
                "submitModified must compare against list-enriched yellow columns");
        assertTrue(body.contains("stampInventoryRowSubmitted"),
                "submitModified must stamp UpdatedFlag when UI sent yellow columns but no SET diff");
        assertTrue(body.contains("scopedIdentitiesAsMap"),
                "submitModified must use list scope (MC/PC + 成品半成品角色)");
    }

    @Test
    void projectOnlyAliasStillStampable() throws Exception {
        Path java = Path.of("src", "main", "java", "com", "pva", "service", "PvaInventoryEditService.java");
        if (!Files.isRegularFile(java)) {
            java = Path.of("..", "src", "main", "java", "com", "pva", "service", "PvaInventoryEditService.java")
                    .normalize();
        }
        String text = Files.readString(java, StandardCharsets.UTF_8);
        assertTrue(text.contains("parsedContainsEditableYellow"),
                "must detect payload yellow keys for flag-only submit");
        assertTrue(text.contains("if (sentYellow && !wrote)"),
                "must stamp when client submitted yellow cols but applyWebImportRowUpdate wrote nothing");
    }
}
