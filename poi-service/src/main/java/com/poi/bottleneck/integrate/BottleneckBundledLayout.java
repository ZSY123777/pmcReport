package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;

/**
 * 服务端内置版式（Layout Embed）快照，对齐生产环境「用户端模板」BA 内嵌区。
 * 当上传文件无用户端 Sheet 或未烘焙版式时，由集成引擎自动写入，不依赖 Excel 宏。
 */
public final class BottleneckBundledLayout {

        private BottleneckBundledLayout() {
        }

        /** 将标准版式写入用户端 Sheet 的 BA 内嵌区，并设置 Z1/Z2 标记。 */
        public static void installEmbed(Sheet wsUser) {
                if (wsUser == null) {
                        return;
                }
                BottleneckExcelUtils.setCellString(wsUser, 0, 25, BottleneckConstants.USER_CLIENT_MARKER);
                setLayoutCell(wsUser, BottleneckConstants.ROW_LT_DAYS, BottleneckConstants.COL_RD_OPEN, "天数");
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_PROD_RISK, "投产风险");
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_ORD_RISK, "订单风险");
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_REMARK, "备注");
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_SHARED, "公用/专用");
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_CATEGORY, "品类");
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_RD_STK_M5000, "RD库存-5000/5001");
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_RD_STK_M2000, "RD库存-2000/2002");
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_MFG_STK_M5000, "MFG库存-5000/5001");
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_MFG_STK_M2000, "MFG库存-2000/2002");
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_MFG_STK_M1000, "MFG库存-1000");
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_BUY, "采购");
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_PN, "BOM料号");
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_VER, "版本");
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_DESC, "描述");
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_SUPP, "供应商");
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_LT, "L/T");
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_OVER_ISSUE, "超领");
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_RD_STK, "RD库存-1000");
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_RD_OPEN, "RD未清-总");
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_RD_OPR, "RD OPO-总");
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_ITEM, "项目");
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_QTY, "用量");
                setLayoutCell(wsUser, BottleneckConstants.ROW_PLAN_SUM, BottleneckConstants.COL_REMARK, "备注投产计划");
                setLayoutCell(wsUser, BottleneckConstants.ROW_PLAN_SUM, BottleneckConstants.COL_ITEM, "投产计划");
                setLayoutCell(wsUser, BottleneckConstants.ROW_PCBA, BottleneckConstants.COL_REMARK, "备注投产计划");
                setLayoutCell(wsUser, BottleneckConstants.ROW_PCBA, BottleneckConstants.COL_ITEM, "PCBA");
                installBlockLabels(wsUser);
                mergeBlockIdentityCols(wsUser);
                installTailHeaders(wsUser);
                BottleneckExcelUtils.setCellString(wsUser, 1, 25, BottleneckConstants.MARKER_LAYOUT_EMBED);
        }

        private static void installBlockLabels(Sheet wsUser) {
                setLayoutCell(wsUser, BottleneckConstants.ROW_DATA_START, BottleneckConstants.COL_ITEM, "机型");
                setLayoutCell(wsUser, BottleneckConstants.ROW_DATA_START + 1, BottleneckConstants.COL_ITEM, "其他机种");
                setLayoutCell(wsUser, BottleneckConstants.ROW_DATA_START + 2, BottleneckConstants.COL_ITEM, "到料计划");
                setLayoutCell(wsUser, BottleneckConstants.ROW_DATA_START + 3, BottleneckConstants.COL_ITEM, "投产缺口");
                setLayoutCell(wsUser, BottleneckConstants.ROW_DATA_START + 4, BottleneckConstants.COL_ITEM, "订单缺口");
        }

        private static void mergeBlockIdentityCols(Sheet wsUser) {
                int r1 = BottleneckExcelUtils.layoutRow(BottleneckConstants.ROW_DATA_START) - 1;
                int r2 = r1 + BottleneckConstants.BLOCK_SIZE - 1;
                int buy = BottleneckExcelUtils.layoutCol(BottleneckConstants.COL_BUY) - 1;
                int pn = BottleneckExcelUtils.layoutCol(BottleneckConstants.COL_PN) - 1;
                wsUser.addMergedRegion(new CellRangeAddress(r1, r2, buy, buy));
                wsUser.addMergedRegion(new CellRangeAddress(r1, r2, pn, pn));
        }

        private static void installTailHeaders(Sheet wsUser) {
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_TAIL_START,
                                BottleneckTailHeaders.GAP_DAYS);
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_TAIL_START + 1,
                                BottleneckTailHeaders.MOQ_LEGACY);
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_TAIL_START + 2,
                                BottleneckTailHeaders.PROJ_LT);
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_TAIL_START + 3,
                                BottleneckTailHeaders.TOTAL_LT);
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_TAIL_START + 4,
                                BottleneckTailHeaders.PROJ_REPL);
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_TAIL_START + 5,
                                BottleneckTailHeaders.TOTAL_REPL);
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_TAIL_START + 6,
                                BottleneckTailHeaders.REPLEN_QTY);
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_TAIL_START + 7,
                                BottleneckTailHeaders.STOCK_KIT);
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_TAIL_START + 8,
                                BottleneckTailHeaders.LT_RATIO);
                setLayoutCell(wsUser, BottleneckConstants.ROW_HDR, BottleneckConstants.COL_TAIL_START + 9,
                                BottleneckTailHeaders.ORDER_NOTE);
        }

        private static void setLayoutCell(Sheet wsUser, int layoutRow, int layoutCol, String value) {
                BottleneckExcelUtils.setCellString(wsUser,
                                BottleneckExcelUtils.layoutRow(layoutRow) - 1,
                                BottleneckExcelUtils.layoutCol(layoutCol) - 1,
                                value);
        }
}
