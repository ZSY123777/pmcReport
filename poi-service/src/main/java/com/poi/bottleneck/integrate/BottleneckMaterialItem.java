package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import lombok.Data;
import org.apache.poi.ss.usermodel.Sheet;

import java.util.ArrayList;
import java.util.List;

/**
 * BOM 物料块（对齐 mat 数组与 MaterialMembers）。
 */
@Data
public class BottleneckMaterialItem {
    private String pn;
    private String proc;
    private double qty;
    private String supp;
    private String desc;
    private int bomRow;
    private String groupLabel;
    private String matKey;
    private final List<Member> members = new ArrayList<>();

    public boolean isMerged() {
        return members.size() > 1 || (groupLabel != null && !groupLabel.isEmpty());
    }

    @Data
    public static class Member {
        private String pn;
        private String proc;
        private double qty;
        private String supp;
        private String desc;
        private int bomRow;
    }

    public static BottleneckMaterialItem fromBomRow(BottleneckIntegrateContext ctx, Sheet ws, int r, String matKey, String groupLabel) {
        BottleneckMaterialItem item = new BottleneckMaterialItem();
        Member mem = memberFromRow(ctx, ws, r);
        item.getMembers().add(mem);
        item.setPn(mem.getPn());
        item.setProc(mem.getProc());
        item.setQty(mem.getQty());
        item.setSupp(mem.getSupp());
        item.setDesc(mem.getDesc());
        item.setBomRow(mem.getBomRow());
        item.setGroupLabel(groupLabel == null ? "" : groupLabel);
        item.setMatKey(matKey);
        return item;
    }

    public static Member memberFromRow(BottleneckIntegrateContext ctx, Sheet ws, int r) {
        Member mem = new Member();
        int rowIdx = r - 1;
        mem.setPn(BottleneckExcelUtils.cellStringCol(ws, rowIdx, ctx.getBomColPn()));
        mem.setProc(BottleneckExcelUtils.cellBomProc(
                ws, rowIdx, ctx.getBomColProc(), ctx.getBomColParent()));
        mem.setQty(BottleneckExcelUtils.nzDbl(BottleneckExcelUtils.cellStringCol(ws, rowIdx, ctx.getBomColQty())));
        mem.setSupp(BottleneckExcelUtils.cellStringCol(ws, rowIdx, ctx.getBomColSupp()));
        mem.setDesc(BottleneckExcelUtils.cellStringCol(ws, rowIdx, ctx.getBomColDesc()));
        mem.setBomRow(r);
        return mem;
    }

    public void appendRow(BottleneckIntegrateContext ctx, Sheet ws, int r) {
        Member mem = memberFromRow(ctx, ws, r);
        String newPn = mem.getPn() == null ? "" : mem.getPn().trim();
        if (!newPn.isEmpty()) {
            for (Member existing : members) {
                String ep = existing.getPn() == null ? "" : existing.getPn().trim();
                if (newPn.equalsIgnoreCase(ep)) {
                    // 同料号多 Parent/多行：用量累加（与汇总 SUM 一致）
                    existing.setQty(existing.getQty() + mem.getQty());
                    rebuildAggregates();
                    return;
                }
            }
        }
        members.add(mem);
        rebuildAggregates();
    }

    public void rebuildAggregates() {
        StringBuilder pnLine = new StringBuilder();
        StringBuilder suppLine = new StringBuilder();
        StringBuilder descLine = new StringBuilder();
        for (Member m : members) {
            if (pnLine.length() > 0) {
                pnLine.append('\n');
            }
            pnLine.append(m.getPn());
            if (!m.getSupp().isEmpty()) {
                if (suppLine.length() > 0) {
                    suppLine.append('\n');
                }
                suppLine.append(m.getSupp());
            }
            if (!m.getDesc().isEmpty()) {
                if (descLine.length() > 0) {
                    descLine.append('\n');
                }
                descLine.append(m.getDesc());
            }
        }
        pn = pnLine.toString();
        supp = suppLine.toString();
        desc = descLine.toString();
        // 互替分组用量只取首条料号
        qty = members.isEmpty() ? 0 : members.get(0).getQty();
        if (!members.isEmpty()) {
            proc = members.get(0).getProc();
            bomRow = members.get(0).getBomRow();
        }
    }
}
