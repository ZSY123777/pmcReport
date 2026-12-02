package com.pva.bottleneck;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Excel 解析结果（可序列化入库）。 */
public final class BnSheetParsed {

    public String sheetName = "";
    public int headerRow = 8;
    public int dataStartRow = 9;
    public int fixedColCount = 20;
    public String frozenPane = "";
    public int maxRow = 0;
    public int maxCol = 0;

    /** A~T 表头。 */
    public final List<String> fixedHeaders = new ArrayList<>();
    /** U 起时间列表头，按顺序。 */
    public final List<String> periodHeaders = new ArrayList<>();
    /** 时间列名 -> [起始列号, 结束列号]（1-based）。 */
    public final Map<String, int[]> periodSpans = new LinkedHashMap<>();

    /** RowNo -> (ColKey -> 单元格)。 */
    public final Map<Integer, Map<String, Cell>> cells = new LinkedHashMap<>();
    /** RowNo -> (ColKey -> 样式)。 */
    public final Map<Integer, Map<String, Style>> styles = new LinkedHashMap<>();

    /** 合并区域文本，如 "A9:A11"。 */
    public final List<String> mergedRanges = new ArrayList<>();
    /** 列折叠区间：[fromCol, toCol, level]。 */
    public final List<int[]> columnOutline = new ArrayList<>();

    /** 单元格值 + 公式。 */
    public static final class Cell {
        public String raw = "";
        public String formula;
        public Double num;
        public boolean mergeAnchor;
        public int rowspan = 1;
        public int colspan = 1;

        public Cell() {
        }

        public Cell(String raw, String formula, Double num) {
            this.raw = raw;
            this.formula = formula;
            this.num = num;
        }
    }

    /** 单元格样式（与 BN_BottleneckSheetStyle 字段对应）。 */
    public static final class Style {
        public String bgColor;
        public String fontColor;
        public Double fontSize;
        public String fontWeight;
        public String fontStyle;
        public String textAlign;

        public boolean isEmpty() {
            return bgColor == null && fontColor == null && fontSize == null
                    && fontWeight == null && fontStyle == null && textAlign == null;
        }
    }
}