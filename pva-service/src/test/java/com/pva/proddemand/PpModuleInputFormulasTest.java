package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PpModuleInputFormulasTest {

    @Test
    void singleFactoryModuleEqualsOpticalOutput() {
        List<PpModuleInputFormulas.RowRef> rows = List.of(
                row(6, "P1", "1000", "Lab", "光学", "Plan Output", Set.of()),
                row(9, "P1", "1000", "Lab", "Module", "Plan Input", Set.of()));
        assertEquals("IF(OR(S6=\"\",ISNA(S6)),\"\",S6)",
                PpModuleInputFormulas.formula(rows.get(1), 19, rows, List.of(19)));
    }

    @Test
    void otherFactoryEqualsOpticalMinusBaselineModule() {
        List<PpModuleInputFormulas.RowRef> rows = List.of(
                row(6, "P1", "1000", "MFG", "光学", "Plan Output", Set.of()),
                row(9, "P1", "1000", "MFG", "Module", "Plan Input", Set.of()),
                row(12, "P1", "5000", "MFG", "Module", "Plan Input", Set.of()));
        assertEquals("IF(OR(S6=\"\",ISNA(S6)),\"\",S6)",
                PpModuleInputFormulas.formula(rows.get(1), 19, rows, List.of(19)));
        assertNull(PpModuleInputFormulas.formula(rows.get(2), 19, rows, List.of(19)));
    }

    @Test
    void otherFactorySubtractsWhenBaselineIsFilled() {
        List<PpModuleInputFormulas.RowRef> rows = List.of(
                row(6, "P1", "1000", "MFG", "光学", "Plan Output", Set.of()),
                row(9, "P1", "1000", "MFG", "Module", "Plan Input", Set.of(19)),
                row(12, "P1", "5000", "MFG", "Module", "Plan Input", Set.of()),
                row(14, "P1", "5000", "MFG", "Module", "Plan Output", Set.of()));
        assertNull(PpModuleInputFormulas.formula(rows.get(1), 19, rows, List.of(19)));
        assertEquals("IFERROR(OFFSET(S6,0,$K$14)-S9,\"-\")",
                PpModuleInputFormulas.formula(rows.get(2), 19, rows, List.of(19)));
    }

    @Test
    void manualValueAndRealInputAreNotFormulas() {
        List<PpModuleInputFormulas.RowRef> rows = List.of(
                row(6, "P1", "1000", "Lab", "光学", "Plan Output", Set.of()),
                row(12, "P1", "5000", "Lab", "Module", "Plan Input", Set.of(19)),
                row(8, "P1", "1000", "Lab", "光学", "Real Input", Set.of()));
        assertNull(PpModuleInputFormulas.formula(rows.get(1), 19, rows, List.of(19)));
        assertNull(PpModuleInputFormulas.formula(rows.get(2), 19, rows, List.of(19)));
    }

    @Test
    void baselineFactoryIncludes1000Xjy() {
        List<PpModuleInputFormulas.RowRef> rows = List.of(
                row(6, "P1", "1000-XJY", "Lab", "光学", "Plan Output", Set.of()),
                row(9, "P1", "1000-XJY", "Lab", "Module", "Plan Input", Set.of()));
        assertEquals("IF(OR(S6=\"\",ISNA(S6)),\"\",S6)",
                PpModuleInputFormulas.formula(rows.get(1), 19, rows, List.of(19)));
    }

    @Test
    void differentFactoryOffsetsByModulePlanOutputCycle() {
        List<PpModuleInputFormulas.RowRef> rows = List.of(
                row(6, "P1", "1000", "Lab", "光学", "Plan Output", Set.of()),
                row(9, "P1", "5000", "Lab", "Module", "Plan Input", Set.of()),
                row(11, "P1", "5000", "Lab", "Module", "Plan Output", Set.of()));
        assertEquals("IF(OR(OFFSET(S6,0,$K$11)=\"\",ISNA(OFFSET(S6,0,$K$11))),\"\",OFFSET(S6,0,$K$11))",
                PpModuleInputFormulas.formula(rows.get(1), 19, rows, List.of(19)));
    }

    @Test
    void differentLineStillSharesOptical() {
        // 不看线别：Lab 光学可驱动 MFG Module
        List<PpModuleInputFormulas.RowRef> rows = List.of(
                row(6, "P1", "1000", "Lab", "光学", "Plan Output", Set.of()),
                row(9, "P1", "1000", "MFG", "Module", "Plan Input", Set.of()));
        assertEquals("IF(OR(S6=\"\",ISNA(S6)),\"\",S6)",
                PpModuleInputFormulas.formula(rows.get(1), 19, rows, List.of(19)));
    }

    private static PpModuleInputFormulas.RowRef row(int excelRow, String project, String factory, String line,
                                                    String process, String item, Set<Integer> manual) {
        return new PpModuleInputFormulas.RowRef(excelRow, Map.of(
                "ProjectName", project,
                "ProjectCode", "C",
                "BatchQty", factory,
                "LineType", line,
                "ProcessStage", process,
                "Item", item), manual, 11);
    }
}
