package com.pva.mrp;

import org.apache.poi.openxml4j.opc.OPCPackage;
import org.apache.poi.openxml4j.opc.PackageAccess;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.util.XMLHelper;
import org.apache.poi.xssf.eventusermodel.ReadOnlySharedStringsTable;
import org.apache.poi.xssf.eventusermodel.XSSFReader;
import org.apache.poi.xssf.eventusermodel.XSSFSheetXMLHandler;
import org.apache.poi.xssf.model.SharedStrings;
import org.apache.poi.xssf.model.StylesTable;
import org.xml.sax.InputSource;
import org.xml.sax.XMLReader;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 基础数据流式解析：只读单元格文本，按行号返回「列下标 → 文本」。
 * 几万行文件比 WorkbookFactory 全量加载快一个数量级。
 */
final class MrpSheetStreamReader {

    private MrpSheetStreamReader() {
    }

    /** 结果：行号（0 基）→ 列下标 → 文本。只保留前 maxRows 行。 */
    static Map<Integer, Map<Integer, String>> read(File file, int maxRows) throws Exception {
        Map<Integer, Map<Integer, String>> out = new LinkedHashMap<>();
        try (OPCPackage pkg = OPCPackage.open(file, PackageAccess.READ)) {
            XSSFReader reader = new XSSFReader(pkg);
            SharedStrings sst = new ReadOnlySharedStringsTable(pkg);
            StylesTable styles = reader.getStylesTable();
            XSSFReader.SheetIterator sheets = (XSSFReader.SheetIterator) reader.getSheetsData();
            if (!sheets.hasNext()) {
                return out;
            }
            try (InputStream stream = sheets.next()) {
                Collector collector = new Collector(out, maxRows);
                XMLReader xmlReader = XMLHelper.newXMLReader();
                // 不传 styles：跳过样式查表，纯取文本值，大表更快
                xmlReader.setContentHandler(new XSSFSheetXMLHandler(
                        null, null, sst, collector,
                        new org.apache.poi.ss.usermodel.DataFormatter(), false));
                xmlReader.parse(new InputSource(stream));
            }
        }
        return out;
    }

    private static final class Collector implements XSSFSheetXMLHandler.SheetContentsHandler {
        private final Map<Integer, Map<Integer, String>> out;
        private final int maxRows;
        private Map<Integer, String> current;

        Collector(Map<Integer, Map<Integer, String>> out, int maxRows) {
            this.out = out;
            this.maxRows = maxRows;
        }

        @Override
        public void startRow(int rowNum) {
            current = rowNum < maxRows ? new LinkedHashMap<>() : null;
        }

        @Override
        public void endRow(int rowNum) {
            if (current != null && !current.isEmpty()) {
                out.put(Integer.valueOf(rowNum), current);
            }
            current = null;
        }

        @Override
        public void cell(String cellReference, String formattedValue,
                org.apache.poi.xssf.usermodel.XSSFComment comment) {
            if (current == null || formattedValue == null) {
                return;
            }
            String v = formattedValue.trim();
            if (v.isEmpty()) {
                return;
            }
            int col = cellReference == null
                    ? current.size()
                    : new CellReference(cellReference).getCol();
            current.put(Integer.valueOf(col), v);
        }
    }
}
