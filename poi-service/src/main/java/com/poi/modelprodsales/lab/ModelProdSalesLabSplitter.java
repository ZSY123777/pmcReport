package com.poi.modelprodsales.lab;

import com.poi.modelprodsales.integrate.ModelProdSalesCellReader;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 按「RD/智禾 PC」把套块拆开。不匹配的套隐藏，不删行，避免公式行号错位。
 * 结果是新文件，不改来源。
 */
final class ModelProdSalesLabSplitter {

    static final String PC_HEADER = "RD/智禾 PC";
    static final String UNASSIGNED = "未填写PC";

    private ModelProdSalesLabSplitter() {
    }

    static final class Piece {
        final String pc;
        final int blocks;
        final byte[] bytes;

        Piece(String pc, int blocks, byte[] bytes) {
            this.pc = pc;
            this.blocks = blocks;
            this.bytes = bytes;
        }
    }

    static List<Piece> split(byte[] source) throws Exception {
        Map<String, Integer> counts = countBlocks(source);
        if (counts.isEmpty()) {
            throw new IllegalArgumentException("没有可拆的数据套。请确认表头有「" + PC_HEADER + "」，数据从类别行下一行开始。");
        }
        List<Piece> out = new ArrayList<Piece>();
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            out.add(new Piece(entry.getKey(), entry.getValue().intValue(),
                    hideOthers(source, entry.getKey())));
        }
        return out;
    }

    private static Map<String, Integer> countBlocks(byte[] source) throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(source));
        try {
            Map<String, Integer> counts = new LinkedHashMap<String, Integer>();
            boolean sawHeader = false;
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                Sheet sheet = wb.getSheetAt(i);
                int header = ModelProdSalesLabStyleApplier.findHeaderRow(sheet);
                int pcCol = header < 0 ? -1 : findPcCol(sheet, header);
                if (pcCol < 0) {
                    continue;
                }
                sawHeader = true;
                int dataStart = header + 1;
                int last = sheet.getLastRowNum();
                for (int block = dataStart; block <= last; block += ModelProdSalesLayout.ROWS_PER_BLOCK) {
                    if (!looksLikeBlock(sheet, block)) {
                        continue;
                    }
                    String pc = pcOfBlock(sheet, block, pcCol);
                    Integer n = counts.get(pc);
                    counts.put(pc, Integer.valueOf(n == null ? 1 : n.intValue() + 1));
                }
            }
            if (!sawHeader) {
                throw new IllegalArgumentException("未找到「" + PC_HEADER + "」列");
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
                int header = ModelProdSalesLabStyleApplier.findHeaderRow(sheet);
                int pcCol = header < 0 ? -1 : findPcCol(sheet, header);
                if (pcCol < 0) {
                    continue;
                }
                int dataStart = header + 1;
                int last = sheet.getLastRowNum();
                for (int block = dataStart; block <= last; block += ModelProdSalesLayout.ROWS_PER_BLOCK) {
                    if (!looksLikeBlock(sheet, block)) {
                        continue;
                    }
                    if (pc.equals(pcOfBlock(sheet, block, pcCol))) {
                        continue;
                    }
                    int end = Math.min(last, block + ModelProdSalesLayout.ROWS_PER_BLOCK - 1);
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
            }
            String noteName = "拆分说明";
            if (wb.getSheet(noteName) != null) {
                noteName = "拆分说明_试验";
            }
            Sheet note = wb.createSheet(noteName);
            wb.setSheetOrder(note.getSheetName(), 0);
            writeNote(note, pc);
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            wb.write(bos);
            return bos.toByteArray();
        } finally {
            wb.close();
        }
    }

    private static void writeNote(Sheet note, String pc) {
        note.setColumnWidth(0, 22 * 256);
        note.setColumnWidth(1, 72 * 256);
        String[][] lines = new String[][] {
                {"标识", "试验拆分 · 未进入正式第四步手改区"},
                {"RD/智禾 PC", pc},
                {"处理", "只保留这个 PC 的套块，其它套已隐藏。"},
                {"覆盖", "这是新文件，不覆盖原来的汇总，也不覆盖已有手改 Excel。"}
        };
        for (int i = 0; i < lines.length; i++) {
            Row row = note.createRow(i);
            row.createCell(0).setCellValue(lines[i][0]);
            row.createCell(1).setCellValue(lines[i][1]);
        }
    }

    private static int findPcCol(Sheet sheet, int header) {
        Row row = sheet.getRow(header);
        if (row == null) {
            return -1;
        }
        short n = row.getLastCellNum();
        for (int c = 0; c < n; c++) {
            if (PC_HEADER.equals(ModelProdSalesCellReader.read(sheet, header, c))) {
                return c;
            }
        }
        return -1;
    }

    private static boolean looksLikeBlock(Sheet sheet, int blockStart) {
        String cat = ModelProdSalesCellReader.read(sheet, blockStart, categoryCol(sheet, blockStart));
        if (cat.length() > 0) {
            return true;
        }
        for (int c = 0; c < 8; c++) {
            if (ModelProdSalesCellReader.read(sheet, blockStart, c).length() > 0) {
                return true;
            }
        }
        return false;
    }

    private static int categoryCol(Sheet sheet, int aroundRow) {
        int header = ModelProdSalesLabStyleApplier.findHeaderRow(sheet);
        if (header >= 0) {
            Row row = sheet.getRow(header);
            if (row != null) {
                short n = row.getLastCellNum();
                for (int c = 0; c < n; c++) {
                    if ("类别".equals(ModelProdSalesCellReader.read(sheet, header, c))) {
                        return c;
                    }
                }
            }
        }
        return ModelProdSalesLayout.COL_ITEM;
    }

    private static String pcOfBlock(Sheet sheet, int blockStart, int pcCol) {
        for (int r = blockStart; r < blockStart + ModelProdSalesLayout.ROWS_PER_BLOCK; r++) {
            String direct = ModelProdSalesCellReader.read(sheet, r, pcCol);
            if (direct.length() > 0) {
                return direct.trim();
            }
        }
        int merged = readMerged(sheet, blockStart, pcCol);
        if (merged >= 0) {
            String text = ModelProdSalesCellReader.read(sheet, merged, pcCol);
            if (text.length() > 0) {
                return text.trim();
            }
        }
        return UNASSIGNED;
    }

    private static int readMerged(Sheet sheet, int row, int col) {
        int n = sheet.getNumMergedRegions();
        for (int i = 0; i < n; i++) {
            CellRangeAddress region = sheet.getMergedRegion(i);
            if (region.isInRange(row, col)) {
                return region.getFirstRow();
            }
        }
        return -1;
    }
}
