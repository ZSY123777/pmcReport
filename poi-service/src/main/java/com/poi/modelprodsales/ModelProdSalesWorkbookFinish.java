package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesPlantSheetRenameSupport;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * 正式写出：厂别页签对齐、隐藏内部表、清掉旧宏包。
 * 不再写「排序映射」，也不再嵌「按映射排序 / 生成汇总」宏。
 */
public final class ModelProdSalesWorkbookFinish {

    private ModelProdSalesWorkbookFinish() {
    }

    /**
     * 旧调用把系统改写过的 .xlsx 改成 .xlsm。已不嵌排序/汇总宏，扩展名原样返回。
     */
    public static String macroFileName(String name) {
        return name;
    }

    public static void write(Workbook wb, OutputStream out) throws IOException {
        ModelProdSalesPlantSheetRenameSupport.apply(wb);
        writeBytes(wb, out);
    }

    /** 产销填写、空的主数据：不改页签，也不写内部表。 */
    public static void writePlain(Workbook wb, OutputStream out) throws IOException {
        wb.write(out);
    }

    /** 产能填充等只改格子：不改页签名，落盘时仍去掉旧宏。 */
    public static void writeValues(Workbook wb, OutputStream out) throws IOException {
        writeBytes(wb, out);
    }

    private static void writeBytes(Workbook wb, OutputStream out) throws IOException {
        hideInternalSheets(wb);
        // 置灰+保护路径已停用：正式写出前拆掉旧文件残留的工作表保护。
        com.poi.modelprodsales.integrate.ModelProdSalesHistoryLockSupport.clearSheetProtection(wb);
        // 删行/改公式后旧 calcChain 会与格子不一致，Excel 直接打不开；交给 Excel 重算重建。
        com.poi.bottleneck.BottleneckExcelUtils.removeXssfCalculationChainSafely(wb);
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        wb.write(bos);
        byte[] bytes = bos.toByteArray();
        if (wb instanceof XSSFWorkbook) {
            // 旧 xlsm 打开后再写出时 POI 可能残留宏痕迹；统一剥成普通 xlsx 包。
            bytes = ModelProdSalesMacroSupport.stripProject(bytes);
        }
        out.write(bytes);
    }

    /** _套键给项目修改对套，不出现在页签上。旧「排序映射」若还在也一并藏掉。 */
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
