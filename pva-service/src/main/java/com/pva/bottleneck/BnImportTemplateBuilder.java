package com.pva.bottleneck;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * 瓶颈明细上传模板：固定使用剪裁后的导出样式模板（classpath），并置于首页「规则定义」。
 */
public final class BnImportTemplateBuilder {

    private BnImportTemplateBuilder() {
    }

    public static byte[] build() throws IOException {
        byte[] raw = BnClasspathImportTemplate.load(BnClasspathImportTemplate.BN_IMPORT);
        try (ByteArrayInputStream in = new ByteArrayInputStream(raw);
             XSSFWorkbook wb = new XSSFWorkbook(in);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            BnExportStyles styles = BnExportStyles.create(wb);
            BnRulesDefinitionSheet.appendAndMoveFirst(wb, styles);
            wb.write(out);
            return out.toByteArray();
        }
    }
}
