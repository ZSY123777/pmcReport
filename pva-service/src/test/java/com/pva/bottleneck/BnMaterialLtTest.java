package com.pva.bottleneck;

import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnMaterialLtTest {

    @Test
    void sameLeadTimesWhenAllEqual() {
        BnIntegrateValues values = loadMat(List.of(
                mat("C", 10, 0),
                mat("D", 10, 0),
                mat("E", 5, 5)));
        assertTrue(BnMaterialLt.sameLeadTimes(values, List.of("C", "D", "E")));
        assertEquals(10, BnMaterialLt.mainDays(values, "C"));
    }

    @Test
    void differentLeadTimesWhenMainAndAltDiffer() {
        BnIntegrateValues values = loadMat(List.of(
                mat("C", 10, 0),
                mat("D", 20, 0)));
        assertFalse(BnMaterialLt.sameLeadTimes(values, List.of("C", "D")));
        assertEquals(10, BnMaterialLt.mainDays(values, "C"));
        assertEquals(20, BnMaterialLt.mainDays(values, "D"));
    }

    @Test
    void calcUsesMainOnlyEvenIfAltHasLt() {
        BnIntegrateValues values = loadMat(List.of(mat("ALT", 30, 0)));
        assertEquals(0, BnMaterialLt.mainDays(values, "MAIN"));
    }

    private static Map<String, Object> mat(String pn, int delivery, int receipt) {
        Map<String, Object> m = new HashMap<>();
        m.put("MaterialNo", pn);
        m.put("DeliveryDays", delivery);
        m.put("ReceiptProcessDays", receipt);
        return m;
    }

    private static BnIntegrateValues loadMat(List<Map<String, Object>> matRows) {
        JdbcTemplate jdbc = new JdbcTemplate() {
            @Override
            public List<Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("BN_MaterialMaster")) {
                    return matRows;
                }
                return List.of();
            }
        };
        return BnIntegrateValues.load(jdbc, "u1");
    }
}
