package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesPlantSheetRenameSupport;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/** 正式写出前补上排序映射和排序宏。实验室模板不要走这里。 */
public final class ModelProdSalesWorkbookFinish {

    private ModelProdSalesWorkbookFinish() {
    }

    /** 把系统改写过的 .xlsx 名字改成 .xlsm。上传原名不是 xlsx 时不动。 */
    public static String macroFileName(String name) {
        if (name == null) {
            return null;
        }
        if (name.toLowerCase(java.util.Locale.ROOT).endsWith(".xlsx")) {
            return name.substring(0, name.length() - 5) + ".xlsm";
        }
        return name;
    }

    public static void write(Workbook wb, OutputStream out) throws IOException {
        ModelProdSalesPlantSheetRenameSupport.apply(wb);
        if (wb instanceof XSSFWorkbook) {
            XSSFWorkbook xssf = (XSSFWorkbook) wb;
            ModelProdSalesSortSheetSupport.write(xssf);
            ModelProdSalesMacroSupport.attach(xssf);
        }
        writeBytes(wb, out);
    }

    /** 产销填写、空的主数据：不写排序映射，也不嵌排序宏。 */
    public static void writePlain(Workbook wb, OutputStream out) throws IOException {
        wb.write(out);
    }

    /** 产能填充只改格子。不改页签名，也不重写公式。 */
    public static void writeValues(Workbook wb, OutputStream out) throws IOException {
        if (wb instanceof XSSFWorkbook) {
            ModelProdSalesMacroSupport.attach((XSSFWorkbook) wb);
        }
        writeBytes(wb, out);
    }

    private static void writeBytes(Workbook wb, OutputStream out) throws IOException {
        hideInternalSheets(wb);
        // 删行/改公式后旧 calcChain 会与格子不一致，Excel 直接打不开；交给 Excel 重算重建。
        com.poi.bottleneck.BottleneckExcelUtils.removeXssfCalculationChainSafely(wb);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        wb.write(bos);
        byte[] bytes = bos.toByteArray();
        if (wb instanceof XSSFWorkbook) {
            bytes = ModelProdSalesMacroSupport.ensureProject(bytes);
        }
        out.write(bytes);
    }

    /** 排序映射给宏读，_套键给项目修改对套。都不出现在页签上。 */
    private static void hideInternalSheets(Workbook wb) {
        if (!(wb instanceof XSSFWorkbook)) {
            return;
        }
        XSSFWorkbook xssf = (XSSFWorkbook) wb;
        hideVery(xssf, ModelProdSalesConstants.SHEET_SORT_MAP);
        hideVery(xssf, com.poi.modelprodsales.integrate.ModelProdSalesUserSuiteSheetSupport.KEY_SHEET);
    }

    private static void hideVery(XSSFWorkbook wb, String name) {
        int index = wb.getSheetIndex(name);
        if (index < 0) {
            return;
        }
        if (wb.getActiveSheetIndex() == index && wb.getNumberOfSheets() > 1) {
            wb.setActiveSheet(index == 0 ? 1 : 0);
        }
        wb.setSheetVisibility(index, org.apache.poi.ss.usermodel.SheetVisibility.VERY_HIDDEN);
    }
}
