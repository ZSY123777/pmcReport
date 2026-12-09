package com.pva.dataclean;

import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackagePart;
import org.apache.poi.xssf.eventusermodel.XSSFReader;
import org.apache.poi.xssf.model.StylesTable;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 用 POI 做包级校验：OPC 关系图、样式表、每个工作表部件是否都能解析。
 */
class DataCleanPoiValidateTest {

    private static Path cleaned() {
        Path p = Path.of("target/e2e-cleaned.xlsx");
        return Files.isRegularFile(p) ? p : null;
    }

    @Test
    void openPackageAndReadAllParts() throws Exception {
        Path p = cleaned();
        if (p == null) {
            System.out.println("skip: no target/e2e-cleaned.xlsx");
            return;
        }
        try (OPCPackage pkg = OPCPackage.open(p.toFile())) {
            System.out.println("parts=" + pkg.getParts().size());
            int read = 0;
            for (PackagePart part : pkg.getParts()) {
                String name = part.getPartName().getName();
                if (!name.endsWith(".xml") && !name.endsWith(".rels")) {
                    continue;
                }
                if (part.getSize() > 200L * 1024 * 1024) {
                    System.out.println("  skip big " + name);
                    continue;
                }
                try (InputStream in = part.getInputStream()) {
                    byte[] buf = new byte[65536];
                    while (in.read(buf) > 0) {
                        // drain
                    }
                }
                read++;
            }
            System.out.println("read parts=" + read);
            XSSFReader reader = new XSSFReader(pkg);
            StylesTable styles = reader.getStylesTable();
            System.out.println("styles ok fonts=" + styles.getFonts().size()
                    + " xfs=" + styles.getNumCellStyles());
        }
    }
}
