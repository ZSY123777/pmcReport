package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import com.poi.bottleneck.integrate.BottleneckFormulaBuilder;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 每次跑都会写 target/bottleneck-integrate-log-report.txt，并在控制台打 SLF4J 日志。
 */
class BottleneckIntegrateLogProbeTest {

    private static final Logger log = LoggerFactory.getLogger(BottleneckIntegrateLogProbeTest.class);

    private static String letSample() {
        return "LET(h,Sheet1!$2:$2,d,Sheet1!$A:$Z,cPn,XMATCH(\"料号\",h),XLOOKUP(\"x\",INDEX(d,,cPn),INDEX(d,,cRet),\"\"))";
    }

    @Test
    void writeLogReportForSyntheticWorkbook() throws Exception {
        byte[] bytes;
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            BottleneckIntegrateOpLog opLog = new BottleneckIntegrateOpLog(wb);
            opLog.beginOp("测试集成");
            Sheet out = wb.createSheet("FP28 Test");
            BottleneckExcelUtils.setCellString(out, 0, BottleneckConstants.COL_OUTPUT_MAX - 1,
                    BottleneckConstants.OUTPUT_SHEET_MARKER);
            BottleneckExcelUtils.setWeekHdrCell(out, BottleneckConstants.ROW_HDR,
                    BottleneckConstants.COL_WEEK_START, "6/22~6/30");
            BottleneckExcelUtils.setFormula(out, 2, 18, "=" + letSample());
            BottleneckExcelUtils.setFormula(out, 0, 18,
                    "=" + BottleneckFormulaBuilder.weekCumDays(BottleneckConstants.COL_WEEK_START));
            opLog.step("公式校验", "落盘后 formula=2 LET=1 LET含_xlpm=1 「FP28 Test」formula=2");
            opLog.endOp("OK", "测试");

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            wb.write(bos);
            bytes = bos.toByteArray();
        }

        Path reportPath = Paths.get("target", "bottleneck-integrate-log-report.txt");
        String report = BottleneckIntegrateLogProbe.buildReport(bytes);
        BottleneckIntegrateLogProbe.writeReport(bytes, reportPath);

        log.info("=== 集成日志报告已写入 {} ===\n{}", reportPath.toAbsolutePath(), report);

        assertTrue(report.contains("formula="), report);
        assertTrue(report.contains("xmlFormulaTags=") && !report.contains("xmlFormulaTags=0"), report);

        try (Workbook wb2 = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            int fc = BottleneckExcelUtils.countFormulaCells(wb2.getSheet("FP28 Test"), 0);
            assertTrue(fc >= 2, "reload formula count=" + fc);
        }
    }
}
