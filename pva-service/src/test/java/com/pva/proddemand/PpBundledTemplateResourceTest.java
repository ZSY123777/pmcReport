package com.pva.proddemand;

import com.pva.excel.PvaExcelBytes;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class PpBundledTemplateResourceTest {

    @Test
    void bundledTemplateIsPlainXlsxZip() throws Exception {
        byte[] bytes = PpBundledTemplateResource.loadPlainBytes();
        assertTrue(bytes.length > 100_000, "template too small");
        assertTrue(PvaExcelBytes.hasZipMagic(bytes), "template must be PK zip xlsx");
    }
}
