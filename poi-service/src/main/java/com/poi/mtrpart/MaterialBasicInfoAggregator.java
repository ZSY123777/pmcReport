package com.poi.mtrpart;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * 物料基础信息 Java 侧聚合：分组、去重、拼接、保持输入顺序。
 */
class MaterialBasicInfoAggregator {

    private MaterialBasicInfoAggregator() {
    }

    static List<MaterialBasicInfoDTO> aggregate(
            List<String> partNoList,
            Map<String, String> extPnByPartNo,
            Map<String, List<MtrProjectRow>> projectsByPartNo,
            Map<String, List<MtrMpnRow>> mpnByPartNo) {

        List<MaterialBasicInfoDTO> result = new ArrayList<>(partNoList.size());
        for (String partNo : partNoList) {
            String extPN = extPnByPartNo.getOrDefault(partNo, "");
            String manufacturerInfo = buildManufacturerInfo(mpnByPartNo.get(partNo));
            List<MtrProjectRow> projects = projectsByPartNo.get(partNo);

            if (projects == null || projects.isEmpty()) {
                result.add(buildDto(partNo, extPN, "", "", "", manufacturerInfo));
                continue;
            }

            for (MtrProjectRow project : projects) {
                result.add(buildDto(
                        partNo,
                        extPN,
                        nullToEmpty(project.getProjCode()),
                        nullToEmpty(project.getProjName()),
                        nullToEmpty(project.getPm()),
                        manufacturerInfo
                ));
            }
        }
        return result;
    }

    static String buildManufacturerInfo(List<MtrMpnRow> rows) {
        if (rows == null || rows.isEmpty()) {
            return "";
        }
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (MtrMpnRow row : rows) {
            String formatted = formatManufacturer(row.getSupplierName(), row.getVendorPN());
            if (!formatted.isEmpty()) {
                unique.add(formatted);
            }
        }
        return String.join(" & ", unique);
    }

    static String formatManufacturer(String supplierName, String vendorPN) {
        String supplier = supplierName == null ? "" : supplierName.trim();
        String vendor = vendorPN == null ? "" : vendorPN.trim();
        if (supplier.isEmpty() && vendor.isEmpty()) {
            return "";
        }
        if (supplier.isEmpty()) {
            return vendor;
        }
        if (vendor.isEmpty()) {
            return supplier;
        }
        return supplier + " | " + vendor;
    }

    static List<String> normalizePartNoList(List<String> partNoList) {
        if (partNoList == null || partNoList.isEmpty()) {
            return new ArrayList<>();
        }
        List<String> normalized = new ArrayList<>(partNoList.size());
        for (String raw : partNoList) {
            if (raw == null) {
                continue;
            }
            String trimmed = raw.trim();
            if (!trimmed.isEmpty()) {
                normalized.add(trimmed);
            }
        }
        return normalized;
    }

    /** 查询前去重，减少数据库访问量；聚合结果仍按原始输入顺序展开 */
    static List<String> distinctPartNos(List<String> partNoList) {
        LinkedHashSet<String> unique = new LinkedHashSet<>(partNoList);
        return new ArrayList<>(unique);
    }

    private static MaterialBasicInfoDTO buildDto(
            String partNo, String extPN, String projCode, String projName, String pm, String manufacturerInfo) {
        MaterialBasicInfoDTO dto = new MaterialBasicInfoDTO();
        dto.setPartNo(partNo);
        dto.setExtPN(extPN);
        dto.setProjCode(projCode);
        dto.setProjName(projName);
        dto.setPm(pm);
        dto.setManufacturerInfo(manufacturerInfo);
        return dto;
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }
}
