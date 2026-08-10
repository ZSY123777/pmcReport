package com.poi.mtrpart;

import lombok.Value;

@Value
class MtrProjectRow {
    String partNo;
    String projCode;
    String projName;
    /** 对应视图字段 name，展示为 PM */
    String pm;
}
