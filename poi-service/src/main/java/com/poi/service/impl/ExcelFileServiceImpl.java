package com.poi.service.impl;

import com.poi.entity.ExcelFile;
import com.poi.entity.LPlanBom;
import com.poi.entity.LPlanPcba;
import com.poi.mapper.ExcelFileMapper;
import com.poi.service.ExcelFileService;
import com.poi.service.LPlanBomService;
import com.poi.service.LPlanPcbaService;
import com.poi.service.LPlanService;
import com.poi.util.LPlanWeekHeaderKeys;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.util.IOUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

/**
 * Excel文件服务实现类
 */
@Slf4j
@Service
public class ExcelFileServiceImpl implements ExcelFileService {
    
    @Autowired
    private ExcelFileMapper excelFileMapper;
    @Autowired
    @Lazy
    private LPlanService lPlanService;
    @Autowired
    @Lazy
    private LPlanPcbaService lPlanPcbaService;
    @Autowired
    @Lazy
    private LPlanBomService lPlanBomService;

    // 文件大小限制：50MB
    private static final long MAX_FILE_SIZE = 50 * 1024 * 1024;

    /** 光学 sheet 表头：基础列 + 总需求/剩余需求 + 当年 48 个 yyyy/M/d 周锚点 + year */
    private static List<String> buildOpticalSheetHeaders(int year) {
        List<String> h = new ArrayList<>();
        h.addAll(Arrays.asList("归类项目", "项目", "项目号", "PM", "MC", "工厂", "PIC", "总需求", "剩余需求"));
        Collections.addAll(h, LPlanWeekHeaderKeys.anchorKeysForYear(year));
        h.add("year");
        return h;
    }

    @Override
    public Integer uploadFile(MultipartFile file) throws Exception {
        return uploadFile(file, null);
    }

    @Override
    public Integer uploadFile(MultipartFile file, String fileCategory) throws Exception {
        // 验证文件
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("文件不能为空");
        }
        
        // 验证文件大小
        if (file.getSize() > MAX_FILE_SIZE) {
            throw new IllegalArgumentException("文件大小不能超过50MB");
        }
        
        // 验证文件类型
        String fileName = file.getOriginalFilename();
        if (fileName == null || (!fileName.endsWith(".xlsx") && !fileName.endsWith(".xls"))) {
            throw new IllegalArgumentException("只支持Excel文件格式(.xlsx, .xls)");
        }
        
        // 获取文件内容类型
        String contentType = file.getContentType();
        if (contentType == null) {
            // 根据文件扩展名设置默认类型
            if (fileName.endsWith(".xlsx")) {
                contentType = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            } else {
                contentType = "application/vnd.ms-excel";
            }
        }
        
        // 读取文件数据
        byte[] fileData = file.getBytes();
        
        // 创建实体对象
        ExcelFile excelFile = new ExcelFile();
        excelFile.setFileName(fileName);
        excelFile.setContentType(contentType);
        excelFile.setFileData(fileData);
        excelFile.setUploadTime(LocalDateTime.now());
        excelFile.setFileCategory(fileCategory);
        
        // 保存到数据库
        excelFileMapper.insert(excelFile);
        
        log.info("Excel文件上传成功，文件ID：{}，文件名：{}，category={}", excelFile.getId(), fileName, fileCategory);
        
        return excelFile.getId();
    }
    
    @Override
    public ExcelFile getFileById(Integer fileId) throws Exception {
        if (fileId == null) {
            throw new IllegalArgumentException("文件ID不能为空");
        }
        
        ExcelFile excelFile = excelFileMapper.selectWithDataById(fileId);
        if (excelFile == null) {
            throw new IllegalArgumentException("文件不存在，文件ID：" + fileId);
        }
        
        return excelFile;
    }
    
    @Override
    public List<ExcelFile> getAllFiles() throws Exception {
        return excelFileMapper.selectListWithoutFileData();
    }

    @Override
    public List<ExcelFile> getFilesByCategory(String category) throws Exception {
        if (category == null || category.trim().isEmpty()) {
            return getAllFiles();
        }
        return excelFileMapper.selectListWithoutFileDataByCategory(category.trim());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void replaceAllocateSharedTemplate(MultipartFile file) throws Exception {
        excelFileMapper.deleteByCategory(ExcelFileService.CATEGORY_ALLOCATE_SHARED_TEMPLATE);
        uploadFile(file, ExcelFileService.CATEGORY_ALLOCATE_SHARED_TEMPLATE);
    }

    @Override
    public ExcelFile getAllocateSharedTemplateWithDataOrNull() throws Exception {
        return excelFileMapper.selectLatestWithDataByCategory(ExcelFileService.CATEGORY_ALLOCATE_SHARED_TEMPLATE);
    }

    @Override
    public byte[] exportWithLplanSheets(Integer fileId, Integer year) throws Exception {
        ExcelFile excelFile = getFileById(fileId);
        byte[] fileData = excelFile.getFileData();
        if (fileData == null || fileData.length == 0) {
            throw new IllegalArgumentException("文件内容为空");
        }
        int yearParam = year != null ? year : LocalDateTime.now().getYear();

        // 大 xlsx 内单个 ZIP 条目可能超过 POI 默认 100MB 限制，临时提高上限后再解析
        IOUtils.setByteArrayMaxOverride(512 * 1024 * 1024); // 512MB
        try (Workbook workbook = WorkbookFactory.create(new ByteArrayInputStream(fileData))) {
            fillLplanDataSheets(workbook, yearParam);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            return out.toByteArray();
        }
    }

    @Override
    public byte[] exportLplanSheetsWorkbook(Integer year) throws Exception {
        int yearParam = year != null ? year : LocalDateTime.now().getYear();
        IOUtils.setByteArrayMaxOverride(512 * 1024 * 1024);
        try (Workbook workbook = new org.apache.poi.xssf.usermodel.XSSFWorkbook()) {
            fillLplanDataSheets(workbook, yearParam);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            workbook.write(out);
            return out.toByteArray();
        }
    }

    private void fillLplanDataSheets(Workbook workbook, int yearParam) throws Exception {
        Map<String, Object> basicResult = lPlanService.getBasicData(yearParam, null, null);
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> opticalList = (List<Map<String, Object>>) basicResult.get("data");
        if (opticalList != null) {
            Sheet sheetOptical = workbook.createSheet("光学");
            writeOpticalToSheet(sheetOptical, opticalList, yearParam);
        }
        Map<String, Object> pcbaResult = lPlanPcbaService.getPcbaData(yearParam, null, null);
        @SuppressWarnings("unchecked")
        List<LPlanPcba> pcbaList = (List<LPlanPcba>) pcbaResult.get("list");
        if (pcbaList != null) {
            Sheet sheetPcba = workbook.createSheet("PCBA");
            writePcbaToSheet(sheetPcba, pcbaList);
        }
        Map<String, Object> bomResult = lPlanBomService.getBomData(yearParam, null, null);
        @SuppressWarnings("unchecked")
        List<LPlanBom> bomList = (List<LPlanBom>) bomResult.get("list");
        if (bomList != null) {
            Sheet sheetBom = workbook.createSheet("项目BOM");
            writeBomToSheet(sheetBom, bomList);
        }
    }

    /** 光学 sheet：按 tab 顺序写表头和数据列（总需求、剩余需求按 48 周汇总计算） */
    private void writeOpticalToSheet(Sheet sheet, List<Map<String, Object>> list, int exportYear) {
        if (list == null) return;
        List<String> headers = buildOpticalSheetHeaders(exportYear);
        Row headerRow = sheet.createRow(0);
        for (int i = 0; i < headers.size(); i++) {
            headerRow.createCell(i).setCellValue(headers.get(i));
        }
        for (int r = 0; r < list.size(); r++) {
            Row row = sheet.createRow(r + 1);
            Map<String, Object> map = list.get(r);
            int rowYear = opticalRowYear(map, exportYear);
            for (int i = 0; i < headers.size(); i++) {
                String key = headers.get(i);
                Object val;
                if ("总需求".equals(key)) {
                    val = calculateOpticalTotal(map, rowYear);
                } else if ("剩余需求".equals(key)) {
                    val = calculateOpticalRemainingTotal(map, rowYear);
                } else {
                    val = map.get(key);
                }
                setCellValue(row.createCell(i), val);
            }
        }
    }

    private static int opticalRowYear(Map<String, Object> row, int fallback) {
        if (row == null) return fallback;
        Object y = row.get("year");
        if (y == null) return fallback;
        try {
            if (y instanceof Number) {
                return ((Number) y).intValue();
            }
            return Integer.parseInt(y.toString().trim());
        } catch (Exception e) {
            return fallback;
        }
    }

    /** 总需求：该行 48 个周期列数值之和（与前端 calculateTotal 一致） */
    private static double calculateOpticalTotal(Map<String, Object> row, int year) {
        double total = 0;
        for (String periodKey : LPlanWeekHeaderKeys.anchorKeysForYear(year)) {
            total += parsePeriodValue(row.get(periodKey));
        }
        return total;
    }

    /** 剩余需求：仅未过期周期列数值之和（与前端 calculateRemainingTotal 一致） */
    private static double calculateOpticalRemainingTotal(Map<String, Object> row, int year) {
        double total = 0;
        LocalDate today = LocalDate.now();
        for (String periodKey : LPlanWeekHeaderKeys.anchorKeysForYear(year)) {
            if (isPeriodExpired(periodKey, today)) continue;
            total += parsePeriodValue(row.get(periodKey));
        }
        return total;
    }

    private static double parsePeriodValue(Object value) {
        if (value == null || "".equals(value)) return 0;
        String s = value.toString().replaceAll("[,，\\s]", "");
        if (s.isEmpty()) return 0;
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static LocalDate anchorSlotEnd(LocalDate anchor) {
        int d = anchor.getDayOfMonth();
        if (d == 22) {
            return anchor.withDayOfMonth(anchor.lengthOfMonth());
        }
        return anchor.plusDays(6);
    }

    /** 周期是否已过期：旧 M/d`M/d 或 yyyy/M/d 锚点周槽结束早于今天则过期 */
    private static boolean isPeriodExpired(String periodKey, LocalDate today) {
        if (periodKey == null) return false;
        if (periodKey.contains("`")) {
            String[] parts = periodKey.split("`");
            if (parts.length != 2) return false;
            String[] endParts = parts[1].trim().split("/");
            if (endParts.length != 2) return false;
            try {
                int endMonth = Integer.parseInt(endParts[0].trim(), 10);
                int endDay = Integer.parseInt(endParts[1].trim(), 10);
                LocalDate endDate = LocalDate.of(today.getYear(), endMonth, endDay);
                return endDate.isBefore(today);
            } catch (Exception e) {
                return false;
            }
        }
        String[] segs = periodKey.trim().split("/");
        if (segs.length == 3) {
            try {
                int y = Integer.parseInt(segs[0].trim(), 10);
                int m = Integer.parseInt(segs[1].trim(), 10);
                int d = Integer.parseInt(segs[2].trim(), 10);
                LocalDate anchor = LocalDate.of(y, m, d);
                LocalDate end = anchorSlotEnd(anchor);
                return end.isBefore(today);
            } catch (Exception e) {
                return false;
            }
        }
        return false;
    }

    private void writeMapListToSheet(Sheet sheet, List<Map<String, Object>> list) {
        if (list == null || list.isEmpty()) return;
        Map<String, Object> first = list.get(0);
        List<String> headers = new ArrayList<>(first.keySet());
        Row headerRow = sheet.createRow(0);
        for (int i = 0; i < headers.size(); i++) {
            Cell cell = headerRow.createCell(i);
            cell.setCellValue(headers.get(i));
        }
        for (int r = 0; r < list.size(); r++) {
            Row row = sheet.createRow(r + 1);
            Map<String, Object> map = list.get(r);
            for (int i = 0; i < headers.size(); i++) {
                Object val = map.get(headers.get(i));
                Cell cell = row.createCell(i);
                setCellValue(cell, val);
            }
        }
    }

    private void writePcbaToSheet(Sheet sheet, List<LPlanPcba> list) {
        String[] headers = { "项目", "项目号", "年份", "PM", "MC", "SMT类型", "PCBA/EVB料号", "版本", "PCBA用量", "PCB料号", "PCBA库存", "PCBA_OPO", "PCBA库存2", "PCBA_OPO2", "PCB库存", "PCB_OPO" };
        Row headerRow = sheet.createRow(0);
        for (int i = 0; i < headers.length; i++) {
            headerRow.createCell(i).setCellValue(headers[i]);
        }
        for (int r = 0; r < list.size(); r++) {
            LPlanPcba p = list.get(r);
            Row row = sheet.createRow(r + 1);
            int c = 0;
            row.createCell(c++).setCellValue(str(p.getProject()));
            row.createCell(c++).setCellValue(str(p.getProjectNo()));
            row.createCell(c++).setCellValue(p.getYear() != null ? p.getYear().toString() : "");
            row.createCell(c++).setCellValue(str(p.getPm()));
            row.createCell(c++).setCellValue(str(p.getMc()));
            row.createCell(c++).setCellValue(str(p.getSmtType()));
            row.createCell(c++).setCellValue(str(p.getPcbaEvbPn()));
            row.createCell(c++).setCellValue(str(p.getVersion()));
            row.createCell(c++).setCellValue(str(p.getPcbaUsage()));
            row.createCell(c++).setCellValue(str(p.getPcbPn()));
            row.createCell(c++).setCellValue(str(p.getPcbaStock()));
            row.createCell(c++).setCellValue(str(p.getPcbaOpo()));
            row.createCell(c++).setCellValue(str(p.getPcbaStock2()));
            row.createCell(c++).setCellValue(str(p.getPcbaOpo2()));
            row.createCell(c++).setCellValue(str(p.getPcbStock()));
            row.createCell(c++).setCellValue(str(p.getPcbOpo()));
        }
    }

    private void writeBomToSheet(Sheet sheet, List<LPlanBom> list) {
        String[] headers = { "工厂", "大制程", "项目清单名称", "项目组", "物料类型", "使用机种", "项目代码", "年份", "制程端/PCBA料号", "PCBA/EVB版本", "Top_PN", "Parent_PN", "BOM料号", "版本", "Owner", "Part_Type", "描述", "Qty_BOM", "报废率", "Supplier", "Remark", "替代组", "优先级", "材料阶段", "大替代组" };
        Row headerRow = sheet.createRow(0);
        for (int i = 0; i < headers.length; i++) {
            headerRow.createCell(i).setCellValue(headers[i]);
        }
        for (int r = 0; r < list.size(); r++) {
            LPlanBom b = list.get(r);
            Row row = sheet.createRow(r + 1);
            int c = 0;
            row.createCell(c++).setCellValue(str(b.getFactory()));
            row.createCell(c++).setCellValue(str(b.getProcess()));
            row.createCell(c++).setCellValue(str(b.getProjectListName()));
            row.createCell(c++).setCellValue(str(b.getProjectGroup()));
            row.createCell(c++).setCellValue(str(b.getMaterialType()));
            row.createCell(c++).setCellValue(str(b.getModel()));
            row.createCell(c++).setCellValue(str(b.getProjectCode()));
            row.createCell(c++).setCellValue(b.getYear() != null ? b.getYear().toString() : "");
            row.createCell(c++).setCellValue(str(b.getProcessPcbaPn()));
            row.createCell(c++).setCellValue(str(b.getPcbaEvbVersion()));
            row.createCell(c++).setCellValue(str(b.getTopPn()));
            row.createCell(c++).setCellValue(str(b.getParentPn()));
            row.createCell(c++).setCellValue(str(b.getBomPn()));
            row.createCell(c++).setCellValue(str(b.getVersion()));
            row.createCell(c++).setCellValue(str(b.getOwner()));
            row.createCell(c++).setCellValue(str(b.getPartType()));
            row.createCell(c++).setCellValue(str(b.getDescription()));
            row.createCell(c++).setCellValue(str(b.getQtyBom()));
            row.createCell(c++).setCellValue(str(b.getScrapRate()));
            row.createCell(c++).setCellValue(str(b.getSupplier()));
            row.createCell(c++).setCellValue(str(b.getRemark()));
            row.createCell(c++).setCellValue(str(b.getAlternateGroup()));
            row.createCell(c++).setCellValue(str(b.getPriority()));
            row.createCell(c++).setCellValue(str(b.getMaterialPhase()));
            row.createCell(c++).setCellValue(str(b.getMainAlternateGroup()));
        }
    }

    private static String str(Object o) {
        return o != null ? o.toString() : "";
    }

    private static void setCellValue(Cell cell, Object val) {
        if (val == null) {
            cell.setCellValue("");
            return;
        }
        if (val instanceof Number) {
            cell.setCellValue(((Number) val).doubleValue());
        } else if (val instanceof Boolean) {
            cell.setCellValue((Boolean) val);
        } else {
            cell.setCellValue(val.toString());
        }
    }
}

