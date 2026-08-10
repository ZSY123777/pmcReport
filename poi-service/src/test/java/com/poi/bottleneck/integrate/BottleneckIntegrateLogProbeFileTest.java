package com.poi.bottleneck.integrate;

import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 读取 target/probe-*.xlsm（由 API 下载）并写日志报告。
 */
class BottleneckIntegrateLogProbeFileTest {

    private static final Logger log = LoggerFactory.getLogger(BottleneckIntegrateLogProbeFileTest.class);

    @Test
    void probeDownloadedIntegrateFile() throws Exception {
        Path in = Paths.get("target", "probe-1075.xlsm");
        assumeTrue(Files.isRegularFile(in), "跳过：无 " + in.toAbsolutePath());
        byte[] bytes = Files.readAllBytes(in);
        Path report = Paths.get("target", "bottleneck-integrate-log-report-1075.txt");
        String text = BottleneckIntegrateLogProbe.buildReport(bytes);
        Files.write(report, text.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        log.info("探测文件 {} bytes={}\n{}", in.toAbsolutePath(), bytes.length, text);
        assertTrue(text.contains("xmlFormulaTags="), text);
        // 若落盘有公式，应 >0；若为 0 说明字节里就没有公式
        int xmlF = extractXmlF(text);
        log.info("probe-1075 xmlFormulaTags={}", xmlF);
    }

    private static int extractXmlF(String report) {
        for (String line : report.split("\n")) {
            if (line.startsWith("xmlFormulaTags=")) {
                return Integer.parseInt(line.substring("xmlFormulaTags=".length()).trim());
            }
        }
        return -1;
    }
}
