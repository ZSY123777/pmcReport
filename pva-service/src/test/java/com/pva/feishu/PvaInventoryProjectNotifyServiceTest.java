package com.pva.feishu;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PvaInventoryProjectNotifyServiceTest {

    @Test
    void buildBatchMessage_mergesMaterialNos() {
        List<PvaInventoryProjectNotifyService.McTransferItem> items = new ArrayList<>();
        items.add(item("110-1009-4303", "ProjA", "赵永晓", "孙静"));
        items.add(item("110-1026-CD", "ProjA", "赵永晓", "孙静"));
        String text = PvaInventoryProjectNotifyService.buildBatchMessage("赵永晓", items);
        assertTrue(text.contains("110-1009-4303"));
        assertTrue(text.contains("110-1026-CD"));
        assertTrue(text.contains("变更 物料号："));
        assertTrue(text.contains("共 2 条物料"));
    }

    @Test
    void groupItemsByRecipient_splitsMcRowsForAdminBatch() {
        List<PvaInventoryProjectNotifyService.McTransferItem> items = new ArrayList<>();
        items.add(rawMcItem("204-0242-A1", "ProjA", "谢亚平"));
        items.add(rawMcItem("217-0021-A1", "ProjB", "王艳"));
        LinkedHashMap<String, List<PvaInventoryProjectNotifyService.McTransferItem>> grouped =
                PvaInventoryProjectNotifyService.groupItemsByRecipient(items);
        assertEquals(1, grouped.get("谢亚平").size());
        assertEquals(1, grouped.get("王艳").size());
        assertEquals("204-0242-A1", grouped.get("谢亚平").get(0).materialNo);
        assertEquals("217-0021-A1", grouped.get("王艳").get(0).materialNo);
    }

    private static PvaInventoryProjectNotifyService.McTransferItem item(
            String mat, String project, String oldMc, String newMc) {
        PvaInventoryProjectNotifyService.McTransferItem item =
                new PvaInventoryProjectNotifyService.McTransferItem();
        item.materialNo = mat;
        item.projectName = project;
        item.oldMc = oldMc;
        item.newMc = newMc;
        item.submitUser = "赵永晓";
        item.stockKind = "原材料";
        return item;
    }

    private static PvaInventoryProjectNotifyService.McTransferItem rawMcItem(
            String mat, String project, String newMc) {
        return item(mat, project, "旧MC", newMc);
    }
}
