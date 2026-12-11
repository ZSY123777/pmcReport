package com.pva.bottleneck;

import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * 瓶颈明细上传模板：先 zip 裁剪为 9 张源表，再 POI 追加首页「规则定义」（无公式）。
 * 分机种/汇总页已去掉，避免 POI 回写破坏 LET 公式。
 */
public final class BnImportTemplateBuilder {

    private BnImportTemplateBuilder() {
    }

    public static byte[] build() throws IOException {
        byte[] raw = BnClasspathImportTemplate.load(BnClasspathImportTemplate.BN_IMPORT);
        byte[] pruned = BnImportTemplatePruner.toUploadTemplate(raw);
        try (ByteArrayInputStream in = new ByteArrayInputStream(pruned);
             XSSFWorkbook wb = new XSSFWorkbook(in);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            BnExportStyles styles = BnExportStyles.create(wb);
            BnRulesDefinitionSheet.appendAndMoveFirst(wb, styles);
            wb.write(out);
            return out.toByteArray();
        }
    }
}