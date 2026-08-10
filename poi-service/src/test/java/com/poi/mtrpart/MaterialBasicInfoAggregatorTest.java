package com.poi.mtrpart;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MaterialBasicInfoAggregatorTest {

    @Test
    void formatManufacturer_joinsSupplierAndVendorPn() {
        assertEquals("TI | SN74HC00",
                MaterialBasicInfoAggregator.formatManufacturer("TI", "SN74HC00"));
    }

    @Test
    void formatManufacturer_handlesEmptyParts() {
        assertEquals("OnlySupplier", MaterialBasicInfoAggregator.formatManufacturer("OnlySupplier", ""));
        assertEquals("PN-001", MaterialBasicInfoAggregator.formatManufacturer("", "PN-001"));
        assertEquals("", MaterialBasicInfoAggregator.formatManufacturer(null, null));
    }

    @Test
    void buildManufacturerInfo_dedupesAndJoins() {
        List<MtrMpnRow> rows = Arrays.asList(
                new MtrMpnRow("A", "TI", "SN74HC00"),
                new MtrMpnRow("A", "TI", "SN74HC00"),
                new MtrMpnRow("A", "NXP", "74HC00D")
        );
        assertEquals("TI | SN74HC00 & NXP | 74HC00D",
                MaterialBasicInfoAggregator.buildManufacturerInfo(rows));
    }

    @Test
    void buildManufacturerInfo_skipsAllEmpty() {
        List<MtrMpnRow> rows = Collections.singletonList(new MtrMpnRow("A", "", ""));
        assertEquals("", MaterialBasicInfoAggregator.buildManufacturerInfo(rows));
    }

    @Test
    void normalizePartNoList_preservesOrderAndDuplicates() {
        List<String> result = MaterialBasicInfoAggregator.normalizePartNoList(
                Arrays.asList(" A ", "C", "B", "A", "", null));
        assertEquals(Arrays.asList("A", "C", "B", "A"), result);
    }

    @Test
    void aggregate_preservesInputOrder() {
        List<String> input = Arrays.asList("A", "C", "B");
        Map<String, String> extPn = new HashMap<>();
        extPn.put("A", "extA");
        extPn.put("B", "extB");
        extPn.put("C", "extC");

        List<MaterialBasicInfoDTO> result = MaterialBasicInfoAggregator.aggregate(
                input, extPn, Collections.emptyMap(), Collections.emptyMap());

        assertEquals(3, result.size());
        assertEquals("A", result.get(0).getPartNo());
        assertEquals("C", result.get(1).getPartNo());
        assertEquals("B", result.get(2).getPartNo());
    }

    @Test
    void aggregate_expandsMultipleProjectsPerPartNo() {
        List<String> input = Collections.singletonList("P1");
        Map<String, List<MtrProjectRow>> projects = new HashMap<>();
        projects.put("P1", Arrays.asList(
                new MtrProjectRow("P1", "500001", "Proj A", "Alice"),
                new MtrProjectRow("P1", "500002", "Proj B", "Bob")
        ));

        List<MaterialBasicInfoDTO> result = MaterialBasicInfoAggregator.aggregate(
                input, Collections.emptyMap(), projects, Collections.emptyMap());

        assertEquals(2, result.size());
        assertEquals("500001", result.get(0).getProjCode());
        assertEquals("Proj A", result.get(0).getProjName());
        assertEquals("Alice", result.get(0).getPm());
        assertEquals("500002", result.get(1).getProjCode());
        assertEquals("Proj B", result.get(1).getProjName());
        assertEquals("Bob", result.get(1).getPm());
        assertEquals("P1", result.get(0).getPartNo());
        assertEquals("P1", result.get(1).getPartNo());
    }

    @Test
    void aggregate_repeatsManufacturerOnEachProjectRow() {
        List<String> input = Collections.singletonList("P1");
        Map<String, List<MtrProjectRow>> projects = new HashMap<>();
        projects.put("P1", Arrays.asList(
                new MtrProjectRow("P1", "500001", "Proj A", "Alice"),
                new MtrProjectRow("P1", "500002", "Proj B", "Bob")
        ));
        Map<String, List<MtrMpnRow>> mpn = new HashMap<>();
        mpn.put("P1", Collections.singletonList(new MtrMpnRow("P1", "TI", "SN74HC00")));

        List<MaterialBasicInfoDTO> result = MaterialBasicInfoAggregator.aggregate(
                input, Collections.emptyMap(), projects, mpn);

        assertEquals(2, result.size());
        assertEquals("TI | SN74HC00", result.get(0).getManufacturerInfo());
        assertEquals("TI | SN74HC00", result.get(1).getManufacturerInfo());
    }
}
