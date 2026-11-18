package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.ClientAnchor;
import org.apache.poi.ss.usermodel.Comment;
import org.apache.poi.ss.usermodel.CreationHelper;
import org.apache.poi.ss.usermodel.Drawing;
import org.apache.poi.ss.usermodel.Sheet;

/**
 * 「产销汇总 / 产销xxxx」项列批注：口径对齐操作说明书「厂别表 · 各项行逻辑」。
 */
public final class ModelProdSalesItemCommentSupport {

    private ModelProdSalesItemCommentSupport() {
    }

    /**
     * 若当前 Sheet 为产销汇总或产销xxxx，给「类别」单元格写批注。
     */
    public static void applyIfApplicable(Sheet sheet, Cell itemCell, int itemIdx) {
        if (sheet == null || itemCell == null || itemIdx < 0
                || itemIdx >= ModelProdSalesLayout.ITEM_LABELS.length) {
            return;
        }
        Boolean plantSheet = plantSheetKind(sheet.getSheetName());
        if (plantSheet == null) {
            return;
        }
        String note = commentFor(itemIdx, plantSheet.booleanValue());
        if (note == null || note.isEmpty()) {
            return;
        }
        setCellComment(sheet, itemCell, note);
    }

    /**
     * @return {@code true}=产销xxxx，{@code false}=产销汇总，{@code null}=不写批注
     */
    static Boolean plantSheetKind(String sheetName) {
        if (sheetName == null || sheetName.isBlank()) {
            return null;
        }
        String name = sheetName.trim();
        if (ModelProdSalesConstants.isSummarySheetName(name)) {
            return Boolean.FALSE;
        }
        if (ModelProdSalesConstants.isPlantOutputSheetName(name)) {
            return Boolean.TRUE;
        }
        return null;
    }

    static String commentFor(int itemIdx, boolean plantSheet) {
        switch (itemIdx) {
            case ModelProdSalesLayout.ITEM_SALES_FORECAST:
                if (plantSheet) {
                    return "公式计算方式：按业务分类「销售预测（厂别）」匹配本厂后，直链项目「销售预测」整额（不匹配写 0）\n"
                            + "制程周期：无";
                }
                return "公式计算方式：直链项目「销售预测」（项目级全量）\n"
                        + "制程周期：无";
            case ModelProdSalesLayout.ITEM_PMC_REPLY:
                if (plantSheet) {
                    return "公式计算方式：暂空（尚未落公式）\n"
                            + "制程周期：—";
                }
                return "公式计算方式：= SUM(各产销xxxx「PMC回复」)\n"
                        + "制程周期：—";
            case ModelProdSalesLayout.ITEM_DP_PLAN:
                if (plantSheet) {
                    return "公式计算方式：销售 ÷ (光学良率 × 模块良率) × 光学投产厂别比例"
                            + "（销售/比例=销售源周；光良率=DP结果周；模良率=销售周往前|模周期|；比例空/-按0）\n"
                            + "制程周期：往前（S-总周期）；多厂且（光学有且模块空或光<模）则 +1";
                }
                return "公式计算方式：= SUM(各产销xxxx「投产计划-DP」)\n"
                        + "制程周期：汇总（无额外偏移；厂别已含加周落位）";
            case ModelProdSalesLayout.ITEM_BOTTLENECK_MATERIAL:
                if (plantSheet) {
                    return "直接填写数值（生成时按项目原瓶颈 × Optics投产厂别比例落下，不是公式）\n"
                            + "制程周期：无";
                }
                return "公式计算方式：= SUM(各产销xxxx「瓶颈投产-物料」)\n"
                        + "制程周期：无";
            case ModelProdSalesLayout.ITEM_BOTTLENECK_OPTICAL_CAPACITY:
                return "公式计算方式：空（显示「-」，可手填）；集团汇总「投产-光学差异」= 本行 − 瓶颈投产-物料\n"
                        + "制程周期：—";
            case ModelProdSalesLayout.ITEM_MODULE_CAPACITY:
                return "公式计算方式：空（显示「-」）\n"
                        + "制程周期：—";
            case ModelProdSalesLayout.ITEM_MODULE_INPUT:
                if (plantSheet) {
                    return "公式计算方式：ROUND(源周瓶颈×源周Optics良率,0) × 落点周拆分比例。"
                            + "不跨=min(光%,Module投产厂别比例)，落|Optics周期|周；"
                            + "跨=max(0,Module投产厂别比例−光%)，落下一周。"
                            + "空/-按0%。模行整段没有时按0%写在光制程周期，不跨厂。\n"
                            + "制程周期：不跨=|Optics周期|，跨厂再+1";
                }
                return "公式计算方式：= SUM(各产销xxxx「模块投入」)\n"
                        + "制程周期：汇总（无额外偏移）";
            case ModelProdSalesLayout.ITEM_MODULE_OUTPUT:
                if (plantSheet) {
                    return "公式计算方式：源周模块投入 × 源周Module良率\n"
                            + "制程周期：往前（|Module周期|）定源周";
                }
                return "公式计算方式：= SUM(各产销xxxx「模块产出」)\n"
                        + "制程周期：汇总（无额外偏移）";
            default:
                return null;
        }
    }

    private static void setCellComment(Sheet sheet, Cell cell, String noteText) {
        String note = noteText.trim();
        Comment existing = cell.getCellComment();
        if (existing != null && existing.getString() != null
                && note.equals(existing.getString().getString())) {
            return;
        }
        if (existing != null) {
            cell.removeCellComment();
        }
        CreationHelper helper = sheet.getWorkbook().getCreationHelper();
        Drawing<?> drawing = sheet.createDrawingPatriarch();
        ClientAnchor anchor = helper.createClientAnchor();
        int col = cell.getColumnIndex();
        int row = cell.getRowIndex();
        anchor.setCol1(col);
        // 拉宽批注框：Excel 批注宽度本质按「覆盖多少列」估算
        // 这里给到更大的列跨度，尽量达到你要的 ~100px 可读宽度。
        anchor.setCol2(col + 28);
        anchor.setRow1(row);
        // 两行文字通常够用；高度过大反而抢视图
        anchor.setRow2(row + 4);
        Comment comment = drawing.createCellComment(anchor);
        comment.setString(helper.createRichTextString(note));
        comment.setAuthor("机种产销");
        comment.setVisible(false);
        cell.setCellComment(comment);
    }
}
