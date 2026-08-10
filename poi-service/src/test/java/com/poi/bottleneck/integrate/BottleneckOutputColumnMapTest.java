package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BottleneckOutputColumnMapTest {

    @Test
    void resolvesPermutedQtyBeforeDesc() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet wsUser = wb.createSheet(BottleneckConstants.USER_SHEET_NAME);
            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setWorkbook(wb);
            ctx.setWsUser(wsUser);
            ctx.setLayoutColLead(1);

            // 用户版式：用量在描述前（与默认 COL_* 顺序不同）
            setHdr(ctx, BottleneckConstants.COL_VER, "版本");
            setHdr(ctx, BottleneckConstants.COL_QTY, "用量");
            setHdr(ctx, BottleneckConstants.COL_DESC, "描述");
            setHdr(ctx, BottleneckConstants.COL_SUPP, "供应商");
            setHdr(ctx, BottleneckConstants.COL_LT, "L/T");
            setHdr(ctx, BottleneckConstants.COL_OVER_ISSUE, "超领");
            setHdr(ctx, BottleneckConstants.COL_ITEM, "项目");

            BottleneckOutputColumnMap cols = BottleneckOutputColumnMap.resolve(ctx);
            assertEquals(BottleneckConstants.COL_QTY, cols.qty());
            assertEquals(BottleneckConstants.COL_DESC, cols.desc());
            assertEquals(BottleneckConstants.COL_SUPP, cols.supp());
            assertEquals(BottleneckConstants.COL_LT, cols.lt());
            assertEquals(BottleneckConstants.COL_OVER_ISSUE, cols.overIssue());
        }
    }

    private static void setHdr(BottleneckIntegrateContext ctx, int layoutCol, String text) {
        BottleneckExcelUtils.setCellString(ctx.getWsUser(),
                BottleneckExcelUtils.layoutRow(BottleneckConstants.ROW_HDR) - 1,
                BottleneckExcelUtils.layoutCol(layoutCol) - 1,
                text);
    }
}
