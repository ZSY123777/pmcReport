package com.pva.service;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Keeps Java export metadata and PvaSubmitInventory.bas in sync (no manual Excel check for version). */
class PvaSubmitMacroContractTest {

    @Test
    void macroVersionMatchesBasAndTemplateCfg() throws Exception {
        String version = PvaInventoryXlsmExporter.MACRO_VERSION;
        assertTrue(version.startsWith("submit-v"), version);

        Path bas = Path.of("scripts", "PvaSubmitInventory.bas");
        if (!Files.isRegularFile(bas)) {
            bas = Path.of("..", "scripts", "PvaSubmitInventory.bas").normalize();
        }
        assertTrue(Files.isRegularFile(bas), "missing " + bas);
        String basText = Files.readString(bas, StandardCharsets.UTF_8);
        assertTrue(
                basText.contains("PVA_MACRO_VERSION As String = \"" + version + "\""),
                "bas PVA_MACRO_VERSION must match PvaInventoryXlsmExporter.MACRO_VERSION");

        Path py = Path.of("scripts", "build-inventory-xlsm-template.py");
        if (!Files.isRegularFile(py)) {
            py = Path.of("..", "scripts", "build-inventory-xlsm-template.py").normalize();
        }
        String pyText = Files.readString(py, StandardCharsets.UTF_8);
        assertTrue(pyText.contains("\"" + version + "\""), "build-inventory-xlsm-template.py must stamp " + version);
    }

    @Test
    void basIncludesProjectListBatchingAndWinInetFixes() throws Exception {
        Path bas = Path.of("scripts", "PvaSubmitInventory.bas");
        if (!Files.isRegularFile(bas)) {
            bas = Path.of("..", "scripts", "PvaSubmitInventory.bas").normalize();
        }
        String basText = Files.readString(bas, StandardCharsets.UTF_8);
        assertTrue(basText.contains("PostProjectListJsonBatched"), "missing batched project-list POST");
        assertTrue(basText.contains("HttpAddRequestHeadersA"), "missing HttpAddRequestHeadersA path");
        assertTrue(basText.contains("X-Budget-Fv-Auth"), "macro must send file-vault auth header");
        assertTrue(basText.contains("CFG_PVA_FV_AUTH_TOKEN_ROW"), "macro must read FvAuthToken from _PVA");
        assertTrue(basText.contains("ResolveProjectListWs"), "missing project list sheet resolver");
        assertTrue(basText.contains("ProjectListRowHasChanges"), "must submit only changed project-list rows");
        assertTrue(basText.contains("ResolveProjectListOrigStartCol"), "must read project-list snapshot config");
        assertTrue(basText.contains("HttpPutUtf8(markUrl, \"\")"),
                "Excel mark-all must PUT an empty body after batched import-json");
        assertTrue(basText.contains("MatchMc"), "MC edits must locate the row via hidden MatchMc snapshot");
        assertTrue(basText.contains("markAll And ApiResponseCodeOk(body)"),
                "mark-all with HTTP code 200 and updated=0 must not show as error");
        assertTrue(basText.contains("FormatMarkAllSummary(out, markUpd)"),
                "mark-all summary must include import-json updated count");
    }

    @Test
    void emptyMarkAllSkipsFullRulePersist() throws Exception {
        Path java = Path.of("src", "main", "java", "com", "pva", "service", "PvaInventoryEditService.java");
        if (!Files.isRegularFile(java)) {
            java = Path.of("..", "src", "main", "java", "com", "pva", "service", "PvaInventoryEditService.java")
                    .normalize();
        }
        String text = Files.readString(java, StandardCharsets.UTF_8);
        int method = text.indexOf("public Map<String, Object> markAllSubmitted(String viewer, String versionNo, List<");
        assertTrue(method > 0, "markAllSubmitted(rows) missing");
        int next = text.indexOf("private List<Identity> listScopedIdentities", method);
        String body = text.substring(method, next > method ? next : text.length());
        assertTrue(body.contains("markAllSubmittedByVersion"),
                "empty-body full-submit mark-all must use one SQL, not row-by-row updates");
        assertTrue(body.contains("if (rows != null && !rows.isEmpty())"),
                "empty-body Excel mark-all must not re-run persistComputedInventoryRules");
        int persist = body.indexOf("persistComputedInventoryRules");
        int guard = body.lastIndexOf("if (rows != null && !rows.isEmpty())", persist);
        assertTrue(persist > 0 && guard >= 0 && guard < persist,
                "persistComputedInventoryRules must sit inside the non-empty rows guard");
    }

    @Test
    void bundledSubmitTemplatePresent() throws Exception {
        try (InputStream in = PvaInventoryXlsmExporter.class.getResourceAsStream("/templates/PVA_InventorySubmit.zip")) {
            assertNotNull(in, "missing /templates/PVA_InventorySubmit.zip");
            byte[] zip = in.readAllBytes();
            assertTrue(zip.length > 10_000, "template zip too small — run build-inventory-xlsm-template.py");
        }
    }

    @Test
    void opoBasUsesPutMarkAllOnExportPath() throws Exception {
        Path bas = Path.of("scripts", "PvaSubmitOpo.bas");
        if (!Files.isRegularFile(bas)) {
            bas = Path.of("..", "scripts", "PvaSubmitOpo.bas").normalize();
        }
        assertTrue(Files.isRegularFile(bas), "missing " + bas);
        String basText = Files.readString(bas, StandardCharsets.UTF_8);
        assertTrue(basText.contains("/opo-export/mark-all"), "OPO macro must call opo-export/mark-all");
        assertTrue(basText.contains("HttpPutUtf8(markUrl, \"\")"),
                "OPO Excel mark-all must PUT empty body after batched import-json");
    }

    @Test
    void opoExportMarkAllPutMappingPresent() throws Exception {
        Path java = Path.of("src", "main", "java", "com", "pva", "controller", "PvaImportController.java");
        if (!Files.isRegularFile(java)) {
            java = Path.of("..", "src", "main", "java", "com", "pva", "controller", "PvaImportController.java")
                    .normalize();
        }
        String text = Files.readString(java, StandardCharsets.UTF_8);
        assertTrue(text.contains("@PutMapping(\"/opo-export/mark-all\")"),
                "controller must accept PUT for Excel 全部提交");
    }
}
