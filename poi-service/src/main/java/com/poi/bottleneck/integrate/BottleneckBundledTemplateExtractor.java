package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.Stream;

/**
 * 从生产 xlsm（6.24/瓶颈明细汇总_6.24.xlsm）提取「用户端模板」Sheet，落盘为内置 xlsx。
 */
public final class BottleneckBundledTemplateExtractor {

    private BottleneckBundledTemplateExtractor() {
    }

  /** 相对 poi-service 根目录的生产模板路径。 */
    public static final String PRODUCTION_XLSM_REL = "6.24";

    public static Path resolveProductionXlsm(Path poiServiceRoot) throws IOException {
        Path dir = poiServiceRoot.resolve(PRODUCTION_XLSM_REL);
        if (!Files.isDirectory(dir)) {
            throw new IOException("未找到 6.24 目录: " + dir);
        }
        try (Stream<Path> files = Files.list(dir)) {
            return files
                    .filter(p -> {
                        String n = p.getFileName().toString().toLowerCase();
                        return n.endsWith(".xlsm") && n.contains("6.24")
                                && !n.contains("patch") && !n.contains("fix")
                                && !n.startsWith("~$");
                    })
                    .sorted()
                    .findFirst()
                    .orElseThrow(() -> new IOException("6.24 下未找到 瓶颈明细汇总_6.24.xlsm"));
        }
    }

    public static void extractUserSheetToXlsx(Path sourceXlsm, OutputStream out) throws IOException {
        byte[] head = Files.readAllBytes(sourceXlsm);
        if (head.length < 2 || head[0] != 0x50 || head[1] != 0x4B) {
            throw new IOException("xlsm 非标准 OOXML（需用 Excel 打开），请运行: "
                    + "python 6.24/xlsm-Agent可移植包/tools/extract_bundled_user_layout.py — " + sourceXlsm);
        }
        try (InputStream in = Files.newInputStream(sourceXlsm);
             Workbook srcWb = WorkbookFactory.create(in);
             XSSFWorkbook destWb = new XSSFWorkbook()) {
            Sheet src = findUserSheet(srcWb);
            if (src == null) {
                throw new IOException("xlsm 中未找到用户端模板 Sheet（Z1="
                        + BottleneckConstants.USER_CLIENT_MARKER + "）: " + sourceXlsm);
            }
            Sheet dest = destWb.createSheet(src.getSheetName());
            int lastRow = Math.max(src.getLastRowNum(),
                    BottleneckExcelUtils.layoutRow(
                            BottleneckConstants.ROW_DATA_START + BottleneckConstants.BLOCK_SIZE - 1) - 1);
            int lastCol = resolveLastCol(src);
            copySheetRegion(src, dest, destWb, 0, 0, lastRow, lastCol);
            copyMergedRegions(src, dest);
            copyConditionalFormatting(src, dest);
            destWb.write(out);
        }
    }

    static Sheet findUserSheet(Workbook wb) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sh = wb.getSheetAt(i);
            if (BottleneckConstants.USER_SHEET_NAME.equals(sh.getSheetName())) {
                return sh;
            }
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sh = wb.getSheetAt(i);
            String z1 = BottleneckExcelUtils.cellString(sh, 0, 25);
            if (BottleneckConstants.USER_CLIENT_MARKER.equals(z1)) {
                return sh;
            }
        }
        return null;
    }

    private static int resolveLastCol(Sheet src) {
        int max = BottleneckExcelUtils.layoutCol(BottleneckConstants.COL_TAIL_END) - 1;
        for (int r = 0; r <= Math.min(src.getLastRowNum(), BottleneckExcelUtils.layoutRow(8) - 1); r++) {
            Row row = src.getRow(r);
            if (row == null) {
                continue;
            }
            if (row.getLastCellNum() > 0) {
                max = Math.max(max, row.getLastCellNum() - 1);
            }
        }
        return max;
    }

    static void copySheetRegion(Sheet src, Sheet dest, Workbook destWb,
                                int r1, int c1, int r2, int c2) {
        for (int c = c1; c <= c2; c++) {
            dest.setColumnWidth(c, src.getColumnWidth(c));
        }
        for (int r = r1; r <= r2; r++) {
            Row srcRow = src.getRow(r);
            Row destRow = dest.getRow(r);
            if (destRow == null) {
                destRow = dest.createRow(r);
            }
            if (srcRow != null && srcRow.getHeight() > 0) {
                destRow.setHeight(srcRow.getHeight());
            }
            for (int c = c1; c <= c2; c++) {
                copyCell(src, dest, destWb, r, c);
            }
        }
    }

    private static void copyCell(Sheet src, Sheet dest, Workbook destWb, int r, int c) {
        Row srcRow = src.getRow(r);
        Row destRow = dest.getRow(r);
        if (destRow == null) {
            destRow = dest.createRow(r);
        }
        Cell srcCell = srcRow == null ? null : srcRow.getCell(c);
        Cell destCell = destRow.getCell(c);
        if (destCell == null) {
            destCell = destRow.createCell(c);
        }
        if (srcCell == null) {
            return;
        }
        switch (srcCell.getCellType()) {
            case STRING:
                destCell.setCellValue(srcCell.getStringCellValue());
                break;
            case NUMERIC:
                destCell.setCellValue(srcCell.getNumericCellValue());
                break;
            case BOOLEAN:
                destCell.setCellValue(srcCell.getBooleanCellValue());
                break;
            case FORMULA:
                try {
                    destCell.setCellFormula(srcCell.getCellFormula());
                } catch (Exception ignored) {
                    // 内嵌 UDF 公式跳过，集成只复制样式
                }
                break;
            case BLANK:
                destCell.setBlank();
                break;
            default:
                break;
        }
        if (srcCell.getCellStyle() != null) {
            CellStyle ns = destWb.createCellStyle();
            ns.cloneStyleFrom(srcCell.getCellStyle());
            destCell.setCellStyle(ns);
        }
    }

    private static void copyMergedRegions(Sheet src, Sheet dest) {
        for (int i = 0; i < src.getNumMergedRegions(); i++) {
            CellRangeAddress region = src.getMergedRegion(i);
            dest.addMergedRegion(region.copy());
        }
    }

    private static void copyConditionalFormatting(Sheet src, Sheet dest) {
        if (!(src instanceof XSSFSheet) || !(dest instanceof XSSFSheet)) {
            return;
        }
        XSSFSheet xs = (XSSFSheet) src;
        XSSFSheet xd = (XSSFSheet) dest;
        if (xs.getCTWorksheet().sizeOfConditionalFormattingArray() < 1) {
            return;
        }
        xd.getCTWorksheet().setConditionalFormattingArray(
                xs.getCTWorksheet().getConditionalFormattingArray());
    }
}
