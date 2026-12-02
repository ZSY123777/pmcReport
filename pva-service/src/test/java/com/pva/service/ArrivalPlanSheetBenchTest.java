package com.pva.service;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** 定位瓶颈：打开 workbook 本身要多久？遍历单元格又要多久？ */
class ArrivalPlanSheetBenchTest {

    private static final String REAL_FILE =
            "data/arrival-plan-archive/aa51a6debb6d468ebb6f9c896e5dddd2.xlsx";

    @Test
    void bench() throws Exception {
        Path p = Paths.get(REAL_FILE);
        assumeTrue(Files.isRegularFile(p), "没有真实文件，跳过");
        byte[] bytes = Files.readAllBytes(p);
        System.out.println("[基准] 文件 " + (bytes.length / 1024 / 1024) + " MB");

        for (int i = 1; i <= 2; i++) {
            long t0 = System.currentTimeMillis();
            try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
                long t1 = System.currentTimeMillis();
                int n = wb.getNumberOfSheets();
                long t2 = System.currentTimeMillis();
                System.out.println("[基准] 第" + i + "轮 打开=" + (t1 - t0)
                        + "ms  读sheet数(" + n + ")=" + (t2 - t1) + "ms");
            }
        }

        long t0 = System.currentTimeMillis();
        ArrivalPlanSheetJsonBuilder.build(bytes, "RD瓶颈（汇总)", 0);
        System.out.println("[基准] 完整构建 RD瓶颈（汇总) = " + (System.currentTimeMillis() - t0) + "ms");

        long t1 = System.currentTimeMillis();
        ArrivalPlanSheetJsonBuilder.build(bytes, "ELSFP 699", 0);
        System.out.println("[基准] 完整构建 ELSFP 699 = " + (System.currentTimeMillis() - t1) + "ms");
    }
}