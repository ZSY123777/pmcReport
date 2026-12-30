package com.poi.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.poi.entity.DeliveryRateVersion;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.SheetVisibility;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

import javax.xml.parsers.DocumentBuilderFactory;
import javax.xml.transform.OutputKeys;
import javax.xml.transform.Transformer;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.dom.DOMSource;
import javax.xml.transform.stream.StreamResult;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * 给 OnlyOffice 打开用的整本工作簿。
 * 不改原来的第一张表解析和原文件下载。
 */
public final class DeliveryRateWorkbookSupport {

    private static final ObjectMapper JSON = new ObjectMapper();
    private static final TypeReference<List<String>> HEADER_TYPE = new TypeReference<List<String>>() {
    };
    private static final TypeReference<List<List<String>>> ROW_TYPE = new TypeReference<List<List<String>>>() {
    };

    private DeliveryRateWorkbookSupport() {
    }

    public static boolean isOnlyOfficeKind(String kind) {
        String text = kind == null ? "" : kind.trim().toLowerCase();
        return "smt".equals(text) || "pcb".equals(text);
    }

    public static void requireOnlyOfficeKind(String kind) {
        if (!isOnlyOfficeKind(kind)) {
            throw new IllegalArgumentException("这个页面不用在线表打开");
        }
    }

    /** SMT / PCB，以及按同一套打开的盘点、外协、过期重检、项目BOM、需求、物料计划、下单交期。 */
    public static boolean isOnlyOfficeWorkbookKind(String kind) {
        if (isOnlyOfficeKind(kind)) {
            return true;
        }
        String text = kind == null ? "" : kind.trim().toLowerCase();
        return "inventory".equals(text)
                || "outsource".equals(text)
                || "expiry".equals(text)
                || "projbom".equals(text)
                || "reqmgmt".equals(text)
                || "plancalc".equals(text)
                || "orderdlv".equals(text);
    }

    public static void requireOnlyOfficeWorkbookKind(String kind) {
        if (!isOnlyOfficeWorkbookKind(kind)) {
            throw new IllegalArgumentException("这个页面不用在线表打开");
        }
    }

    public static final class OpenWorkbook {
        public final byte[] bytes;
        public final String fileName;

        public OpenWorkbook(byte[] bytes, String fileName) {
            this.bytes = bytes;
            this.fileName = fileName;
        }
    }

    public static OpenWorkbook openWorkbook(DeliveryRateVersion original, DeliveryRateVersion detail) {
        return openWorkbook(original, detail, null);
    }

    public static OpenWorkbook openWorkbook(DeliveryRateVersion original, DeliveryRateVersion detail, String sheetName) {
        OpenWorkbook open;
        if (original != null && original.getFileBytes() != null && original.getFileBytes().length > 0) {
            open = toOpenable(original.getFileBytes(), original.getFileName());
        } else if (detail == null) {
            throw new IllegalArgumentException("版本不存在");
        } else {
            open = new OpenWorkbook(fromStoredGrid(detail), openName(detail.getFileName(), true));
        }
        byte[] focused = withActiveSheet(open.bytes, sheetName);
        return focused == open.bytes ? open : new OpenWorkbook(focused, open.fileName);
    }

    /** 只改打开时停在哪一张表，不改格子。找不到或已隐藏则原样返回。 */
    public static byte[] withActiveSheet(byte[] bytes, String sheetName) {
        String want = sheetName == null ? "" : sheetName.trim();
        if (!isZip(bytes) || want.isEmpty()) {
            return bytes;
        }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            boolean changed = false;
            try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(bytes));
                 ZipOutputStream zout = new ZipOutputStream(out)) {
                ZipEntry entry;
                while ((entry = zin.getNextEntry()) != null) {
                    byte[] data = readAll(zin);
                    if ("xl/workbook.xml".equals(entry.getName())) {
                        byte[] next = rewriteActiveTab(data, want);
                        if (next != null) {
                            data = next;
                            changed = true;
                        }
                    }
                    ZipEntry copy = new ZipEntry(entry.getName());
                    zout.putNextEntry(copy);
                    zout.write(data);
                    zout.closeEntry();
                }
            }
            return changed ? out.toByteArray() : bytes;
        } catch (Exception e) {
            return bytes;
        }
    }

    public static Map<String, Object> sheetInfo(byte[] bytes) {
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            List<String> sheets = new ArrayList<String>();
            for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
                if (workbook.getSheetVisibility(i) != SheetVisibility.VISIBLE) {
                    continue;
                }
                String name = workbook.getSheetName(i);
                if (name != null && !name.trim().isEmpty()) {
                    sheets.add(name);
                }
            }
            String active = "";
            int activeIndex = workbook.getActiveSheetIndex();
            if (activeIndex >= 0 && activeIndex < workbook.getNumberOfSheets()
                    && workbook.getSheetVisibility(activeIndex) == SheetVisibility.VISIBLE) {
                active = workbook.getSheetName(activeIndex);
            } else if (!sheets.isEmpty()) {
                active = sheets.get(0);
            }
            Map<String, Object> data = new LinkedHashMap<String, Object>();
            data.put("sheets", sheets);
            data.put("activeSheet", active == null ? "" : active);
            return data;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("读不出工作表：" + e.getMessage());
        }
    }

    public static OpenWorkbook toOpenable(byte[] bytes, String fileName) {
        if (isZip(bytes)) {
            return new OpenWorkbook(bytes, openName(fileName, false));
        }
        return new OpenWorkbook(convertToXlsx(bytes), openName(fileName, true));
    }

    static String openName(String fileName, boolean forceXlsx) {
        String name = fileName == null ? "" : fileName.trim();
        if (name.isEmpty()) {
            return "delivery.xlsx";
        }
        String lower = name.toLowerCase();
        if (forceXlsx || lower.endsWith(".xls")) {
            int dot = name.lastIndexOf('.');
            String base = dot > 0 ? name.substring(0, dot) : name;
            return base + ".xlsx";
        }
        if (lower.endsWith(".xlsx") || lower.endsWith(".xlsm")) {
            return name;
        }
        return name + ".xlsx";
    }

    private static boolean isZip(byte[] bytes) {
        return bytes != null && bytes.length >= 2 && bytes[0] == 'P' && bytes[1] == 'K';
    }

    private static byte[] convertToXlsx(byte[] bytes) {
        try (Workbook src = WorkbookFactory.create(new ByteArrayInputStream(bytes));
             XSSFWorkbook dest = new XSSFWorkbook();
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            for (int i = 0; i < src.getNumberOfSheets(); i++) {
                Sheet from = src.getSheetAt(i);
                Sheet to = dest.createSheet(safeSheetName(from.getSheetName(), i));
                copySheet(from, to);
                dest.setSheetVisibility(i, src.getSheetVisibility(i));
            }
            int active = src.getActiveSheetIndex();
            if (active >= 0 && active < dest.getNumberOfSheets()) {
                dest.setActiveSheet(active);
            }
            dest.write(out);
            return out.toByteArray();
        } catch (Exception e) {
            throw new IllegalArgumentException("旧版 .xls 转不成在线表：" + e.getMessage());
        }
    }

    private static String safeSheetName(String name, int index) {
        String text = name == null ? "" : name.trim();
        return text.isEmpty() ? ("Sheet" + (index + 1)) : text;
    }

    private static void copySheet(Sheet from, Sheet to) {
        int lastRow = from.getLastRowNum();
        int maxCol = 0;
        for (int r = 0; r <= lastRow; r++) {
            Row srcRow = from.getRow(r);
            if (srcRow == null) {
                continue;
            }
            Row dstRow = to.createRow(r);
            dstRow.setHeight(srcRow.getHeight());
            short lastCell = srcRow.getLastCellNum();
            if (lastCell > maxCol) {
                maxCol = lastCell;
            }
            for (int c = 0; c < lastCell; c++) {
                Cell src = srcRow.getCell(c);
                if (src == null) {
                    continue;
                }
                copyCell(src, dstRow.createCell(c));
            }
        }
        for (int c = 0; c < maxCol; c++) {
            to.setColumnWidth(c, from.getColumnWidth(c));
            if (from.isColumnHidden(c)) {
                to.setColumnHidden(c, true);
            }
        }
        for (int i = 0; i < from.getNumMergedRegions(); i++) {
            CellRangeAddress region = from.getMergedRegion(i);
            if (region != null) {
                to.addMergedRegion(region);
            }
        }
    }

    private static void copyCell(Cell src, Cell dst) {
        CellType type = src.getCellType();
        if (type == CellType.FORMULA) {
            try {
                dst.setCellFormula(src.getCellFormula());
                return;
            } catch (Exception ignore) {
                type = src.getCachedFormulaResultType();
            }
        }
        if (type == CellType.NUMERIC) {
            dst.setCellValue(src.getNumericCellValue());
        } else if (type == CellType.BOOLEAN) {
            dst.setCellValue(src.getBooleanCellValue());
        } else if (type == CellType.STRING) {
            dst.setCellValue(src.getStringCellValue());
        } else if (type == CellType.ERROR) {
            dst.setCellErrorValue(src.getErrorCellValue());
        }
    }

    private static byte[] rewriteActiveTab(byte[] xml, String want) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        Document doc = factory.newDocumentBuilder().parse(new ByteArrayInputStream(xml));
        NodeList sheets = doc.getElementsByTagNameNS("*", "sheet");
        if (sheets.getLength() == 0) {
            sheets = doc.getElementsByTagName("sheet");
        }
        int index = -1;
        for (int i = 0; i < sheets.getLength(); i++) {
            Element sheet = (Element) sheets.item(i);
            String name = sheet.getAttribute("name");
            if (!want.equals(name)) {
                continue;
            }
            String state = sheet.getAttribute("state");
            if ("hidden".equalsIgnoreCase(state) || "veryHidden".equalsIgnoreCase(state)) {
                return null;
            }
            index = i;
            break;
        }
        if (index < 0) {
            return null;
        }
        NodeList views = doc.getElementsByTagNameNS("*", "workbookView");
        if (views.getLength() == 0) {
            views = doc.getElementsByTagName("workbookView");
        }
        Element view;
        if (views.getLength() == 0) {
            Element bookViews = doc.createElement("bookViews");
            view = doc.createElement("workbookView");
            bookViews.appendChild(view);
            Element workbook = doc.getDocumentElement();
            if (sheets.getLength() > 0 && sheets.item(0).getParentNode() != null) {
                workbook.insertBefore(bookViews, sheets.item(0).getParentNode());
            } else {
                workbook.appendChild(bookViews);
            }
        } else {
            view = (Element) views.item(0);
        }
        String current = view.getAttribute("activeTab");
        if (String.valueOf(index).equals(current)) {
            return null;
        }
        view.setAttribute("activeTab", String.valueOf(index));
        Transformer transformer = TransformerFactory.newInstance().newTransformer();
        transformer.setOutputProperty(OutputKeys.ENCODING, "UTF-8");
        transformer.setOutputProperty(OutputKeys.OMIT_XML_DECLARATION, "no");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        transformer.transform(new DOMSource(doc), new StreamResult(out));
        return out.toByteArray();
    }

    private static byte[] readAll(java.io.InputStream in) throws java.io.IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private static byte[] fromStoredGrid(DeliveryRateVersion detail) {
        try {
            List<String> headers = JSON.readValue(detail.getHeadersJson(), HEADER_TYPE);
            JsonNode body = JSON.readTree(detail.getRowsJson());
            List<List<String>> rows;
            if (body != null && body.isObject() && body.has("grid")) {
                rows = JSON.convertValue(body.get("grid"), ROW_TYPE);
            } else {
                rows = JSON.convertValue(body, ROW_TYPE);
            }
            try (XSSFWorkbook workbook = new XSSFWorkbook();
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                Sheet sheet = workbook.createSheet("Sheet1");
                int width = headers == null ? 0 : headers.size();
                Row headerRow = sheet.createRow(0);
                for (int c = 0; c < width; c++) {
                    headerRow.createCell(c).setCellValue(headers.get(c) == null ? "" : headers.get(c));
                }
                if (rows != null) {
                    for (int r = 0; r < rows.size(); r++) {
                        Row excelRow = sheet.createRow(r + 1);
                        List<String> line = rows.get(r);
                        for (int c = 0; c < width; c++) {
                            String value = line != null && c < line.size() && line.get(c) != null ? line.get(c) : "";
                            excelRow.createCell(c).setCellValue(value);
                        }
                    }
                }
                workbook.write(out);
                return out.toByteArray();
            }
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("这个版本打不开在线表");
        }
    }
}
