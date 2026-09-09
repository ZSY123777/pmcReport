package com.poi.mtrpart;

import lombok.Data;

/**
 * 外发泰国等场景：按料号自动回填项目 / 项目号 / 描述。
 */
@Data
public class MaterialAutofillDTO {

    /** 料号（PartNo） */
    private String partNo;

    /** 项目名称 ← Vw_MtrProjectRelation.ProjName */
    private String project;

    /** 项目号 ← Vw_MtrProjectRelation.ProjCode */
    private String projectNo;

    /** 描述 ← Vw_MtrBasicInfo.DescTxt */
    private String description;

    /** 是否在查询库命中（至少描述或项目其一） */
    private boolean found;
}
