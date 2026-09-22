package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.xssf.usermodel.DefaultIndexedColorMap;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;

/** 瓶颈汇总框线：按格位置单独样式，禁止 RegionUtil（会串改共享 CellStyle）。 */
final class BnSummaryBorderSupport {

    static final int EDGE_NONE = 0;
    static final int EDGE_TOP = 1;
    static final int EDGE_BOTTOM = 2;
    static final int EDGE_LEFT = 4;
    static final int EDGE_RIGHT = 8;

    static final byte[] BORDER_RGB = {(byte) 128, (byte) 128, (byte) 128};

    private BnSummaryBorderSupport() {
    }

    static int blockEdges(int row, int blockFirst, int blockEnd) {
        int edges = EDGE_LEFT | EDGE_RIGHT;
        if (row == blockFirst) {
            edges |= EDGE_TOP;
        }
        if (row == blockEnd) {
            edges |= EDGE_BOTTOM;
        }
        return edges;
    }

    static void applyEdges(XSSFCellStyle st, int edges) {
        applySide(st, (edges & EDGE_TOP) != 0, (edges & EDGE_BOTTOM) != 0,
                (edges & EDGE_LEFT) != 0, (edges & EDGE_RIGHT) != 0);
    }

    /** 合并列：列间始终保留竖线，块顶/块底横线按行位置。 */
    static void applyVerticalColumnBorders(XSSFCellStyle st, int edges) {
        XSSFColor color = new XSSFColor(BORDER_RGB, new DefaultIndexedColorMap());
        st.setBorderLeft(BorderStyle.THIN);
        st.setBorderRight(BorderStyle.THIN);
        st.setLeftBorderColor(color);
        st.setRightBorderColor(color);
        boolean top = (edges & EDGE_TOP) != 0;
        boolean bottom = (edges & EDGE_BOTTOM) != 0;
        st.setBorderTop(top ? BorderStyle.THIN : BorderStyle.NONE);
        st.setBorderBottom(bottom ? BorderStyle.THIN : BorderStyle.NONE);
        if (top) {
            st.setTopBorderColor(color);
        }
        if (bottom) {
            st.setBottomBorderColor(color);
        }
    }

    private static void applySide(XSSFCellStyle st, boolean top, boolean bottom, boolean left, boolean right) {
        XSSFColor color = new XSSFColor(BORDER_RGB, new DefaultIndexedColorMap());
        st.setBorderTop(top ? BorderStyle.THIN : BorderStyle.NONE);
        st.setBorderBottom(bottom ? BorderStyle.THIN : BorderStyle.NONE);
        st.setBorderLeft(left ? BorderStyle.THIN : BorderStyle.NONE);
        st.setBorderRight(right ? BorderStyle.THIN : BorderStyle.NONE);
        if (top) {
            st.setTopBorderColor(color);
        }
        if (bottom) {
            st.setBottomBorderColor(color);
        }
        if (left) {
            st.setLeftBorderColor(color);
        }
        if (right) {
            st.setRightBorderColor(color);
        }
    }
}
