package com.pva.service;

import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/** 探测哪些 pptx 可被 POI 打开。 */
class QuarterlyReportPptOpenProbeTest {

    @Test
    void probeTemplates() throws Exception {
        Path[] paths = {
            Paths.get("src/main/resources/quarterly/Y26-quarter-template.bin"),
            Paths.get("src/main/resources/quarterly/Y26-quarter-template.pptx")
        };
        for (Path p : paths) {
            if (!Files.isRegularFile(p)) {
                System.out.println("missing " + p.toAbsolutePath());
                continue;
            }
            byte[] head = Files.readAllBytes(p);
            String magic =
                    head.length >= 2
                            ? String.format("%02X%02X", head[0], head[1])
                            : "??";
            System.out.println("head " + p + " len=" + head.length + " magic=" + magic);
            try (InputStream in = Files.newInputStream(p);
                    XMLSlideShow ppt = new XMLSlideShow(in)) {
                System.out.println("OK " + p + " slides=" + ppt.getSlides().size());
            } catch (Exception e) {
                System.out.println("FAIL " + p + " " + e.getClass().getSimpleName() + ": " + e.getMessage());
            }
        }
    }
}
