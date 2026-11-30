package com.poi.modelprodsales;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ModelProdSalesMasterGridTest {

    @Test
    void pageRowsRoundTripThroughMasterWorkbook() throws Exception {
        Map<String, String> row = new LinkedHashMap<String, String>();
        row.put("部门", "RD");
        row.put("项目号", "500");
        row.put("机种-DP/MRP", "2777");
        row.put("倍数", "2");
        byte[] bytes = ModelProdSalesPersonalDateTemplateSupport.writeMasterGrid(java.util.Collections.singletonList(row));
        List<Map<String, String>> back = ModelProdSalesPersonalDateTemplateSupport.readMasterRows(bytes);
        assertEquals(1, back.size());
        assertEquals("RD", back.get(0).get("部门"));
        assertEquals("500", back.get(0).get("项目号"));
        assertEquals("2777", back.get(0).get("机种-DP/MRP"));
        assertEquals("2", back.get(0).get("倍数"));
    }
}
