package com.poi.modelprodsales;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.xssf.usermodel.DefaultIndexedColorMap;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;

/**
 * 产销 Excel 边框（产销表 / 个人数据区 / 主数据→日期模板 共用）。
 * <p>
 * 固定列：四边细黑。<br>
 * 月/周（套内动态列）：中间四边浅灰；套缘格仅外轮廓细黑、另三边仍灰。
 * </p>
 */
public final class ModelProdSalesBorderSupport {

    public static final byte[] BLACK = {(byte) 0, (byte) 0, (byte) 0};
    public static final byte[] GREY = {(byte) 208, (byte) 208, (byte) 208};

    public static final int EDGE_NONE = 0;
    public static final int EDGE_TOP = 1;
    public static final int EDGE_BOTTOM = 2;
    public static final int EDGE_LEFT = 4;
    public static final int EDGE_RIGHT = 8;

    private ModelProdSalesBorderSupport() {
    }

    /** 套内格子相对矩形外缘的黑边掩码 */
    public static int outerEdges(int row0, int col0, int rowStart0, int rowEnd0, int colStart0, int colEnd0) {
        if (row0 < rowStart0 || row0 > rowEnd0 || col0 < colStart0 || col0 > colEnd0) {
            return EDGE_NONE;
        }
        int edges = EDGE_NONE;
        if (row0 == rowStart0) {
            edges |= EDGE_TOP;
        }
        if (row0 == rowEnd0) {
            edges |= EDGE_BOTTOM;
        }
        if (col0 == colStart0) {
            edges |= EDGE_LEFT;
        }
        if (col0 == colEnd0) {
            edges |= EDGE_RIGHT;
        }
        return edges;
    }

    /** 四边细黑（固定列 / 桥接 /「类别」） */
    public static void applyAllBlack(XSSFCellStyle st) {
        applySide(st, BorderStyle.THIN, BLACK, true, true, true, true);
    }

    /**
     * 月/周区：默认四边浅灰；{@code outerEdges} 标明的边改为细黑。
     * 禁止再用 RegionUtil 事后改边（会串改共享 CellStyle，竖线变全黑）。
     */
    public static void applyPeriodBox(XSSFCellStyle st, int outerEdges) {
        boolean topBlack = (outerEdges & EDGE_TOP) != 0;
        boolean bottomBlack = (outerEdges & EDGE_BOTTOM) != 0;
        boolean leftBlack = (outerEdges & EDGE_LEFT) != 0;
        boolean rightBlack = (outerEdges & EDGE_RIGHT) != 0;
        st.setBorderTop(BorderStyle.THIN);
        st.setBorderBottom(BorderStyle.THIN);
        st.setBorderLeft(BorderStyle.THIN);
        st.setBorderRight(BorderStyle.THIN);
        XSSFColor black = color(BLACK);
        XSSFColor grey = color(GREY);
        st.setTopBorderColor(topBlack ? black : grey);
        st.setBottomBorderColor(bottomBlack ? black : grey);
        st.setLeftBorderColor(leftBlack ? black : grey);
        st.setRightBorderColor(rightBlack ? black : grey);
    }

    private static void applySide(XSSFCellStyle st, BorderStyle style, byte[] rgb,
                                  boolean top, boolean bottom, boolean left, boolean right) {
        XSSFColor c = color(rgb);
        if (top) {
            st.setBorderTop(style);
            st.setTopBorderColor(c);
        }
        if (bottom) {
            st.setBorderBottom(style);
            st.setBottomBorderColor(c);
        }
        if (left) {
            st.setBorderLeft(style);
            st.setLeftBorderColor(c);
        }
        if (right) {
            st.setBorderRight(style);
            st.setRightBorderColor(c);
        }
    }

    private static XSSFColor color(byte[] rgb) {
        return new XSSFColor(rgb, new DefaultIndexedColorMap());
    }
}
