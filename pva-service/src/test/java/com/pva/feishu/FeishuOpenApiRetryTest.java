package com.pva.feishu;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FeishuOpenApiRetryTest {

    @Test
    void shouldRetryRateLimitCodes() {
        assertTrue(FeishuOpenApiRetry.shouldRetryHttpGet(1254290));
        assertTrue(FeishuOpenApiRetry.shouldRetryHttpGet(1254291));
        assertTrue(FeishuOpenApiRetry.shouldRetryHttpGet(90235));
        assertFalse(FeishuOpenApiRetry.shouldRetryHttpGet(0));
        assertFalse(FeishuOpenApiRetry.shouldRetryHttpGet(999));
    }

    @Test
    void retriableSyncMessage() {
        assertTrue(FeishuOpenApiRetry.isRetriableMessage(
                "飞书 list_records 失败：code=1254290 msg=TooManyRequest"));
        assertFalse(FeishuOpenApiRetry.isRetriableMessage("飞书未配置 app-id"));
    }
}