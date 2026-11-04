package com.pva.service;

import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** 仅打开 classpath 模板并写出，不叠加内容。 */
class QuarterlyReportPptTemplateOnlyTest {

    @Test
    void roundTripTemplateWithoutWrites() throws Exception {
        java.nio.file.Path disk =
                java.nio.file.Paths.get("src/main/resources/quarterly/Y26-quarter-template.pptx");
        try (InputStream in = java.nio.file.Files.newInputStream(disk);
                XMLSlideShow ppt = new XMLSlideShow(in);
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            assertTrue(ppt.getSlides().size() >= 6);
            ppt.write(out);
            assertTrue(out.size() > 5000);
        }
    }
}
