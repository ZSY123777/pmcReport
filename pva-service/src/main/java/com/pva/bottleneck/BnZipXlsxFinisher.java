package com.pva.bottleneck;

import org.apache.commons.compress.archivers.zip.ZipArchiveEntry;
import org.apache.commons.compress.archivers.zip.ZipArchiveOutputStream;
import org.apache.commons.compress.archivers.zip.ZipFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.Deflater;

/**
 * POI {@code wb.write} 产出 xlsx(zip) 后：流式读 zip → 仅对登记公式 sheet 注入 {@code <f>} → 删 calcChain → 重打 zip。
 * 未改动的 entry 用 {@link ZipArchiveOutputStream#addRawArchiveEntry} 拷贝压缩流，避免整包解压再 DEFLATE。
 */
final class BnZipXlsxFinisher {

    private static final Pattern SHEET_PATH = Pattern.compile("xl/worksheets/sheet(\\d+)\\.xml");
    private static final int COPY_BUF = 262144;

    private BnZipXlsxFinisher() {
    }

    static byte[] finish(byte[] zipBytes, BnFormulaRegistry registry) {
        if (zipBytes == null || zipBytes.length < 4) {
            return zipBytes;
        }
        Path tmp = null;
        try {
            tmp = Files.createTempFile("bn-xlsx-in-", ".zip");
            Files.write(tmp, zipBytes);
            return finish(tmp, registry);
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("BnZipXlsxFinisher failed: " + ex.getMessage(), ex);
        } finally {
            if (tmp != null) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException ignored) {
                    // ignore
                }
            }
        }
    }

    static byte[] finish(Path zipPath, BnFormulaRegistry registry) throws IOException {
        Set<Integer> formulaSheets = formulaSheetIndexes(registry);
        boolean needsInject = !formulaSheets.isEmpty();
        if (!needsInject && !zipContainsEntry(zipPath, "xl/calcChain.xml")) {
            return Files.readAllBytes(zipPath);
        }

        // 风险填充色的 dxf 起始索引：styles 里已有的 dxf 数（缺口字体色等）之后追加，
        // 条件格式规则的 dxfId 必须用这个基数 + 偏移，否则会指向已有的字体色 dxf。
        int riskDxfBase = BnConditionalDxfPatcher.readExistingDxfCount(zipPath);

        Map<String, byte[]> patchedByEntry = needsInject
                ? patchFormulaSheetsParallel(zipPath, registry, formulaSheets, riskDxfBase)
                : Collections.<String, byte[]>emptyMap();

        Path outTmp = Files.createTempFile("bn-xlsx-out-", ".xlsx");
        boolean changed = !patchedByEntry.isEmpty();
        try (ZipFile zf = new ZipFile(zipPath.toFile());
             ZipArchiveOutputStream zos = new ZipArchiveOutputStream(outTmp.toFile())) {
            zos.setLevel(Deflater.BEST_SPEED);
            Enumeration<ZipArchiveEntry> en = zf.getEntries();
            while (en.hasMoreElements()) {
                ZipArchiveEntry entry = en.nextElement();
                String name = entry.getName();
                if ("xl/calcChain.xml".equals(name)) {
                    changed = true;
                    continue;
                }
                byte[] replaced = replacementEntry(zf, entry, name, patchedByEntry);
                if (replaced != null) {
                    changed = true;
                    ZipArchiveEntry outEntry = new ZipArchiveEntry(name);
                    zos.putArchiveEntry(outEntry);
                    zos.write(replaced);
                    zos.closeArchiveEntry();
                } else {
                    byte[] patched = patchedByEntry.get(name);
                    if (patched != null) {
                        changed = true;
                        ZipArchiveEntry outEntry = new ZipArchiveEntry(name);
                        zos.putArchiveEntry(outEntry);
                        zos.write(patched);
                        zos.closeArchiveEntry();
                    } else {
                        zos.addRawArchiveEntry(entry, zf.getRawInputStream(entry));
                    }
                }
            }
        }
        if (!changed) {
            Files.deleteIfExists(outTmp);
            return Files.readAllBytes(zipPath);
        }
        try {
            return Files.readAllBytes(outTmp);
        } finally {
            Files.deleteIfExists(outTmp);
        }
    }

    private static boolean zipContainsEntry(Path zipPath, String entryName) throws IOException {
        try (ZipFile zf = new ZipFile(zipPath.toFile())) {
            return zf.getEntry(entryName) != null;
        }
    }

    /** 多分机种 sheet 公式注入互不依赖，先并行 patch 再单线程重打 zip。 */
    private static Map<String, byte[]> patchFormulaSheetsParallel(Path zipPath, BnFormulaRegistry registry,
                                                                 Set<Integer> formulaSheets,
                                                                 int riskDxfBase) throws IOException {
        Map<String, PatchJob> jobs = new HashMap<>();
        try (ZipFile zf = new ZipFile(zipPath.toFile())) {
            Enumeration<ZipArchiveEntry> en = zf.getEntries();
            while (en.hasMoreElements()) {
                ZipArchiveEntry entry = en.nextElement();
                String name = entry.getName();
                int sheetIndex = sheetIndexFromPath(name);
                if (sheetIndex < 0 || !formulaSheets.contains(sheetIndex)) {
                    continue;
                }
                List<BnFormulaRegistry.Entry> formulas = registry.entriesForSheetIndex(sheetIndex);
                if (formulas == null || formulas.isEmpty()) {
                    continue;
                }
                jobs.put(name, new PatchJob(readEntry(zf, entry), formulas));
            }
        }
        if (jobs.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, byte[]> out = new ConcurrentHashMap<>(jobs.size());
        jobs.entrySet().parallelStream().forEach(en -> {
            PatchJob job = en.getValue();
            byte[] patched = BnWorksheetFormulaInjector.inject(job.xml, job.formulas);
            byte[] fixed = needsSharedFormulaFix(patched)
                    ? BnWorksheetFormulaFixer.fixInjected(patched)
                    : patched;
            // 登记公式注入时已 formatFormulaBodyForXmlStorage；勿再全表 LET 变换（易损坏分机种 sheet）
            String sheetName = job.formulas.isEmpty() ? "" : job.formulas.get(0).sheetName;
            boolean keepMerged = BnSheetNames.PROD_PLAN.equals(sheetName)
                    || BnSheetNames.BOM_LIST.equals(sheetName);
            byte[] patchedXml = BnOoxmlFormulaSanitizer.patchInjectedFormulaWorksheetXml(fixed, keepMerged);
            // 条件格式补 dxfId：POI（SXSSF）不会写，不补则风险文字有、底色无
            out.put(en.getKey(), BnConditionalDxfPatcher.patchWorksheet(patchedXml, riskDxfBase));
        });
        return out;
    }

    private static final class PatchJob {
        final byte[] xml;
        final List<BnFormulaRegistry.Entry> formulas;

        PatchJob(byte[] xml, List<BnFormulaRegistry.Entry> formulas) {
            this.xml = xml;
            this.formulas = formulas;
        }
    }

    private static byte[] replacementEntry(ZipFile zf, ZipArchiveEntry entry, String name,
                                           Map<String, byte[]> patchedByEntry) throws IOException {
        if (patchedByEntry.containsKey(name)) {
            return null;
        }
        if ("xl/styles.xml".equals(name)) {
            byte[] raw = readEntry(zf, entry);
            // 顺序很重要：先补齐 cellStyles，再插 dxfs。
            // OOXML 规定 dxfs 必须在 cellStyles 之后，顺序颠倒会让 Excel 判 styles.xml 非法、整段样式被删
            // —— 表现就是所有 sheet 边框和底色全丢。
            byte[] normalized = BnStylesXmlNormalizer.normalize(raw);
            byte[] patched = BnConditionalDxfPatcher.patchStyles(normalized);
            return java.util.Arrays.equals(patched, raw) ? null : patched;
        }
        if (BnOfficeOpenXmlPackaging.CONTENT_TYPES.equals(name)
                || BnOfficeOpenXmlPackaging.WORKBOOK_RELS.equals(name)) {
            byte[] raw = readEntry(zf, entry);
            byte[] patched = BnOfficeOpenXmlPackaging.CONTENT_TYPES.equals(name)
                    ? BnOfficeOpenXmlPackaging.patchContentTypes(raw, false, true)
                    : BnOfficeOpenXmlPackaging.patchWorkbookRels(raw, false, true);
            if (patched == null || java.util.Arrays.equals(patched, raw)) {
                return null;
            }
            return patched;
        }
        return null;
    }

    /** 登记簿注入的公式无 POI 共享公式；无 {@code si=} 时跳过整表 fixer 扫描。 */
    private static boolean needsSharedFormulaFix(byte[] xml) {
        return indexOfAscii(xml, "si=\"") >= 0;
    }

    private static int indexOfAscii(byte[] data, String needle) {
        byte[] pat = needle.getBytes(StandardCharsets.US_ASCII);
        if (pat.length == 0 || data.length < pat.length) {
            return -1;
        }
        outer:
        for (int i = 0; i <= data.length - pat.length; i++) {
            for (int j = 0; j < pat.length; j++) {
                if (data[i + j] != pat[j]) {
                    continue outer;
                }
            }
            return i;
        }
        return -1;
    }

    static boolean containsCalcChain(byte[] zipBytes) {
        try {
            return BnZipBytes.readAllEntries(zipBytes).containsKey("xl/calcChain.xml");
        } catch (Exception ignored) {
            return false;
        }
    }

    private static Set<Integer> formulaSheetIndexes(BnFormulaRegistry registry) {
        Set<Integer> out = new HashSet<>();
        if (registry == null || registry.totalCount() <= 0) {
            return out;
        }
        for (int idx : registry.sheetIndexes()) {
            if (!registry.entriesForSheetIndex(idx).isEmpty()) {
                out.add(idx);
            }
        }
        return out;
    }

    private static byte[] readEntry(ZipFile zf, ZipArchiveEntry entry) throws IOException {
        try (InputStream in = zf.getInputStream(entry)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream(Math.max(4096, (int) entry.getSize()));
            byte[] buf = new byte[COPY_BUF];
            int n;
            while ((n = in.read(buf)) >= 0) {
                if (n > 0) {
                    bos.write(buf, 0, n);
                }
            }
            return bos.toByteArray();
        }
    }

    private static int sheetIndexFromPath(String path) {
        Matcher m = SHEET_PATH.matcher(path);
        if (!m.matches()) {
            return -1;
        }
        return Integer.parseInt(m.group(1)) - 1;
    }
}
