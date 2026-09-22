package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;

/**
 * 需求汇总固定列布局：完全按第 2 行表头识别，兼容有无「大替代组优先级」等列。
 */
public final class DemandSummaryFixedLayout {

    public final int colAuxFormula;
    public final int colProjectListName;
    public final int colProjectGroup;
    public final int colMaterialType;
    public final int colModelName;
    public final int colProjectCode;
    public final int colProcessOrPcba;
    public final int colPcbaEvbVer;
    public final int colTopPn;
    public final int colParentPn;
    public final int colBomMaterialNo;
    public final int colVersionRev;
    public final int colOwnerName;
    public final int colPartType;
    public final int colDescription;
    public final int colQtyBom;
    public final int colScrapRate;
    public final int colSupplier;
    public final int colRemark;
    public final int colAltGroup;
    public final int colPriority;
    public final int colMaterialPhase;
    public final int colAltGroupLargePriority;
    public final int colAltGroupLarge;
    public final int colDemandUsage;
    public final int lastFixedCol;
    public final int firstPeriodCol;

    private DemandSummaryFixedLayout(int colAuxFormula, int colProjectListName, int colProjectGroup,
                                       int colMaterialType, int colModelName, int colProjectCode,
                                       int colProcessOrPcba, int colPcbaEvbVer, int colTopPn, int colParentPn,
                                       int colBomMaterialNo, int colVersionRev, int colOwnerName, int colPartType,
                                       int colDescription, int colQtyBom, int colScrapRate, int colSupplier,
                                       int colRemark, int colAltGroup, int colPriority, int colMaterialPhase,
                                       int colAltGroupLargePriority, int colAltGroupLarge, int colDemandUsage,
                                       int lastFixedCol, int firstPeriodCol) {
        this.colAuxFormula = colAuxFormula;
        this.colProjectListName = colProjectListName;
        this.colProjectGroup = colProjectGroup;
        this.colMaterialType = colMaterialType;
        this.colModelName = colModelName;
        this.colProjectCode = colProjectCode;
        this.colProcessOrPcba = colProcessOrPcba;
        this.colPcbaEvbVer = colPcbaEvbVer;
        this.colTopPn = colTopPn;
        this.colParentPn = colParentPn;
        this.colBomMaterialNo = colBomMaterialNo;
        this.colVersionRev = colVersionRev;
        this.colOwnerName = colOwnerName;
        this.colPartType = colPartType;
        this.colDescription = colDescription;
        this.colQtyBom = colQtyBom;
        this.colScrapRate = colScrapRate;
        this.colSupplier = colSupplier;
        this.colRemark = colRemark;
        this.colAltGroup = colAltGroup;
        this.colPriority = colPriority;
        this.colMaterialPhase = colMaterialPhase;
        this.colAltGroupLargePriority = colAltGroupLargePriority;
        this.colAltGroupLarge = colAltGroupLarge;
        this.colDemandUsage = colDemandUsage;
        this.lastFixedCol = lastFixedCol;
        this.firstPeriodCol = firstPeriodCol;
    }

    public static DemandSummaryFixedLayout parse(Row header, FormulaEvaluator ev) {
        if (header == null) {
            throw new IllegalArgumentException("第 " + DemandSummaryLayout.HEADER_ROW + " 行表头为空");
        }
        Mutable m = new Mutable();
        int lastFixed = 0;
        for (int c = 1; c <= 120; c++) {
            String label = normalizeHeaderLabel(DemandSummaryImporter.headerText(header, c, ev));
            if (label.isEmpty()) {
                continue;
            }
            DemandSummaryFixedField field = DemandSummaryFixedField.match(label);
            if (field == null) {
                continue;
            }
            m.assign(field, c);
            lastFixed = Math.max(lastFixed, c);
        }
        if (m.colBomMaterialNo <= 0) {
            throw new IllegalArgumentException("未在第 " + DemandSummaryLayout.HEADER_ROW + " 行找到 BOM料号 表头");
        }
        if (m.colDemandUsage <= 0) {
            throw new IllegalArgumentException("未在第 " + DemandSummaryLayout.HEADER_ROW + " 行找到 需求用量 表头");
        }
        return m.toLayout(lastFixed, m.colDemandUsage + 1);
    }

    static String normalizeHeaderLabel(String label) {
        if (label == null) {
            return "";
        }
        return label.replace('\n', ' ').replace('\r', ' ').trim();
    }

    private static final class Mutable {
        int colAuxFormula;
        int colProjectListName;
        int colProjectGroup;
        int colMaterialType;
        int colModelName;
        int colProjectCode;
        int colProcessOrPcba;
        int colPcbaEvbVer;
        int colTopPn;
        int colParentPn;
        int colBomMaterialNo;
        int colVersionRev;
        int colOwnerName;
        int colPartType;
        int colDescription;
        int colQtyBom;
        int colScrapRate;
        int colSupplier;
        int colRemark;
        int colAltGroup;
        int colPriority;
        int colMaterialPhase;
        int colAltGroupLargePriority;
        int colAltGroupLarge;
        int colDemandUsage;

        void assign(DemandSummaryFixedField field, int col) {
            switch (field) {
                case AUX_FORMULA:
                    colAuxFormula = col;
                    break;
                case PROJECT_LIST_NAME:
                    colProjectListName = col;
                    break;
                case PROJECT_GROUP:
                    colProjectGroup = col;
                    break;
                case MATERIAL_TYPE:
                    colMaterialType = col;
                    break;
                case MODEL_NAME:
                    colModelName = col;
                    break;
                case PROJECT_CODE:
                    colProjectCode = col;
                    break;
                case PROCESS_OR_PCBA:
                    colProcessOrPcba = col;
                    break;
                case PCBA_EVB_VER:
                    colPcbaEvbVer = col;
                    break;
                case TOP_PN:
                    colTopPn = col;
                    break;
                case PARENT_PN:
                    colParentPn = col;
                    break;
                case BOM_MATERIAL_NO:
                    colBomMaterialNo = col;
                    break;
                case VERSION_REV:
                    colVersionRev = col;
                    break;
                case OWNER_NAME:
                    colOwnerName = col;
                    break;
                case PART_TYPE:
                    colPartType = col;
                    break;
                case DESCRIPTION:
                    colDescription = col;
                    break;
                case QTY_BOM:
                    colQtyBom = col;
                    break;
                case SCRAP_RATE:
                    colScrapRate = col;
                    break;
                case SUPPLIER:
                    colSupplier = col;
                    break;
                case REMARK:
                    colRemark = col;
                    break;
                case ALT_GROUP:
                    colAltGroup = col;
                    break;
                case PRIORITY:
                    colPriority = col;
                    break;
                case MATERIAL_PHASE:
                    colMaterialPhase = col;
                    break;
                case ALT_GROUP_LARGE_PRIORITY:
                    colAltGroupLargePriority = col;
                    break;
                case ALT_GROUP_LARGE:
                    colAltGroupLarge = col;
                    break;
                case DEMAND_USAGE:
                    colDemandUsage = col;
                    break;
                default:
                    break;
            }
        }

        DemandSummaryFixedLayout toLayout(int lastFixedCol, int firstPeriodCol) {
            return new DemandSummaryFixedLayout(colAuxFormula, colProjectListName, colProjectGroup, colMaterialType,
                    colModelName, colProjectCode, colProcessOrPcba, colPcbaEvbVer, colTopPn, colParentPn,
                    colBomMaterialNo, colVersionRev, colOwnerName, colPartType, colDescription, colQtyBom,
                    colScrapRate, colSupplier, colRemark, colAltGroup, colPriority, colMaterialPhase,
                    colAltGroupLargePriority, colAltGroupLarge, colDemandUsage, lastFixedCol, firstPeriodCol);
        }
    }
}
