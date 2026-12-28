package com.pva.dataclean;

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackageAccess;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Comment;
import org.apache.poi.ss.usermodel.CreationHelper;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Drawing;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFClientAnchor;
import org.apache.poi.xssf.usermodel.XSSFRichTextString;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCols;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTOutlinePr;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTPane;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTSheetFormatPr;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTSheetView;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTSheetViews;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTWorksheet;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.io.IOException;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 数据清洗后：比对「光学投产汇总」与上一版（同用户上一份清洗存档），
 * 插入 Sheet「光学投产汇总变更」。
 *
 * <p>仅读取名为 {@value #SHEET_DEMAND} 的工作表；即使文件里已有 {@value #CHANGE_SHEET}，
 * 也不会拿变更表参与比对。上一版存档同理。</p>
 */
@Service
public class DataCleanMpDemandDiffService {

    private static final Logger log = LoggerFactory.getLogger(DataCleanMpDemandDiffService.class);

    static final String CHANGE_SHEET = "光学投产汇总变更";
    private static final String SHEET_DEMAND = "光学投产汇总";
    private static final int HEADER_ROWS = 4;
    private static final int DATA_START_ROW = 4;
    private static final int COL_MODEL = 1;
    private static final int COL_FACTORY = 5;
    private static final int COL_TYPE = 7;
    private static final int COL_QTY_START = 8;
    private static final int IDENTITY_COLS = 8;
    /** Excel 第 2 行「已投」等说明行（0-based = 1）。 */
    private static final int ROW_YITOU = 1;

    private static final Pattern REL_TAG = Pattern.compile("(?is)<Relationship\\b[^>]*/>");
    private static final Pattern SHEET_TAG = Pattern.compile("(?is)<sheet\\b[^>]*/>");
    private static final Pattern ATTR = Pattern.compile("(\\w+)=\"([^\"]*)\"");

    @Value("${pva.data-clean.demand-diff-enabled:true}")
    private boolean enabled;

    @Value("${pva.data-clean.demand-diff-max-sheet-mb:96}")
    private int maxSheetMb;

    @Value("${pva.data-clean.demand-diff-previous-path:}")
    private String configuredPreviousPath;

    @Autowired
    private DataCleanArchiveStore archiveStore;

    public Map<String, Object> appendChangeSheet(Path cleanedWorkbook,
                                                  String uploader,
                                                  String sourceFileName,
                                                  DataCleanXlsxService.Stats stats) throws IOException {
        if (!enabled || cleanedWorkbook == null || !Files.isRegularFile(cleanedWorkbook)) {
            return null;
        }
        if (!DataCleanRdDemandWorkbook.isRdDemandFileName(sourceFileName)) {
            return null;
        }
        if (!workbookHasSheet(cleanedWorkbook, SHEET_DEMAND)) {
            stats.warnings.add("未找到「光学投产汇总」表，已跳过版本差异比对");
            return null;
        }
        long sheetBytes = uncompressedSheetBytes(cleanedWorkbook, SHEET_DEMAND);
        long maxBytes = Math.max(8, maxSheetMb) * 1024L * 1024L;
        if (sheetBytes > maxBytes) {
            stats.warnings.add("「光学投产汇总」解压约 "
                    + DataCleanArchiveStore.humanSize(sheetBytes) + "，超过上限 "
                    + maxSheetMb + "MB，已跳过「光学投产汇总变更」");
            return null;
        }

        Path previous = resolvePreviousPath(uploader, sourceFileName);
        if (previous == null) {
            return skipDiff(stats, "no_previous",
                    "光学投产汇总变更：库内尚无上一份 RD 物料总需求清洗档，本次仅清洗；"
                            + "从下一次上传起将自动与最近一次清洗结果比对");
        }
        if (!workbookHasSheet(previous, SHEET_DEMAND)) {
            stats.warnings.add("上一版存档里没有「光学投产汇总」，未生成变更表");
            return summary(false, "previous_missing_demand", 0, null);
        }

        Path outTmp = Files.createTempFile("dc-demand-diff-", ".xlsx");
        Path slimCur = Files.createTempFile("dc-demand-cur-", ".xlsx");
        Path slimPrev = Files.createTempFile("dc-demand-prev-", ".xlsx");
        Path slimOut = Files.createTempFile("dc-demand-slim-", ".xlsx");
        try {
            ZipSecureFile.setMinInflateRatio(0.001);
            // 比对算法仍用原来的 POI 读表；只抽出「光学投产汇总」，避免整本 RD 总需求进堆
            DataCleanSlimWorkbook.extractSheet(cleanedWorkbook, SHEET_DEMAND, slimCur);
            DataCleanSlimWorkbook.extractSheet(previous, SHEET_DEMAND, slimPrev);
            DemandGrid cur = readDemandSheet(slimCur);
            DemandGrid prev = readDemandSheet(slimPrev);
            int diffCells = writeDiffIntoWorkbook(slimCur, slimOut, cur, prev);
            DataCleanSlimWorkbook.mergeChangeSheet(
                    cleanedWorkbook, slimOut, SHEET_DEMAND, CHANGE_SHEET, outTmp);
            Files.move(outTmp, cleanedWorkbook, StandardCopyOption.REPLACE_EXISTING);
            outTmp = null;
            String prevLabel = previous.getFileName().toString();
            stats.warnings.add("已生成「光学投产汇总变更」：对比上一版「" + prevLabel
                    + "」，标红 " + diffCells + " 个数量格");
            return summary(true, null, diffCells, prevLabel);
        } catch (Exception ex) {
            log.warn("光学投产汇总变更失败: {}", ex.toString(), ex);
            stats.warnings.add("生成「光学投产汇总变更」失败：" + ex.getMessage());
            Map<String, Object> m = summary(false, "error", 0, null);
            m.put("message", ex.getMessage());
            return m;
        } finally {
            if (outTmp != null) {
                Files.deleteIfExists(outTmp);
            }
            Files.deleteIfExists(slimCur);
            Files.deleteIfExists(slimPrev);
            Files.deleteIfExists(slimOut);
        }
    }

    private Path resolvePreviousPath(String uploader, String sourceFileName) throws IOException {
        if (StringUtils.hasText(configuredPreviousPath)) {
            Path p = Path.of(configuredPreviousPath.trim()).toAbsolutePath().normalize();
            if (Files.isRegularFile(p)) {
                return p;
            }
            log.warn("配置的 demand-diff-previous-path 不存在: {}", p);
        }
        if (archiveStore == null) {
            return null;
        }
        return archiveStore.findPreviousRdDemand(uploader, sourceFileName);
    }

    private static Map<String, Object> skipDiff(DataCleanXlsxService.Stats stats,
                                                String reason, String message) {
        if (stats != null && message != null && !message.isEmpty()) {
            stats.warnings.add(message);
        }
        Map<String, Object> m = summary(false, reason, 0, null);
        if (message != null) {
            m.put("message", message);
        }
        return m;
    }

    private static Map<String, Object> summary(boolean compared, String reason,
                                               int diffCells, String prevLabel) {
        Map<String, Object> m = new LinkedHashMap<String, Object>();
        m.put("compared", Boolean.valueOf(compared));
        if (reason != null) {
            m.put("reason", reason);
        }
        if (compared) {
            m.put("diffCells", Integer.valueOf(diffCells));
            m.put("previousFile", prevLabel);
        }
        return m;
    }

    private int writeDiffIntoWorkbook(Path source, Path dest, DemandGrid cur, DemandGrid prev)
            throws Exception {
        int[] diffCells = new int[]{0};
        try (OPCPackage pkg = OPCPackage.open(source.toFile(), PackageAccess.READ_WRITE);
             XSSFWorkbook wb = new XSSFWorkbook(pkg)) {
            removeSheetIfExists(wb, CHANGE_SHEET);
            int afterIdx = wb.getSheetIndex(SHEET_DEMAND);
            if (afterIdx < 0) {
                throw new IllegalStateException("缺少光学投产汇总");
            }
            Sheet src = wb.getSheet(SHEET_DEMAND);
            Sheet diff = wb.createSheet(CHANGE_SHEET);
            int newIdx = wb.getSheetIndex(diff);
            if (newIdx != afterIdx + 1) {
                wb.setSheetOrder(CHANGE_SHEET, afterIdx + 1);
            }

            CellStyle upFill = createSolidFill(wb, IndexedColors.GREEN);
            CellStyle downFill = createSolidFill(wb, IndexedColors.RED);
            QtyStyles qtyStyles = new QtyStyles(wb, upFill, downFill);
            CreationHelper factory = wb.getCreationHelper();
            Drawing<?> drawing = diff.createDrawingPatriarch();

            int maxCol = Math.max(cur.lastCol, lastCellNum(src));
            for (int r = 0; r < HEADER_ROWS; r++) {
                copyHeaderRow(src, diff, r, maxCol);
            }
            List<String> keys = mergedKeys(cur, prev);
            compactDataRows(src, diff, keys, cur, prev, maxCol, qtyStyles, drawing, factory,
                    diffCells);
            if (src instanceof XSSFSheet && diff instanceof XSSFSheet) {
                copyDemandSheetChrome((XSSFSheet) src, (XSSFSheet) diff);
            }

            try (OutputStream os = Files.newOutputStream(dest)) {
                wb.write(os);
            }
            return diffCells[0];
        }
    }

    private void compactDataRows(Sheet src, Sheet diff, List<String> keys,
                                 DemandGrid cur, DemandGrid prev, int maxCol, QtyStyles qtyStyles,
                                 Drawing<?> drawing, CreationHelper factory, int[] diffCells) {
        // 删除原有数据区再按顺序重写
        for (int r = diff.getLastRowNum(); r >= DATA_START_ROW; r--) {
            Row row = diff.getRow(r);
            if (row != null) {
                diff.removeRow(row);
            }
        }
        int outRow = DATA_START_ROW;
        for (String key : keys) {
            RowData curRow = cur.rowByKey.get(key);
            RowData prevRow = prev.rowByKey.get(key);
            if (curRow != null) {
                Row dest = diff.createRow(outRow);
                Row from = src.getRow(curRow.sheetRowIndex);
                if (from != null) {
                    dest.setHeight(from.getHeight());
                    copyRowOutline(from, dest);
                }
                fillDataRow(dest, from, maxCol, cur, prev, curRow, prevRow, qtyStyles, drawing,
                        factory, diffCells);
            } else if (prevRow != null) {
                writeRemovedRow(diff, outRow, prevRow, prev.colIndexBySig, cur.colIndexBySig,
                        qtyStyles, drawing, factory, diffCells);
            }
            outRow++;
        }
    }

    private void fillDataRow(Row dest, Row from, int maxCol, DemandGrid cur, DemandGrid prevGrid,
                             RowData curRow, RowData prevRow, QtyStyles qtyStyles,
                             Drawing<?> drawing, CreationHelper factory, int[] diffCells) {
        for (int c = 0; c < maxCol; c++) {
            Cell dc = dest.createCell(c);
            Cell sc = from == null ? null : from.getCell(c);
            if (sc != null) {
                if (c >= COL_QTY_START && isNumericCell(sc)) {
                    dc.setCellValue(qtyLong(sc));
                    dc.setCellStyle(qtyStyles.plain);
                } else {
                    copyCellValue(sc, dc);
                    try {
                        dc.setCellStyle(sc.getCellStyle());
                    } catch (Exception ignore) {
                        // 样式索引偶发失效时忽略
                    }
                }
            }
            if (c >= COL_QTY_START) {
                String sig = cur.sigForCol(c);
                if (sig == null) {
                    continue;
                }
                BigDecimal curVal = curRow.numAt(c);
                BigDecimal prevVal = BigDecimal.ZERO;
                if (prevRow != null) {
                    Integer pc = prevGrid == null ? null : prevGrid.colIndexBySig.get(sig);
                    if (pc != null) {
                        prevVal = prevRow.numAt(pc.intValue());
                    }
                }
                BigDecimal delta = curVal.subtract(prevVal);
                if (delta.compareTo(BigDecimal.ZERO) != 0) {
                    dc.setCellValue(qtyLong(curVal));
                    dc.setCellStyle(delta.compareTo(BigDecimal.ZERO) > 0
                            ? qtyStyles.up : qtyStyles.down);
                    attachComment(drawing, factory, dc, commentForDelta(delta));
                    diffCells[0]++;
                }
            }
        }
    }

    private static void copyHeaderRow(Sheet src, Sheet diff, int srcRowIdx, int maxCol) {
        Row from = src.getRow(srcRowIdx);
        Row dest = diff.createRow(srcRowIdx);
        if (from != null) {
            dest.setHeight(from.getHeight());
            copyRowOutline(from, dest);
        }
        for (int c = 0; c < maxCol; c++) {
            Cell dc = dest.createCell(c);
            if (from != null) {
                Cell sc = from.getCell(c);
                if (sc != null) {
                    copyCellValue(sc, dc);
                    try {
                        dc.setCellStyle(sc.getCellStyle());
                    } catch (Exception ignore) {
                        // ignore
                    }
                }
            }
        }
    }

    private static List<String> mergedKeys(DemandGrid cur, DemandGrid prev) {
        List<String> keys = new ArrayList<String>(cur.rowOrder);
        Set<String> seen = new LinkedHashSet<String>(keys);
        for (String k : prev.rowOrder) {
            if (!seen.contains(k)) {
                keys.add(k);
                seen.add(k);
            }
        }
        return keys;
    }

    private void writeRemovedRow(Sheet diff, int destRowIdx, RowData prevRow,
                                 Map<String, Integer> prevColBySig,
                                 Map<String, Integer> curColBySig, QtyStyles qtyStyles,
                                 Drawing<?> drawing, CreationHelper factory, int[] diffCells) {
        Row row = diff.createRow(destRowIdx);
        for (int c = 0; c < IDENTITY_COLS; c++) {
            if (c == COL_FACTORY) {
                continue;
            }
            String text = prevRow.identity[c];
            if (text == null || text.isEmpty()) {
                if (c == COL_MODEL) {
                    text = prevRow.model;
                } else if (c == COL_TYPE) {
                    text = prevRow.type;
                }
            }
            if (text != null && !text.isEmpty()) {
                setText(row, c, text);
            }
        }
        Cell deleted = row.createCell(COL_FACTORY);
        deleted.setCellValue("已删除");
        deleted.setCellStyle(qtyStyles.down);
        for (Map.Entry<String, Integer> e : prevColBySig.entrySet()) {
            Integer curCol = curColBySig.get(e.getKey());
            if (curCol == null) {
                continue;
            }
            BigDecimal prevVal = prevRow.numAt(e.getValue().intValue());
            if (prevVal.compareTo(BigDecimal.ZERO) == 0) {
                continue;
            }
            Cell cell = row.createCell(curCol.intValue());
            cell.setCellValue(qtyLong(prevVal));
            cell.setCellStyle(qtyStyles.down);
            attachComment(drawing, factory, cell, "减少 " + plainQty(prevVal));
            diffCells[0]++;
        }
    }

    private static void setText(Row row, int col, String text) {
        row.createCell(col).setCellValue(text == null ? "" : text);
    }

    private static String commentForDelta(BigDecimal delta) {
        if (delta.compareTo(BigDecimal.ZERO) > 0) {
            return "增加 " + plainQty(delta);
        }
        return "减少 " + plainQty(delta.abs());
    }

    private static String plainQty(BigDecimal n) {
        return String.valueOf(qtyLong(n));
    }

    private static long qtyLong(BigDecimal n) {
        if (n == null) {
            return 0L;
        }
        return n.setScale(0, RoundingMode.HALF_UP).longValue();
    }

    private static long qtyLong(Cell cell) {
        return Math.round(cell.getNumericCellValue());
    }

    private static boolean isNumericCell(Cell cell) {
        if (cell == null) {
            return false;
        }
        if (cell.getCellType() == CellType.NUMERIC) {
            return true;
        }
        if (cell.getCellType() == CellType.FORMULA) {
            try {
                cell.getNumericCellValue();
                return true;
            } catch (Exception ex) {
                return false;
            }
        }
        return false;
    }

    /**
     * 从「光学投产汇总」克隆表头折叠体验：列分组（I 列起周期「+」）、冻结窗格、行分组等。
     * RD 总需求表里「已投」等第 2～4 行折叠主要靠列 {@code outlineLevel}/{@code hidden}/{@code collapsed}。
     */
    private static void copyDemandSheetChrome(XSSFSheet src, XSSFSheet diff) {
        CTWorksheet sw = src.getCTWorksheet();
        CTWorksheet dw = diff.getCTWorksheet();
        copySheetFormatPr(sw, dw);
        if (sw.isSetSheetPr() && sw.getSheetPr().isSetOutlinePr()) {
            if (!dw.isSetSheetPr()) {
                dw.addNewSheetPr();
            }
            CTOutlinePr op = sw.getSheetPr().getOutlinePr();
            CTOutlinePr dp = dw.getSheetPr().isSetOutlinePr()
                    ? dw.getSheetPr().getOutlinePr() : dw.getSheetPr().addNewOutlinePr();
            dp.setSummaryBelow(op.getSummaryBelow());
            dp.setSummaryRight(op.getSummaryRight());
            if (op.isSetShowOutlineSymbols()) {
                dp.setShowOutlineSymbols(op.getShowOutlineSymbols());
            }
            if (op.isSetApplyStyles()) {
                dp.setApplyStyles(op.getApplyStyles());
            }
        }
        copyColumnDefinitions(sw, dw);
        diff.setDisplayGuts(true);
        copyPrimarySheetView(sw, dw);
        for (int r = 0; r < HEADER_ROWS; r++) {
            copyRowOutline(src.getRow(r), diff.getRow(r));
        }
        Row yitouSrc = src.getRow(ROW_YITOU);
        Row yitouDiff = diff.getRow(ROW_YITOU);
        if (yitouSrc != null && yitouDiff != null) {
            copyRowOutline(yitouSrc, yitouDiff);
        }
    }

    private static void copySheetFormatPr(CTWorksheet sw, CTWorksheet dw) {
        if (!sw.isSetSheetFormatPr()) {
            return;
        }
        CTSheetFormatPr sfmt = sw.getSheetFormatPr();
        CTSheetFormatPr dfmt = dw.isSetSheetFormatPr() ? dw.getSheetFormatPr() : dw.addNewSheetFormatPr();
        if (sfmt.isSetDefaultColWidth()) {
            dfmt.setDefaultColWidth(sfmt.getDefaultColWidth());
        }
        if (sfmt.getDefaultRowHeight() > 0) {
            dfmt.setDefaultRowHeight(sfmt.getDefaultRowHeight());
        }
        if (sfmt.isSetOutlineLevelCol()) {
            dfmt.setOutlineLevelCol(sfmt.getOutlineLevelCol());
        }
        if (sfmt.isSetOutlineLevelRow()) {
            dfmt.setOutlineLevelRow(sfmt.getOutlineLevelRow());
        }
        if (sfmt.isSetCustomHeight()) {
            dfmt.setCustomHeight(sfmt.getCustomHeight());
        }
    }

    private static void copyColumnDefinitions(CTWorksheet sw, CTWorksheet dw) {
        if (sw.sizeOfColsArray() == 0) {
            return;
        }
        while (dw.sizeOfColsArray() > 0) {
            dw.removeCols(0);
        }
        CTCols srcCols = sw.getColsArray(0);
        CTCols dstCols = dw.addNewCols();
        for (CTCol sc : srcCols.getColArray()) {
            copyColDefinition(sc, dstCols.addNewCol());
        }
    }

    private static void copyColDefinition(CTCol from, CTCol to) {
        to.setMin(from.getMin());
        to.setMax(from.getMax());
        if (from.isSetWidth()) {
            to.setWidth(from.getWidth());
        }
        if (from.isSetStyle()) {
            to.setStyle(from.getStyle());
        }
        if (from.isSetCustomWidth()) {
            to.setCustomWidth(from.getCustomWidth());
        }
        if (from.isSetHidden()) {
            to.setHidden(from.getHidden());
        }
        if (from.isSetCollapsed()) {
            to.setCollapsed(from.getCollapsed());
        }
        if (from.isSetOutlineLevel()) {
            to.setOutlineLevel(from.getOutlineLevel());
        }
        if (from.isSetBestFit()) {
            to.setBestFit(from.getBestFit());
        }
        if (from.isSetPhonetic()) {
            to.setPhonetic(from.getPhonetic());
        }
    }

    private static void copyPrimarySheetView(CTWorksheet sw, CTWorksheet dw) {
        if (!sw.isSetSheetViews() || sw.getSheetViews().sizeOfSheetViewArray() == 0) {
            return;
        }
        CTSheetView ssv = sw.getSheetViews().getSheetViewArray(0);
        if (!dw.isSetSheetViews()) {
            dw.addNewSheetViews();
        }
        CTSheetViews dviews = dw.getSheetViews();
        CTSheetView dsv = dviews.sizeOfSheetViewArray() > 0
                ? dviews.getSheetViewArray(0) : dviews.addNewSheetView();
        if (ssv.isSetShowOutlineSymbols()) {
            dsv.setShowOutlineSymbols(ssv.getShowOutlineSymbols());
        }
        if (ssv.isSetShowGridLines()) {
            dsv.setShowGridLines(ssv.getShowGridLines());
        }
        if (ssv.isSetPane()) {
            CTPane sp = ssv.getPane();
            CTPane dp = dsv.isSetPane() ? dsv.getPane() : dsv.addNewPane();
            if (sp.isSetXSplit()) {
                dp.setXSplit(sp.getXSplit());
            }
            if (sp.isSetYSplit()) {
                dp.setYSplit(sp.getYSplit());
            }
            if (sp.isSetTopLeftCell()) {
                dp.setTopLeftCell(sp.getTopLeftCell());
            }
            if (sp.isSetActivePane()) {
                dp.setActivePane(sp.getActivePane());
            }
            if (sp.isSetState()) {
                dp.setState(sp.getState());
            }
        }
    }

    private static void copyRowOutline(Row from, Row to) {
        if (from == null || to == null) {
            return;
        }
        to.setZeroHeight(from.getZeroHeight());
        if (!(from instanceof XSSFRow) || !(to instanceof XSSFRow)) {
            return;
        }
        org.openxmlformats.schemas.spreadsheetml.x2006.main.CTRow fr =
                ((XSSFRow) from).getCTRow();
        org.openxmlformats.schemas.spreadsheetml.x2006.main.CTRow tr =
                ((XSSFRow) to).getCTRow();
        if (fr.isSetOutlineLevel()) {
            tr.setOutlineLevel(fr.getOutlineLevel());
        }
        if (fr.isSetHidden()) {
            tr.setHidden(fr.getHidden());
        }
        if (fr.isSetCollapsed()) {
            tr.setCollapsed(fr.getCollapsed());
        } else if (tr.isSetCollapsed()) {
            tr.unsetCollapsed();
        }
        if (!fr.isSetHidden() && tr.isSetHidden()) {
            tr.unsetHidden();
        }
    }

    private static final class QtyStyles {
        final CellStyle plain;
        final CellStyle up;
        final CellStyle down;

        QtyStyles(Workbook wb, CellStyle upFill, CellStyle downFill) {
            short fmt = wb.createDataFormat().getFormat("#,##0");
            plain = wb.createCellStyle();
            plain.setDataFormat(fmt);
            up = wb.createCellStyle();
            up.cloneStyleFrom(upFill);
            up.setDataFormat(fmt);
            down = wb.createCellStyle();
            down.cloneStyleFrom(downFill);
            down.setDataFormat(fmt);
        }
    }

    private static void attachComment(Drawing<?> drawing, CreationHelper factory, Cell cell,
                                        String text) {
        if (drawing == null || text == null || text.isEmpty()) {
            return;
        }
        XSSFClientAnchor anchor = new XSSFClientAnchor(0, 0, 0, 0,
                cell.getColumnIndex(), cell.getRowIndex(),
                cell.getColumnIndex() + 3, cell.getRowIndex() + 4);
        Comment comment = drawing.createCellComment(anchor);
        comment.setString(new XSSFRichTextString(text));
        cell.setCellComment(comment);
    }

    private static CellStyle createSolidFill(Workbook wb, IndexedColors color) {
        CellStyle s = wb.createCellStyle();
        s.setFillForegroundColor(color.getIndex());
        s.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        return s;
    }

    private static void copyCellValue(Cell from, Cell to) {
        switch (from.getCellType()) {
            case NUMERIC:
                to.setCellValue(from.getNumericCellValue());
                break;
            case STRING:
                to.setCellValue(from.getStringCellValue());
                break;
            case BOOLEAN:
                to.setCellValue(from.getBooleanCellValue());
                break;
            case FORMULA:
                try {
                    to.setCellValue(from.getNumericCellValue());
                } catch (Exception ex) {
                    to.setCellValue(from.getStringCellValue());
                }
                break;
            case BLANK:
                to.setBlank();
                break;
            default:
                to.setBlank();
                break;
        }
    }

    private DemandGrid readDemandSheet(Path xlsx) throws Exception {
        try (OPCPackage pkg = OPCPackage.open(xlsx.toFile(), PackageAccess.READ);
             XSSFWorkbook wb = new XSSFWorkbook(pkg)) {
            Sheet sheet = wb.getSheet(SHEET_DEMAND);
            if (sheet == null) {
                throw new IllegalStateException("缺少光学投产汇总");
            }
            DataFormatter fmt = new DataFormatter(Locale.ROOT);
            DemandGrid grid = new DemandGrid();
            grid.lastCol = lastCellNum(sheet);
            for (int c = COL_QTY_START; c < grid.lastCol; c++) {
                String sig = colSignature(sheet, fmt, c);
                grid.colIndexBySig.put(sig, Integer.valueOf(c));
            }
            for (int r = DATA_START_ROW; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                String model = cellText(row, COL_MODEL, fmt);
                String type = cellText(row, COL_TYPE, fmt);
                if (model.isEmpty() && type.isEmpty()) {
                    continue;
                }
                String key = keyOf(model, type);
                if (grid.rowByKey.containsKey(key)) {
                    continue;
                }
                RowData rd = new RowData(model, type, r);
                for (int c = 0; c < IDENTITY_COLS; c++) {
                    rd.identity[c] = cellText(row, c, fmt);
                }
                for (int c = COL_QTY_START; c < grid.lastCol; c++) {
                    rd.values.put(Integer.valueOf(c), numCell(row.getCell(c), fmt));
                }
                grid.rowByKey.put(key, rd);
                grid.rowOrder.add(key);
            }
            return grid;
        }
    }

    /** Excel 第 2~4 行（下标 1~3）内容相同则视为同一期间列。 */
    private static String colSignature(Sheet sheet, DataFormatter fmt, int col) {
        StringBuilder sb = new StringBuilder();
        for (int r = 1; r <= 3; r++) {
            Row row = sheet.getRow(r);
            sb.append(normSig(row == null ? "" : cellText(row, col, fmt))).append('\u0001');
        }
        return sb.toString();
    }

    private static String normSig(String s) {
        if (s == null) {
            return "";
        }
        return s.trim().replace('\u2019', '`').replace('\'', '`').replaceAll("\\s+", "");
    }

    private static String keyOf(String model, String type) {
        return normSig(model) + "\u0002" + normSig(type);
    }

    private static String cellText(Row row, int col, DataFormatter fmt) {
        Cell cell = row.getCell(col);
        if (cell == null) {
            return "";
        }
        String t = fmt.formatCellValue(cell);
        return t == null ? "" : t.trim();
    }

    private static BigDecimal numCell(Cell cell, DataFormatter fmt) {
        if (cell == null) {
            return BigDecimal.ZERO;
        }
        BigDecimal raw = BigDecimal.ZERO;
        if (cell.getCellType() == CellType.NUMERIC) {
            raw = BigDecimal.valueOf(cell.getNumericCellValue());
        } else {
            String t = fmt.formatCellValue(cell).trim();
            if (t.isEmpty() || "-".equals(t) || "NA".equalsIgnoreCase(t)) {
                return BigDecimal.ZERO;
            }
            t = t.replace(",", "");
            try {
                raw = new BigDecimal(t);
            } catch (NumberFormatException ex) {
                return BigDecimal.ZERO;
            }
        }
        return raw.setScale(0, RoundingMode.HALF_UP);
    }

    private static int lastCellNum(Sheet sheet) {
        int max = COL_QTY_START;
        for (int r = 0; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row != null) {
                max = Math.max(max, row.getLastCellNum());
            }
        }
        return max;
    }

    private static void removeSheetIfExists(XSSFWorkbook wb, String name) {
        int idx = wb.getSheetIndex(name);
        if (idx >= 0) {
            wb.removeSheetAt(idx);
        }
    }

    private static boolean workbookHasSheet(Path xlsx, String sheetName) throws IOException {
        return sheetPath(xlsx, sheetName) != null;
    }

    private static long uncompressedSheetBytes(Path xlsx, String sheetName) throws IOException {
        String path = sheetPath(xlsx, sheetName);
        if (path == null) {
            return 0L;
        }
        try (ZipFile zf = new ZipFile(xlsx.toFile())) {
            ZipArchiveEntry entry = zf.getEntry(path);
            return entry == null ? 0L : entry.getSize();
        }
    }

    private static String sheetPath(Path xlsx, String sheetName) throws IOException {
        Map<String, String> map = readSheetNames(xlsx);
        for (Map.Entry<String, String> e : map.entrySet()) {
            if (sheetName.equals(e.getValue())) {
                return e.getKey();
            }
        }
        return null;
    }

    private static Map<String, String> readSheetNames(Path xlsx) throws IOException {
        Map<String, String> out = new LinkedHashMap<String, String>();
        try (ZipFile zf = new ZipFile(xlsx.toFile())) {
            ZipArchiveEntry wbE = zf.getEntry("xl/workbook.xml");
            ZipArchiveEntry relsE = zf.getEntry("xl/_rels/workbook.xml.rels");
            if (wbE == null || relsE == null) {
                return out;
            }
            String wb = readZipText(zf, wbE, 16 << 20);
            String rels = readZipText(zf, relsE, 4 << 20);
            Map<String, String> targetById = new LinkedHashMap<String, String>();
            Matcher rm = REL_TAG.matcher(rels);
            while (rm.find()) {
                String tag = rm.group();
                String id = attr(tag, "Id");
                String target = attr(tag, "Target");
                if (id != null && target != null) {
                    targetById.put(id, normalizeTarget(target));
                }
            }
            Matcher sm = SHEET_TAG.matcher(wb);
            while (sm.find()) {
                String tag = sm.group();
                String name = attr(tag, "name");
                String rid = attr(tag, "r:id");
                if (rid == null) {
                    rid = attr(tag, "id");
                }
                if (name == null || rid == null) {
                    continue;
                }
                String target = targetById.get(rid);
                if (target != null) {
                    out.put(target, name);
                }
            }
        }
        return out;
    }

    private static String readZipText(ZipFile zf, ZipArchiveEntry e, int max) throws IOException {
        try (java.io.InputStream in = zf.getInputStream(e)) {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int total = 0;
            int n;
            while ((n = in.read(buf)) > 0 && total < max) {
                int take = Math.min(n, max - total);
                bos.write(buf, 0, take);
                total += take;
            }
            return bos.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static String normalizeTarget(String target) {
        String t = target == null ? "" : target.trim();
        if (t.startsWith("/")) {
            t = t.substring(1);
        }
        if (!t.startsWith("xl/")) {
            t = "xl/" + t.replaceFirst("^/", "");
        }
        return t;
    }

    private static String attr(String tag, String key) {
        Matcher m = ATTR.matcher(tag);
        while (m.find()) {
            if (key.equals(m.group(1))) {
                return m.group(2);
            }
        }
        return null;
    }

    private static final class DemandGrid {
        int lastCol;
        final Map<String, Integer> colIndexBySig = new LinkedHashMap<String, Integer>();
        final Map<String, RowData> rowByKey = new LinkedHashMap<String, RowData>();
        final List<String> rowOrder = new ArrayList<String>();

        String sigForCol(int col) {
            for (Map.Entry<String, Integer> e : colIndexBySig.entrySet()) {
                if (e.getValue().intValue() == col) {
                    return e.getKey();
                }
            }
            return null;
        }

    }

    private static final class RowData {
        final String model;
        final String type;
        final int sheetRowIndex;
        final String[] identity = new String[IDENTITY_COLS];
        final Map<Integer, BigDecimal> values = new HashMap<Integer, BigDecimal>();

        RowData(String model, String type, int sheetRowIndex) {
            this.model = model;
            this.type = type;
            this.sheetRowIndex = sheetRowIndex;
        }

        BigDecimal numAt(int col) {
            BigDecimal v = values.get(Integer.valueOf(col));
            return v == null ? BigDecimal.ZERO : v;
        }
    }
}