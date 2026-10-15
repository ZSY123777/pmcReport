package com.pva.excel;

import org.apache.poi.ss.usermodel.DateUtil;

import java.sql.Date;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/**
 * 仅 OPO 原始表日期列。Excel 内置 mm-dd-yy 与 DO 工单相同，流式导入得到的显示文本在这里解析。
 * 不改 {@link CellValues}，避免影响库存、WIP 等其它表。
 */
public final class OpoExcelDates {

    private static final DateTimeFormatter[] EXTRA = {
            DateTimeFormatter.ofPattern("yyyy-M-d"),
            DateTimeFormatter.ofPattern("yy-M-d"),
            DateTimeFormatter.ofPattern("M/d/yyyy"),
            DateTimeFormatter.ofPattern("yyyy年M月d日")
    };

    private OpoExcelDates() {
    }

    public static Date parse(String text) {
        if (text == null) {
            return null;
        }
        String raw = text.trim().replace('\u00A0', ' ')
                .replace('－', '-')
                .replace('—', '-')
                .replace('／', '/');
        if (raw.isEmpty() || "-".equals(raw)) {
            return null;
        }
        Object parsed = CellValues.fromText(raw, ColumnType.DATE);
        if (parsed instanceof Date) {
            return (Date) parsed;
        }
        String value = raw;
        int cut = value.indexOf(' ');
        if (cut < 0) {
            cut = value.indexOf('T');
        }
        if (cut > 0) {
            value = value.substring(0, cut);
        }
        for (DateTimeFormatter parser : EXTRA) {
            try {
                return Date.valueOf(LocalDate.parse(value, parser));
            } catch (DateTimeParseException ignored) {
                // next
            }
        }
        try {
            double serial = Double.parseDouble(raw.replace(",", ""));
            if (serial > 20000 && serial < 80000) {
                java.util.Date d = DateUtil.getJavaDate(serial);
                return d == null ? null : new Date(d.getTime());
            }
        } catch (NumberFormatException ignored) {
            // not a serial
        }
        return null;
    }
}
