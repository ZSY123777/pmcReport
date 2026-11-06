package com.pva.excel;

import com.pva.service.PvaOpoEditService;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PvaOpoExportColumnOutlineTest {

    @Test
    void opoExportCollapsesRequestedGroupsAndKeepsWeekFirst() throws Exception {
        List<String> headers = exportHeaders();
        assertEquals("周别", headers.get(0));
        assertTrue(headers.contains("总需求 TOP1 项目（6个月）"));
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet sheet = wb.createSheet("OPO");
            PvaOpoExportColumnOutline.apply(sheet, headers);
            assertTrue(sheet.isColumnHidden(index(headers, "工厂")));
            assertTrue(sheet.isColumnHidden(index(headers, "采购组")));
            assertFalse(sheet.isColumnHidden(index(headers, "类别")));
            assertFalse(sheet.isColumnHidden(index(headers, "物料号")));
            assertTrue(sheet.isColumnHidden(index(headers, "物料分类")));
            assertFalse(sheet.isColumnHidden(index(headers, "项目组")));
            assertTrue(sheet.isColumnHidden(index(headers, "PDM")));
            assertFalse(sheet.isColumnHidden(index(headers, "项目")));
            assertTrue(sheet.isColumnHidden(index(headers, "供应商代码")));
            assertTrue(sheet.isColumnHidden(index(headers, "物料描述")));
            assertFalse(sheet.isColumnHidden(index(headers, "采购订单数量")));
            assertTrue(sheet.isColumnHidden(index(headers, "计量单位")));
            assertTrue(sheet.isColumnHidden(index(headers, "已交货数量")));
            assertFalse(sheet.isColumnHidden(index(headers, "未清数量")));
            assertTrue(sheet.isColumnHidden(index(headers, "净价")));
            assertTrue(sheet.isColumnHidden(index(headers, "USD总额")));
            assertFalse(sheet.isColumnHidden(index(headers, "创建人员名称")));
            assertTrue(sheet.isColumnHidden(index(headers, "PR行项目号")));
            assertTrue(sheet.isColumnHidden(index(headers, "行项目号")));
            assertFalse(sheet.isColumnHidden(index(headers, "PR申请人")));
            assertTrue(sheet.isColumnHidden(index(headers, "PR创建人")));
            assertTrue(sheet.isColumnHidden(index(headers, "单价")));
            assertFalse(sheet.isColumnHidden(index(headers, "价值-本月")));
            assertTrue(sheet.isColumnHidden(index(headers, "是否策略")));
            assertFalse(sheet.isColumnHidden(index(headers, "PM")));
            assertTrue(sheet.isColumnHidden(index(headers, "品类")));
            assertTrue(sheet.isColumnHidden(index(headers, "物料组描述")));
            assertFalse(sheet.isColumnHidden(index(headers, "总需求 TOP1 项目（6个月）")));
            assertFalse(sheet.isColumnHidden(0));
        }
    }

    @Test
    void cancelFlagAcceptsMcOptionsAndDefaultsBlankToUnable() {
        assertEquals("无法取消", PvaOpoEditService.normalizeCancelFlag(""));
        assertEquals("无法取消", PvaOpoEditService.normalizeCancelFlag(null));
        assertEquals("否", PvaOpoEditService.normalizeCancelFlag("否"));
        assertEquals("Hold", PvaOpoEditService.normalizeCancelFlag("hold"));
        assertEquals("取消尾单", PvaOpoEditService.normalizeCancelFlag("取消尾单"));
        assertEquals("取消尾单", PvaOpoEditService.normalizeCancelFlag("是"));
    }

    private static List<String> exportHeaders() {
        Set<String> exclude = PvaOpoEditService.opoEditExportExcludedHeaders();
        Set<String> used = new HashSet<>();
        List<String> headers = new ArrayList<>();
        for (PvaOriginalLayout.Col col : PvaOriginalLayout.columns("opo")) {
            if (exclude.contains(col.header)) {
                continue;
            }
            if (used.add(col.header)) {
                headers.add(col.header);
            }
        }
        return headers;
    }

    private static int index(List<String> headers, String name) {
        int i = headers.indexOf(name);
        if (i < 0) {
            throw new AssertionError("缺少表头: " + name);
        }
        return i;
    }
}
