package com.pva.service;

import org.apache.poi.ss.formula.FormulaParser;
import org.apache.poi.ss.formula.FormulaRenderer;
import org.apache.poi.ss.formula.FormulaType;
import org.apache.poi.ss.formula.ptg.AreaPtgBase;
import org.apache.poi.ss.formula.ptg.Ptg;
import org.apache.poi.ss.formula.ptg.RefPtgBase;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFEvaluationWorkbook;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCols;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTRow;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTSheetFormatPr;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTWorksheet;

import java.util.HashMap;
import java.util.Map;

/**
 * 跨工作簿复制 Sheet / 行。
 *
 * <p>MC 增量合并的基础件：把「个人视图里的追加区」「导入的 sheet」搬进
 * 合并视图。POI 的 CellStyle 不能跨簿复用，这里按源样式建一份克隆并缓存。</p>
 *
 * <p>公式口径：MC 贴的行 / 导入的 Excel 里，引用本工作簿内其它 sheet 的公式
 * 保留；引用外部工作簿的公式（跨簿后必然断链）转成缓存值。</p>
 */
public final class ArrivalPlanSheetCopier {

    private ArrivalPlanSheetCopier() {
    }

    /** 跨簿 sheet 复制用的样式桥：源簿样式 → 目标簿样式。 */
    public static final class StyleBridge {
        private final Workbook target;
        private final Workbook source;
        private final Map<Integer, CellStyle> cache = new HashMap<Integer, CellStyle>();

        public StyleBridge(Workbook target, Workbook source) {
            this.target = target;
            this.source = source;
        }

        public CellStyle bridge(CellStyle style) {
            if (style == null) {
                return null;
            }
            int idx = style.getIndex();
            CellStyle hit = cache.get(idx);
            if (hit != null) {
                return hit;
            }
            CellStyle next = target.createCellStyle();
            next.cloneStyleFrom(style);
            cache.put(idx, next);
            return next;
        }

        public Font bridgeFont(Font font) {
            if (font == null) {
                return null;
            }
            Font next = target.createFont();
            next.setBold(font.getBold());
            next.setItalic(font.getItalic());
            next.setUnderline(font.getUnderline());
            next.setFontHeightInPoints(font.getFontHeightInPoints());
            next.setFontName(font.getFontName());
            try {
                next.setColor(font.getColor());
            } catch (Exception ignore) {
                // 特殊颜色取不到就用默认
            }
            return next;
        }
    }

    /** 把 source 的 [fromRow, toRow] 追加到 target 末尾，返回新末行（0-based）。 */
    public static int appendRows(Sheet target, Sheet source, int fromRow, int toRow) {
        int start = target.getPhysicalNumberOfRows() == 0 ? 0 : target.getLastRowNum() + 1;
        return appendRows(target, source, fromRow, toRow, start);
    }

    /**
     * 把 source 的 [fromRow, toRow] 写到 target 从 targetStartRow 开始的位置。
     *
     * <p>MC 合并必须显式给起点：基表可能有几百行只有样式的空白行，
     * 按 {@code getLastRowNum()+1} 追加会把数据甩到几百行以后。</p>
     *
     * <p><b>粘贴落格</b>：只按物理行列号对应（A→A、C→C，第 r 行→第 r 行），
     * 不看当前是否折叠/隐藏，绝不按「可见列序」重排。</p>
     */
    public static int appendRows(Sheet target, Sheet source, int fromRow, int toRow,
                                  int targetStartRow) {
        StyleBridge bridge = new StyleBridge(target.getWorkbook(), source.getWorkbook());
        int offset = Math.max(0, targetStartRow);
        for (int r = fromRow; r <= toRow; r++) {
            Row src = source.getRow(r);
            // 空白行也保留占位：MC 可能从第 5 行开始填、前面留空，
            // 如果把空行跳过，合并后行号会被压扁，看起来像数据串位。
            Row dst = target.createRow(offset);
            if (src != null) {
                copyRowLayout(src, dst);
                for (int c = 0; c < src.getLastCellNum(); c++) {
                    Cell sc = src.getCell(c);
                    if (sc == null) {
                        continue;
                    }
                    Cell dc = dst.createCell(c);
                    dc.setCellStyle(bridge.bridge(sc.getCellStyle()));
                    copyCellValue(sc, dc);
                }
            }
            offset++;
        }
        return offset - 1;
    }

    /** 跨簿复制整张 sheet；内部公式保留，外链公式转缓存值。 */
    public static Sheet copySheet(Workbook targetWb, Sheet source, String newName) {
        Sheet dst = targetWb.createSheet(newName);
        StyleBridge bridge = new StyleBridge(targetWb, source.getWorkbook());
        for (int r = source.getFirstRowNum(); r <= source.getLastRowNum(); r++) {
            Row src = source.getRow(r);
            if (src == null) {
                continue;
            }
            Row dstRow = dst.createRow(r);
            copyRowLayout(src, dstRow);
            for (int c = 0; c < src.getLastCellNum(); c++) {
                Cell sc = src.getCell(c);
                if (sc == null) {
                    continue;
                }
                Cell dc = dstRow.createCell(c);
                dc.setCellStyle(bridge.bridge(sc.getCellStyle()));
                copyCellValue(sc, dc);
            }
        }
        for (int i = 0; i < source.getNumMergedRegions(); i++) {
            CellRangeAddress region = source.getMergedRegion(i);
            try {
                dst.addMergedRegion(new CellRangeAddress(
                        region.getFirstRow(), region.getLastRow(),
                        region.getFirstColumn(), region.getLastColumn()));
            } catch (Exception ignore) {
                // 与既有区域重叠时 POI 会抛，忽略这一块
            }
        }
        copyColumnLayouts(source, dst);
        return dst;
    }

    /**
     * 行/列的实际隐藏、折叠、分组层级原样带走。
     *
     * <p>粘贴是否串列只看真实列号；这里绝不能因为源表折叠或目标表展开就
     * 重新排隐藏状态。</p>
     */
    private static void copyRowLayout(Row src, Row dst) {
        dst.setHeight(src.getHeight());
        if (!(src instanceof XSSFRow) || !(dst instanceof XSSFRow)) {
            return;
        }
        CTRow s = ((XSSFRow) src).getCTRow();
        CTRow d = ((XSSFRow) dst).getCTRow();
        d.setHidden(s.getHidden());
        d.setCollapsed(s.getCollapsed());
        d.setOutlineLevel(s.getOutlineLevel());
    }

    /** 列宽与隐藏/折叠状态都从源表原样复制，按实际列落位。 */
    private static void copyColumnLayouts(Sheet source, Sheet dst) {
        if (!(source instanceof XSSFSheet) || !(dst instanceof XSSFSheet)) {
            return;
        }
        CTWorksheet srcWs = ((XSSFSheet) source).getCTWorksheet();
        CTWorksheet dstWs = ((XSSFSheet) dst).getCTWorksheet();
        if (srcWs.isSetSheetFormatPr()) {
            CTSheetFormatPr srcFmt = srcWs.getSheetFormatPr();
            CTSheetFormatPr dstFmt = dstWs.isSetSheetFormatPr()
                    ? dstWs.getSheetFormatPr() : dstWs.addNewSheetFormatPr();
            if (srcFmt.isSetDefaultColWidth()) {
                dstFmt.setDefaultColWidth(srcFmt.getDefaultColWidth());
            }
            if (srcFmt.isSetBaseColWidth()) {
                dstFmt.setBaseColWidth(srcFmt.getBaseColWidth());
            }
            dstFmt.setDefaultRowHeight(srcFmt.getDefaultRowHeight());
            if (srcFmt.isSetCustomHeight()) {
                dstFmt.setCustomHeight(srcFmt.getCustomHeight());
            }
        }
        while (dstWs.sizeOfColsArray() > 0) {
            dstWs.removeCols(0);
        }
        for (CTCols srcCols : srcWs.getColsArray()) {
            CTCols dstCols = dstWs.addNewCols();
            for (CTCol sc : srcCols.getColArray()) {
                CTCol dc = dstCols.addNewCol();
                dc.setMin(sc.getMin());
                dc.setMax(sc.getMax());
                if (sc.isSetWidth()) {
                    dc.setWidth(sc.getWidth());
                }
                if (sc.isSetCustomWidth()) {
                    dc.setCustomWidth(sc.getCustomWidth());
                }
                dc.setHidden(sc.getHidden());
                dc.setCollapsed(sc.getCollapsed());
                dc.setOutlineLevel(sc.getOutlineLevel());
            }
        }
    }

    /**
     * 单元格复制：内部公式保留，并按源格 → 目标格的位移做 Excel 式相对引用平移。
     *
     * <p>例：源格在第 100 行，公式 {@code X100}；目标格在第 200 行，公式变为
     * {@code X200}。{@code $X$100}、{@code X$100} 的绝对部分不跟着变。</p>
     *
     * <p>跨簿临时搬到「__MC行」再搬回汇总时，每次搬运都按相对位移调整，
     * 两次调整会抵消；多人合并导致行号整体后移时，公式也会跟着自己的行走。</p>
     */
    private static void copyCellValue(Cell src, Cell dst) {
        if (src.getCellType() == CellType.FORMULA) {
            String f = src.getCellFormula();
            if (f != null && !ArrivalPlanUploadFormulaNormalizer.isExternalFormula(f)) {
                String moved = translateFormula(src, dst, f);
                if (setFormula(dst, moved)) {
                    return;
                }
            }
            copyAsCachedValue(src, dst);
            return;
        }
        copyAsCachedValue(src, dst);
    }

    /** 按目标格相对源格的位移，平移公式里的相对引用；失败时原样保留。 */
    static String translateFormula(Cell src, Cell dst, String formula) {
        if (src == null || dst == null || formula == null || formula.isEmpty()) {
            return formula;
        }
        int rowDelta = dst.getRowIndex() - src.getRowIndex();
        int colDelta = dst.getColumnIndex() - src.getColumnIndex();
        if (rowDelta == 0 && colDelta == 0) {
            return formula;
        }
        Workbook wb = src.getSheet() == null ? null : src.getSheet().getWorkbook();
        if (!(wb instanceof XSSFWorkbook)) {
            return formula;
        }
        try {
            XSSFWorkbook xwb = (XSSFWorkbook) wb;
            XSSFEvaluationWorkbook eval = XSSFEvaluationWorkbook.create(xwb);
            int sheetIndex = xwb.getSheetIndex(src.getSheet());
            Ptg[] tokens = FormulaParser.parse(formula, eval, FormulaType.CELL, sheetIndex);
            boolean changed = false;
            for (Ptg token : tokens) {
                if (token instanceof RefPtgBase) {
                    RefPtgBase ref = (RefPtgBase) token;
                    if (ref.isRowRelative() && shiftRow(ref.getRow(), rowDelta) != ref.getRow()) {
                        ref.setRow(shiftRow(ref.getRow(), rowDelta));
                        changed = true;
                    }
                    if (ref.isColRelative() && shiftCol(ref.getColumn(), colDelta) != ref.getColumn()) {
                        ref.setColumn(shiftCol(ref.getColumn(), colDelta));
                        changed = true;
                    }
                } else if (token instanceof AreaPtgBase) {
                    AreaPtgBase area = (AreaPtgBase) token;
                    if (area.isFirstRowRelative() && shiftRow(area.getFirstRow(), rowDelta) != area.getFirstRow()) {
                        area.setFirstRow(shiftRow(area.getFirstRow(), rowDelta));
                        changed = true;
                    }
                    if (area.isLastRowRelative() && shiftRow(area.getLastRow(), rowDelta) != area.getLastRow()) {
                        area.setLastRow(shiftRow(area.getLastRow(), rowDelta));
                        changed = true;
                    }
                    if (area.isFirstColRelative() && shiftCol(area.getFirstColumn(), colDelta) != area.getFirstColumn()) {
                        area.setFirstColumn(shiftCol(area.getFirstColumn(), colDelta));
                        changed = true;
                    }
                    if (area.isLastColRelative() && shiftCol(area.getLastColumn(), colDelta) != area.getLastColumn()) {
                        area.setLastColumn(shiftCol(area.getLastColumn(), colDelta));
                        changed = true;
                    }
                }
            }
            return changed ? FormulaRenderer.toFormulaString(eval, tokens) : formula;
        } catch (Exception e) {
            // 公式解析不了时宁可原样保留，也不要把公式丢成值。
            return formula;
        }
    }

    private static int shiftRow(int row, int delta) {
        long next = (long) row + delta;
        return next < 0 || next > 1048575 ? row : (int) next;
    }

    private static int shiftCol(int col, int delta) {
        long next = (long) col + delta;
        return next < 0 || next > 16383 ? col : (int) next;
    }

    /** 优先走 POI；跨簿临时表缺引用 Sheet 时，直接写 OOXML 公式节点保底。 */
    private static boolean setFormula(Cell dst, String formula) {
        try {
            dst.setCellFormula(formula);
            return true;
        } catch (Exception ignore) {
            // 目标簿暂时没有公式引用的 Sheet（例如 __MC行），不能因此把公式转值。
        }
        if (!(dst instanceof XSSFCell)) {
            return false;
        }
        try {
            XSSFCell cell = (XSSFCell) dst;
            org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCell ct = cell.getCTCell();
            if (ct.isSetF()) {
                ct.unsetF();
            }
            ct.addNewF().setStringValue(formula);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static void copyAsCachedValue(Cell src, Cell dst) {
        try {
            CellType t = src.getCellType() == CellType.FORMULA
                    ? src.getCachedFormulaResultType() : src.getCellType();
            if (t == CellType.NUMERIC) {
                dst.setCellValue(src.getNumericCellValue());
            } else if (t == CellType.STRING) {
                dst.setCellValue(src.getStringCellValue());
            } else if (t == CellType.BOOLEAN) {
                dst.setCellValue(src.getBooleanCellValue());
            } else {
                dst.setBlank();
            }
        } catch (Exception e) {
            dst.setBlank();
        }
    }
}
