package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.springframework.stereotype.Component;

import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 数值版 Phase-2 写块：对齐 VBA {@code WriteMaterialBlockValue}，从预读仓库写元数据/库存/到料/其他周列。
 */
@Component
public class BottleneckMaterialBlockValueWriter {

    public void write(BottleneckIntegrateContext ctx, Sheet wsOut, int baseRow,
                      BottleneckMaterialItem mat, String modelKey, String planProc, int weekCnt) {
        write(ctx, wsOut, baseRow, mat, modelKey, planProc, weekCnt, false);
    }

    /** @param preserveFormula 公式版：保留 LET 公式，仅写入缓存结果 */
    public void write(BottleneckIntegrateContext ctx, Sheet wsOut, int baseRow,
                      BottleneckMaterialItem mat, String modelKey, String planProc, int weekCnt,
                      boolean preserveFormula) {
        int mainR = baseRow;
        int otherR = baseRow + 1;
        int arrR = baseRow + 2;
        String pn = mat.getPn() == null ? "" : mat.getPn().trim();
        BottleneckOutputColumnMap cols = ctx.getOutCols() != null
                ? ctx.getOutCols() : BottleneckOutputColumnMap.resolve(ctx);

        if (!preserveFormula) {
            writeBlockItemLabels(ctx, wsOut, baseRow);
        }

        if (pn.isEmpty()) {
            return;
        }

        if (!preserveFormula) {
            clearMaterialBlockMetaColumns(wsOut, mainR, cols);
            int planRow = ctx.getIntegratePlanRow();
            if (planRow > 0 && ctx.getWsPlan() != null) {
                String item = BottleneckExcelUtils.cellString(ctx.getWsPlan(), planRow - 1, ctx.getPlanColModel() - 1);
                BottleneckExcelUtils.setCellString(wsOut, mainR - 1, cols.item() - 1, item);
            } else {
                BottleneckExcelUtils.setCellString(wsOut, mainR - 1, cols.item() - 1, modelKey);
            }
        }

        if (mat.isMerged()) {
            writeMerged(ctx, wsOut, baseRow, mat, modelKey, planProc, weekCnt, cols, preserveFormula);
            return;
        }

        BottleneckMaterialItem.Member mem = mat.getMembers().get(0);
        String planProcForStock = planProc == null ? "" : planProc;
        if (!preserveFormula) {
            BottleneckExcelUtils.setCellString(wsOut, mainR - 1, cols.pn() - 1, mat.getPn());
        }
        writeBomScrap(ctx, wsOut, mainR, mem.getBomRow(), cols, preserveFormula);
        cacheSuppDisplay(ctx, wsOut, mainR, pn, mat, modelKey, cols, preserveFormula);
        if (!mat.getDesc().isEmpty()) {
            BottleneckExcelUtils.setCellString(wsOut, mainR - 1, cols.desc() - 1, mat.getDesc(), preserveFormula);
        }
        fillMatMaster(ctx, wsOut, mainR, pn, cols, preserveFormula);
        writeSharedUsage(ctx, wsOut, mainR, pn, mem.getBomRow(), cols, preserveFormula);
        writeStockColumns(ctx, wsOut, mainR, pn, modelKey, planProcForStock, cols, preserveFormula);
        writeRdOtherWeeks(ctx, wsOut, otherR, java.util.List.of(pn), modelKey, weekCnt, cols, preserveFormula);
        writeArrivalWeeks(ctx, wsOut, arrR, pn, weekCnt, cols, preserveFormula);
        if (!preserveFormula) {
            double qty = BottleneckIntegrateLookup.sumBomQtyByPlanProc(ctx, modelKey, planProc, pn);
            BottleneckExcelUtils.setCellNumeric(wsOut, mainR - 1, cols.qty() - 1, qty);
        }
        ensureQtyOverIssueFormat(ctx, wsOut, mainR, cols, preserveFormula);
        if (!preserveFormula) {
            BottleneckBlockIdentityMerge.apply(wsOut, mainR, cols, mat, ctx.isMergePnColumn());
        }
    }

    private void writeMerged(BottleneckIntegrateContext ctx, Sheet wsOut, int baseRow,
                              BottleneckMaterialItem mat, String modelKey, String planProc, int weekCnt,
                              BottleneckOutputColumnMap cols, boolean preserveFormula) {
        int mainR = baseRow;
        Set<String> seenStkPn = new HashSet<>();
        Set<String> seenWritePn = new HashSet<>();
        int memberRows = 0;
        for (int i = 0; i < mat.getMembers().size() && i < BottleneckConstants.BLOCK_SIZE; i++) {
            BottleneckMaterialItem.Member mem = mat.getMembers().get(i);
            String memPn = mem.getPn() == null ? "" : mem.getPn().trim();
            if (!memPn.isEmpty() && !seenWritePn.add(memPn.toUpperCase(Locale.ROOT))) {
                continue;
            }
            int rowR = mainR + memberRows;
            memberRows++;
            if (!preserveFormula) {
                BottleneckExcelUtils.setCellString(wsOut, rowR - 1, cols.pn() - 1, memPn);
            }
            BottleneckExcelUtils.setCellString(wsOut, rowR - 1, cols.supp() - 1, mem.getSupp(), preserveFormula);
            BottleneckExcelUtils.setCellString(wsOut, rowR - 1, cols.desc() - 1, mem.getDesc(), preserveFormula);
            // 互替分组：用量只写套内首行（首个料号在 BOM 中匹配行求和）
            if (!preserveFormula && memberRows == 1) {
                double qty = BottleneckIntegrateLookup.sumBomQtyByPlanProc(ctx, modelKey, planProc, memPn);
                BottleneckExcelUtils.setCellNumeric(wsOut, rowR - 1, cols.qty() - 1, qty);
            }
            writeBomScrap(ctx, wsOut, rowR, mem.getBomRow(), cols, preserveFormula);
            ensureQtyOverIssueFormat(ctx, wsOut, rowR, cols, preserveFormula);
            String ver = BottleneckIntegrateLookup.lookupMatText(ctx, memPn, "ver");
            if (!ver.isEmpty()) {
                BottleneckExcelUtils.setCellString(wsOut, rowR - 1, cols.ver() - 1, ver, preserveFormula);
            }
            String desc = BottleneckExcelUtils.cellString(wsOut, rowR - 1, cols.desc() - 1);
            if (desc.isEmpty()) {
                String md = BottleneckIntegrateLookup.lookupMatText(ctx, memPn, "desc");
                if (!md.isEmpty()) {
                    BottleneckExcelUtils.setCellString(wsOut, rowR - 1, cols.desc() - 1, md, preserveFormula);
                }
            }
            String pnKey = memPn.trim().toUpperCase(Locale.ROOT);
            if (seenStkPn.add(pnKey)) {
                writeStockColumns(ctx, wsOut, rowR, memPn, modelKey, planProc, cols, preserveFormula);
            }
        }
        String firstPn = mat.getMembers().isEmpty() ? "" : mat.getMembers().get(0).getPn();
        String buy = BottleneckIntegrateLookup.lookupMatText(ctx, firstPn, "buy");
        if (!buy.isEmpty()) {
            BottleneckExcelUtils.setCellString(wsOut, mainR - 1, cols.buy() - 1, buy, preserveFormula);
        }
        String cat = BottleneckIntegrateLookup.lookupMatText(ctx, firstPn, "category");
        if (!cat.isEmpty()) {
            BottleneckExcelUtils.setCellString(wsOut, mainR - 1, cols.category() - 1, cat, preserveFormula);
        }
        String lt = BottleneckIntegrateLookup.lookupMatText(ctx, firstPn, "lt");
        BottleneckExcelUtils.setCellNumeric(wsOut, mainR - 1, cols.lt() - 1,
                lt.isEmpty() ? 0 : BottleneckExcelUtils.nzDbl(lt.split("\n")[0]), preserveFormula);
        if (!mat.getMembers().isEmpty()) {
            writeSharedUsage(ctx, wsOut, mainR, firstPn, mat.getMembers().get(0).getBomRow(), cols, preserveFormula);
        }
        java.util.List<String> memberPns = new java.util.ArrayList<>();
        for (BottleneckMaterialItem.Member m : mat.getMembers()) {
            String mp = m.getPn() == null ? "" : m.getPn().trim();
            if (!mp.isEmpty()) {
                memberPns.add(mp);
            }
            if (memberPns.size() >= BottleneckConstants.BLOCK_SIZE) {
                break;
            }
        }
        writeRdOtherWeeks(ctx, wsOut, baseRow + 1, memberPns, modelKey, weekCnt, cols, preserveFormula);
        writeArrivalWeeks(ctx, wsOut, baseRow + 2, mat.getPn(), weekCnt, cols, preserveFormula);
        if (!preserveFormula) {
            clearNonMemberMetaRows(wsOut, mainR, memberRows, cols);
            BottleneckBlockIdentityMerge.apply(wsOut, mainR, cols, mat, ctx.isMergePnColumn());
        }
    }

    /** 对齐 VBA ApplyMergedMaterialMetaValue：写块前清空 5 行内的料号/版本/描述/供应商/库存列 */
    private static void clearMaterialBlockMetaColumns(Sheet wsOut, int mainR, BottleneckOutputColumnMap cols) {
        int r1 = mainR - 1;
        int r2 = mainR + BottleneckConstants.BLOCK_SIZE - 2;
        clearColumn(wsOut, r1, r2, cols.pn() - 1);
        clearColumn(wsOut, r1, r2, cols.ver() - 1);
        clearColumn(wsOut, r1, r2, cols.desc() - 1);
        clearColumn(wsOut, r1, r2, cols.supp() - 1);
        clearColumn(wsOut, r1, r2, cols.rdOpr() - 1);
        clearColumn(wsOut, r1, r2, cols.rdStk() - 1);
        clearColumn(wsOut, r1, r2, cols.rdOpen() - 1);
        clearColumn(wsOut, r1, r2, cols.rdStkM2000() - 1);
        clearColumn(wsOut, r1, r2, cols.rdStkM5000() - 1);
        clearColumn(wsOut, r1, r2, cols.qty() - 1);
        clearColumn(wsOut, r1, r2, cols.overIssue() - 1);
    }

    private static void clearNonMemberMetaRows(Sheet wsOut, int mainR, int memberCount, BottleneckOutputColumnMap cols) {
        for (int r = mainR + Math.max(memberCount, 0); r <= mainR + BottleneckConstants.BLOCK_SIZE - 1; r++) {
            BottleneckExcelUtils.clearCell(wsOut, r - 1, cols.pn() - 1);
            BottleneckExcelUtils.clearCell(wsOut, r - 1, cols.ver() - 1);
            BottleneckExcelUtils.clearCell(wsOut, r - 1, cols.desc() - 1);
            BottleneckExcelUtils.clearCell(wsOut, r - 1, cols.supp() - 1);
            BottleneckExcelUtils.clearCell(wsOut, r - 1, cols.qty() - 1);
            BottleneckExcelUtils.clearCell(wsOut, r - 1, cols.overIssue() - 1);
        }
    }

    private static void clearColumn(Sheet wsOut, int r1, int r2, int c) {
        for (int r = r1; r <= r2; r++) {
            BottleneckExcelUtils.clearCell(wsOut, r, c);
        }
    }

    private static void fillMatMaster(BottleneckIntegrateContext ctx, Sheet wsOut, int rowR, String pn,
                                       BottleneckOutputColumnMap cols, boolean preserveFormula) {
        String first = BottleneckExcelUtils.firstMaterialPnLine(pn);
        String ver = BottleneckIntegrateLookup.lookupMatText(ctx, first, "ver");
        if (!ver.isEmpty()) {
            BottleneckExcelUtils.setCellString(wsOut, rowR - 1, cols.ver() - 1, ver, preserveFormula);
        }
        String desc = BottleneckExcelUtils.cellString(wsOut, rowR - 1, cols.desc() - 1);
        if (desc.isEmpty()) {
            String md = BottleneckIntegrateLookup.lookupMatText(ctx, first, "desc");
            if (!md.isEmpty()) {
                BottleneckExcelUtils.setCellString(wsOut, rowR - 1, cols.desc() - 1, md, preserveFormula);
            }
        }
        String buy = BottleneckIntegrateLookup.lookupMatText(ctx, first, "buy");
        if (!buy.isEmpty()) {
            BottleneckExcelUtils.setCellString(wsOut, rowR - 1, cols.buy() - 1, buy, preserveFormula);
        }
        String lt = BottleneckIntegrateLookup.lookupMatText(ctx, first, "lt");
        BottleneckExcelUtils.setCellNumeric(wsOut, rowR - 1, cols.lt() - 1,
                lt.isEmpty() ? 0 : BottleneckExcelUtils.nzDbl(lt.split("\n")[0]), preserveFormula);
        String cat = BottleneckIntegrateLookup.lookupMatText(ctx, first, "category");
        if (!cat.isEmpty()) {
            BottleneckExcelUtils.setCellString(wsOut, rowR - 1, cols.category() - 1, cat, preserveFormula);
        }
    }

    /** 供应商：只取 BOM（机种+料号），不回退物料主数据 */
    private static void cacheSuppDisplay(BottleneckIntegrateContext ctx, Sheet wsOut, int rowR, String pn,
                                          BottleneckMaterialItem mat, String modelKey,
                                          BottleneckOutputColumnMap cols, boolean preserveFormula) {
        if (ctx.getWsBom() == null || ctx.getBomColSupp() < 1) {
            return;
        }
        String bs = BottleneckIntegrateLookup.lookupBomTextByModelPn(
                ctx, modelKey, pn, ctx.getBomColSupp());
        if (bs != null && !bs.isEmpty()) {
            BottleneckExcelUtils.setCellString(wsOut, rowR - 1, cols.supp() - 1, bs, preserveFormula);
            return;
        }
        if (mat.getSupp() != null && !mat.getSupp().isEmpty()) {
            BottleneckExcelUtils.setCellString(wsOut, rowR - 1, cols.supp() - 1, mat.getSupp(), preserveFormula);
        }
    }

    private static void writeBomScrap(BottleneckIntegrateContext ctx, Sheet wsOut, int rowR, int bomRow,
                                       BottleneckOutputColumnMap cols, boolean preserveFormula) {
        String pn = BottleneckExcelUtils.cellString(wsOut, rowR - 1, cols.pn() - 1).trim();
        double v = BottleneckIntegrateLookup.matAssemblyScrapByPn(ctx, pn);
        BottleneckExcelUtils.setCellNumeric(wsOut, rowR - 1, cols.overIssue() - 1, v, preserveFormula);
    }

    private static void ensureQtyOverIssueFormat(BottleneckIntegrateContext ctx, Sheet wsOut, int rowR,
                                                  BottleneckOutputColumnMap cols, boolean preserveFormula) {
        if (preserveFormula || ctx.getWorkbook() == null) {
            return;
        }
        BottleneckExcelUtils.ensureCellDataFormat(wsOut, rowR - 1, cols.qty() - 1, ctx.getWorkbook(), "0");
        BottleneckExcelUtils.ensureCellDataFormat(wsOut, rowR - 1, cols.overIssue() - 1, ctx.getWorkbook(), "0");
    }

    private static void writeSharedUsage(BottleneckIntegrateContext ctx, Sheet wsOut, int rowR, String pn,
                                          int bomRow, BottleneckOutputColumnMap cols, boolean preserveFormula) {
        String proj = "";
        if (ctx.getWsBom() != null && ctx.getBomColProject() > 0 && bomRow > 0) {
            proj = BottleneckExcelUtils.cellString(ctx.getWsBom(), bomRow - 1, ctx.getBomColProject() - 1).trim();
        }
        BottleneckExcelUtils.setCellString(wsOut, rowR - 1, cols.shared() - 1,
                BottleneckIntegrateLookup.lookupSharedUsageValue(ctx, pn, proj), preserveFormula);
    }

    private static void writeStockColumns(BottleneckIntegrateContext ctx, Sheet wsOut, int rowR, String pn,
                                           String modelKey, String proc, BottleneckOutputColumnMap cols,
                                           boolean preserveFormula) {
        writeStockCell(ctx, wsOut, rowR, cols.rdStk(), pn, modelKey, proc, cols, preserveFormula);
        writeStockCell(ctx, wsOut, rowR, cols.rdStkM2000(), pn, modelKey, proc, cols, preserveFormula);
        writeStockCell(ctx, wsOut, rowR, cols.rdStkM5000(), pn, modelKey, proc, cols, preserveFormula);
        double open = BottleneckIntegrateLookup.stockAtOutputCol(ctx, cols, cols.rdOpen(), pn, modelKey, proc, "");
        BottleneckExcelUtils.setCellNumeric(wsOut, rowR - 1, cols.rdOpen() - 1, open, preserveFormula);
        double opr = BottleneckIntegrateLookup.stockAtOutputCol(ctx, cols, cols.rdOpr(), pn, modelKey, proc, "");
        BottleneckExcelUtils.setCellNumeric(wsOut, rowR - 1, cols.rdOpr() - 1, opr, preserveFormula);
        if (!preserveFormula) {
            BottleneckOutputStockColumnFormats.applyForRow(ctx, wsOut, rowR, cols);
        }
    }

    private static void writeStockCell(BottleneckIntegrateContext ctx, Sheet wsOut, int rowR, int outCol,
                                        String pn, String modelKey, String proc, BottleneckOutputColumnMap cols,
                                        boolean preserveFormula) {
        double v = BottleneckIntegrateLookup.stockAtOutputCol(ctx, cols, outCol, pn, modelKey, proc, "");
        BottleneckExcelUtils.setCellNumeric(wsOut, rowR - 1, outCol - 1, v, preserveFormula);
    }

    private void writeRdOtherWeeks(BottleneckIntegrateContext ctx, Sheet wsOut, int otherR,
                                    java.util.List<String> pns, String modelKey, int weekCnt,
                                    BottleneckOutputColumnMap cols, boolean preserveFormula) {
        if (weekCnt < 1 || pns == null || pns.isEmpty()) {
            return;
        }
        BottleneckSourceDataStore store = ctx.getSourceData();
        String excludeModel = BottleneckExcelUtils.cellString(wsOut, otherR - 2, cols.item() - 1);
        if (excludeModel.isEmpty()) {
            excludeModel = modelKey == null ? "" : modelKey;
        }
        for (int w = 1; w <= weekCnt; w++) {
            int col = cols.weekStart() + w - 1;
            double v = 0;
            String hdr = BottleneckExcelUtils.cellString(wsOut, BottleneckConstants.ROW_HDR - 1, col - 1);
            for (String rawPn : pns) {
                String pnOne = BottleneckExcelUtils.firstMaterialPnLine(rawPn);
                if (pnOne.isEmpty()) {
                    continue;
                }
                if (store != null && store.getRdOtherByPn().containsKey(pnOne)) {
                    v += store.rdOtherWeekQty(pnOne).getOrDefault(col, 0d);
                } else {
                    v += BottleneckIntegrateLookup.rdOtherWeekSum(ctx, hdr, pnOne, excludeModel);
                }
            }
            BottleneckExcelUtils.setCellNumeric(wsOut, otherR - 1, col - 1, v, preserveFormula);
        }
    }

    private void writeArrivalWeeks(BottleneckIntegrateContext ctx, Sheet wsOut, int arrR, String pn,
                                    int weekCnt, BottleneckOutputColumnMap cols, boolean preserveFormula) {
        if (weekCnt < 1) {
            return;
        }
        String firstPn = BottleneckExcelUtils.firstMaterialPnLine(pn);
        Map<Integer, Double> weeks = ctx.getSourceData() == null
                ? Map.of() : ctx.getSourceData().arrivalWeekQty(firstPn);
        for (int w = 1; w <= weekCnt; w++) {
            int col = cols.weekStart() + w - 1;
            double v = weeks.getOrDefault(col, 0d);
            BottleneckExcelUtils.setCellNumeric(wsOut, arrR - 1, col - 1, v, preserveFormula);
        }
    }

    private static void writeBlockItemLabels(BottleneckIntegrateContext ctx, Sheet wsOut, int baseRow) {
        int itemCol = (ctx.getOutCols() != null ? ctx.getOutCols() : BottleneckOutputColumnMap.resolve(ctx)).item() - 1;
        BottleneckExcelUtils.setCellString(wsOut, baseRow, itemCol, ctx.getLblOther());
        BottleneckExcelUtils.setCellString(wsOut, baseRow + 1, itemCol, ctx.getLblArrive());
        BottleneckExcelUtils.setCellString(wsOut, baseRow + 2, itemCol, ctx.getLblProdGap());
        BottleneckExcelUtils.setCellString(wsOut, baseRow + 3, itemCol, ctx.getLblOrdGap());
    }
}
