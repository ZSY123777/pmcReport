package com.pva.excel;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class NasFileMagicTest {

    @Test
    void loadNasExcelBytesViaPythonFallback() throws Exception {
        Path nas = Paths.get("\\\\sznas01\\MFGOA\\PMC\\PMC（物控组&RD物料组)\\RD需求汇总 26.9.07.xlsx");
        assumeTrue(Files.isRegularFile(nas), "NAS not reachable");
        byte[] data = PvaExcelBytes.loadExcelBytes(nas);
        assertTrue(data.length >= 2 && data[0] == 'P' && data[1] == 'K');
    }
}
