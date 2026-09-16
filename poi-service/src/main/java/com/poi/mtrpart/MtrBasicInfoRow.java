package com.poi.mtrpart;

import lombok.Value;

@Value
class MtrBasicInfoRow {
    String partNo;
    String extPN;
    /** 物料描述（Vw_MtrBasicInfo.DescTxt） */
    String descTxt;
    /** 版本（Vw_MtrBasicInfo.Rev）；同料号可多行多版本 */
    String rev;
}
