package com.pva.feishu;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PvaFeishuNotifyClientRecipientsTest {

    @Test
    void projectChangeRecipientNames_dedupesWhenMcAndPcSamePerson() {
        Set<String> names = PvaFeishuNotifyClient.projectChangeRecipientNames(
                "赵永晓", "孙静", "孙静", "孙静");
        assertEquals(1, names.size());
        assertEquals("孙静", names.iterator().next());
    }

    @Test
    void projectChangeRecipientNames_includesBothMcAndPc() {
        Set<String> names = PvaFeishuNotifyClient.projectChangeRecipientNames(
                "赵永晓", "孙静", "李四", "王五");
        assertEquals(2, names.size());
    }
}
