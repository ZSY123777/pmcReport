package com.pva.feishu;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PvaFeishuUserIdRepositoryTest {

    @Test
    void lookupOpenId_rejectsNumericPcCode() {
        PvaFeishuUserIdRepository.OpenIdLookup lookup =
                new PvaFeishuUserIdRepository(null).lookupOpenId("5006");
        assertFalse(lookup.isOk());
        assertTrue(lookup.skipReason.contains("工号"));
    }
}
