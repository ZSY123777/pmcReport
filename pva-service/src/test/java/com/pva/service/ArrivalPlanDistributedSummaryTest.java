package com.pva.service;

import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 采购个人页「只留 RD瓶颈（汇总)」单表视图：必须保住样式（styles.xml / theme /
 * sharedStrings 的关系不能被裁掉），否则 ONLYOFFICE 打开就是白板。
 */
class ArrivalPlanDistributedSummaryTest {

    @BeforeAll
    static void relaxZipLimit() {
        ZipSecureFile.setMinInflateRatio(0.001);
    }

    private static byte[] sampleArchive() throws Exception {
        Path dir = Paths.get("data/arrival-plan-archive");
        List<Path> files = new ArrayList<Path>();
        if (Files.isDirectory(dir)) {
            try (java.util.stream.Stream<Path> s = Files.list(dir)) {
                s.filter(p -> p.getFileName().toString().endsWith(".xlsx"))
                        .forEach(files::add);
            }
        }
        if (files.isEmpty()) {
            return null;
        }
        files.sort((a, b) -> Long.compare(
                b.toFile().lastModified(), a.toFile().lastModified()));
        return Files.readAllBytes(files.get(0));
    }

    @Test
    void singleSheetKeepsStyles() throws Exception {
        byte[] src = sampleArchive();
        if (src == null) {
            System.out.println("没有样例存档，跳过");
            return;
        }
        ArrivalPlanArchiveFilter.Scan scan = ArrivalPlanArchiveFilter.scan(src);
        String summary = null;
        for (String n : scan.ownerColBySheet.keySet()) {
            if (n != null && n.contains("RD瓶颈") && n.contains("汇总")) {
                summary = n;
                break;
            }
        }
        assertNotNull(summary, "样例里应有 RD瓶颈（汇总)");
        String me = null;
        for (String o : scan.owners) {
            String p = ArrivalPlanArchiveFilter.plainName(o);
            if (!p.isEmpty()) {
                me = p;
                break;
            }
        }

        ArrivalPlanFastViewService svc = new ArrivalPlanFastViewService();
        long t0 = System.currentTimeMillis();
        byte[] view = svc.buildDistributedSummary(src, scan, me, summary).data;
        System.out.println("单表视图 " + view.length / 1024 + "KB 耗时="
                + (System.currentTimeMillis() - t0) + "ms");

        List<String> names = new ArrayList<String>();
        String workbookRels = null;
        String contentTypes = null;
        String sheetXml = null;
        String keepSheet = null;
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(view))) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                names.add(e.getName());
                if ("xl/_rels/workbook.xml.rels".equals(e.getName())) {
                    workbookRels = readAll(zin);
                } else if ("[Content_Types].xml".equals(e.getName())) {
                    contentTypes = readAll(zin);
                } else if (e.getName().startsWith("xl/worksheets/sheet")
                        && e.getName().endsWith(".xml")) {
                    keepSheet = e.getName();
                    sheetXml = readAll(zin);
                }
            }
        }

        assertEquals(1, names.stream()
                        .filter(n -> n.startsWith("xl/worksheets/sheet") && n.endsWith(".xml"))
                        .count(),
                "只应剩一张表，实际：" + names);
        assertTrue(names.contains("xl/styles.xml"), "styles.xml 必须保留");
        assertTrue(workbookRels != null && workbookRels.contains("/styles"),
                "workbook.xml.rels 必须保留 styles 关系，实际：" + workbookRels);
        assertTrue(workbookRels.contains("/sharedStrings"), "sharedStrings 关系必须保留");
        assertTrue(workbookRels.contains("/theme"), "theme 关系必须保留");
        assertTrue(contentTypes != null && contentTypes.contains("/xl/styles.xml"),
                "Content_Types 必须保留 styles 声明");
        assertNotNull(keepSheet);
        assertTrue(sheetXml.contains(" s=\""), "工作表必须保留样式索引 s=");
        assertTrue(sheetXml.contains("hidden=\"1\""), "他人的行必须被隐藏");
        assertTrue(!names.contains("xl/calcChain.xml"), "calcChain 应移除");

        // POI 打开，确认样式对象仍在（边框/字体不为默认）
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(view))) {
            assertEquals(1, wb.getNumberOfSheets());
            Sheet sh = wb.getSheetAt(0);
            int styled = 0;
            for (int r = 0; r <= Math.min(sh.getLastRowNum(), 60); r++) {
                Row row = sh.getRow(r);
                if (row == null) {
                    continue;
                }
                for (Cell c : row) {
                    if (c.getCellStyle() != null && c.getCellStyle().getIndex() > 0) {
                        styled++;
                    }
                }
            }
            assertTrue(styled > 10, "应保留大量非默认样式单元格，实际=" + styled);
            System.out.println("保留样式单元格（前 60 行）=" + styled);
        }
    }

    private static String readAll(ZipInputStream zin) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[65536];
        int n;
        while ((n = zin.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
        return new String(out.toByteArray(), StandardCharsets.UTF_8);
    }
}
