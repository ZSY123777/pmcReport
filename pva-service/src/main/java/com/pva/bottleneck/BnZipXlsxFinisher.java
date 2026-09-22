package com.pva.bottleneck;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/** POI 写出后：流式读 zip → 仅改含登记公式的 sheet → 删 calcChain → 重打 zip。 */
final class BnZipXlsxFinisher {

    private static final Pattern SHEET_PATH = Pattern.compile("xl/worksheets/sheet(\\d+)\\.xml");
    private static final int COPY_BUF = 65536;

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
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        boolean changed = false;
        try (ZipFile zf = new ZipFile(zipPath.toFile());
             ZipOutputStream zos = new ZipOutputStream(bos)) {
            zos.setLevel(Deflater.BEST_SPEED);
            Enumeration<? extends ZipEntry> en = zf.entries();
            while (en.hasMoreElements()) {
                ZipEntry entry = en.nextElement();
                String name = entry.getName();
                if ("xl/calcChain.xml".equals(name)) {
                    changed = true;
                    continue;
                }
                zos.putNextEntry(new ZipEntry(name));
                int sheetIndex = sheetIndexFromPath(name);
                List<BnFormulaRegistry.Entry> formulas = sheetIndex >= 0 && formulaSheets.contains(sheetIndex)
                        ? registry.entriesForSheetIndex(sheetIndex)
                        : null;
                if (formulas != null && !formulas.isEmpty()) {
                    byte[] data = readEntry(zf, entry);
                    byte[] patched = BnWorksheetFormulaInjector.inject(data, formulas);
                    byte[] fixed = BnWorksheetFormulaFixer.fix(patched);
                    byte[] out = BnOoxmlFormulaSanitizer.sanitizeSheetXml(fixed);
                    if (out != data) {
                        changed = true;
                    }
                    zos.write(out);
                } else {
                    copyEntry(zf, entry, zos);
                }
                zos.closeEntry();
            }
        }
        if (!changed) {
            return Files.readAllBytes(zipPath);
        }
        return bos.toByteArray();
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

    private static void copyEntry(ZipFile zf, ZipEntry entry, ZipOutputStream zos) throws IOException {
        try (InputStream in = zf.getInputStream(entry)) {
            byte[] buf = new byte[COPY_BUF];
            int n;
            while ((n = in.read(buf)) >= 0) {
                if (n > 0) {
                    zos.write(buf, 0, n);
                }
            }
        }
    }

    private static byte[] readEntry(ZipFile zf, ZipEntry entry) throws IOException {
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
