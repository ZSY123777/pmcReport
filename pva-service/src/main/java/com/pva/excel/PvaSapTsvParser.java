package com.pva.excel;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/**
 * SAP 清单导出的「非格式化」文件：扩展名 .xls，实为 GBK 制表符分隔文本（无加密、非 OLE2）。
 * 首行为表头，与 {@link TableSpec} 中文列名按名匹配（顺序无关、多余列忽略）。
 * onlyPlant 非 null 时只保留该工厂的行（如 ZMMR001 主数据只取 1000）；null 保留全部工厂（如 ZPPR041 库存）。
 */
public final class PvaSapTsvParser {

    private static final Charset GBK = Charset.forName("GBK");

    private PvaSapTsvParser() {
    }

    public static List<Object[]> parse(File tsv, TableSpec spec, String onlyPlant) throws IOException {
        List<Object[]> rows = new ArrayList<Object[]>();
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(new FileInputStream(tsv), GBK))) {
            String headerLine = reader.readLine();
            if (headerLine == null || headerLine.trim().isEmpty()) {
                throw new IllegalArgumentException(spec.getLabel() + " TSV 文件是空的");
            }
            String[] headers = headerLine.split("\t", -1);
            int[] colIndex = mapHeaders(headers, spec);
            int mapped = 0;
            for (int idx : colIndex) {
                if (idx >= 0) {
                    mapped++;
                }
            }
                if (mapped < PvaTableRegistry.headerHitThreshold(spec)) {
                    throw new IllegalArgumentException(spec.getLabel()
                            + " TSV 表头不匹配：识别到 " + mapped + "/" + spec.getColumns().size()
                            + " 列，请确认是 SAP 导出的清单文件");
                }
                int plantIdx = onlyPlant == null ? -1 : headerIndexOf(headers, "工厂");
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.isEmpty()) {
                        continue;
                    }
                    String[] cells = line.split("\t", -1);
                    if (plantIdx >= 0 && !onlyPlant.equals(cellAt(cells, plantIdx))) {
                        continue;
                    }
                Object[] values = new Object[spec.getColumns().size()];
                boolean any = false;
                for (int c = 0; c < spec.getColumns().size(); c++) {
                    if (colIndex[c] < 0) {
                        continue;
                    }
                    Object v = CellValues.fromText(cellAt(cells, colIndex[c]),
                            spec.getColumns().get(c).getType());
                    values[c] = v;
                    if (v != null && !"".equals(v)) {
                        any = true;
                    }
                }
                if (any) {
                    rows.add(values);
                }
            }
        }
        return rows;
    }

    private static int[] mapHeaders(String[] headers, TableSpec spec) {
        int[] result = new int[spec.getColumns().size()];
        boolean[] used = new boolean[spec.getColumns().size()];
        for (int c = 0; c < spec.getColumns().size(); c++) {
            result[c] = -1;
        }
        for (int tsvCol = 0; tsvCol < headers.length; tsvCol++) {
            String header = CellValues.normalizeHeader(headers[tsvCol]);
            if (header == null || header.isEmpty()) {
                continue;
            }
            for (int c = 0; c < spec.getColumns().size(); c++) {
                if (used[c]) {
                    continue;
                }
                if (PvaTableRegistry.matchesHeader(spec, spec.getColumns().get(c), header)) {
                    result[c] = tsvCol;
                    used[c] = true;
                    break;
                }
            }
        }
        return result;
    }

    private static int headerIndexOf(String[] headers, String name) {
        for (int i = 0; i < headers.length; i++) {
            String normalized = CellValues.normalizeHeader(headers[i]);
            if (name.equals(normalized)) {
                return i;
            }
        }
        return -1;
    }

    private static String cellAt(String[] cells, int idx) {
        if (idx < 0 || idx >= cells.length) {
            return "";
        }
        return cells[idx] == null ? "" : cells[idx].trim();
    }
}
