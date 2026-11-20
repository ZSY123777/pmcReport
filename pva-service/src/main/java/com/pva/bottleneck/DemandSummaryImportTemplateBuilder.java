package com.pva.bottleneck;

import java.io.IOException;

/**
 * RD需求汇总上传模板：固定使用剪裁后的导出样式模板（classpath）。
 */
public final class DemandSummaryImportTemplateBuilder {

    private DemandSummaryImportTemplateBuilder() {
    }

    public static byte[] build() throws IOException {
        return BnClasspathImportTemplate.load(BnClasspathImportTemplate.RD_DEMAND_IMPORT);
    }
}
