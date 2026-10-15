package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PpUploadVersionTest {

    @Test
    void previousWeekInSameMonth() {
        assertEquals("202609W3", PpUploadVersion.previous("202609W4"));
        assertEquals("202609W2", PpUploadVersion.previous("202609W3"));
        assertEquals("202609W1", PpUploadVersion.previous("202609W2"));
    }

    @Test
    void previousWeekCrossMonth() {
        assertEquals("202608W4", PpUploadVersion.previous("202609W1"));
    }

    @Test
    void previousInvalid() {
        assertNull(PpUploadVersion.previous(null));
        assertNull(PpUploadVersion.previous("bad"));
    }
}
