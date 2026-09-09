package com.poi.mtrpart;

import lombok.Value;

@Value
class MtrBasicInfoRow {
    String partNo;
    String extPN;
    /** 物料描述（Vw_MtrBasicInfo.DescTxt） */
    String descTxt;
}
