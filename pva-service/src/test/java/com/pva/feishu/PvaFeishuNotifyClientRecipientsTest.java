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
        Set<String> names = PvaFeishuNotifyClient.projectChangeRecipientNamesForKind(
                "半成品", false, "赵永晓", "孙静", "李四", "王五");
        assertEquals(1, names.size());
        assertEquals("王五", names.iterator().next());
    }

    @Test
    void projectChangeRecipientNames_rawMaterialMcOnly() {
        Set<String> names = PvaFeishuNotifyClient.projectChangeRecipientNamesForKind(
                "原材料", false, "赵永晓", "孙静", "李四", "王五");
        assertEquals(1, names.size());
        assertEquals("孙静", names.iterator().next());
    }

    @Test
    void projectChangeRecipientNames_opoPicMcOnly() {
        Set<String> names = PvaFeishuNotifyClient.projectChangeRecipientNamesForKind(
                "PIC", true, "赵永晓", "孙静", "李四", "王五");
        assertEquals(1, names.size());
        assertEquals("孙静", names.iterator().next());
    }
}
