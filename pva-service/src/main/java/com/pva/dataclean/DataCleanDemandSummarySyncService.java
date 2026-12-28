package com.pva.dataclean;

import com.pva.bottleneck.BnAltGroupScope;
import com.pva.bottleneck.DemandSummaryImporter;
import com.pva.bottleneck.DemandSummaryLayout;
import com.pva.bottleneck.DemandSummarySheetNames;
import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipFile;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * RD 物料总需求清洗存档：后台读「BOM清单&需求-DP」，规范化第 1 行分配类型后导入 BN_DemandSummary。
 */
@Service
public class DataCleanDemandSummarySyncService {

    private static final Logger log = LoggerFactory.getLogger(DataCleanDemandSummarySyncService.class);

    private static final Pattern REL_TAG = Pattern.compile("(?is)<Relationship\\b[^>]*/>");
    private static final Pattern SHEET_TAG = Pattern.compile("(?is)<sheet\\b[^>]*/>");
    private static final Pattern ATTR = Pattern.compile("([\\w:]+)=\"([^\"]*)\"");

    @Value("${pva.data-clean.demand-summary-sync-enabled:true}")
    private boolean enabled;

    @Value("${pva.data-clean.demand-summary-sync-max-sheet-mb:1024}")
    private int maxSheetMb;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    public int syncFromFile(Path cleanedWorkbook, String triggeredBy, String sourceFileName) throws IOException {
        if (!enabled || cleanedWorkbook == null || !Files.isRegularFile(cleanedWorkbook)) {
            return 0;
        }
        if (!DataCleanRdDemandWorkbook.isRdDemandFileName(sourceFileName)) {
            return 0;
        }
        String bomSheet = findBomDemandSheetName(cleanedWorkbook);
        if (bomSheet == null) {
            log.info("清洗档无「{}」，跳过 RD需求汇总同步：{}", DemandSummaryLayout.UPLOAD_SHEET_RD_BOM, sourceFileName);
            return 0;
        }
        long sheetBytes = uncompressedSheetBytes(cleanedWorkbook, bomSheet);
        long maxBytes = Math.max(16, maxSheetMb) * 1024L * 1024L;
        if (sheetBytes > maxBytes) {
            throw new IOException("「" + bomSheet + "」解压约 "
                    + DataCleanArchiveStore.humanSize(sheetBytes) + "，超过上限 " + maxSheetMb + "MB");
        }
        String actor = triggeredBy == null ? "" : triggeredBy.trim();
        String uploadUser = actor.isEmpty() ? BnAltGroupScope.GLOBAL_UPLOAD_USER : actor;
        ZipSecureFile.setMinInflateRatio(0.001);
        Path slim = Files.createTempFile("dc-demand-summary-", ".xlsx");
        try {
            DataCleanSlimWorkbook.extractSheet(cleanedWorkbook, bomSheet, slim);
            Map<String, Object> summary = new DemandSummaryImporter(jdbcTemplate)
                    .importFromCleanedRdWorkbook(slim, uploadUser);
            Object n = summary.get("importedRows");
            int rows = n instanceof Number ? ((Number) n).intValue() : 0;
            log.info("RD需求汇总同步：importedRows={} sheet={} by={}", rows, summary.get("sheet"), uploadUser);
            return rows;
        } catch (Exception ex) {
            if (ex instanceof IOException) {
                throw (IOException) ex;
            }
            throw new IOException(ex.getMessage(), ex);
        } finally {
            Files.deleteIfExists(slim);
        }
    }

    private static String findBomDemandSheetName(Path xlsx) throws IOException {
        for (String name : readSheetNames(xlsx).values()) {
            if (DemandSummarySheetNames.isBomDemandDp(name)) {
                return DemandSummarySheetNames.normalize(name);
            }
        }
        return findBomDemandSheetNameViaPoi(xlsx);
    }

    private static String findBomDemandSheetNameViaPoi(Path xlsx) {
        ZipSecureFile.setMinInflateRatio(0.001);
        try (Workbook wb = WorkbookFactory.create(xlsx.toFile())) {
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                String name = wb.getSheetName(i);
                if (DemandSummarySheetNames.isBomDemandDp(name)) {
                    return DemandSummarySheetNames.normalize(name);
                }
            }
        } catch (Exception ex) {
            log.warn("zip 未识别到 BOM 需求 Sheet，POI 枚举亦失败: {}", ex.getMessage());
        }
        return null;
    }

    private static long uncompressedSheetBytes(Path xlsx, String sheetName) throws IOException {
        String path = sheetZipPath(xlsx, sheetName);
        if (path == null) {
            return 0L;
        }
        try (ZipFile zf = new ZipFile(xlsx.toFile())) {
            ZipArchiveEntry entry = zf.getEntry(path);
            return entry == null ? 0L : entry.getSize();
        }
    }

    private static String sheetZipPath(Path xlsx, String sheetName) throws IOException {
        Map<String, String> map = readSheetNames(xlsx);
        for (Map.Entry<String, String> e : map.entrySet()) {
            if (sheetName.equals(e.getValue())
                    || DemandSummarySheetNames.normalize(sheetName)
                            .equals(DemandSummarySheetNames.normalize(e.getValue()))) {
                return e.getKey();
            }
        }
        return null;
    }

    private static Map<String, String> readSheetNames(Path xlsx) throws IOException {
        Map<String, String> out = new LinkedHashMap<String, String>();
        try (ZipFile zf = new ZipFile(xlsx.toFile())) {
            ZipArchiveEntry wbE = zf.getEntry("xl/workbook.xml");
            ZipArchiveEntry relsE = zf.getEntry("xl/_rels/workbook.xml.rels");
            if (wbE == null || relsE == null) {
                return out;
            }
            String wb = readZipText(zf, wbE, 16 << 20);
            String rels = readZipText(zf, relsE, 4 << 20);
            Map<String, String> targetById = new LinkedHashMap<String, String>();
            Matcher rm = REL_TAG.matcher(rels);
            while (rm.find()) {
                String tag = rm.group();
                String id = attr(tag, "Id");
                String target = attr(tag, "Target");
                if (id != null && target != null) {
                    targetById.put(id, normalizeTarget(target));
                }
            }
            Matcher sm = SHEET_TAG.matcher(wb);
            while (sm.find()) {
                String tag = sm.group();
                String name = attr(tag, "name");
                String rid = attr(tag, "r:id");
                if (rid == null) {
                    rid = attr(tag, "id");
                }
                if (name == null || rid == null) {
                    continue;
                }
                String target = targetById.get(rid);
                if (target != null) {
                    out.put(target, name);
                }
            }
        }
        return out;
    }

    private static String readZipText(ZipFile zf, ZipArchiveEntry e, int max) throws IOException {
        try (java.io.InputStream in = zf.getInputStream(e)) {
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int total = 0;
            int n;
            while ((n = in.read(buf)) > 0 && total < max) {
                int take = Math.min(n, max - total);
                bos.write(buf, 0, take);
                total += take;
            }
            return bos.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static String normalizeTarget(String target) {
        String t = target == null ? "" : target.trim();
        if (t.startsWith("/")) {
            t = t.substring(1);
        }
        if (!t.startsWith("xl/")) {
            t = "xl/" + t.replace('\\', '/');
        }
        return t;
    }

    private static String attr(String tag, String name) {
        Matcher m = ATTR.matcher(tag);
        while (m.find()) {
            if (name.equals(m.group(1))) {
                return m.group(2);
            }
        }
        return null;
    }
}