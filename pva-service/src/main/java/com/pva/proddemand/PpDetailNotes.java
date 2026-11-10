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

import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 批注存在 PP_ProdDetail.NoteText，与 QtyValue 同一行。导出时挂回对应周列。 */
final class PpDetailNotes {

    private static final Logger log = LoggerFactory.getLogger(PpDetailNotes.class);
    private static final int DETAIL_HEADER_ROW = 3;
    private static final int DETAIL_DATA_START = 4;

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
        apply(sheet, jdbc, user, version, null, -1);
    }

    static void apply(Sheet sheet, JdbcTemplate jdbc, String user, String version, String restrictPc) {
        apply(sheet, jdbc, user, version, restrictPc, -1);
    }

    /**
     * 导出：先删掉模板批注。再按表上这一行的 PC、产品组、PM、项目名称、项目代码、厂区、线别、制程、Item，
     * 加上表头日期，把库里的批注写进对应格子。
     *
     * @param dataEndExcelRow1 个人导出数据区末行（1-based），-1 表示扫到 sheet 末行
     */
    static void apply(Sheet sheet, JdbcTemplate jdbc, String user, String version, String restrictPc,
                      int dataEndExcelRow1) {
        if (!(sheet instanceof XSSFSheet) || jdbc == null) {
            return;
        }
        Row header = sheet.getRow(DETAIL_HEADER_ROW - 1);
        if (header == null) {
            return;
        }
        PpSheetLayout layout = PpSheetLayout.forYieldOrDetailHeader(header);
        XSSFSheet xssf = (XSSFSheet) sheet;
        dropTemplateComments(xssf);

        List<Map<String, Object>> notes;
        try {
            ensureColumn(jdbc);
            notes = jdbc.queryForList(
                    "SELECT PC, ProductFamily, PM, ProjectName, ProjectCode, BatchQty, LineType, ProcessStage, Item, "
                            + "PeriodDate, NoteText FROM dbo.PP_ProdDetail "
                            + "WHERE UploadUser=? AND VersionNo=? AND NoteText IS NOT NULL AND NoteText<>''",
                    user, version);
        } catch (RuntimeException ex) {
            log.warn("pp detail notes export skipped: {}", ex.toString());
            return;
        }
        if (notes.isEmpty()) {
            return;
        }
        Map<String, String> noteByKey = new LinkedHashMap<>();
        for (Map<String, Object> note : notes) {
            if (restrictPc != null && !restrictPc.isEmpty()
                    && !PpPlanScope.pcMatches(restrictPc, note.get("PC"))) {
                continue;
            }
            String text = note.get("NoteText") == null ? "" : String.valueOf(note.get("NoteText")).trim();
            LocalDate weekDate = toLocalDate(note.get("PeriodDate"));
            if (text.isEmpty() || weekDate == null) {
                continue;
            }
            noteByKey.put(noteKey(note.get("PC"), note.get("ProductFamily"), note.get("PM"), note.get("ProjectName"),
                    note.get("ProjectCode"), note.get("BatchQty"), note.get("LineType"), note.get("ProcessStage"),
                    note.get("Item"), weekDate), text);
        }
        if (noteByKey.isEmpty()) {
            return;
        }

        Map<LocalDate, Integer> weekCol = PpDetailWeekColumns.dateToColumnMap(sheet, layout, DETAIL_HEADER_ROW);
        int lastRow1 = dataEndExcelRow1 >= DETAIL_DATA_START ? dataEndExcelRow1 : sheet.getLastRowNum() + 1;
        String[] carry = new String[8];
        XSSFDrawing drawing = xssf.getDrawingPatriarch();
        if (drawing == null) {
            drawing = xssf.createDrawingPatriarch();
        }
        Set<String> written = new HashSet<>();
        for (int excelRow1 = DETAIL_DATA_START; excelRow1 <= lastRow1; excelRow1++) {
            Row row = sheet.getRow(excelRow1 - 1);
            if (row == null) {
                continue;
            }
            String item = cellText(row, layout.itemCol);
            if (!PpDetailImportBounds.isKnownDetailItem(item)) {
                continue;
            }
            String pc = carryMeta(carry, 0, cellText(row, layout.pcCol));
            String family = carryMeta(carry, 1, cellText(row, layout.productFamilyCol));
            String pm = carryMeta(carry, 2, cellText(row, layout.pmCol));
            String project = carryMeta(carry, 3, cellText(row, layout.projectNameCol));
            String code = carryMeta(carry, 4, cellText(row, layout.projectCodeCol));
            String batch = carryMeta(carry, 5, cellText(row, layout.batchQtyCol));
            String line = carryMeta(carry, 6, cellText(row, layout.lineTypeCol));
            String stage = carryMeta(carry, 7, cellText(row, layout.processStageCol));
            for (Map.Entry<LocalDate, Integer> week : weekCol.entrySet()) {
                int col1 = week.getValue() == null ? -1 : week.getValue();
                if (col1 <= layout.itemCol + 1) {
                    continue;
                }
                String text = noteByKey.get(noteKey(pc, family, pm, project, code, batch, line, stage, item,
                        week.getKey()));
                if (text == null || text.isEmpty()) {
                    continue;
                }
                String addr = excelRow1 + ":" + col1;
                if (!written.add(addr)) {
                    continue;
                }
                Cell cell = row.getCell(col1 - 1);
                if (cell == null) {
                    cell = row.createCell(col1 - 1);
                }
                putComment(drawing, cell, col1 - 1, excelRow1 - 1, text);
            }
        }
    }

    /** PC、产品组、PM、项目名称、项目代码、厂区、线别、制程、Item，再加周日期。 */
    static String noteKey(Object pc, Object family, Object pm, Object project, Object code, Object batch,
                          Object line, Object stage, Object item, LocalDate weekDate) {
        return norm(pc) + '\u0001' + norm(family) + '\u0001' + norm(pm) + '\u0001' + norm(project) + '\u0001'
                + norm(code) + '\u0001' + norm(batch) + '\u0001' + norm(line) + '\u0001' + norm(stage) + '\u0001'
                + norm(item) + '\u0001' + (weekDate == null ? "" : weekDate.toString());
    }

    private static String carryMeta(String[] carry, int index, String current) {
        if (current != null && !current.isEmpty()) {
            carry[index] = current;
            return current;
        }
        return carry[index] == null ? "" : carry[index];
    }

    private static String cellText(Row row, int col0) {
        if (row == null || col0 < 0) {
            return "";
        }
        return com.pva.excel.CellValues.rawCellText(row.getCell(col0)).trim();
    }

    private static String norm(Object value) {
        return PpPlanScope.normalizeName(value == null ? "" : String.valueOf(value));
    }

    /** 删掉模板上全部批注（含项目名称列和空白行），再只按库内周日期重写。 */
    static void dropTemplateComments(XSSFSheet sheet) {
        if (sheet == null) {
            return;
        }
        for (Row row : sheet) {
            if (row == null) {
                continue;
            }
            for (Cell cell : row) {
                if (cell != null && cell.getCellComment() != null) {
                    cell.removeCellComment();
                }
            }
        }
        // 保留原有 drawing/comment part 外壳，避免 POI 在移除 relationship 后无法正确写入新批注。
    }

    /** 新建批注，并把批注锚点钉在这个格子上。 */
    private static void putComment(XSSFDrawing drawing, Cell cell, int col0, int row0, String text) {
        if (cell.getCellComment() != null) {
            cell.removeCellComment();
        }
        XSSFClientAnchor anchor = new XSSFClientAnchor(0, 0, 0, 0, col0, row0, col0 + 3, row0 + 4);
        XSSFComment comment = drawing.createCellComment(anchor);
        comment.setAuthor("PMC");
        comment.setString(new XSSFRichTextString(text));
        comment.setRow(row0);
        comment.setColumn(col0);
        cell.setCellComment(comment);
    }

    private static LocalDate toLocalDate(Object raw) {
        if (raw == null) {
            return null;
        }
        if (raw instanceof java.sql.Date) {
            return ((java.sql.Date) raw).toLocalDate();
        }
        if (raw instanceof java.util.Date) {
            return new java.sql.Date(((java.util.Date) raw).getTime()).toLocalDate();
        }
        String s = String.valueOf(raw).trim();
        if (s.isEmpty()) {
            return null;
        }
        try {
            return LocalDate.parse(s);
        } catch (RuntimeException ignored) {
            return PpPeriodHeader.parseWeekLabel(s);
        }
    }
}
