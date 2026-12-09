package com.pva.excel;

import com.pva.service.PvaInventoryEditService;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PvaInventoryExportColumnOutlineTest {

    @Test
    void collapsedRangesMatchRequestedGroupsAndSurviveReopen() throws Exception {
        List<String> headers = exportHeaders();
        assertEquals("周别", headers.get(0), "周别应是导出第一列");
        assertEquals(index(headers, ">1年金额") + 1, index(headers, "项目组"));
        assertEquals(index(headers, "项目组") + 1, index(headers, "项目"));
        assertEquals(index(headers, "数量") + 1, PvaInventoryExportColumnOutline.freezeColSplit(headers));

        byte[] xlsx;
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet sheet = wb.createSheet("库存明细");
            sheet.createRow(0);
            for (int i = 0; i < headers.size(); i++) {
                sheet.getRow(0).createCell(i).setCellValue(headers.get(i));
                sheet.setColumnWidth(i, 12 * 256);
            }
            PvaInventoryExportColumnOutline.apply(sheet, headers);
            assertSheet(sheet, headers);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            xlsx = out.toByteArray();
        }
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(xlsx))) {
            assertSheet(wb.getSheetAt(0), headers);
        }
    }

    private static void assertSheet(XSSFSheet sheet, List<String> headers) {
        String[] hidden = {
                "工厂",
                "物料描述",
                "30天内", "541天以上", "价值",
                "单价", ">1年金额",
                "物料分类2", "物料分类描述", "物料组编号"
        };
        for (String name : hidden) {
            assertTrue(sheet.isColumnHidden(index(headers, name)), "应折叠: " + name);
        }
        String[] shown = {
                "周别", "物料分类", "归属", "类", "物料号",
                "仓库", "描述",
                "数量",
                "价值-本月", "项目组", "项目",
                "物料组描述", "品类", "TOP1机种描述"
        };
        for (String name : shown) {
            assertFalse(sheet.isColumnHidden(index(headers, name)), "应展开: " + name);
        }
        assertTrue(collapsedOnly(sheet, index(headers, "类")), "类可见并作为工厂的折叠按钮");
        assertFalse(flag(sheet, index(headers, "物料号"), true), "物料号不应带折叠");
        assertTrue(collapsedOnly(sheet, index(headers, "仓库")), "仓库可见并作为物料描述的折叠按钮");
        assertFalse(flag(sheet, index(headers, "描述"), true), "描述不应带折叠");
        // 数量是核对库存的主列：不折叠、也不当折叠按钮
        assertFalse(flag(sheet, index(headers, "数量"), true), "数量不应带折叠按钮");
        assertTrue(collapsedOnly(sheet, index(headers, "价值-本月")), "价值-本月应保持可见");
        assertTrue(collapsedOnly(sheet, index(headers, "项目组")), "项目组应保持可见");
        assertFalse(flag(sheet, index(headers, "项目"), true), "项目不应带折叠");
        assertTrue(collapsedOnly(sheet, index(headers, "物料组描述")), "物料组描述应保持可见");
        assertFalse(flag(sheet, index(headers, "品类"), true), "品类不应被折进上一组");
    }

    private static boolean collapsedOnly(XSSFSheet sheet, int col0) {
        return !sheet.isColumnHidden(col0) && flag(sheet, col0, true);
    }

    private static boolean flag(XSSFSheet sheet, int col0, boolean collapsed) {
        int col1 = col0 + 1;
        if (sheet.getCTWorksheet().sizeOfColsArray() == 0) {
            return false;
        }
        for (CTCol col : sheet.getCTWorksheet().getColsArray(0).getColList()) {
            if (col.getMin() <= col1 && col1 <= col.getMax()) {
                return col.isSetCollapsed() && col.getCollapsed() == collapsed;
            }
        }
        return false;
    }

    private static List<String> exportHeaders() {
        Set<String> exclude = PvaInventoryEditService.inventoryEditExportExcludedHeaders();
        Set<String> used = new HashSet<>();
        List<String> headers = new ArrayList<>();
        for (PvaOriginalLayout.Col col : PvaOriginalLayout.columns("inventory")) {
            String h = col.header;
            if (exclude.contains(h)) {
                continue;
            }
            if (used.add(h)) {
                headers.add(h);
            } else {
                int i = 2;
                while (!used.add(h + i)) {
                    i++;
                }
                headers.add(h + i);
            }
        }
        return headers;
    }

    private static int index(List<String> headers, String name) {
        int i = headers.indexOf(name);
        if (i < 0) {
            throw new AssertionError("缺少表头: " + name + " -> " + headers);
        }
        return i;
    }
}
