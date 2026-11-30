package com.poi.modelprodsales.lab;

import com.poi.modelprodsales.integrate.ModelProdSalesCellReader;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * 把模板「版式」上的样式套到已生成工作簿。只改样式、列宽、行高，不改值和公式。
 */
final class ModelProdSalesLabStyleApplier {

    private ModelProdSalesLabStyleApplier() {
    }

    static byte[] apply(byte[] templateBytes, byte[] targetBytes) throws Exception {
        XSSFWorkbook template = new XSSFWorkbook(new ByteArrayInputStream(templateBytes));
        XSSFWorkbook target = new XSSFWorkbook(new ByteArrayInputStream(targetBytes));
        try {
            Sheet layout = template.getSheet(ModelProdSalesLabTemplateFactory.SHEET_LAYOUT);
            if (layout == null) {
                throw new IllegalArgumentException("模板里没有「" + ModelProdSalesLabTemplateFactory.SHEET_LAYOUT + "」Sheet");
            }
            int templateHeader = findHeaderRow(layout);
            if (templateHeader < 0) {
                throw new IllegalArgumentException("「版式」里找不到「类别」表头");
            }
            Map<Integer, CellStyle> cache = new HashMap<Integer, CellStyle>();
            int touched = 0;
            for (int i = 0; i < target.getNumberOfSheets(); i++) {
                Sheet sheet = target.getSheetAt(i);
                int header = findHeaderRow(sheet);
                if (header < 0) {
                    continue;
                }
                touched += paintSheet(template, layout, templateHeader, target, sheet, header, cache);
            }
            if (touched == 0) {
                throw new IllegalArgumentException("这份生成表里没有可套用版式的 Sheet");
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            target.write(bos);
            return bos.toByteArray();
        } finally {
            template.close();
            target.close();
        }
    }

    private static int paintSheet(XSSFWorkbook templateWb, Sheet layout, int templateHeader,
                                  XSSFWorkbook targetWb, Sheet sheet, int header,
                                  Map<Integer, CellStyle> cache) {
        int dataStart = header + 1;
        int lastRow = sheet.getLastRowNum();
        int lastCol = 0;
        Row headerRow = sheet.getRow(header);
        if (headerRow != null && headerRow.getLastCellNum() > lastCol) {
            lastCol = headerRow.getLastCellNum() - 1;
        }
        Row templateHeaderRow = layout.getRow(templateHeader);
        int templateLastCol = templateHeaderRow == null ? 0 : Math.max(0, templateHeaderRow.getLastCellNum() - 1);
        for (int c = 0; c <= lastCol; c++) {
            int srcCol = exemplarCol(layout, templateHeader, templateLastCol, sheet, header, c);
            sheet.setColumnWidth(c, layout.getColumnWidth(srcCol));
        }
        int painted = 0;
        for (int r = 0; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            int srcRow = exemplarRow(templateHeader, header, dataStart, r);
            Row src = srcRow < 0 ? null : layout.getRow(srcRow);
            if (src != null && src.getHeight() > 0) {
                row.setHeight(src.getHeight());
            }
            short lastCell = row.getLastCellNum();
            for (int c = 0; c < lastCell; c++) {
                Cell cell = row.getCell(c);
                if (cell == null || src == null) {
                    continue;
                }
                int srcCol = exemplarCol(layout, templateHeader, templateLastCol, sheet, header, c);
                Cell srcCell = src.getCell(srcCol);
                if (srcCell == null) {
                    continue;
                }
                cell.setCellStyle(copyStyle(templateWb, targetWb, srcCell.getCellStyle(), cache));
                painted++;
            }
        }
        return painted;
    }

    /** 表头之上按相对位移对齐；数据区按 8 行一套对齐到版式第一套。 */
    private static int exemplarRow(int templateHeader, int header, int dataStart, int row) {
        if (row <= header) {
            int mapped = templateHeader + (row - header);
            return mapped < 0 ? 0 : mapped;
        }
        int offset = (row - dataStart) % ModelProdSalesLayout.ROWS_PER_BLOCK;
        if (offset < 0) {
            offset += ModelProdSalesLayout.ROWS_PER_BLOCK;
        }
        return templateHeader + 1 + offset;
    }

    private static int exemplarCol(Sheet layout, int templateHeader, int templateLastCol,
                                   Sheet target, int header, int col) {
        String targetHead = ModelProdSalesCellReader.read(target, header, col);
        if (targetHead.length() > 0) {
            for (int c = 0; c <= templateLastCol; c++) {
                if (targetHead.equals(ModelProdSalesCellReader.read(layout, templateHeader, c))) {
                    return c;
                }
            }
            boolean week = targetHead.indexOf('/') >= 0;
            boolean total = "Total".equalsIgnoreCase(targetHead);
            boolean remark = "备注".equals(targetHead);
            for (int c = 0; c <= templateLastCol; c++) {
                String src = ModelProdSalesCellReader.read(layout, templateHeader, c);
                if (week && src.indexOf('/') >= 0) {
                    return c;
                }
                if (total && "Total".equalsIgnoreCase(src)) {
                    return c;
                }
                if (remark && "备注".equals(src)) {
                    return c;
                }
            }
            if (!week && !total && !remark) {
                for (int c = 0; c <= templateLastCol; c++) {
                    String src = ModelProdSalesCellReader.read(layout, templateHeader, c);
                    if (src.length() > 0 && src.indexOf('/') < 0
                            && !"Total".equalsIgnoreCase(src) && !"备注".equals(src)
                            && !"类别".equals(src)) {
                        return c;
                    }
                }
            }
        }
        return Math.min(col, templateLastCol);
    }

    private static CellStyle copyStyle(XSSFWorkbook templateWb, XSSFWorkbook targetWb,
                                       CellStyle src, Map<Integer, CellStyle> cache) {
        int key = src.getIndex();
        CellStyle hit = cache.get(Integer.valueOf(key));
        if (hit != null) {
            return hit;
        }
        XSSFCellStyle created = targetWb.createCellStyle();
        created.cloneStyleFrom(src);
        cache.put(Integer.valueOf(key), created);
        return created;
    }

    /** 第 1 行是表头副本，真正的表头在更下面。取窗口内最后一行表头。 */
    static int findHeaderRow(Sheet sheet) {
        if (sheet == null) {
            return -1;
        }
        int found = -1;
        int last = Math.min(sheet.getLastRowNum(), 40);
        for (int r = 0; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            short n = row.getLastCellNum();
            for (int c = 0; c < n; c++) {
                String text = ModelProdSalesCellReader.read(sheet, r, c);
                if ("类别".equals(text) || ModelProdSalesLabSplitter.PC_HEADER.equals(text)) {
                    found = r;
                    break;
                }
            }
        }
        return found;
    }
}
