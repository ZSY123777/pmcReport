package com.pva.proddemand;

import com.pva.bottleneck.BnOfficeOpenXmlPackaging;
import com.pva.bottleneck.BnWorksheetFormulaFixer;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/** POI 写盘后修复共享公式等，避免 Excel 打开报「已删除的记录: 共享公式」。 */
final class PpExportZipPost {

    private PpExportZipPost() {
    }

    static byte[] finish(byte[] xlsxBytes) throws IOException {
        if (xlsxBytes == null || xlsxBytes.length == 0) {
            return xlsxBytes;
        }
        Map<String, byte[]> zip = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(xlsxBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                zip.put(entry.getName(), zis.readAllBytes());
            }
        }
        for (Map.Entry<String, byte[]> e : zip.entrySet()) {
            String name = e.getKey();
            if (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml")) {
                byte[] xml = e.getValue();
                if (worksheetXmlNeedsFormulaFix(xml)) {
                    e.setValue(BnWorksheetFormulaFixer.fix(xml));
                }
            }
        }
        byte[] styles = zip.get("xl/styles.xml");
        if (styles != null) {
            byte[] normalized = normalizeStylesXml(styles);
            if (normalized != styles) {
                zip.put("xl/styles.xml", normalized);
            }
        }
        if (zip.remove(BnOfficeOpenXmlPackaging.CALC_CHAIN_ENTRY) != null) {
            byte[] ct = zip.get(BnOfficeOpenXmlPackaging.CONTENT_TYPES);
            if (ct != null) {
                byte[] patched = BnOfficeOpenXmlPackaging.patchContentTypes(ct, false, true);
                if (patched != null) {
                    zip.put(BnOfficeOpenXmlPackaging.CONTENT_TYPES, patched);
                }
            }
            byte[] rels = zip.get(BnOfficeOpenXmlPackaging.WORKBOOK_RELS);
            if (rels != null) {
                byte[] patched = BnOfficeOpenXmlPackaging.patchWorkbookRels(rels, false, true);
                if (patched != null) {
                    zip.put(BnOfficeOpenXmlPackaging.WORKBOOK_RELS, patched);
                }
            }
        }
        ByteArrayOutputStream bos = new ByteArrayOutputStream(xlsxBytes.length);
        try (ZipOutputStream zos = new ZipOutputStream(bos)) {
            zos.setLevel(Deflater.BEST_SPEED);
            for (Map.Entry<String, byte[]> e : zip.entrySet()) {
                zos.putNextEntry(new ZipEntry(e.getKey()));
                zos.write(e.getValue());
                zos.closeEntry();
            }
        }
        return bos.toByteArray();
    }

    static boolean containsSharedFormulaRef(byte[] xlsxBytes) throws IOException {
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(xlsxBytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (!entry.getName().startsWith("xl/worksheets/sheet") || !entry.getName().endsWith(".xml")) {
                    continue;
                }
                String xml = new String(zis.readAllBytes(), StandardCharsets.UTF_8);
                if (xml.contains("si=\"")) {
                    return true;
                }
            }
        }
        return false;
    }

    private static byte[] normalizeStylesXml(byte[] xml) {
        if (xml == null || xml.length == 0) {
            return xml;
        }
        String s = new String(xml, StandardCharsets.UTF_8);
        if (s.contains("pivotButton")) {
            return xml;
        }
        String out = s.replace(
                "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>",
                "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" "
                        + "pivotButton=\"0\" quotePrefix=\"0\" xfId=\"0\"/>");
        out = out.replace(
                "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/>",
                "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" "
                        + "pivotButton=\"0\" quotePrefix=\"0\"/>");
        return out.equals(s) ? xml : out.getBytes(StandardCharsets.UTF_8);
    }

    /** 无公式的工作表跳过 OOXML 扫描，大文件导出可省数秒～数十秒。 */
    private static boolean worksheetXmlNeedsFormulaFix(byte[] xml) {
        if (xml == null || xml.length < 4) {
            return false;
        }
        if (xml.length < 800) {
            String s = new String(xml, StandardCharsets.UTF_8);
            return s.contains("<f") || s.contains("si=\"");
        }
        boolean hasSi = false;
        for (int i = 0; i < xml.length - 3; i++) {
            if (xml[i] == 's' && xml[i + 1] == 'i' && xml[i + 2] == '=' && xml[i + 3] == '"') {
                hasSi = true;
                break;
            }
        }
        if (hasSi) {
            return true;
        }
        for (int i = 0; i < xml.length - 1; i++) {
            if (xml[i] == '<' && xml[i + 1] == 'f') {
                if (i + 2 >= xml.length) {
                    return true;
                }
                char c = (char) xml[i + 2];
                if (c == '>' || c == ' ' || c == '/') {
                    return true;
                }
            }
        }
        return false;
    }
}
