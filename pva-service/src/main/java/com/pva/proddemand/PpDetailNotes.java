package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Comment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFClientAnchor;
import org.apache.poi.xssf.usermodel.XSSFComment;
import org.apache.poi.xssf.usermodel.XSSFDrawing;
import org.apache.poi.xssf.usermodel.XSSFRichTextString;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 批注存在 PP_ProdDetail.NoteText，与 QtyValue 同一行。导出时挂回对应周列。 */
final class PpDetailNotes {

    private static final Logger log = LoggerFactory.getLogger(PpDetailNotes.class);

    private PpDetailNotes() {
    }

    static void ensureColumn(JdbcTemplate jdbc) {
        if (jdbc == null) {
            return;
        }
        jdbc.execute("IF COL_LENGTH('dbo.PP_ProdDetail','NoteText') IS NULL "
                + "ALTER TABLE dbo.PP_ProdDetail ADD NoteText NVARCHAR(500) NULL");
    }

    static String textOf(Cell cell) {
        if (cell == null) {
            return "";
        }
        Comment comment = cell.getCellComment();
        if (comment == null || comment.getString() == null) {
            return "";
        }
        String text = comment.getString().getString();
        return normalize(text);
    }

    static String normalize(String text) {
        if (text == null) {
            return "";
        }
        String trimmed = text.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        return trimmed.length() > 500 ? trimmed.substring(0, 500) : trimmed;
    }

    static String dbValue(String note) {
        String normalized = normalize(note);
        return normalized.isEmpty() ? null : normalized;
    }

    static void apply(Sheet sheet, JdbcTemplate jdbc, String user, String version) {
        apply(sheet, jdbc, user, version, null);
    }

    /** restrictPc 非空时只挂本人行，行序与个人导出一致。 */
    static void apply(Sheet sheet, JdbcTemplate jdbc, String user, String version, String restrictPc) {
        if (!(sheet instanceof XSSFSheet) || jdbc == null) {
            return;
        }
        List<Map<String, Object>> notes;
        Map<Integer, Map<String, Object>> meta;
        try {
            ensureColumn(jdbc);
            notes = jdbc.queryForList(
                    "SELECT RowNo, PeriodColNo, NoteText FROM dbo.PP_ProdDetail "
                            + "WHERE UploadUser=? AND VersionNo=? AND NoteText IS NOT NULL AND NoteText<>''",
                    user, version);
            if (notes.isEmpty()) {
                return;
            }
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT DISTINCT RowNo, PC FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=?",
                    user, version);
            meta = new LinkedHashMap<>();
            for (Map<String, Object> row : rows) {
                if (restrictPc != null && !restrictPc.isEmpty()
                        && !PpPlanScope.pcMatches(restrictPc, row.get("PC"))) {
                    continue;
                }
                meta.put(((Number) row.get("RowNo")).intValue(), row);
            }
        } catch (RuntimeException ex) {
            log.warn("pp detail notes export skipped: {}", ex.toString());
            return;
        }
        List<Integer> order = PpDetailExportOrder.sortRowNosByPcThenRowNo(meta);
        Map<Integer, Integer> excelRowByNo = new LinkedHashMap<>();
        int seq = 0;
        for (int rowNo : order) {
            seq++;
            excelRowByNo.put(rowNo, 3 + seq);
        }
        XSSFSheet xssf = (XSSFSheet) sheet;
        XSSFDrawing drawing = xssf.createDrawingPatriarch();
        Set<String> written = new HashSet<>();
        for (Map<String, Object> note : notes) {
            int rowNo = ((Number) note.get("RowNo")).intValue();
            int col1 = ((Number) note.get("PeriodColNo")).intValue();
            Integer excelRow1 = excelRowByNo.get(rowNo);
            String text = note.get("NoteText") == null ? "" : String.valueOf(note.get("NoteText")).trim();
            if (excelRow1 == null || col1 < 1 || text.isEmpty()) {
                continue;
            }
            String addr = excelRow1 + ":" + col1;
            if (!written.add(addr)) {
                continue;
            }
            Row row = sheet.getRow(excelRow1 - 1);
            if (row == null) {
                row = sheet.createRow(excelRow1 - 1);
            }
            Cell cell = row.getCell(col1 - 1);
            if (cell == null) {
                cell = row.createCell(col1 - 1);
            }
            putComment(drawing, cell, col1 - 1, excelRow1 - 1, text);
        }
    }

    /** 模板格子上已有批注时只改文字，避免 POI 报 Multiple cell comments。 */
    private static void putComment(XSSFDrawing drawing, Cell cell, int col0, int row0, String text) {
        Comment existing = cell.getCellComment();
        if (existing != null) {
            existing.setAuthor("PMC");
            existing.setString(new XSSFRichTextString(text));
            return;
        }
        XSSFComment comment = drawing.createCellComment(new XSSFClientAnchor(0, 0, 0, 0,
                col0, row0, col0 + 3, row0 + 3));
        comment.setAuthor("PMC");
        comment.setString(new XSSFRichTextString(text));
        cell.setCellComment(comment);
    }
}
