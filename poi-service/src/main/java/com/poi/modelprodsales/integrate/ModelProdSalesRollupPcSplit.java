package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderNames;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 按「RD/智禾 PC」把最终汇总拆开。不删行，只隐藏别人的套，公式行号保持不变。
 */
public final class ModelProdSalesRollupPcSplit {

    public static final String PC_HEADER = "RD/智禾 PC";
    public static final String UNASSIGNED = "未填写PC";
    /** 项目信息格经常是 `'项目'!E15`，打开 Excel 之前没有缓存。只认这种单格引用。 */
    private static final Pattern SINGLE_CELL_REF = Pattern.compile(
            "^=?(?:'((?:[^']|'')*)'|([^'!]+))!\\$?([A-Za-z]{1,3})\\$?(\\d+)$");

    private ModelProdSalesRollupPcSplit() {
    }

    public static final class Piece {
        public final String pc;
        public final int blocks;
        public final byte[] bytes;

        public Piece(String pc, int blocks, byte[] bytes) {
            this.pc = pc;
            this.blocks = blocks;
            this.bytes = bytes;
        }
    }

    public static List<Piece> split(byte[] source) throws Exception {
        Map<String, Integer> counts = countBlocks(source);
        List<Piece> out = new ArrayList<Piece>();
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            if (UNASSIGNED.equals(entry.getKey())) {
                continue;
            }
            out.add(new Piece(entry.getKey(), entry.getValue().intValue(),
                    hideOthers(source, entry.getKey())));
        }
        return out;
    }

    private static Map<String, Integer> countBlocks(byte[] source) throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(source));
        try {
            Map<String, Integer> counts = new LinkedHashMap<String, Integer>();
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                Sheet sheet = wb.getSheetAt(i);
                int header = ModelProdSalesSheetBalanceSupport.findHeader(sheet);
                int pcCol = header < 0 ? -1 : columnOf(sheet, header, PC_HEADER);
                if (pcCol < 0) {
                    continue;
                }
                int step = stepOf(sheet);
                int last = sheet.getLastRowNum();
                for (int block = header + 1; block <= last; block += step) {
                    if (!isSuiteStart(sheet, header, block)) {
                        continue;
                    }
                    String pc = pcOf(sheet, block, pcCol, step);
                    Integer n = counts.get(pc);
                    counts.put(pc, Integer.valueOf(n == null ? 1 : n.intValue() + 1));
                }
            }
            return counts;
        } finally {
            wb.close();
        }
    }

    private static byte[] hideOthers(byte[] source, String pc) throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(source));
        try {
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                Sheet sheet = wb.getSheetAt(i);
                int header = ModelProdSalesSheetBalanceSupport.findHeader(sheet);
                int pcCol = header < 0 ? -1 : columnOf(sheet, header, PC_HEADER);
                if (pcCol < 0) {
                    continue;
                }
                int step = stepOf(sheet);
                int last = sheet.getLastRowNum();
                List<Integer> kept = new ArrayList<Integer>();
                for (int block = header + 1; block <= last; block += step) {
                    if (!isSuiteStart(sheet, header, block)) {
                        continue;
                    }
                    if (pc.equals(pcOf(sheet, block, pcCol, step))) {
                        kept.add(Integer.valueOf(block));
                        continue;
                    }
                    int end = Math.min(last, block + step - 1);
                    for (int r = block; r <= end; r++) {
                        Row row = sheet.getRow(r);
                        if (row instanceof XSSFRow) {
                            ((XSSFRow) row).getCTRow().setHidden(true);
                        }
                        if (row != null) {
                            row.setZeroHeight(true);
                        }
                    }
                }
                if (ModelProdSalesConstants.isPlantOutputSheetName(sheet.getSheetName())) {
                    ModelProdSalesSheetBalanceSupport.writeRdRepair(sheet, kept);
                }
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            com.poi.modelprodsales.ModelProdSalesWorkbookFinish.write(wb, bos);
            return bos.toByteArray();
        } finally {
            wb.close();
        }
    }

    private static int stepOf(Sheet sheet) {
        if (ModelProdSalesConstants.isGroupSummarySheetName(sheet.getSheetName())) {
            return ModelProdSalesLayout.GROUP_ROWS_PER_BLOCK;
        }
        return ModelProdSalesLayout.ROWS_PER_BLOCK;
    }

    private static boolean isSuiteStart(Sheet sheet, int header, int block) {
        int catCol = columnOf(sheet, header, ModelProdSalesLayout.HEADER_CATEGORY);
        String cat = catCol < 0 ? "" : ModelProdSalesCellReader.read(sheet, block, catCol);
        if (cat == null || cat.trim().isEmpty()) {
            return false;
        }
        String text = cat.trim();
        if (ModelProdSalesSheetBalanceSupport.ROW_RD_REPAIR.equals(text)
                || ModelProdSalesSheetBalanceSupport.ROW_RECONCILE.equals(text)) {
            return false;
        }
        return "销售预测".equals(text);
    }

    private static String pcOf(Sheet sheet, int block, int pcCol, int step) {
        int end = block + step - 1;
        for (int r = block; r <= end; r++) {
            String direct = pcText(sheet, r, pcCol);
            if (!direct.isEmpty()) {
                return direct;
            }
        }
        int merged = readMerged(sheet, block, pcCol);
        if (merged >= 0) {
            String text = pcText(sheet, merged, pcCol);
            if (!text.isEmpty()) {
                return text;
            }
        }
        return UNASSIGNED;
    }

    /**
     * 项目信息公式在 Excel 打开前，缓存经常是 0。先看是不是 `'项目'!E15` 这种单格引用，
     * 是的话去读项目表上的字，不要把缓存 0 当成 PC。
     */
    private static String pcText(Sheet sheet, int row0, int col0) {
        String followed = followSingleCell(sheet == null ? null : sheet.getWorkbook(),
                rawFormula(sheet, row0, col0));
        if (followed != null && !followed.trim().isEmpty()) {
            return followed.trim();
        }
        String shown = ModelProdSalesCellReader.read(sheet, row0, col0);
        return shown == null ? "" : shown.trim();
    }

    private static String rawFormula(Sheet sheet, int row0, int col0) {
        if (sheet == null || row0 < 0 || col0 < 0) {
            return "";
        }
        Row row = sheet.getRow(row0);
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(col0);
        if (cell == null || cell.getCellType() != CellType.FORMULA) {
            return "";
        }
        String formula = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(cell);
        return formula == null ? "" : formula.trim();
    }

    private static String followSingleCell(Workbook workbook, String formula) {
        if (workbook == null || formula == null) {
            return "";
        }
        Matcher matcher = SINGLE_CELL_REF.matcher(formula.trim());
        if (!matcher.matches()) {
            return "";
        }
        String quoted = matcher.group(1);
        String sheetName = quoted != null ? quoted.replace("''", "'") : matcher.group(2);
        Sheet target = workbook.getSheet(sheetName);
        if (target == null && ModelProdSalesConstants.isProjectSummarySheetName(sheetName)) {
            target = ModelProdSalesConstants.findProjectSummarySheet(workbook);
        }
        if (target == null) {
            return "";
        }
        int col = CellReference.convertColStringToIndex(matcher.group(3));
        int row0 = Integer.parseInt(matcher.group(4)) - 1;
        if (row0 < 0 || col < 0) {
            return "";
        }
        String value = ModelProdSalesCellReader.read(target, row0, col);
        return value == null ? "" : value;
    }

    private static int readMerged(Sheet sheet, int row, int col) {
        int n = sheet.getNumMergedRegions();
        for (int i = 0; i < n; i++) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region != null && region.isInRange(row, col)) {
                return region.getFirstRow();
            }
        }
        return -1;
    }

    private static int columnOf(Sheet sheet, int row0, String header) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            return -1;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            if (ModelProdSalesHeaderNames.same(header, ModelProdSalesCellReader.read(sheet, row0, c))) {
                return c;
            }
        }
        return -1;
    }
}
