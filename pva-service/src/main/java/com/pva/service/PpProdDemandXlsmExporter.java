package com.pva.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipInputStream;

/**
 * PC「我的导出」：与 {@link PvaInventoryXlsmExporter} 相同思路——POI 写 xlsx，zip 级注入 VBA + 提交按钮。
 */
@Component
public class PpProdDemandXlsmExporter {

    private static final Logger log = LoggerFactory.getLogger(PpProdDemandXlsmExporter.class);

    public static final String MACRO_VERSION = com.pva.proddemand.PpPlanScope.PP_SUBMIT_MACRO_VERSION;
    private static final String VBA_BUNDLE = "/templates/PP_ProdDemandSubmit.zip";

    private final String publicApiBase;
    private final boolean xlsmEnabled;

    public PpProdDemandXlsmExporter(
            @Value("${pva.public-api-base:http://127.0.0.1:8082/pva-api}") String publicApiBase,
            @Value("${pva.pp-export-xlsm:true}") boolean xlsmEnabled) {
        this.publicApiBase = publicApiBase == null ? "" : publicApiBase.trim();
        this.xlsmEnabled = xlsmEnabled;
    }

    public boolean templateAvailable() {
        if (!xlsmEnabled) {
            return false;
        }
        try {
            return loadSubmitTemplateZip() != null;
        } catch (IOException e) {
            return false;
        }
    }

    public byte[] wrapSubmitWorkbookOrPlain(byte[] dataXlsx, int submitButtonCol0, String detailSheetName) {
        if (!xlsmEnabled || dataXlsx == null || dataXlsx.length == 0) {
            return dataXlsx;
        }
        try {
            byte[] templateZip = loadSubmitTemplateZip();
            if (templateZip == null) {
                log.warn("PP submit template missing, fallback to xlsx");
                return dataXlsx;
            }
            byte[] xlsm = PvaInventoryXlsmExporter.finishPpProdDemandSubmitWorkbook(
                    dataXlsx, templateZip, submitButtonCol0, detailSheetName);
            if (!isMacroEnabledWorkbook(xlsm)) {
                log.warn("PP xlsm package check failed, fallback to xlsx");
                return dataXlsx;
            }
            return xlsm;
        } catch (Exception e) {
            log.warn("PP xlsm inject failed, fallback to xlsx: {}", e.toString());
            return dataXlsx;
        }
    }

    /** @deprecated 使用 {@link #wrapSubmitWorkbookOrPlain(byte[], int, String)} */
    public byte[] wrapSubmitWorkbookOrPlain(byte[] dataXlsx, int submitButtonCol0) {
        return wrapSubmitWorkbookOrPlain(dataXlsx, submitButtonCol0, null);
    }

    /** 下载文件名：仅当 zip 内确有 VBA 且主文档类型为 macroEnabled 时用 .xlsm */
    public static boolean isMacroEnabledWorkbook(byte[] bytes) {
        if (bytes == null || bytes.length < 4 || bytes[0] != 0x50 || bytes[1] != 0x4B) {
            return false;
        }
        boolean hasVba = false;
        boolean macroMain = false;
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            java.util.zip.ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if ("xl/vbaProject.bin".equals(e.getName())) {
                    hasVba = true;
                }
                if ("[Content_Types].xml".equals(e.getName())) {
                    String ct = new String(zis.readAllBytes(), StandardCharsets.UTF_8);
                    macroMain = ct.contains("macroEnabled.main+xml");
                }
            }
        } catch (IOException ex) {
            return false;
        }
        return hasVba && macroMain;
    }

    public String apiBaseForExport() {
        return publicApiBase;
    }

    private static byte[] loadSubmitTemplateZip() throws IOException {
        try (InputStream in = PpProdDemandXlsmExporter.class.getResourceAsStream(VBA_BUNDLE)) {
            if (in == null) {
                return null;
            }
            return in.readAllBytes();
        }
    }
}
