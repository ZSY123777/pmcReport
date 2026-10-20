package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class PpUploadVersionTest {

    @Test
    void sortKeyOrdersWeekVersions() {
        assertTrue(PpUploadVersion.sortKey("202609W4") < PpUploadVersion.sortKey("202610W3"));
        assertTrue(PpUploadVersion.sortKey("202610W2") < PpUploadVersion.sortKey("202610W3"));
    }
}
