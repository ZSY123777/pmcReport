package com.pva.proddemand;

import com.pva.service.PvaProdDemandPlanService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** 按 16:44:53 用户真实请求参数原样复现导出，落盘给 Excel 实测。 */
@SpringBootTest
class PpExportUserReproLiveTest {

    @Autowired
    private PvaProdDemandPlanService planService;

    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    void reproduceUserExport() throws Exception {
        byte[] bytes = planService.exportExcel("王楠楠", "202610W5", null, "202610W2", "full");
        Path out = Path.of("target", "pp-user-repro.xlsx");
        Files.createDirectories(out.getParent());
        Files.write(out, bytes);
        assertTrue(bytes.length > 1_000_000, "export too small: " + bytes.length);
        System.out.println("repro bytes=" + bytes.length);
    }
}
