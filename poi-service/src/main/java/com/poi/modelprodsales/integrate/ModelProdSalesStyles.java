package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesBorderSupport;
import com.poi.modelprodsales.ModelProdSalesExcelUtils;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.xssf.usermodel.DefaultIndexedColorMap;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.util.HashMap;
import java.util.Map;

/**
 * 产销表表头与数据区样式。
 * <p>固定列细黑；月/周按 {@link ModelProdSalesBorderSupport} 套缘外黑、内灰。</p>
 */
public final class ModelProdSalesStyles {

    private static final byte[] WHITE_FILL = {(byte) 255, (byte) 255, (byte) 255};
    /** 固定/桥接表头：极淡蓝 */
    private static final byte[] FIXED_HEADER_FILL = {(byte) 232, (byte) 240, (byte) 248};
    private static final byte[] BRIDGE_DIFF_FILL = {(byte) 252, (byte) 246, (byte) 230};
    private static final byte[] ACCENT_MODULE_FILL = {(byte) 255, (byte) 250, (byte) 245};
    private static final byte[] HEADER_BORDER = {(byte) 220, (byte) 220, (byte) 220};

    /** 月表头：按年序号循环，一律淡色 */
    private static final byte[][] YEAR_MONTH_FILLS = {
            {(byte) 236, (byte) 244, (byte) 250},
            {(byte) 236, (byte) 248, (byte) 240},
            {(byte) 244, (byte) 240, (byte) 248},
            {(byte) 248, (byte) 248, (byte) 236}
    };

    /** 周/月间隔：按月份循环，一律淡色（勿用高饱和） */
    private static final byte[][] MONTH_WEEK_FILLS = {
            {(byte) 252, (byte) 252, (byte) 252},
            {(byte) 236, (byte) 248, (byte) 240},
            {(byte) 236, (byte) 242, (byte) 250},
            {(byte) 252, (byte) 248, (byte) 236},
            {(byte) 240, (byte) 250, (byte) 246},
            {(byte) 246, (byte) 240, (byte) 250}
    };

    private final XSSFWorkbook workbook;
    private final short numFmt;
    private final CellStyle fixedHeader;
    private final CellStyle bridgeHeader;
    private final CellStyle bridgeDiffHeader;
    private final CellStyle spacerHeader;
    private final CellStyle weekGroupLabel;
    private final CellStyle blockData;
    private final CellStyle blockDataAccent;
    private final CellStyle blockItem;
    private final CellStyle blockItemAccent;
    private final CellStyle blockNumeric;
    private final CellStyle blockNumericAccent;
    private final CellStyle blockNumericAccentDiff;
    private final CellStyle blockPlain;

    private final Map<Integer, CellStyle> monthHeaderByYearIdx = new HashMap<>();
    private final Map<Integer, CellStyle> weekHeaderByMonth = new HashMap<>();
    /** key = (accent ? 1 : 0) << 4 | outerEdges */
    private final Map<Integer, CellStyle> periodNumericByEdge = new HashMap<>();

    public ModelProdSalesStyles(XSSFWorkbook workbook) {
        this.workbook = workbook;
        DataFormat df = workbook.createDataFormat();
        this.numFmt = df.getFormat(ModelProdSalesExcelUtils.NUM_FORMAT_THOUSAND_DASH);

        this.fixedHeader = headerStyle(FIXED_HEADER_FILL, true);
        this.bridgeHeader = headerStyle(FIXED_HEADER_FILL, true);
        this.bridgeDiffHeader = headerStyle(BRIDGE_DIFF_FILL, true);
        this.spacerHeader = headerStyle(WHITE_FILL, false);
        this.weekGroupLabel = plainTextStyle((short) 8);

        this.blockData = fixedBlock(WHITE_FILL, HorizontalAlignment.CENTER, (short) 0, false);
        this.blockDataAccent = fixedBlock(WHITE_FILL, HorizontalAlignment.CENTER, (short) 0, false);
        // 类别 / 业务分类左侧的项目信息列自动换行
        ((XSSFCellStyle) this.blockData).setWrapText(true);
        ((XSSFCellStyle) this.blockDataAccent).setWrapText(true);
        this.blockItem = fixedBlock(WHITE_FILL, HorizontalAlignment.LEFT, (short) 0, true);
        this.blockItemAccent = fixedBlock(ACCENT_MODULE_FILL, HorizontalAlignment.LEFT, (short) 0, true);
        this.blockPlain = fixedBlock(WHITE_FILL, HorizontalAlignment.GENERAL, (short) 0, false);
        this.blockNumeric = fixedBlock(WHITE_FILL, HorizontalAlignment.RIGHT, numFmt, false);
        this.blockNumericAccent = fixedBlock(ACCENT_MODULE_FILL, HorizontalAlignment.RIGHT, numFmt, false);
        this.blockNumericAccentDiff = fixedBlock(BRIDGE_DIFF_FILL, HorizontalAlignment.RIGHT, numFmt, false);
    }

    public CellStyle fixedHeader() {
        return fixedHeader;
    }

    public CellStyle bridgeHeader() {
        return bridgeHeader;
    }

    public CellStyle bridgeDiffHeader() {
        return bridgeDiffHeader;
    }

    public CellStyle spacerHeader() {
        return spacerHeader;
    }

    public CellStyle weekGroupLabel() {
        return weekGroupLabel;
    }

    public CellStyle itemLabel(boolean accent) {
        return accent ? blockItemAccent : blockItem;
    }

    public CellStyle blockData(boolean accent) {
        return accent ? blockDataAccent : blockData;
    }

    public CellStyle blockPlain() {
        return blockPlain;
    }

    public CellStyle blockNumeric(boolean accent) {
        return accent ? blockNumericAccent : blockNumeric;
    }

    public CellStyle blockNumericAccentDiff() {
        return blockNumericAccentDiff;
    }

    /** 月/周：按套缘掩码取样式（内灰、外黑） */
    public CellStyle periodNumeric(boolean accent, int outerEdges) {
        int key = (accent ? 1 : 0) << 4 | (outerEdges & 0xF);
        return periodNumericByEdge.computeIfAbsent(key, k -> {
            byte[] fill = accent ? ACCENT_MODULE_FILL : WHITE_FILL;
            XSSFCellStyle st = baseStyle(fill, true, HorizontalAlignment.RIGHT, numFmt, (short) 10);
            ModelProdSalesBorderSupport.applyPeriodBox(st, outerEdges);
            return st;
        });
    }

    /** 兼容旧调用：四边全灰（套内中间） */
    public CellStyle periodNumeric(boolean accent) {
        return periodNumeric(accent, ModelProdSalesBorderSupport.EDGE_NONE);
    }

    public CellStyle monthHeader(int yearIndex) {
        return monthHeaderByYearIdx.computeIfAbsent(yearIndex, idx -> {
            byte[] fill = YEAR_MONTH_FILLS[Math.floorMod(idx, YEAR_MONTH_FILLS.length)];
            return headerStyle(fill, true);
        });
    }

    public CellStyle weekHeader(int month) {
        return weekHeaderByMonth.computeIfAbsent(month, m -> {
            byte[] fill = MONTH_WEEK_FILLS[Math.floorMod(m - 1, MONTH_WEEK_FILLS.length)];
            return headerStyle(fill, true);
        });
    }

    private CellStyle headerStyle(byte[] fillRgb, boolean bold) {
        XSSFCellStyle st = baseStyle(fillRgb, bold, HorizontalAlignment.CENTER, (short) 0, (short) 10);
        applyUniformBorder(st, HEADER_BORDER);
        return st;
    }

    private CellStyle plainTextStyle(short fontSizePt) {
        XSSFCellStyle st = baseStyle(WHITE_FILL, false, HorizontalAlignment.CENTER, (short) 0, fontSizePt);
        applyUniformBorder(st, HEADER_BORDER);
        return st;
    }

    private CellStyle fixedBlock(byte[] fillRgb, HorizontalAlignment align, short dataFormat, boolean bold) {
        XSSFCellStyle st = baseStyle(fillRgb, bold, align, dataFormat, (short) 10);
        ModelProdSalesBorderSupport.applyAllBlack(st);
        return st;
    }

    private XSSFCellStyle baseStyle(byte[] fillRgb, boolean bold, HorizontalAlignment align,
                                      short dataFormat, short fontSizePt) {
        XSSFCellStyle st = workbook.createCellStyle();
        Font font = workbook.createFont();
        font.setFontHeightInPoints(fontSizePt);
        font.setFontName("微软雅黑");
        font.setColor(IndexedColors.BLACK.getIndex());
        if (bold) {
            font.setBold(true);
        }
        st.setFont(font);
        st.setAlignment(align);
        st.setVerticalAlignment(VerticalAlignment.CENTER);
        st.setWrapText(false);
        if (dataFormat > 0) {
            st.setDataFormat(dataFormat);
        }
        st.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        st.setFillForegroundColor(new XSSFColor(fillRgb != null ? fillRgb : WHITE_FILL,
                new DefaultIndexedColorMap()));
        return st;
    }

    private static void applyUniformBorder(XSSFCellStyle st, byte[] borderRgb) {
        st.setBorderTop(BorderStyle.THIN);
        st.setBorderBottom(BorderStyle.THIN);
        st.setBorderLeft(BorderStyle.THIN);
        st.setBorderRight(BorderStyle.THIN);
        XSSFColor c = new XSSFColor(borderRgb, new DefaultIndexedColorMap());
        st.setTopBorderColor(c);
        st.setBottomBorderColor(c);
        st.setLeftBorderColor(c);
        st.setRightBorderColor(c);
    }
}
