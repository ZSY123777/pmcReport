package com.pva.excel;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 本地 DO 工单明细 xlsx 导入解析（需桌面样例文件）。
 */
class DoWipImportLiveTest {

    private static final Path SAMPLE = Paths.get("data", "do-wip-repacked.xlsx");

    @Test
    @EnabledIf("sampleExists")
    void parseDoWipDatesFromUserFile() throws Exception {
        TableSpec spec = PvaTableRegistry.require("doWip");
        PvaXlsxStreamParser.ParseResult parsed = PvaXlsxStreamParser.parse(SAMPLE.toFile(), spec);
        assertTrue(parsed.rows.size() > 0, "应解析到数据行");
        int createIdx = -1;
        int releaseIdx = -1;
        for (int i = 0; i < spec.getColumns().size(); i++) {
            String db = spec.getColumns().get(i).getDbColumn();
            if ("CreateDate".equals(db)) {
                createIdx = i;
            } else if ("ActualReleaseDate".equals(db)) {
                releaseIdx = i;
            }
        }
        Object[] first = parsed.rows.get(0);
        System.out.println("rows=" + parsed.rows.size()
                + " CreateDate[0]=" + first[createIdx]
                + " ActualReleaseDate[0]=" + first[releaseIdx]);
        assertNotNull(first[createIdx], "创建日期列应能从 Excel 解析为非空");
        assertNotNull(first[releaseIdx], "实际下达日期列应能从 Excel 解析为非空");
    }

    @SuppressWarnings("unused")
    static boolean sampleExists() {
        return Files.isRegularFile(SAMPLE);
    }
}
