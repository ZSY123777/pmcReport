package com.pva.service;

import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** 仅打开模板并写出，不叠加 POI 内容。 */
@SpringBootTest
@ActiveProfiles("dev")
class QuarterlyReportPptRoundTripOnlyTest {

    @Autowired
    private QuarterlyReportTemplateStore templateStore;

    @Test
    void templateOnlyWrite() throws Exception {
        try (java.io.InputStream in = templateStore.openTemplate();
                XMLSlideShow ppt = new XMLSlideShow(in);
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ppt.write(out);
            byte[] bytes = out.toByteArray();
            Files.write(Paths.get("target", "qr-export-template-only.pptx"), bytes);
            assertTrue(bytes.length > 5000);
            assertTrue(bytes[0] == 'P' && bytes[1] == 'K');
        }
    }
}
