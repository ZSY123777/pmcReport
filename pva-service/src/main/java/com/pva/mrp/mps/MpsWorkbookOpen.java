package com.pva.mrp.mps;

import com.pva.excel.PvaExcelBytes;
import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackageAccess;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

/** 机种产销导入：打开工作簿（部分 xlsm POI 直读报 UNKNOWN，走 openpyxl 重写）。 */
public final class MpsWorkbookOpen {

    private static final Logger log = LoggerFactory.getLogger(MpsWorkbookOpen.class);
    private static final double MIN_INFLATE_RATIO = 0.001d;

    static {
        org.apache.poi.util.IOUtils.setByteArrayMaxOverride(Integer.MAX_VALUE);
    }

    private MpsWorkbookOpen() {
    }

    public static Workbook open(byte[] workbookBytes) throws IOException {
        if (workbookBytes == null || workbookBytes.length == 0) {
            throw new IllegalArgumentException("工作簿为空");
        }
        ZipSecureFile.setMinInflateRatio(MIN_INFLATE_RATIO);
        try {
            return WorkbookFactory.create(new ByteArrayInputStream(workbookBytes));
        } catch (IOException fromBytes) {
            log.info("MPS workbook byte stream open failed ({}), try zip repack", fromBytes.getMessage());
        }
        try {
            byte[] repacked = MpsXlsxZipRepack.repack(workbookBytes);
            return WorkbookFactory.create(new ByteArrayInputStream(repacked));
        } catch (IOException repackErr) {
            log.info("MPS zip repack skipped or failed ({}), try openpyxl repair", repackErr.getMessage());
        }
        File tmp = PvaExcelBytes.createImportTempFile("mps-ingest.xlsm");
        try {
            Files.write(tmp.toPath(), workbookBytes);
            return openFromDisk(tmp.toPath());
        } finally {
            if (!tmp.delete()) {
                tmp.deleteOnExit();
            }
        }
    }

    private static Workbook openFromDisk(java.nio.file.Path path) throws IOException {
        ZipSecureFile.setMinInflateRatio(MIN_INFLATE_RATIO);
        File readable = path.toFile();
        try (OPCPackage ignored = OPCPackage.open(readable, PackageAccess.READ)) {
            return WorkbookFactory.create(readable);
        } catch (Exception openErr) {
            log.warn("MPS OPCPackage/POI open failed ({}), try openpyxl repair: {}", openErr.getMessage(), path);
        }
        File repaired = PvaExcelBytes.repairXlsxViaOpenpyxlFile(path);
        try {
            return WorkbookFactory.create(repaired);
        } finally {
            if (!repaired.delete()) {
                repaired.deleteOnExit();
            }
        }
    }
}