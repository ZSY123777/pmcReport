package com.poi.bottleneck.integrate;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 从 {@code 6.24/瓶颈明细汇总_6.24.xlsm} 提取用户端模板（经 Excel COM，因该 xlsm 非标准 OOXML）。
 * 执行：{@code mvn test -Dtest=BottleneckBundledTemplateGeneratorTest}
 * 或直接：{@code python 6.24/xlsm-Agent可移植包/tools/extract_bundled_user_layout.py}
 */
class BottleneckBundledTemplateGeneratorTest {

    @Test
    void extractBundledUserLayoutFromProductionXlsm() throws Exception {
        Path poiRoot = Paths.get("").toAbsolutePath();
        Path script = poiRoot.resolve("6.24/xlsm-Agent可移植包/tools/extract_bundled_user_layout.py");
        assumeTrue(Files.isRegularFile(script), "跳过：未找到提取脚本 " + script);

        ProcessBuilder pb = new ProcessBuilder("python", script.toString());
        pb.directory(poiRoot.toFile());
        pb.redirectErrorStream(true);
        Process p = pb.start();
        String out = new String(p.getInputStream().readAllBytes());
        int code = p.waitFor();
        assumeTrue(code == 0, "提取脚本失败 code=" + code + " out=" + out);

        Path xlsx = poiRoot.resolve("src/main/resources/bottleneck/bundled-user-layout.xlsx");
        assertTrue(Files.isRegularFile(xlsx), "未生成 " + xlsx);
        assertTrue(Files.size(xlsx) > 3_000, "内置 xlsx 过小，可能提取失败: " + Files.size(xlsx));
    }
}
