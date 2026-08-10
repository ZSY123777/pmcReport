package com.poi.mtrpart;

import lombok.Data;

@Data
public class MaterialBasicInfoDTO {

    /** 料号 */
    private String partNo;

    /** 外部品名 */
    private String extPN;

    /** 项目号 */
    private String projCode;

    /** 项目名称 */
    private String projName;

    /** PM（视图字段 name） */
    private String pm;

    /** 制造商信息 */
    private String manufacturerInfo;
}
