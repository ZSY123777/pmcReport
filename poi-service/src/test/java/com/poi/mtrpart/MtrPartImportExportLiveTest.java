package com.poi.mtrpart;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.ResponseEntity;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;

@SpringBootTest
class MtrPartImportExportLiveTest {

    @Autowired
    private MtrPartQueryService service;

    @Test
    void importAndExport_fromSampleXlsx() throws Exception {
        Path sample = Path.of("target/mtr-test-in.xlsx");
        Assumptions.assumeTrue(Files.isRegularFile(sample), "run: create target/mtr-test-in.xlsx first");
        byte[] bytes = Files.readAllBytes(sample);
        MockMultipartFile file = new MockMultipartFile("file", "mtr-test-in.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bytes);
        ResponseEntity<byte[]> res = service.importAndExport(file);
        org.junit.jupiter.api.Assertions.assertTrue(res.getStatusCode().is2xxSuccessful());
        org.junit.jupiter.api.Assertions.assertNotNull(res.getBody());
        org.junit.jupiter.api.Assertions.assertTrue(res.getBody().length > 1000);
    }
}
