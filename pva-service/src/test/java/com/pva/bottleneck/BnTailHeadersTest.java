package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BnTailHeadersTest {

    @Test
    void moqHeaderIsMinPackQty() {
        assertEquals("最小包装量", BnTailHeaders.MOQ);
    }
}
