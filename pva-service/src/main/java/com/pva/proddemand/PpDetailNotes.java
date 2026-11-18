package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Comment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.model.CommentsTable;
import org.apache.poi.xssf.usermodel.XSSFClientAnchor;
import org.apache.poi.xssf.usermodel.XSSFComment;
import org.apache.poi.xssf.usermodel.XSSFDrawing;
import org.apache.poi.xssf.usermodel.XSSFRichTextString;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFVMLDrawing;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTComments;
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
    private static final int DETAIL_HEADER_ROW = PpPlanSheetRows.HEADER_ROW_1;
    private static final int DETAIL_DATA_START = PpPlanSheetRows.DATA_START_ROW_1;
    /** 本次导出要写上的批注。key = excel 行(1-based) + tab + 列(1-based)。null 表示不是这次导出。 */
    private static final ThreadLocal<Map<String, String>> EXPORT_MARKS = new ThreadLocal<>();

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
        Map<String, String> marked = EXPORT_MARKS.get();
        if (marked != null) {
            writeMarked(xssf, marked);
            return;
        }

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

    /** 一次导出开始前清空，避免上一次的批注串到这次。 */
    static void beginExport() {
        EXPORT_MARKS.set(new LinkedHashMap<>());
    }

    /**
     * 把这一行每个有批注的周列记下来。写出时按这个格子挂批注，不再回头用单元格文字对一遍。
     */
    static void markWeekNotes(int excelRow1, Map<LocalDate, Integer> dateToCol, Map<LocalDate, String> notes) {
        if (notes == null || notes.isEmpty() || EXPORT_MARKS.get() == null) {
            return;
        }
        for (Map.Entry<LocalDate, String> note : notes.entrySet()) {
            Integer col1 = dateToCol == null ? null : dateToCol.get(note.getKey());
            if (col1 == null || col1 < 1) {
                col1 = PpDetailWeekColumns.columnForWeekDate(note.getKey(), dateToCol, null);
            }
            markCell(excelRow1, col1 == null ? -1 : col1, note.getValue());
        }
    }

    static void markCell(int excelRow1, int col1, String text) {
        Map<String, String> marks = EXPORT_MARKS.get();
        String note = normalize(text);
        if (marks == null || excelRow1 < 1 || col1 < 1 || note.isEmpty()) {
            return;
        }
        marks.put(excelRow1 + "\t" + col1, note);
    }

    /** 取出本次全部批注并结束记录。没有 beginExport 时返回 null。 */
    static Map<String, String> drainExportMarks() {
        Map<String, String> marks = EXPORT_MARKS.get();
        EXPORT_MARKS.remove();
        return marks;
    }

    static void writeMarked(XSSFSheet sheet, Map<String, String> marks) {
        if (sheet == null || marks == null || marks.isEmpty()) {
            return;
        }
        XSSFDrawing drawing = sheet.getDrawingPatriarch();
        if (drawing == null) {
            drawing = sheet.createDrawingPatriarch();
        }
        for (Map.Entry<String, String> mark : marks.entrySet()) {
            int tab = mark.getKey().indexOf('\t');
            if (tab <= 0) {
                continue;
            }
            int excelRow1 = Integer.parseInt(mark.getKey().substring(0, tab));
            int col1 = Integer.parseInt(mark.getKey().substring(tab + 1));
            Row row = sheet.getRow(excelRow1 - 1);
            if (row == null) {
                row = sheet.createRow(excelRow1 - 1);
            }
            Cell cell = row.getCell(col1 - 1);
            if (cell == null) {
                cell = row.createCell(col1 - 1);
            }
            putComment(drawing, cell, col1 - 1, excelRow1 - 1, mark.getValue());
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
        Cell cell = row.getCell(col0);
        if (cell != null && cell.getCellType() == CellType.FORMULA) {
            return "";
        }
        return com.pva.excel.CellValues.rawCellText(cell).trim();
    }

    private static String norm(Object value) {
        return PpPlanScope.normalizeName(value == null ? "" : String.valueOf(value));
    }

    /** 删掉模板上全部批注（含项目名称列和空白行），再只按库内周日期重写。 */
    static void dropTemplateComments(XSSFSheet sheet) {
        if (sheet == null) {
            return;
        }
        // 1. 删除单元格上的批注引用。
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
        // 2. 清空 comments.xml 里的旧批注条目与作者。
        try {
            java.lang.reflect.Method getCommentsTable = XSSFSheet.class.getDeclaredMethod("getCommentsTable", boolean.class);
            getCommentsTable.setAccessible(true);
            Object comments = getCommentsTable.invoke(sheet, false);
            if (comments instanceof CommentsTable) {
                CTComments ctc = ((CommentsTable) comments).getCTComments();
                if (ctc != null) {
                    if (ctc.getCommentList() != null && ctc.getCommentList().getCommentList() != null) {
                        ctc.getCommentList().getCommentList().clear();
                    }
                    if (ctc.getAuthors() != null && ctc.getAuthors().getAuthorList() != null) {
                        ctc.getAuthors().getAuthorList().clear();
                    }
                }
            }
        } catch (Exception ignored) {
            // 模板没有 comments part
        }
        // 3. 清空 VML drawing 里的旧批注图形（红色小三角）。
        try {
            XSSFVMLDrawing vml = sheet.getVMLDrawing(false);
            if (vml != null) {
                org.apache.xmlbeans.XmlObject doc = vml.getDocument();
                if (doc != null) {
                    org.w3c.dom.Node root = doc.getDomNode();
                    if (root != null && root.hasChildNodes()) {
                        org.w3c.dom.NodeList children = root.getChildNodes();
                        for (int i = children.getLength() - 1; i >= 0; i--) {
                            org.w3c.dom.Node child = children.item(i);
                            String name = child.getLocalName();
                            if (name == null || name.isEmpty()) {
                                name = child.getNodeName();
                            }
                            if ("shape".equals(name)) {
                                root.removeChild(child);
                            }
                        }
                    }
                }
            }
        } catch (Exception ignored) {
            // 模板没有 VML drawing
        }
    }

    /**
     * 新建批注。批注框放在格子右侧（Excel 常规位置）。
     * Excel 画批注框只认 VML style 里的 margin-left/top、width、height（POI 不写，框就画不出来），
     * 引导线跟随 x:Anchor。两处都按格子坐标写死。
     */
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
        positionBox(comment, cell, col0, row0);
        cell.setCellComment(comment);
    }

    /** 批注框位置：从格子右侧第一个可见列起 3 列宽、4 行高（Excel 自己也这么摆）。 */
    private static void positionBox(XSSFComment comment, Cell cell, int col0, int row0) {
        int fromCol = firstVisibleColumn(cell.getSheet(), DETAIL_HEADER_ROW,
                PpWeekWindow.editableFrom(PpWeekWindow.today()), col0 + 1);
        int toCol = fromCol + 3;
        int fromRow = row0;
        int toRow = row0 + 4;
        int dx = 15;
        int dy = 10;
        try {
            java.lang.reflect.Field field = XSSFComment.class.getDeclaredField("_vmlShape");
            field.setAccessible(true);
            Object raw = field.get(comment);
            if (!(raw instanceof com.microsoft.schemas.vml.CTShape)) {
                return;
            }
            com.microsoft.schemas.vml.CTShape shape = (com.microsoft.schemas.vml.CTShape) raw;
            XSSFSheet sheet = (XSSFSheet) cell.getSheet();
            // 隐藏列画不出来，按 0 计（Excel 计算自身批注框同样如此）。
            // 导出后 ZipPost 还会把早于本周可编辑周的周列折叠隐藏，这里按同一规则预判。
            java.time.LocalDate keepFrom = PpWeekWindow.editableFrom(PpWeekWindow.today());
            double leftPt = pxToPt(visibleColumnsPx(sheet, DETAIL_HEADER_ROW, keepFrom, 0, fromCol)) + pxToPt(dx);
            double topPt = rowsPt(sheet, 0, fromRow) + pxToPt(dy);
            double widthPt = pxToPt(visibleColumnsPx(sheet, DETAIL_HEADER_ROW, keepFrom, fromCol, toCol)) + pxToPt(15 - dx);
            double heightPt = rowsPt(sheet, fromRow, toRow) + pxToPt(16 - dy);
            String style = "position:absolute;margin-left:" + trim(leftPt) + "pt;margin-top:" + trim(topPt)
                    + "pt;width:" + trim(widthPt) + "pt;height:" + trim(heightPt)
                    + "pt;z-index:" + ((row0 + 1) * 128 + col0) + ";visibility:hidden";
            shape.setStyle(style);
            com.microsoft.schemas.office.excel.CTClientData client = shape.getClientDataArray(0);
            client.setAnchorArray(0,
                    fromCol + ", " + dx + ", " + fromRow + ", " + dy + ", " + toCol + ", 15, " + toRow + ", 16");
        } catch (ReflectiveOperationException ex) {
            log.warn("pp note box position failed: {}", ex.toString());
        }
    }

    /** 格子右侧第一个未隐藏列（折叠的周列按不可见跳过）。 */
    private static int firstVisibleColumn(Sheet sheet, int headerRow1, java.time.LocalDate keepFrom, int fromCol0) {
        int c = fromCol0;
        while (c < fromCol0 + 200 && columnCollapsed(sheet, headerRow1, keepFrom, c)) {
            c++;
        }
        return c;
    }

    /** 导出后这列会不会被折叠隐藏：早于本周可编辑周的周列，或本身已隐藏的列。 */
    private static boolean columnCollapsed(Sheet sheet, int headerRow1, java.time.LocalDate keepFrom, int col0) {
        if (sheet.isColumnHidden(col0)) {
            return true;
        }
        java.time.LocalDate week = PpDetailExportFormulas.weekDateAtColumn(sheet, headerRow1, col0);
        return week != null && week.isBefore(keepFrom);
    }

    /** [from, to) 可见列像素宽合计（隐藏/将被折叠的列按 0）。 */
    private static int visibleColumnsPx(XSSFSheet sheet, int headerRow1, java.time.LocalDate keepFrom, int from, int to) {
        int px = 0;
        for (int c = from; c < to; c++) {
            if (!columnCollapsed(sheet, headerRow1, keepFrom, c)) {
                px += Math.max(sheet.getColumnWidthInPixels(c), 0);
            }
        }
        return px;
    }

    /** [from, to) 行高（pt）合计。 */
    private static double rowsPt(XSSFSheet sheet, int from, int to) {
        double pt = 0;
        for (int r = from; r < to; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                pt += sheet.getDefaultRowHeightInPoints();
            } else if (row.getZeroHeight()) {
                // 隐藏行画不出来，按 0 计
            } else {
                pt += row.getHeightInPoints();
            }
        }
        return pt;
    }

    private static double pxToPt(int px) {
        return px * 0.75d;
    }

    private static double pxToPt(double px) {
        return px * 0.75d;
    }

    private static String trim(double v) {
        return String.valueOf(Math.round(v * 10d) / 10d);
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
