package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;

import java.io.FileInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.stream.Stream;

/** 本地模板结构探测（需 D:\\h 下 RD SMT 总需求模版）。 */
class DemandSummarySheetInspectTest {

    @Test
    void printDemandSummaryLayout() throws Exception {
        Path file = findTemplate();
        if (file == null) {
            System.out.println("template not found, skip");
            return;
        }
        System.out.println("FILE=" + file);
        try (Workbook wb = WorkbookFactory.create(new FileInputStream(file.toFile()))) {
            Sheet sheet = wb.getSheet("需求汇总");
            if (sheet == null) {
                for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                    System.out.println("sheet[" + i + "]=" + wb.getSheetName(i));
                }
                return;
            }
            for (int r = 1; r <= 4; r++) {
                Row row = sheet.getRow(r - 1);
                System.out.println("--- ROW " + r + " ---");
                if (row == null) {
                    continue;
                }
                int last = Math.max(row.getLastCellNum(), 0);
                for (int c = 1; c <= Math.min(last + 1, 80); c++) {
                    Cell cell = row.getCell(c - 1);
                    if (cell == null) {
                        continue;
                    }
                    String v = cell.toString().trim();
                    if (!v.isEmpty()) {
                        System.out.println(col(c) + "(" + c + ")=" + v);
                    }
                }
            }
            int lastPeriod = 0;
            Row h = sheet.getRow(1);
            if (h != null) {
                for (int c = 1; c <= 200; c++) {
                    Cell cell = h.getCell(c - 1);
                    if (cell != null && !cell.toString().trim().isEmpty()) {
                        lastPeriod = c;
                    }
                }
            }
            System.out.println("lastHeaderCol=" + lastPeriod + " (" + col(lastPeriod) + ")");
        }
    }

    private static Path findTemplate() throws Exception {
        Path dir = Paths.get("D:\\h");
        if (!Files.isDirectory(dir)) {
            return null;
        }
        try (Stream<Path> s = Files.walk(dir, 2)) {
            return s.filter(p -> p.getFileName().toString().contains("9.11(1)")
                    && p.getFileName().toString().endsWith(".xlsm"))
                    .findFirst()
                    .orElse(null);
        }
    }

    private static String col(int c) {
        StringBuilder sb = new StringBuilder();
        int n = c;
        while (n > 0) {
            n--;
            sb.insert(0, (char) ('A' + n % 26));
            n /= 26;
        }
        return sb.toString();
    }
}
