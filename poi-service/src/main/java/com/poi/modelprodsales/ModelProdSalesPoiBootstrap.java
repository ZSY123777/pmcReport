package com.poi.modelprodsales;

import lombok.extern.slf4j.Slf4j;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import java.io.ByteArrayInputStream;
import java.io.IOException;

/**
 * POI 读取 xlsx 时的 Zip 安全阈值（部分 Excel 的 styles.xml 压缩比会触发 Zip bomb 误报）。
 */
@Slf4j
@Component
public class ModelProdSalesPoiBootstrap {

    /** 默认 0.01；部分合法文件 ratio≈0.01 会被拒，调低到 0.001 */
    private static final double MIN_INFLATE_RATIO = 0.001;

    @PostConstruct
    public void initZipSecurity() {
        ZipSecureFile.setMinInflateRatio(MIN_INFLATE_RATIO);
        log.info("[机种产销] POI Zip 安全阈值已设置 MinInflateRatio={}", MIN_INFLATE_RATIO);
    }

    public static Workbook openWorkbook(byte[] bytes, String label) throws IOException {
        ZipSecureFile.setMinInflateRatio(MIN_INFLATE_RATIO);
        log.info("[机种产销] 开始读取 Excel：{}，大小={}", label, ModelProdSalesExcelUtils.formatBytes(bytes.length));
        long t0 = System.currentTimeMillis();
        Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes));
        log.info("[机种产销] Excel 读取完成：{}，Sheet 数={}，耗时 {} ms",
                label, wb.getNumberOfSheets(), System.currentTimeMillis() - t0);
        return wb;
    }
}
