package com.pva.excel;

import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.junit.jupiter.api.Test;

import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertNotNull;

class CellValuesDateTest {

    @Test
    void excelSerial46297ParsesAsDate() {
        Object v = CellValues.fromText("46297", ColumnType.DATE);
        assertNotNull(v);
        System.out.println("46297 -> " + v);
    }

    @Test
    void slashDateParses() {
        Object v = CellValues.fromText("2026/9/15", ColumnType.DATE);
        assertNotNull(v);
        System.out.println("slash -> " + v);
    }

    @Test
    void mmDdYyDisplayTextParses() {
        Object v = CellValues.fromText("10-02-26", ColumnType.DATE);
        assertNotNull(v, "mm-dd-yy");
        System.out.println("10-02-26 -> " + v);
    }

    @Test
    void formattedBuiltinDate14Parses() {
        DataFormatter fmt = new DataFormatter(Locale.CHINA);
        String text = fmt.formatRawCellContents(46297d, 14, "mm-dd-yy");
        System.out.println("POI format 46297 -> [" + text + "]");
        Object v = CellValues.fromText(text, ColumnType.DATE);
        assertNotNull(v, "创建日期显示文本应能解析: " + text);
        System.out.println("parsed -> " + v);
    }

    @Test
    void exactFormatterOnDateCell() {
        DataFormatter fmt = CellValues.exactNumberFormatter();
        String text = fmt.formatRawCellContents(46297d, 14, "mm-dd-yy");
        System.out.println("exact format 46297 -> [" + text + "]");
        Object v = CellValues.fromText(text, ColumnType.DATE);
        assertNotNull(v, "流式导入日期文本应能解析: " + text);
    }
}
