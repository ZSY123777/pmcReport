package com.pva.service;

import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.zip.ZipFile;

@SpringBootTest
@ActiveProfiles("dev")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class QuarterlyReportPptExportServiceTest {

    @Autowired
    private QuarterlyReportPptExportService exportService;

    @Autowired
    private QuarterlyReportSummarySeeder seeder;

    @Test
    @Order(1)
    void reseedQ1() {
        seeder.reseedQ1Ppt("202603");
    }

    @Test
    @Order(2)
    void exportPptFromTemplate() throws Exception {
        byte[] bytes = exportService.export(2026, "q1");
        Assertions.assertTrue(bytes.length > 5000, "pptx should be non-trivial size");
        Assertions.assertEquals('P', (char) bytes[0]);
        Assertions.assertEquals('K', (char) bytes[1]);
        Path out = Paths.get("target", "qr-export-q1-test.pptx");
        Files.write(out, bytes);
        try (XMLSlideShow reread = new XMLSlideShow(new ByteArrayInputStream(bytes))) {
            Assertions.assertTrue(reread.getSlides().size() >= 6);
        }
        try (ZipFile zf = new ZipFile(out.toFile())) {
            byte[] slide1;
            try (java.io.InputStream in = zf.getInputStream(zf.getEntry("ppt/slides/slide1.xml"))) {
                java.io.ByteArrayOutputStream buf = new java.io.ByteArrayOutputStream();
                byte[] chunk = new byte[8192];
                int n;
                while ((n = in.read(chunk)) >= 0) {
                    buf.write(chunk, 0, n);
                }
                slide1 = buf.toByteArray();
            }
            String xml = new String(slide1, StandardCharsets.UTF_8);
            Assertions.assertFalse(xml.contains("2147483647"), "invalid POI table row height");
        }
    }
}
