package com.poi.bottleneck.integrate;



import com.poi.bottleneck.BottleneckConstants;

import com.poi.bottleneck.BottleneckExcelUtils;

import lombok.extern.slf4j.Slf4j;

import org.apache.poi.ss.usermodel.Cell;

import org.apache.poi.ss.usermodel.Row;

import org.apache.poi.ss.usermodel.Sheet;

import org.apache.poi.ss.usermodel.Workbook;



import java.util.Locale;

import org.springframework.stereotype.Component;



/** 瓶颈集成落盘：公式版与数值版各自收尾 */

@Component

@Slf4j

public class BottleneckIntegrateWorkbookFinisher {



    public BottleneckIntegrateResult finishFormula(Workbook wb, BottleneckIntegrateResult result,

                                                    BottleneckIntegrateContext ctx) throws Exception {

        wb.setForceFormulaRecalculation(true);

        if (wb instanceof org.apache.poi.xssf.usermodel.XSSFWorkbook) {

            org.apache.poi.xssf.usermodel.XSSFWorkbook xssf = (org.apache.poi.xssf.usermodel.XSSFWorkbook) wb;

            org.openxmlformats.schemas.spreadsheetml.x2006.main.CTWorkbook ct = xssf.getCTWorkbook();

            if (!ct.isSetCalcPr()) {

                ct.addNewCalcPr();

            }

            ct.getCalcPr().setFullCalcOnLoad(true);

        }

        long t0 = System.nanoTime();
        BottleneckExcelUtils.removeXssfCalculationChainSafely(wb);

        BottleneckExcelUtils.reapplyStockThousandFormatsOnOutputSheets(wb, ctx);

        long t1 = System.nanoTime();
        int[] sanitizeStats = BottleneckExcelUtils.sanitizeAndStripFormulaCells(wb);
        long t2 = System.nanoTime();
        if (sanitizeStats[0] > 0 || sanitizeStats[1] > 0) {
            log.debug("[瓶颈集成] 落盘 sanitize+strip 公式格={} 缓存格={} 耗时={}ms",
                    sanitizeStats[0], sanitizeStats[1], (t2 - t1) / 1_000_000L);
        }

        assertFormulaWorkbookReady(wb, ctx);
        long t3 = System.nanoTime();
        compactOutputHeaderRows(wb);

        BottleneckSheetResolver.removeInternalSheets(wb);

        // 先写临时文件再关闭工作簿，避免与后续 sanitize 的 byte[] 叠峰值
        BottleneckHeapDiag.mark("WRITE_WB_BEFORE");
        byte[] bytes = writeWorkbookToBytes(wb);
        BottleneckHeapDiag.mark("WRITE_WB_AFTER", "bytes=" + bytes.length);
        long t4 = System.nanoTime();

        bytes = BottleneckExcelUtils.sanitizeOoxmlZipFormulas(bytes);
        BottleneckHeapDiag.mark("ZIP_SANITIZE_AFTER", "bytes=" + bytes.length);
        long t5 = System.nanoTime();

        BottleneckExcelUtils.assertOoxmlZipPackage(bytes);

        if (BottleneckExcelUtils.zipContainsEntry(bytes, "xl/calcChain.xml")) {
            throw new IllegalStateException("落盘仍含 xl/calcChain.xml，Excel 打开可能修复并删除输出表公式");
        }

        log.debug("[瓶颈集成] 公式版落盘 bytes={} sheets={} 总耗时={}ms "
                        + "(准备={} sanitize={} 校验={} write={} zipSanitize={})",
                bytes.length,
                result.getOutputSheetNames() == null ? 0 : result.getOutputSheetNames().size(),
                (t5 - t0) / 1_000_000L,
                (t1 - t0) / 1_000_000L,
                (t2 - t1) / 1_000_000L,
                (t3 - t2) / 1_000_000L,
                (t4 - t3) / 1_000_000L,
                (t5 - t4) / 1_000_000L);

        result.setWorkbookBytes(bytes);

        return result;

    }



    public BottleneckIntegrateResult finishValue(Workbook wb, BottleneckIntegrateResult result,
                                                  BottleneckIntegrateContext ctx) throws Exception {
        BottleneckExcelUtils.reapplyStockThousandFormatsOnOutputSheets(wb, ctx);
        compactOutputHeaderRows(wb);
        BottleneckSheetResolver.removeInternalSheets(wb);

        // 先写临时文件再关闭工作簿，避免 XSSF DOM 与结果 byte[] 同时占满堆
        BottleneckHeapDiag.mark("WRITE_WB_BEFORE");
        byte[] bytes = writeWorkbookToBytes(wb);
        BottleneckHeapDiag.mark("WRITE_WB_AFTER", "bytes=" + bytes.length);
        BottleneckExcelUtils.assertOoxmlZipPackage(bytes);
        log.debug("[瓶颈集成] 数值版落盘 bytes={} sheets={}", bytes.length,
                result.getOutputSheetNames() == null ? "?" : result.getOutputSheetNames().size());
        result.setWorkbookBytes(bytes);
        return result;
    }

    /**
     * 写出后立即关闭 Workbook，降低峰值内存（OOM 多发生在 write 时 MemoryPackagePart 膨胀）。
     */
    private static byte[] writeWorkbookToBytes(Workbook wb) throws Exception {
        java.nio.file.Path tmp = java.nio.file.Files.createTempFile("bottleneck-out-", ".bin");
        try {
            try (java.io.OutputStream fos = java.nio.file.Files.newOutputStream(tmp)) {
                wb.write(fos);
            }
            BottleneckExcelUtils.clearWorkbookStyleCaches(wb);
            try {
                wb.close();
            } catch (Exception ignored) {
                // ignore
            }
            return java.nio.file.Files.readAllBytes(tmp);
        } finally {
            BottleneckExcelUtils.clearWorkbookStyleCaches(wb);
            try {
                java.nio.file.Files.deleteIfExists(tmp);
            } catch (Exception ignored) {
                // ignore
            }
        }
    }



    private void assertFormulaWorkbookReady(Workbook wb, BottleneckIntegrateContext ctx) {

        if (wb == null) {

            return;

        }

        int formulaCells = 0;

        int letCells = 0;

        int letWithXlpm = 0;

        int atInFormulas = 0;

        int missingCache = 0;
        int cachedFormulas = 0;
        int xmatchInOutput = 0;

        for (int i = 0; i < wb.getNumberOfSheets(); i++) {

            Sheet sh = wb.getSheetAt(i);

            String name = sh.getSheetName();

            if (BottleneckConstants.OP_LOG_SHEET_NAME.equals(name)) {

                continue;

            }

            formulaCells += BottleneckExcelUtils.countFormulaCells(sh, 0);

            letCells += BottleneckExcelUtils.countLetFormulaCells(sh, 0);

            letWithXlpm += countLetWithXlpm(sh);

            atInFormulas += BottleneckExcelUtils.countFormulaCellsWithAt(sh, 0);

            if (BottleneckSheetResolver.isOutputSheet(sh)) {

                missingCache += BottleneckExcelUtils.countFormulaCellsWithoutCachedValue(

                        sh, BottleneckConstants.ROW_HDR - 1);

                cachedFormulas += countFormulaCellsWithCachedValue(sh, BottleneckConstants.ROW_HDR - 1);

                xmatchInOutput += countSheetFormulasWithXmatch(sh);

                int fc = BottleneckExcelUtils.countFormulaCells(sh, BottleneckConstants.ROW_HDR - 1);

                if (fc < 1) {

                    throw new IllegalStateException("输出表「" + name + "」未写入公式");

                }

                int ltFc = BottleneckExcelUtils.countFormulaCellsOnRow(sh, BottleneckConstants.ROW_LT_DAYS - 1);

                if (ltFc < 1) {

                    throw new IllegalStateException("输出表「" + name + "」天数行未写入公式（不得为常数）");

                }

            }

        }

        if (cachedFormulas > 0) {
            throw new IllegalStateException("输出表公式格仍含缓存<v> count=" + cachedFormulas
                    + "（公式版不得写入预计算缓存）");
        }

        if (atInFormulas > 0) {

            throw new IllegalStateException("落盘公式含@字符 count=" + atInFormulas

                    + "（Excel 365 下 AGGREGATE/UDF 会失效，须与宏一致无@）");

        }

        if (letCells > 0 && letWithXlpm < letCells) {

            throw new IllegalStateException("LET公式落盘缺少_xlpm.前缀(LET=" + letCells

                    + " 含_xlpm=" + letWithXlpm + ")，Excel打开会删除公式");

        }

        if (xmatchInOutput > 0) {

            throw new IllegalStateException("落盘输出表仍含 XMATCH count=" + xmatchInOutput

                    + "（应已改为集成时列号缓存）");

        }

        if (formulaCells < 1) {

            throw new IllegalStateException("落盘后工作簿无任何公式单元格");

        }

        log.debug("[瓶颈集成] 落盘校验 formula={} LET={} 纯公式无缓存={}", formulaCells, letCells, missingCache);

    }

    private static int countFormulaCellsWithCachedValue(Sheet sh, int startRow0) {
        if (sh == null) {
            return 0;
        }
        int n = 0;
        for (int r = Math.max(0, startRow0); r <= sh.getLastRowNum(); r++) {
            Row row = sh.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = 0; c < row.getLastCellNum(); c++) {
                Cell cell = row.getCell(c);
                if (cell != null && BottleneckExcelUtils.isFormulaCell(cell)
                        && BottleneckExcelUtils.hasFormulaCachedValue(cell)) {
                    n++;
                }
            }
        }
        return n;
    }

    private static int countSheetFormulasWithXmatch(Sheet sh) {

        int n = 0;

        for (int r = BottleneckConstants.ROW_HDR - 1; r <= sh.getLastRowNum(); r++) {

            Row row = sh.getRow(r);

            if (row == null) {

                continue;

            }

            for (int c = 0; c < row.getLastCellNum(); c++) {

                Cell cell = row.getCell(c);

                String f = BottleneckExcelUtils.cellFormulaText(cell);

                if (f != null && f.toUpperCase(Locale.ROOT).contains("XMATCH")) {

                    n++;

                }

            }

        }

        return n;

    }

    /**
     * 历史兼容：周列元数据已迁至 {@code _L1Meta}，输出表自第 3 行起写数据，无需再隐藏 3~5 行。
     */
    private static void compactOutputHeaderRows(Workbook wb) {
        // no-op
    }



    private static int countLetWithXlpm(Sheet sh) {

        int n = 0;

        for (int r = 0; r <= sh.getLastRowNum(); r++) {

            Row row = sh.getRow(r);

            if (row == null) {

                continue;

            }

            for (int c = 0; c < row.getLastCellNum(); c++) {

                Cell cell = row.getCell(c);

                String f = BottleneckExcelUtils.cellFormulaText(cell);

                if (f != null && f.toUpperCase(Locale.ROOT).contains("LET(") && f.contains("_xlpm.")) {

                    n++;

                }

            }

        }

        return n;

    }

}


