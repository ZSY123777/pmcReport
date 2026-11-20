package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** 用真实导出文件里 POI 写出的 styles.xml 回归元素顺序。 */
class BnStylesRealFileOrderTest {

    @Test
    void realPoiStylesGetsLegalOrder() throws Exception {
        Path p = Path.of("D:/测试下载/dxf3.xlsx");
        if (!Files.exists(p)) {
            return;
        }
        String raw;
        try (ZipFile zf = new ZipFile(p.toFile())) {
            ZipEntry e = zf.getEntry("xl/styles.xml");
            try (InputStream in = zf.getInputStream(e)) {
                raw = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            }
        }
        int dxfBase = BnConditionalDxfPatcher.existingDxfCount(raw);
        String fixed = new String(
                BnConditionalDxfPatcher.patchStyles(
                        BnStylesXmlNormalizer.normalize(raw.getBytes(StandardCharsets.UTF_8))),
                StandardCharsets.UTF_8);

        int cellXfs = fixed.indexOf("</cellXfs>");
        int cellStyles = fixed.indexOf("<cellStyles");
        int dxfs = fixed.indexOf("<dxfs");
        int tableStyles = fixed.indexOf("<tableStyles");
        System.out.println("base=" + dxfBase + " cellXfs=" + cellXfs + " cellStyles=" + cellStyles
                + " dxfs=" + dxfs + " tableStyles=" + tableStyles);
        assertTrue(cellStyles > cellXfs, "cellStyles 必须在 cellXfs 之后");
        assertTrue(dxfs > cellStyles, "dxfs 必须在 cellStyles 之后");
        if (tableStyles >= 0) {
            assertTrue(dxfs < tableStyles, "dxfs 必须在 tableStyles 之前");
        }
        // 幂等：真实导出若已含风险填充，patchStyles 不再追加（count 保持 base）
        assertTrue(fixed.contains("FF92D050"), "补完后应有风险绿填充");
        if (!raw.contains("FF92D050")) {
            assertTrue(fixed.contains("<dxfs count=\"" + (dxfBase + 7) + "\">"),
                    "dxfs count 应为 " + (dxfBase + 7));
        }
        System.out.println("dxfBase=" + dxfBase + " alreadyPatched=" + raw.contains("FF92D050"));
    }
}
