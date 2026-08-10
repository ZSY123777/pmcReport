package com.poi.mtrpart;

import lombok.Data;

import java.util.List;

@Data
public class MaterialBasicInfoRequest {

    /** 料号列表（推荐字段名） */
    private List<String> partNoList;

    /** 兼容旧字段名 */
    private List<String> partNos;

    public List<String> resolvePartNoList() {
        if (partNoList != null && !partNoList.isEmpty()) {
            return partNoList;
        }
        return partNos;
    }
}
