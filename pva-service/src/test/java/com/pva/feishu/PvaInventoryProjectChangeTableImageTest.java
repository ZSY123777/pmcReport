package com.pva.feishu;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

class PvaInventoryProjectChangeTableImageTest {

    @Test
    void renderPng_fourColumns() {
        List<PvaInventoryProjectNotifyService.McTransferItem> items = new ArrayList<>();
        PvaInventoryProjectNotifyService.McTransferItem item =
                new PvaInventoryProjectNotifyService.McTransferItem();
        item.materialNo = "100-0193";
        item.projectName = "TEST";
        item.newMc = "战思宇";
        item.pc = "战思宇";
        items.add(item);
        byte[] png = PvaInventoryProjectChangeTableImage.renderPng("荐莉莉", items);
        assertTrue(png.length > 100);
    }
}
