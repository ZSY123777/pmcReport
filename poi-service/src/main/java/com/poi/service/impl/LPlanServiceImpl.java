package com.poi.service.impl;

import com.alibaba.fastjson.JSON;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.poi.entity.LPlanCellNote;
import com.poi.entity.LPlanBasicData;
import com.poi.entity.LPlanImportMaster;
import com.poi.mapper.LPlanCellNoteMapper;
import com.poi.mapper.LPlanBasicDataMapper;
import com.poi.mapper.LPlanImportMasterMapper;
import com.poi.service.HistoryAsyncService;
import com.poi.service.ExcelFileService;
import com.poi.service.LPlanService;
import com.poi.service.ReportColumnSettingsService;
import com.poi.util.LPlanWeekHeaderKeys;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.*;

import org.apache.poi.ss.usermodel.DataFormatter;

/**
 * LPlan服务实现类
 */
@Slf4j
@Service
public class LPlanServiceImpl implements LPlanService {

    @Autowired
    private ExcelFileService excelFileService;

    @Autowired
    private LPlanImportMasterMapper importMasterMapper;

    @Autowired
    private LPlanBasicDataMapper basicDataMapper;

    @Autowired
    private LPlanCellNoteMapper lPlanCellNoteMapper;

    @Autowired
    private ReportColumnSettingsService reportColumnSettingsService;
    
    @Autowired
    private HistoryAsyncService historyAsyncService;
    
    // 同步记录历史的逻辑已挪到 HistoryAsyncService，保持接口不变，内部改为异步调用
    private void saveBasicDataHistory(LPlanBasicData basicData, String operationType, String operator, String oldDataJson) {
        historyAsyncService.saveBasicDataHistoryAsync(basicData, operationType, operator, oldDataJson);
    }

    // LPlan报表类型常量
    private static final String REPORT_TYPE_LPLAN = "lplan";

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importLPlan(MultipartFile file, Integer year, Integer month, String remarks)
            throws Exception {
        if (file.isEmpty()) {
            throw new IllegalArgumentException("文件不能为空");
        }

        String fileName = file.getOriginalFilename();
        if (fileName == null || (!fileName.endsWith(".xlsx") && !fileName.endsWith(".xls"))) {
            throw new IllegalArgumentException("只支持Excel文件格式(.xlsx, .xls)");
        }

        if (year == null || month == null || month < 1 || month > 12) {
            throw new IllegalArgumentException("年份和月份不能为空，月份必须在1-12之间");
        }

        // 1. 自动生成版本号
        String version = generateNextVersion(year, month);

        // 2. 保存完整Excel文件到数据库
        Integer fileId = null;
        try {
            fileId = excelFileService.uploadFile(file);
        } catch (Exception e) {
            // 静默处理文件保存失败
        }

        // 3. 读取Excel数据并转换为JSON（只解析第一个sheet）
        String dataJson = readExcelToJson(file);
        int dataRowCount = getJsonDataRowCount(dataJson);

        // 4. 保存导入记录到数据库
        LPlanImportMaster master = new LPlanImportMaster();
        master.setYear(year);
        master.setMonth(month);
        master.setVersion(version);
        master.setRemarks(remarks);
        master.setFileId(fileId);
        master.setHtmlFilePath(null);
        master.setDataJson(dataJson);
        master.setCreatedAt(java.time.LocalDateTime.now());

        importMasterMapper.insert(master);

        String result = String.format("导入成功！%d年%d月，版本：%s，导入ID：%d，数据行数：%d",
                year, month, version, master.getImportId(), dataRowCount);

        // 返回结果
        Map<String, Object> resultMap = new HashMap<>();
        resultMap.put("message", result);
        if (fileId != null) {
            resultMap.put("file_id", fileId);
            resultMap.put("file_name", fileName);
        }
        return resultMap;
    }

    /**
     * 根据年月自动生成下一个版本号
     */
    private String generateNextVersion(Integer year, Integer month) {
        String maxVersion = getMaxVersionByYearMonth(year, month);
        if (maxVersion == null || maxVersion.isEmpty()) {
            return "v1";
        }

        try {
            String versionNum = maxVersion.replaceAll("[^0-9]", "");
            if (versionNum.isEmpty()) {
                return "v1";
            }
            int nextVersionNum = Integer.parseInt(versionNum) + 1;
            return "v" + nextVersionNum;
        } catch (Exception e) {
            log.warn("解析版本号失败：{}，使用默认版本v1", maxVersion, e);
            return "v1";
        }
    }

    /**
     * 读取Excel文件并转换为JSON格式
     * 规则：第一行跳过，第二行作为表头，从第三行开始读取数据
     */
    private String readExcelToJson(MultipartFile file) throws Exception {
        List<Map<String, Object>> dataList = new ArrayList<>();
        DataFormatter dataFormatter = new DataFormatter();

        Workbook workbook = null;
        InputStream inputStream = null;

        try {
            inputStream = file.getInputStream();
            workbook = WorkbookFactory.create(inputStream);

            Sheet sheet = workbook.getSheetAt(0);

            // 获取表头（第二行，索引1）
            Row headerRow = sheet.getRow(1);
            if (headerRow == null) {
                return "[]";
            }

            // 读取表头
            List<String> headers = new ArrayList<>();
            for (int j = 0; j < headerRow.getLastCellNum(); j++) {
                Cell cell = headerRow.getCell(j);
                String headerValue = dataFormatter.formatCellValue(cell);
                if (headerValue == null || headerValue.trim().isEmpty()) {
                    headerValue = "列" + (headers.size() + 1);
                }
                headers.add(headerValue.trim());
            }

            // 读取数据行（从第三行开始，索引从2开始）
            for (int i = 2; i <= sheet.getLastRowNum(); i++) {
                Row row = sheet.getRow(i);
                if (row == null) {
                    continue;
                }

                // 检查是否为空行
                boolean isEmptyRow = true;
                for (int j = 0; j < headers.size(); j++) {
                    Cell cell = row.getCell(j);
                    if (cell != null) {
                        String value = dataFormatter.formatCellValue(cell);
                        if (value != null && !value.trim().isEmpty()) {
                            isEmptyRow = false;
                            break;
                        }
                    }
                }

                if (isEmptyRow) {
                    continue;
                }

                // 读取该行的数据
                Map<String, Object> rowData = new LinkedHashMap<>();
                for (int j = 0; j < headers.size(); j++) {
                    Cell cell = row.getCell(j);
                    Object value = null;

                    if (cell != null) {
                        switch (cell.getCellType()) {
                            case NUMERIC:
                                if (DateUtil.isCellDateFormatted(cell)) {
                                    value = dataFormatter.formatCellValue(cell);
                                } else {
                                    double numericValue = cell.getNumericCellValue();
                                    value = BigDecimal.valueOf(numericValue);
                                }
                                break;
                            case STRING:
                                String stringValue = cell.getStringCellValue();
                                if (stringValue != null) {
                                    stringValue = stringValue.trim();
                                }
                                value = (stringValue == null || stringValue.isEmpty()) ? "" : stringValue;
                                break;
                            case BOOLEAN:
                                value = String.valueOf(cell.getBooleanCellValue());
                                break;
                            case FORMULA:
                                try {
                                    CellType formulaResultType = cell.getCachedFormulaResultType();
                                    if (formulaResultType == CellType.NUMERIC) {
                                        if (DateUtil.isCellDateFormatted(cell)) {
                                            value = dataFormatter.formatCellValue(cell);
                                        } else {
                                            double numericValue = cell.getNumericCellValue();
                                            value = BigDecimal.valueOf(numericValue);
                                        }
                                    } else if (formulaResultType == CellType.STRING) {
                                        value = cell.getStringCellValue();
                                        if (value == null) {
                                            value = "";
                                        }
                                    } else {
                                        value = dataFormatter.formatCellValue(cell);
                                        if (value == null) {
                                            value = "";
                                        }
                                    }
                                } catch (Exception e) {
                                    value = dataFormatter.formatCellValue(cell);
                                    if (value == null) {
                                        value = "";
                                    }
                                }
                                break;
                            case BLANK:
                                value = "";
                                break;
                            default:
                                value = dataFormatter.formatCellValue(cell);
                                if (value == null) {
                                    value = "";
                                }
                                break;
                        }
                    } else {
                        value = "";
                    }

                    String header = headers.get(j);
                    rowData.put(header, value);
                }
                dataList.add(rowData);
            }

        } finally {
            if (workbook != null) {
                try {
                    workbook.close();
                } catch (Exception e) {
                    log.warn("关闭workbook失败", e);
                }
            }
            if (inputStream != null) {
                try {
                    inputStream.close();
                } catch (Exception e) {
                    log.warn("关闭inputStream失败", e);
                }
            }
        }

        return JSON.toJSONString(dataList);
    }

    /**
     * 获取JSON数据中的行数
     */
    private int getJsonDataRowCount(String dataJson) {
        if (dataJson == null || dataJson.trim().isEmpty() || dataJson.equals("[]")) {
            return 0;
        }
        try {
            List<?> dataList = JSON.parseArray(dataJson);
            return dataList != null ? dataList.size() : 0;
        } catch (Exception e) {
            log.warn("解析JSON数据失败", e);
            return 0;
        }
    }

    @Override
    public List<Map<String, Object>> getAllImports() {
        List<LPlanImportMaster> imports = importMasterMapper.selectList(null);
        return convertToMapList(imports);
    }

    @Override
    public List<Map<String, Object>> getVersionList(Integer year, Integer month) {
        LambdaQueryWrapper<LPlanImportMaster> wrapper = new LambdaQueryWrapper<>();
        if (year != null) {
            wrapper.eq(LPlanImportMaster::getYear, year);
        }
        if (month != null) {
            wrapper.eq(LPlanImportMaster::getMonth, month);
        }
        wrapper.orderByDesc(LPlanImportMaster::getImportId);
        List<LPlanImportMaster> imports = importMasterMapper.selectList(wrapper);
        return convertToMapList(imports);
    }

    @Override
    public String getMaxVersionByYearMonth(Integer year, Integer month) {
        return importMasterMapper.getMaxVersionByYearAndMonth(year, month);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean deleteImport(Integer importId) {
        try {
            int result = importMasterMapper.deleteById(importId);
            return result > 0;
        } catch (Exception e) {
            return false;
        }
    }

    @Override
    public String getDataJsonByImportId(Integer importId) {
        try {
            LPlanImportMaster master = importMasterMapper.selectById(importId);
            if (master == null) {
                return null;
            }
            return master.getDataJson();
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * 将实体列表转换为Map列表
     */
    private List<Map<String, Object>> convertToMapList(List<LPlanImportMaster> imports) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (LPlanImportMaster importMaster : imports) {
            Map<String, Object> map = new HashMap<>();
            map.put("importId", importMaster.getImportId());
            map.put("year", importMaster.getYear());
            map.put("month", importMaster.getMonth());
            map.put("version", importMaster.getVersion());
            map.put("remarks", importMaster.getRemarks());
            map.put("fileId", importMaster.getFileId());
            map.put("htmlFilePath", importMaster.getHtmlFilePath());
            map.put("createdAt", importMaster.getCreatedAt());
            result.add(map);
        }
        return result;
    }

    @Override
    public Map<String, Object> generateHeaders(Integer year, Integer month) {
        Map<String, Object> result = new HashMap<>();

        // 确定起始日期：如果提供了年月，使用提供的年月；否则使用当前日期
        LocalDate startDate;
        if (year != null && month != null) {
            startDate = LocalDate.of(year, month, 1); // 使用指定年月的第一天
        } else {
            startDate = LocalDate.now();
        }

        // 生成月份列（从起始月份开始往后延12个月）
        List<String> monthHeaders = new ArrayList<>();
        DateTimeFormatter monthFormatter = DateTimeFormatter.ofPattern("MMM-yy", Locale.ENGLISH);

        for (int i = 0; i < 12; i++) {
            LocalDate monthDate = startDate.plusMonths(i);
            String monthHeader = monthDate.format(monthFormatter);
            monthHeaders.add(monthHeader);
        }

        // 生成周列：与 LPlan 报表一致，每年 48 个锚点（每月 1/8/15/22），键为 yyyy/M/d
        List<String> weekHeaders = new ArrayList<>();
        int headerYear = startDate.getYear();
        Collections.addAll(weekHeaders, LPlanWeekHeaderKeys.anchorKeysForYear(headerYear));

        result.put("monthHeaders", monthHeaders);
        result.put("weekHeaders", weekHeaders);

        // 基础列
        List<String> baseHeaders = Arrays.asList("BOM料号", "项目", "总需求");
        result.put("baseHeaders", baseHeaders);

        return result;
    }

    @Override
    public boolean saveSettings(Map<String, Object> settings) {
        return reportColumnSettingsService.saveSettings(REPORT_TYPE_LPLAN, settings);
    }

    @Override
    public Map<String, Object> loadSettings() {
        return reportColumnSettingsService.loadSettings(REPORT_TYPE_LPLAN);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> generateBulkTestData(Integer count, Integer year, Integer month, String remarks) {
        if (count == null || count <= 0) {
            throw new IllegalArgumentException("数据条数必须大于0");
        }
        if (year == null || month == null || month < 1 || month > 12) {
            throw new IllegalArgumentException("年份和月份不能为空，月份必须在1-12之间");
        }

        // 生成测试数据
        List<Map<String, Object>> dataList = new ArrayList<>();
        Random random = new Random();

        // 周列标签（48 锚点，与光学 LPlan 一致）
        String[] weekLabels = LPlanWeekHeaderKeys.anchorKeysForYear(year);

        // 月份标签
        String[] monthLabels = {
                "Jan-26", "Feb-26", "Mar-26", "Apr-26", "May-26", "Jun-26",
                "Jul-26", "Aug-26", "Sep-26", "Oct-26", "Nov-26", "Dec-26"
        };

        for (int i = 1; i <= count; i++) {
            Map<String, Object> record = new LinkedHashMap<>();

            // BOM料号
            String bomNo = String.format("BOM-%04d-2025", i);
            record.put("BOM料号", bomNo);

            // 项目名称（A-J循环）
            char projectLetter = (char) ('A' + (i % 10));
            int projectGroup = (i / 10) + 1;
            String project = String.format("项目%c-%d", projectLetter, projectGroup);
            record.put("项目", project);

            // 总需求（1000-50000之间）
            int totalDemand = 1000 + (i * 50) + random.nextInt(5000);
            record.put("总需求", totalDemand);

            // 生成12个月的数据
            int[] months = new int[12];
            int monthSum = 0;
            for (int j = 0; j < 12; j++) {
                int monthValue = totalDemand / 12 + random.nextInt(200) - 100;
                months[j] = Math.max(0, monthValue);
                monthSum += months[j];
                record.put(monthLabels[j], months[j]);
            }

            // Total列
            record.put("Total", monthSum);

            // 生成52周的数据
            int weekIndex = 0;
            for (int j = 0; j < 12; j++) {
                int monthValue = months[j];
                // 每月4周
                for (int k = 0; k < 4 && weekIndex < weekLabels.length; k++) {
                    int weekValue = monthValue / 4 + random.nextInt(50) - 25;
                    record.put(weekLabels[weekIndex], Math.max(0, weekValue));
                    weekIndex++;
                }
            }

            dataList.add(record);
        }

        // 转换为JSON字符串
        String dataJson = JSON.toJSONString(dataList);

        // 生成版本号
        String version = generateNextVersion(year, month);

        // 保存到数据库
        LPlanImportMaster master = new LPlanImportMaster();
        master.setYear(year);
        master.setMonth(month);
        master.setVersion(version);
        master.setRemarks(remarks != null ? remarks : String.format("批量测试数据 - %d条记录", count));
        master.setFileId(null);
        master.setHtmlFilePath(null);
        master.setDataJson(dataJson);
        master.setCreatedAt(java.time.LocalDateTime.now());

        importMasterMapper.insert(master);

        // 返回结果
        Map<String, Object> result = new HashMap<>();
        result.put("message", String.format("成功生成并插入%d条测试数据！%d年%d月，版本：%s，导入ID：%d",
                count, year, month, version, master.getImportId()));
        result.put("importId", master.getImportId());
        result.put("count", count);
        result.put("version", version);
        result.put("year", year);
        result.put("month", month);

        log.info("批量生成测试数据成功：{}条，导入ID：{}", count, master.getImportId());

        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveBasicData(List<Map<String, Object>> dataList, Integer year,
            java.time.LocalDateTime queryTime) {
        if (dataList == null || dataList.isEmpty()) {
            throw new IllegalArgumentException("数据不能为空");
        }
        if (year == null) {
            throw new IllegalArgumentException("年份不能为空");
        }

        final String[] periodMappings = LPlanWeekHeaderKeys.periodMappingFlat(year);

        int savedCount = 0;
        int updatedCount = 0;
        List<String> conflictProjects = new ArrayList<>(); // 记录冲突的项目

        // 第一遍循环：检查并发冲突（不保存数据）
        for (Map<String, Object> data : dataList) {
            String project = (String) data.get("项目");
            String projectNo = (String) data.get("项目号");

            if (project == null || project.trim().isEmpty() ||
                    projectNo == null || projectNo.trim().isEmpty()) {
                continue; // 跳过无效数据
            }

            project = project.trim();
            projectNo = projectNo.trim();

            // 检查是否已存在
            LPlanBasicData existing = basicDataMapper.selectByProjectAndYear(project, projectNo, year);

            // 并发检测：如果提供了查询时间且数据已存在，检查是否有其他用户修改过
            if (queryTime != null && existing != null) {
                // 检查是否有周期数据被修改（除了项目和项目号之外的其他数据）
                boolean hasPeriodDataChange = false;

                for (int i = 0; i < periodMappings.length; i += 2) {
                    String frontendKey = periodMappings[i];
                    String backendField = periodMappings[i + 1];
                    Object newValue = data.get(frontendKey);
                    String newValueStr = (newValue != null) ? newValue.toString().trim() : "";

                    // 获取数据库中的旧值
                    String oldValueStr = "";
                    try {
                        java.lang.reflect.Field field = LPlanBasicData.class.getDeclaredField(backendField);
                        field.setAccessible(true);
                        Object oldValue = field.get(existing);
                        oldValueStr = (oldValue != null) ? oldValue.toString().trim() : "";
                    } catch (Exception e) {
                        // 忽略字段访问异常
                    }

                    // 如果新值和旧值不同，说明有周期数据被修改
                    if (!newValueStr.equals(oldValueStr)) {
                        hasPeriodDataChange = true;
                        break;
                    }
                }

                // 只有在用户实际修改了周期数据时，才检查并发冲突
                // 如果 hasPeriodDataChange 为 false，说明用户没有修改数据，不需要检查并发冲突
                if (hasPeriodDataChange && existing.getUpdatedAt() != null && queryTime != null) {
                    // 检查数据库中的 updated_at 是否在查询时间之后
                    // 如果是，说明在用户查询后、保存前，有其他用户修改了数据
                    if (existing.getUpdatedAt().isAfter(queryTime)) {
                        // 发现并发冲突
                        conflictProjects.add("项目\"" + project + "\"、项目号\"" + projectNo + "\"");
                        log.warn("并发冲突检测: 项目={}, 项目号={}, 查询时间={}, 数据库更新时间={}",
                                project, projectNo, queryTime, existing.getUpdatedAt());
                    }
                }
            }
        }

        // 如果有并发冲突，抛出异常（在保存前检查）
        if (!conflictProjects.isEmpty()) {
            String errorMsg = "最近查询数据期间有其他用户修改过以下数据，请刷新后再更改数据：\n" +
                    String.join("\n", conflictProjects);
            throw new IllegalStateException(errorMsg);
        }

        // 第二遍循环：保存数据（如果没有冲突，在保存前再次查询以确保数据最新）
        for (Map<String, Object> data : dataList) {
            String project = (String) data.get("项目");
            String projectNo = (String) data.get("项目号");

            if (project == null || project.trim().isEmpty() ||
                    projectNo == null || projectNo.trim().isEmpty()) {
                continue; // 跳过无效数据
            }

            project = project.trim();
            projectNo = projectNo.trim();

            // 在保存前重新查询数据库，确保获取最新数据（防止在检测和保存之间被其他用户修改）
            LPlanBasicData existing = basicDataMapper.selectByProjectAndYear(project, projectNo, year);

            // 再次进行并发检测（在保存前最后一次检查）
            if (queryTime != null && existing != null) {
                // 检查是否有周期数据被修改
                boolean hasPeriodDataChange = false;

                for (int i = 0; i < periodMappings.length; i += 2) {
                    String frontendKey = periodMappings[i];
                    String backendField = periodMappings[i + 1];
                    Object newValue = data.get(frontendKey);
                    String newValueStr = (newValue != null) ? newValue.toString().trim() : "";

                    // 获取数据库中的旧值
                    String oldValueStr = "";
                    try {
                        java.lang.reflect.Field field = LPlanBasicData.class.getDeclaredField(backendField);
                        field.setAccessible(true);
                        Object oldValue = field.get(existing);
                        oldValueStr = (oldValue != null) ? oldValue.toString().trim() : "";
                    } catch (Exception e) {
                        // 忽略字段访问异常
                    }

                    // 如果新值和旧值不同，说明有周期数据被修改
                    if (!newValueStr.equals(oldValueStr)) {
                        hasPeriodDataChange = true;
                        break;
                    }
                }

                // 只有在用户实际修改了周期数据时，才检查并发冲突
                // 如果 hasPeriodDataChange 为 false，说明用户没有修改数据，不需要检查并发冲突
                if (hasPeriodDataChange && existing.getUpdatedAt() != null && queryTime != null) {
                    // 检查数据库中的 updated_at 是否在查询时间之后
                    // 如果是，说明在用户查询后、保存前，有其他用户修改了数据
                    if (existing.getUpdatedAt().isAfter(queryTime)) {
                        // 发现并发冲突，立即抛出异常
                        String errorMsg = "最近查询数据期间有其他用户修改过以下数据，请刷新后再更改数据：\n" +
                                "项目\"" + project + "\"、项目号\"" + projectNo + "\"";
                        log.warn("并发冲突检测: 项目={}, 项目号={}, 查询时间={}, 数据库更新时间={}",
                                project, projectNo, queryTime, existing.getUpdatedAt());
                        throw new IllegalStateException(errorMsg);
                    }
                }
            }

            LPlanBasicData basicData;
            if (existing != null) {
                // 更新现有记录 - 只更新前端发送的字段
                basicData = existing;
                updatedCount++;
            } else {
                // 新建记录：先从其他年份查找相同项目的基础信息来填充
                basicData = new LPlanBasicData();
                basicData.setYear(year);
                
                // 项目和项目号是必填字段
                basicData.setProject(project.trim());
                basicData.setProjectNo(projectNo.trim());
                
                // 尝试从其他年份查找相同项目的基础信息
                LPlanBasicData referenceData = basicDataMapper.selectByProjectAndNo(project.trim(), projectNo.trim());
                if (referenceData != null) {
                    // 如果找到了，复制基础字段（归类项目、PM、MC、工厂、PIC）
                    basicData.setCategoryItem(referenceData.getCategoryItem());
                    basicData.setPm(referenceData.getPm());
                    basicData.setMc(referenceData.getMc());
                    basicData.setFactory(referenceData.getFactory());
                    basicData.setPic(referenceData.getPic());
                    log.info("变更数据：从其他年份（{}）复制项目基础信息，项目={}, 项目号={}", 
                            referenceData.getYear(), project, projectNo);
                } else {
                    // 如果找不到，基础字段保持为null（后续会初始化为空字符串）
                    log.warn("变更数据：未找到项目基础信息，项目={}, 项目号={}，将创建只有项目和项目号的记录", 
                            project, projectNo);
                }
                
                savedCount++;
            }

            // 只更新前端发送的基础字段（如果字段存在且不为null）
            // 变更数据功能：只发送项目、项目号和周期数据，不发送其他基础字段
            // 注意：对于新建记录，如果前端没有发送这些字段，会使用从其他年份复制的值
            if (data.containsKey("归类项目")) {
                basicData.setCategoryItem((String) data.get("归类项目"));
            }
            // 项目和项目号是必填字段，总是需要设置（新建时已设置，更新时也需要设置）
            basicData.setProject(project.trim());
            basicData.setProjectNo(projectNo.trim());
            if (data.containsKey("PM")) {
                basicData.setPm((String) data.get("PM"));
            }
            if (data.containsKey("MC")) {
                basicData.setMc((String) data.get("MC"));
            }
            if (data.containsKey("工厂")) {
                basicData.setFactory((String) data.get("工厂"));
            }
            if (data.containsKey("PIC")) {
                basicData.setPic((String) data.get("PIC"));
            }

            // 对于新建记录，确保基础字段不为null（如果为null则初始化为空字符串）
            if (existing == null) {
                if (basicData.getCategoryItem() == null) {
                    basicData.setCategoryItem("");
                }
                if (basicData.getPm() == null) {
                    basicData.setPm("");
                }
                if (basicData.getMc() == null) {
                    basicData.setMc("");
                }
                if (basicData.getFactory() == null) {
                    basicData.setFactory("");
                }
                if (basicData.getPic() == null) {
                    basicData.setPic("");
                }
            }

            // 设置周期数据（48个周期列），字段名与 saveBasicData 入参一致（yyyy/M/d 锚点键）

            // 初始化所有周期字段（48个周期列）
            String[] periodFields = LPlanWeekHeaderKeys.PERIOD_BACKEND_FIELDS;
            
            // 对于新建记录，先初始化所有周期字段为空字符串
            if (existing == null) {
                for (String field : periodFields) {
                    try {
                        java.lang.reflect.Field f = LPlanBasicData.class.getDeclaredField(field);
                        f.setAccessible(true);
                        f.set(basicData, "");
                    } catch (Exception e) {
                        log.warn("初始化周期字段失败: {}", field, e);
                    }
                }
            }
            
            // 设置前端发送的周期数据
            for (int i = 0; i < periodMappings.length; i += 2) {
                String frontendKey = periodMappings[i];
                String backendField = periodMappings[i + 1];
                Object value = data.get(frontendKey);
                if (value != null) {
                    try {
                        java.lang.reflect.Field field = LPlanBasicData.class.getDeclaredField(backendField);
                        field.setAccessible(true);
                        field.set(basicData, value.toString());
                    } catch (Exception e) {
                        log.warn("设置周期字段失败: {}", backendField, e);
                    }
                }
            }

            // 设置时间戳
            java.time.LocalDateTime now = java.time.LocalDateTime.now();
            if (existing == null) {
                basicData.setCreatedAt(now);
            }
            basicData.setUpdatedAt(now);

            // 保存或更新
            if (existing != null) {
                // 更新前先记录历史
                String oldDataJson = JSON.toJSONString(existing);
                basicDataMapper.updateById(basicData);
                // 更新后记录历史
                saveBasicDataHistory(basicData, "UPDATE", "system", oldDataJson);
            } else {
                basicDataMapper.insert(basicData);
                // 插入后记录历史（需要重新查询获取ID）
                LPlanBasicData insertedData = basicDataMapper.selectByProjectAndYear(
                    basicData.getProject(), basicData.getProjectNo(), basicData.getYear());
                if (insertedData != null) {
                    saveBasicDataHistory(insertedData, "INSERT", "system", null);
                }
            }
        }

        // 确保所有数据已经提交到数据库（刷新MyBatis会话）
        // 由于使用了@Transactional，方法返回时事务会自动提交
        // 但为了确保数据已经落库，这里显式刷新一下
        try {
            // 等待一小段时间，确保数据库事务已提交
            Thread.sleep(100);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.warn("等待事务提交时被中断", e);
        }

        Map<String, Object> result = new HashMap<>();
        result.put("savedCount", savedCount);
        result.put("updatedCount", updatedCount);
        result.put("totalCount", dataList.size());
        return result;
    }

    @Override
    public Map<String, Object> getBasicDataByProject(String project, String projectNo, Integer year) {
        if (project == null || project.trim().isEmpty() ||
                projectNo == null || projectNo.trim().isEmpty() ||
                year == null) {
            return null;
        }

        // 查询数据
        LPlanBasicData data = basicDataMapper.selectByProjectAndYear(project.trim(), projectNo.trim(), year);

        if (data == null) {
            return null;
        }

        // 转换为前端格式
        return convertToFrontendFormat(data);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveProjects(List<Map<String, Object>> dataList, Integer year) {
        if (dataList == null || dataList.isEmpty()) {
            throw new IllegalArgumentException("数据不能为空");
        }
        if (year == null) {
            throw new IllegalArgumentException("年份不能为空");
        }

        int savedCount = 0;
        int updatedCount = 0;

        // 获取导入序号，用于确保导入顺序
        java.time.LocalDateTime baseTime = java.time.LocalDateTime.now();
        int orderIndex = 0;

        for (Map<String, Object> data : dataList) {
            String project = (String) data.get("项目");
            String projectNo = (String) data.get("项目号");

            if (project == null || project.trim().isEmpty() ||
                    projectNo == null || projectNo.trim().isEmpty()) {
                continue; // 跳过无效数据
            }

            // 按照导入顺序，给每条数据设置精确的时间戳（精确到毫秒）
            // 每条数据的时间戳递增1毫秒，确保顺序
            java.time.LocalDateTime currentTime = baseTime.plusNanos(orderIndex * 1_000_000L); // 每条数据递增1毫秒
            orderIndex++;

            // 检查是否已存在
            LPlanBasicData existing = basicDataMapper.selectByProjectAndYear(
                    project.trim(), projectNo.trim(), year);

            if (existing != null) {
                // 更新：使用手写SQL只更新指定字段（归类项目、PM、MC、工厂、PIC），其他字段保持不变
                // 同时更新created_at为当前导入顺序的时间戳，确保导入顺序
                updatedCount++;

                // 提取要更新的字段值
                String categoryItem = (String) data.get("归类项目");
                String pm = (String) data.get("PM");
                String mc = (String) data.get("MC");
                String factory = (String) data.get("工厂");
                String pic = (String) data.get("PIC");

                // 更新前先记录历史
                String oldDataJson = JSON.toJSONString(existing);
                
                // 使用手写SQL只更新指定字段，同时更新created_at
                basicDataMapper.updateProjectBasicFieldsWithTime(
                        existing.getId(),
                        categoryItem,
                        pm,
                        mc,
                        factory,
                        pic,
                        currentTime);
                
                // 更新后重新查询并记录历史
                LPlanBasicData updatedData = basicDataMapper.selectByProjectAndYear(
                    project.trim(), projectNo.trim(), year);
                if (updatedData != null) {
                    saveBasicDataHistory(updatedData, "UPDATE", "system", oldDataJson);
                }
                // 更新分支结束，不需要后续的insert逻辑
            } else {
                // 新建
                LPlanBasicData basicData = new LPlanBasicData();
                basicData.setYear(year);
                
                // 设置必填字段：项目、项目号
                basicData.setProject(project.trim());
                basicData.setProjectNo(projectNo.trim());
                
                // 设置其他字段
                basicData.setCategoryItem((String) data.get("归类项目"));
                basicData.setPm((String) data.get("PM"));
                basicData.setMc((String) data.get("MC"));
                basicData.setFactory((String) data.get("工厂"));
                basicData.setPic((String) data.get("PIC"));
                
                savedCount++;

                // 初始化所有周期列为空字符串
                String[] periodFields = LPlanWeekHeaderKeys.PERIOD_BACKEND_FIELDS;
                for (String field : periodFields) {
                    try {
                        java.lang.reflect.Field f = LPlanBasicData.class.getDeclaredField(field);
                        f.setAccessible(true);
                        f.set(basicData, "");
                    } catch (Exception e) {
                        log.warn("初始化周期字段失败: {}", field, e);
                    }
                }

                // 设置时间戳（使用当前导入顺序的时间戳）
                basicData.setCreatedAt(currentTime);
                basicData.setUpdatedAt(currentTime);

                // 插入新数据
                basicDataMapper.insert(basicData);
                // 插入后记录历史（需要重新查询获取ID）
                LPlanBasicData insertedData = basicDataMapper.selectByProjectAndYear(
                    project.trim(), projectNo.trim(), year);
                if (insertedData != null) {
                    saveBasicDataHistory(insertedData, "INSERT", "system", null);
                }
            }
        }

        Map<String, Object> result = new HashMap<>();
        result.put("savedCount", savedCount);
        result.put("updatedCount", updatedCount);
        result.put("totalCount", dataList.size());
        return result;
    }

    @Override
    public Map<String, Object> getBasicData(Integer year, Integer pageNum, Integer pageSize) {
        // 查询总数
        long total = 0;
        if (year != null) {
            LambdaQueryWrapper<LPlanBasicData> countWrapper = new LambdaQueryWrapper<>();
            countWrapper.eq(LPlanBasicData::getYear, year);
            total = basicDataMapper.selectCount(countWrapper);
        } else {
            total = basicDataMapper.selectCount(null);
        }

        // 分页查询
        List<LPlanBasicData> dataList;
        if (pageNum != null && pageSize != null && pageNum > 0 && pageSize > 0) {
            // 使用分页
            int offset = (pageNum - 1) * pageSize;
            if (year != null) {
                LambdaQueryWrapper<LPlanBasicData> wrapper = new LambdaQueryWrapper<>();
                wrapper.eq(LPlanBasicData::getYear, year)
                        .orderByAsc(LPlanBasicData::getCreatedAt, LPlanBasicData::getId)
                        .last("OFFSET " + offset + " ROWS FETCH NEXT " + pageSize + " ROWS ONLY");
                dataList = basicDataMapper.selectList(wrapper);
            } else {
                LambdaQueryWrapper<LPlanBasicData> wrapper = new LambdaQueryWrapper<>();
                wrapper.orderByAsc(LPlanBasicData::getCreatedAt, LPlanBasicData::getId)
                        .last("OFFSET " + offset + " ROWS FETCH NEXT " + pageSize + " ROWS ONLY");
                dataList = basicDataMapper.selectList(wrapper);
            }
        } else {
            // 不分页，返回所有数据
            if (year != null) {
                LambdaQueryWrapper<LPlanBasicData> wrapper = new LambdaQueryWrapper<>();
                wrapper.eq(LPlanBasicData::getYear, year)
                        .orderByAsc(LPlanBasicData::getCreatedAt, LPlanBasicData::getId);
                dataList = basicDataMapper.selectList(wrapper);
            } else {
                LambdaQueryWrapper<LPlanBasicData> wrapper = new LambdaQueryWrapper<>();
                wrapper.orderByAsc(LPlanBasicData::getCreatedAt, LPlanBasicData::getId);
                dataList = basicDataMapper.selectList(wrapper);
            }
        }

        // 转换为前端需要的格式
        List<Map<String, Object>> result = new ArrayList<>();
        for (LPlanBasicData data : dataList) {
            Map<String, Object> map = convertToFrontendFormat(data);
            result.add(map);
        }

        // 返回分页结果
        Map<String, Object> pageResult = new HashMap<>();
        pageResult.put("data", result);
        pageResult.put("total", total);
        return pageResult;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> deleteProjectsByProject(List<Map<String, Object>> projects) {
        if (projects == null || projects.isEmpty()) {
            throw new IllegalArgumentException("项目列表不能为空");
        }

        int deletedCount = 0;

        for (Map<String, Object> project : projects) {
            String projectName = (String) project.get("项目");
            String projectNo = (String) project.get("项目号");
            Integer year = (Integer) project.get("year");

            if (projectName == null || projectNo == null) {
                continue;
            }

            if (year != null) {
                // 删除指定年份的数据（删除操作不记录历史）
                LPlanBasicData existing = basicDataMapper.selectByProjectAndYear(
                        projectName.trim(), projectNo.trim(), year);
                if (existing != null) {
                    // 直接物理删除
                    basicDataMapper.deleteById(existing.getId());
                    deletedCount++;
                }
            } else {
                // 删除所有年份的数据（删除操作不记录历史）
                LambdaQueryWrapper<LPlanBasicData> wrapper = new LambdaQueryWrapper<>();
                wrapper.eq(LPlanBasicData::getProject, projectName.trim())
                        .eq(LPlanBasicData::getProjectNo, projectNo.trim());
                // 直接物理删除
                int count = basicDataMapper.delete(wrapper);
                deletedCount += count;
            }
        }

        Map<String, Object> result = new HashMap<>();
        result.put("deletedCount", deletedCount);
        result.put("totalCount", projects.size());
        return result;
    }

    @Override
    public List<Map<String, Object>> listCellNotes(Map<String, Object> params) {
        Integer year = toInteger(params.get("year"));
        if (year == null) return Collections.emptyList();
        List<LPlanCellNote> list = lPlanCellNoteMapper.selectByCellKey(
                year,
                str(params.get("tableTab")),
                str(params.get("PC")),
                str(params.get("产品组")),
                str(params.get("PM")),
                str(params.get("项目名称")),
                str(params.get("项目代码")),
                str(params.get("厂区")),
                str(params.get("线别")),
                str(params.get("制程")),
                str(params.get("制程周期")),
                str(params.get("Item")),
                str(params.get("columnKey"))
        );
        List<Map<String, Object>> out = new ArrayList<>();
        for (LPlanCellNote e : list) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", e.getId());
            m.put("noteContent", e.getNoteContent());
            m.put("createdAt", e.getCreatedAt());
            out.add(m);
        }
        return out;
    }

    @Override
    public List<Map<String, Object>> listCellNoteKeys(Integer startYear, Integer endYear, String tableTab) {
        if (startYear == null || endYear == null) return Collections.emptyList();
        int sy = Math.min(startYear, endYear);
        int ey = Math.max(startYear, endYear);
        return lPlanCellNoteMapper.selectCellNoteKeysByYearRange(sy, ey, str(tableTab));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> addCellNote(Map<String, Object> payload) {
        Integer year = toInteger(payload.get("year"));
        String tableTab = str(payload.get("tableTab"));
        String content = str(payload.get("noteContent"));
        if (year == null) throw new IllegalArgumentException("年份不能为空");
        if (!StringUtils.hasText(tableTab)) throw new IllegalArgumentException("tableTab 不能为空");
        if (!StringUtils.hasText(content)) throw new IllegalArgumentException("备注内容不能为空");

        LPlanCellNote e = new LPlanCellNote();
        e.setYear(year);
        e.setTableTab(tableTab);
        e.setPc(str(payload.get("PC")));
        e.setProductGroup(str(payload.get("产品组")));
        e.setPm(str(payload.get("PM")));
        e.setProjectName(str(payload.get("项目名称")));
        e.setProjectCode(str(payload.get("项目代码")));
        e.setSite(str(payload.get("厂区")));
        e.setLineType(str(payload.get("线别")));
        e.setProcess(str(payload.get("制程")));
        e.setProcessCycle(str(payload.get("制程周期")));
        e.setItem(str(payload.get("Item")));
        e.setColumnKey(str(payload.get("columnKey")));
        e.setNoteContent(content);
        e.setCreatedAt(java.time.LocalDateTime.now());
        lPlanCellNoteMapper.insert(e);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", e.getId());
        out.put("createdAt", e.getCreatedAt());
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean deleteCellNote(Long id) {
        if (id == null) return false;
        return lPlanCellNoteMapper.deleteById(id) > 0;
    }

    private Integer toInteger(Object v) {
        if (v == null) return null;
        if (v instanceof Integer) return (Integer) v;
        if (v instanceof Number) return ((Number) v).intValue();
        String s = String.valueOf(v).trim();
        if (s.isEmpty()) return null;
        try {
            return Integer.parseInt(s);
        } catch (Exception ignored) {
            return null;
        }
    }

    private String str(Object v) {
        return v == null ? null : String.valueOf(v);
    }

    /**
     * 将数据库实体转换为前端格式
     */
    private Map<String, Object> convertToFrontendFormat(LPlanBasicData data) {
        Map<String, Object> map = new HashMap<>();

        // 基础字段
        map.put("归类项目", data.getCategoryItem());
        map.put("项目", data.getProject());
        map.put("项目号", data.getProjectNo());
        map.put("PM", data.getPm());
        map.put("MC", data.getMc());
        map.put("工厂", data.getFactory());
        map.put("PIC", data.getPic());
        map.put("year", data.getYear());

        // 周期字段映射（前端键：yyyy/M/d 周锚点）
        int y = LPlanWeekHeaderKeys.resolveYear(data.getYear());
        String[] periodMappings = LPlanWeekHeaderKeys.periodMappingFlat(y);

        for (int i = 0; i < periodMappings.length; i += 2) {
            String frontendKey = periodMappings[i];
            String backendField = periodMappings[i + 1];
            try {
                java.lang.reflect.Field field = LPlanBasicData.class.getDeclaredField(backendField);
                field.setAccessible(true);
                Object value = field.get(data);
                map.put(frontendKey, value != null ? value.toString() : "");
            } catch (Exception e) {
                log.warn("读取周期字段失败: {}", backendField, e);
                map.put(frontendKey, "");
            }
        }

        return map;
    }
}
