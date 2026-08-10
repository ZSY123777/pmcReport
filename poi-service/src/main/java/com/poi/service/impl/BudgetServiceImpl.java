package com.poi.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.poi.entity.BudgetImportMaster;
import com.poi.entity.BudgetYear;
import com.poi.entity.BudgetDetail;
import com.poi.mapper.BudgetImportMasterMapper;
import com.poi.mapper.BudgetYearMapper;
import com.poi.mapper.BudgetDetailMapper;
import com.alibaba.fastjson.JSON;
import com.poi.service.BudgetService;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 预算服务实现类
 */
@Slf4j
@Service
public class BudgetServiceImpl implements BudgetService {
    
    @Value("${md.output.directory:./mdlog}")
    private String mdOutputDirectory;
    
    @Value("${md.output.auto-create-dir:true}")
    private boolean autoCreateDir;
    
    // 使用DataFormatter来保持原始格式
    private final DataFormatter dataFormatter = new DataFormatter();

    @Autowired
    private BudgetImportMasterMapper budgetImportMasterMapper;

    @Autowired
    private BudgetYearMapper budgetYearMapper;

    @Autowired
    private BudgetDetailMapper budgetDetailMapper;
    
    // 存储详情表表头信息和Sheet，供后续使用
    private DetailTableHeaderInfo savedHeaderInfo = null;
    private Sheet savedSheet = null;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String importBudgetFromExcel(MultipartFile file, Integer year, String remarks, Integer fileId) throws Exception {
        log.info("========================================");
        log.info("开始导入预算数据");
        log.info("文件名: {}", file.getOriginalFilename());
        log.info("年份: {}", year);
        log.info("备注: {}", remarks);
        log.info("========================================");

        try {
            // 1. 生成版本号
            log.info("[步骤1] 开始生成版本号...");
            String version = generateVersion(year);
            log.info("[步骤1] ✅ 生成版本号成功: {}", version);

            // 2. 解析Excel文件
            log.info("[步骤2] 开始解析Excel文件...");
            InputStream inputStream = file.getInputStream();
            Workbook workbook = WorkbookFactory.create(inputStream);
            Sheet sheet = workbook.getSheetAt(0); // 读取第一个工作表
            log.info("[步骤2] ✅ Excel文件解析成功，工作表名称: {}", sheet.getSheetName());
            
            // 2.1 生成HTML文件（用于调试查看读取到的内容）
            try {
                generateHtmlFromSheet(sheet, file.getOriginalFilename());
                log.info("[步骤2.1] ✅ HTML文件已生成，可在mdlog目录查看");
            } catch (Exception e) {
                log.warn("[步骤2.1] ⚠️ 生成HTML文件失败: {}", e.getMessage());
                // 不影响主流程，继续执行
            }

            // 3. 先提取物耗数据（只查找位置和USD值，不计算RMB）
            log.info("[步骤3] 开始提取物耗数据...");
            List<BudgetYear> materialDataWithoutRmb = extractMaterialDataWithoutRmb(sheet, year, version);
            log.info("[步骤3] ✅ 找到物耗数据 {} 条（待计算RMB）", materialDataWithoutRmb.size());

            // 4. 提取汇率（先打印行1和行2的列1-6的值用于调试）
            log.info("[步骤4] 开始提取汇率...");
            printRowCellsForDebug(sheet, 0, 1, 6); // 行1（索引0），列1-6（B-G列）
            printRowCellsForDebug(sheet, 1, 1, 6); // 行2（索引1），列1-6（B-G列）
            BigDecimal exchangeRate = extractExchangeRate(sheet);
            if (exchangeRate == null) {
                log.error("[步骤4] ❌ 未找到汇率信息");
                throw new RuntimeException("未找到汇率信息，请检查Excel文件中是否包含'汇率'或'Exchange Rate'");
            }
            log.info("[步骤4] ✅ 提取到汇率: {}", exchangeRate);

            // 5. 用汇率计算物耗的RMB值
            log.info("[步骤5] 开始计算物耗RMB值...");
            List<BudgetYear> materialData = calculateMaterialRmb(materialDataWithoutRmb, exchangeRate);
            log.info("[步骤5] ✅ 物耗数据计算完成，共 {} 条", materialData.size());

            // 6. 提取预算数据
            log.info("[步骤6] 开始提取预算数据...");
            List<BudgetYear> budgetYearList = new ArrayList<>();
            budgetYearList.addAll(materialData);

            // 4.2 提取Fixture数据
            log.info("[步骤4.2] 开始提取Fixture数据...");
            List<BudgetYear> fixtureData = extractFixtureData(sheet, year, version, exchangeRate);
            budgetYearList.addAll(fixtureData);
            log.info("[步骤6.1] ✅ 提取到Fixture数据 {} 条", fixtureData.size());
            
            // 6.2 提取Categary和Molding数据
            log.info("[步骤6.2] 开始提取Categary和Molding数据...");
            List<BudgetYear> categaryData = extractCategaryAndMolding(sheet, year, version, exchangeRate);
            budgetYearList.addAll(categaryData);
            log.info("[步骤6.2] ✅ 提取到Categary数据 {} 条", categaryData.size());

            log.info("[步骤6] ✅ 数据提取完成，共 {} 条记录", budgetYearList.size());

            // 5. 保存到数据库（先保存主表，再保存详情表，最后汇总）
            log.info("[步骤5] 开始保存到数据库...");
            
            // 5.1 保存主表记录
            log.info("[步骤5.1] 保存主表记录...");
            BudgetImportMaster master = new BudgetImportMaster();
            master.setYear(year);
            master.setVersion(version);
            master.setRemarks(remarks);
            master.setFileId(fileId); // 保存文件ID
            master.setCreatedAt(LocalDateTime.now());
            
            log.debug("主表数据: year={}, version={}, remarks={}, fileId={}, createdAt={}", 
                master.getYear(), master.getVersion(), master.getRemarks(), master.getFileId(), master.getCreatedAt());
            
            int insertResult = budgetImportMasterMapper.insert(master);
            log.info("[步骤5.1] ✅ 主表记录保存成功，影响行数: {}, import_id: {}, file_id: {}", 
                insertResult, master.getImportId(), master.getFileId());

            // 5.2 批量保存年度预算数据
            log.info("[步骤5.2] 批量保存年度预算数据...");
            int savedCount = 0;
            for (BudgetYear budgetYear : budgetYearList) {
                budgetYear.setCreatedAt(LocalDateTime.now());
                budgetYear.setStatus("已导入");
                
                log.debug("保存预算数据: year={}, mainCategory={}, subCategory={}, usd={}, rmb={}, rate={}, version={}", 
                    budgetYear.getYear(), budgetYear.getMainCategory(), budgetYear.getSubCategory(),
                    budgetYear.getSubTotalUsd(), budgetYear.getSubTotalRmb(), 
                    budgetYear.getExchangeRate(), budgetYear.getVersion());
                
                budgetYearMapper.insert(budgetYear);
                savedCount++;
            }
            log.info("[步骤5.2] ✅ 年度预算数据保存成功，共 {} 条", savedCount);
            
            // 5.3 保存详情表数据（如果存在）
            // 注意：必须在关闭workbook之前保存详情数据
            log.info("[步骤5.3] 检查详情表数据...");
            log.info("  savedHeaderInfo: {}", savedHeaderInfo != null ? "已设置" : "null");
            log.info("  savedSheet: {}", savedSheet != null ? "已设置" : "null");
            
            if (savedHeaderInfo != null && savedSheet != null) {
                log.info("[步骤5.3] ✅ 开始保存详情表数据...");
                log.info("  表头行索引: {}, 年份: {}, 版本: {}, importId: {}", 
                    savedHeaderInfo.getHeaderRow(), year, version, master.getImportId());
                readDetailTableData(savedSheet, savedHeaderInfo, year, version, master.getImportId());
                
                // 5.4 按Belong to分组汇总，保存到budget_year表
                log.info("[步骤5.4] 按Belong to分组汇总详情数据...");
                aggregateDetailDataByBelongTo(year, version, exchangeRate);
                log.info("[步骤5.4] ✅ 按Belong to分组汇总完成");
                
                // 清理临时变量
                savedHeaderInfo = null;
                savedSheet = null;
            } else {
                log.error("[步骤5.3] ❌ 未找到详情表表头或Sheet，跳过详情数据保存");
                log.error("  savedHeaderInfo is null: {}", savedHeaderInfo == null);
                log.error("  savedSheet is null: {}", savedSheet == null);
            }
            
            // 5.4.1 搜索"辅耗材"并添加主数据（在group by belong to之后执行）
            log.info("[步骤5.4.1] 搜索辅耗材并添加主数据...");
            addAuxiliaryMaterialData(sheet, year, version, exchangeRate);
            log.info("[步骤5.4.1] ✅ 辅耗材数据处理完成");
            
            // 5.5 关闭workbook和inputStream（必须在保存详情数据之后）
            log.info("[步骤5.5] 关闭Excel文件...");
            workbook.close();
            inputStream.close();
            log.info("[步骤5.5] ✅ Excel文件已关闭");

            log.info("========================================");
            log.info("导入完成！版本: {}, 共导入 {} 条数据", version, budgetYearList.size());
            log.info("========================================");
            
            return String.format("导入成功！版本: %s, 共导入 %d 条数据", version, budgetYearList.size());
            
        } catch (Exception e) {
            log.error("❌ 导入预算数据失败", e);
            log.error("错误类型: {}", e.getClass().getName());
            log.error("错误信息: {}", e.getMessage());
            if (e.getCause() != null) {
                log.error("根本原因: {}", e.getCause().getMessage());
            }
            throw e;
        }
    }

    @Override
    public List<BudgetImportMaster> getAllImports() {
        return budgetImportMasterMapper.selectList(new QueryWrapper<BudgetImportMaster>().orderByDesc("import_id"));
    }
    
    @Override
    public List<BudgetImportMaster> getYearVersionList() {
        // 查询所有导入记录，按年份降序、导入ID降序排序
        // 这样同一个年份的不同版本会按导入时间倒序排列
        QueryWrapper<BudgetImportMaster> wrapper = new QueryWrapper<>();
        wrapper.orderByDesc("year", "import_id");
        List<BudgetImportMaster> imports = budgetImportMasterMapper.selectList(wrapper);
        return imports != null ? imports : new ArrayList<>();
    }

    @Override
    public List<BudgetYear> getBudgetByYear(Integer year) {
        QueryWrapper<BudgetYear> wrapper = new QueryWrapper<>();
        wrapper.eq("year", year);
        wrapper.orderByDesc("created_at");
        return budgetYearMapper.selectList(wrapper);
    }

    @Override
    public List<BudgetDetail> getBudgetDetails(Integer year, String version) {
        QueryWrapper<BudgetDetail> wrapper = new QueryWrapper<>();
        if (year != null) {
            wrapper.eq("year", year);
        }
        
        // 如果指定了版本，先按版本查询
        if (version != null && !version.trim().isEmpty()) {
            wrapper.eq("version", version);
            wrapper.orderByDesc("created_at");
            List<BudgetDetail> result = budgetDetailMapper.selectList(wrapper);
            
            // 如果按版本查到了数据，直接返回
            if (result != null && !result.isEmpty()) {
                return result;
            }
            
            // 如果按版本查不到数据，忽略版本条件，查询该年份的最新数据
            wrapper = new QueryWrapper<>();
            if (year != null) {
                wrapper.eq("year", year);
            }
            wrapper.orderByDesc("created_at");
            result = budgetDetailMapper.selectList(wrapper);
            return result != null ? result : new java.util.ArrayList<>();
        }
        
        // 如果没有指定版本，直接按年份查询最新数据
        wrapper.orderByDesc("created_at");
        List<BudgetDetail> result = budgetDetailMapper.selectList(wrapper);
        return result != null ? result : new java.util.ArrayList<>();
    }

    @Override
    public List<BudgetDetail> getBudgetDetailsByYearRange(Integer startYear, Integer endYear, String version) {
        QueryWrapper<BudgetDetail> wrapper = new QueryWrapper<>();
        if (startYear != null && endYear != null) {
            wrapper.between("year", startYear, endYear);
        } else if (startYear != null) {
            wrapper.ge("year", startYear);
        } else if (endYear != null) {
            wrapper.le("year", endYear);
        }
        
        // 如果指定了版本，先按版本查询
        if (version != null && !version.trim().isEmpty()) {
            wrapper.eq("version", version);
            wrapper.orderByDesc("created_at");
            List<BudgetDetail> result = budgetDetailMapper.selectList(wrapper);
            
            // 如果按版本查到了数据，直接返回
            if (result != null && !result.isEmpty()) {
                return result;
            }
            
            // 如果按版本查不到数据，忽略版本条件，查询年度范围内的最新数据
            wrapper = new QueryWrapper<>();
            if (startYear != null && endYear != null) {
                wrapper.between("year", startYear, endYear);
            } else if (startYear != null) {
                wrapper.ge("year", startYear);
            } else if (endYear != null) {
                wrapper.le("year", endYear);
            }
            wrapper.orderByDesc("created_at");
            result = budgetDetailMapper.selectList(wrapper);
            return result != null ? result : new java.util.ArrayList<>();
        }
        
        // 如果没有指定版本，直接按年度范围查询最新数据
        wrapper.orderByDesc("created_at");
        List<BudgetDetail> result = budgetDetailMapper.selectList(wrapper);
        return result != null ? result : new java.util.ArrayList<>();
    }

    @Override
    public List<BudgetYear> getBudgetByYearRange(Integer startYear, Integer endYear, String version) {
        // 使用自定义查询，对于相同的year、main_category、sub_category，只返回最新的一条记录
        // 如果指定了version，则按version过滤；否则查询所有版本的数据
        List<BudgetYear> result;
        
        if (version != null && !version.trim().isEmpty()) {
            // 指定了version，使用带version的查询
            result = budgetYearMapper.selectLatestByYearRangeAndVersion(startYear, endYear, version);
            log.debug("按年份范围和版本查询: startYear={}, endYear={}, version={}, 结果数量={}", 
                startYear, endYear, version, result != null ? result.size() : 0);
        } else {
            // 未指定version，查询所有版本的数据
            result = budgetYearMapper.selectLatestByYearRange(startYear, endYear);
            log.debug("按年份范围查询（所有版本）: startYear={}, endYear={}, 结果数量={}", 
                startYear, endYear, result != null ? result.size() : 0);
        }
        
        // 保持原始精度，不进行任何舍入操作
        // BigDecimal 原封不动传给前端，前端展示时才进行四舍五入取整
        // 这样确保计算精度不丢失
        
        return result;
    }

    /**
     * 生成版本号
     * 规则：查询指定年份的最大版本号+1，如果没有则返回v1
     */
    private String generateVersion(Integer year) {
        // 导入时调用，保留日志但降低级别
        try {
            String maxVersion = budgetImportMasterMapper.getMaxVersionByYear(year);
            
            if (maxVersion == null || maxVersion.isEmpty()) {
                return "v1";
            }

            // 解析版本号，如 v3 -> 3
            int versionNumber = Integer.parseInt(maxVersion.substring(1));
            String newVersion = "v" + (versionNumber + 1);
            return newVersion;
        } catch (Exception e) {
            log.warn("生成版本号异常，返回v1", e);
            return "v1";
        }
    }

    /**
     * 提取汇率
     * 查找包含"汇率"的单元格，取其右侧单元格的数值
     */
    private BigDecimal extractExchangeRate(Sheet sheet) {
        log.info("开始扫描汇率...");
        System.out.println("========== [汇率调试] 开始扫描汇率 ==========");
        
        
        Row row2 = sheet.getRow(1); // A2: 行索引1（第2行）
        Row row3 = sheet.getRow(2); // A3: 行索引2（第3行）
        
        if (row2 != null) {

            Cell cellA2 = row2.getCell(0); // A列索引0
            if (cellA2 != null) {
                // 使用DataFormatter获取显示值（formatted value）
                String valueA2 = dataFormatter.formatCellValue(cellA2);

                // 检查B2单元格（右侧）
                Cell cellB2 = row2.getCell(1);
                if (cellB2 != null) {
                    String valueB2 = dataFormatter.formatCellValue(cellB2);
                    log.info("B2单元格 (行索引1, 列索引1):");
                    log.info("  类型: {}", cellB2.getCellType());
                    log.info("  显示值: '{}'", valueB2);
                } else {
                    log.info("B2单元格为空");
                }
            } else {
                log.info("A2单元格为空");
            }
        } else {
            System.out.println("[汇率调试] 第2行（索引1）不存在");
            log.info("第2行（索引1）不存在");
        }
        
        if (row3 != null) {
            System.out.println("[汇率调试] 第3行（索引2）存在");
            Cell cellA3 = row3.getCell(0); // A列索引0
            if (cellA3 != null) {
                // 对比原始值和显示值
                String rawValue = null;
                String displayValue = null;
                
                // 获取原始值
                try {
                    if (cellA3.getCellType() == CellType.STRING) {
                        rawValue = cellA3.getStringCellValue();
                    } else if (cellA3.getCellType() == CellType.FORMULA) {
                        rawValue = "=" + cellA3.getCellFormula();
                    }
                } catch (Exception e) {
                    rawValue = "无法获取原始值: " + e.getMessage();
                }
                
                // 使用DataFormatter获取显示值（formatted value）
                displayValue = dataFormatter.formatCellValue(cellA3);
                
                System.out.println("[汇率调试] A3单元格 (行索引2, 列索引0):");
                System.out.println("  类型: " + cellA3.getCellType());
                System.out.println("  原始值: '" + rawValue + "'");
                System.out.println("  显示值(DataFormatter): '" + displayValue + "'");
                System.out.println("  去除空格后: '" + (displayValue != null ? displayValue.trim() : "null") + "'");
                System.out.println("  是否包含'汇率': " + (displayValue != null && displayValue.trim().contains("汇率")));
                System.out.println("  是否包含'Exchange Rate': " + (displayValue != null && displayValue.trim().contains("Exchange Rate")));
                
                // 检查单元格格式
                try {
                    CellStyle style = cellA3.getCellStyle();
                    System.out.println("  单元格格式索引: " + style.getDataFormatString());
                } catch (Exception e) {
                    System.out.println("  无法获取格式: " + e.getMessage());
                }
                
                log.info("A3单元格 (行索引2, 列索引0):");
                log.info("  类型: {}", cellA3.getCellType());
                log.info("  原始值: '{}'", rawValue);
                log.info("  显示值(DataFormatter): '{}'", displayValue);
                log.info("  去除空格后: '{}'", displayValue != null ? displayValue.trim() : "null");
                log.info("  是否包含'汇率': {}", displayValue != null && displayValue.trim().contains("汇率"));
                log.info("  是否包含'Exchange Rate': {}", displayValue != null && displayValue.trim().contains("Exchange Rate"));
                
                // 如果A3包含"汇率"或"Exchange Rate"，检查B3并直接返回
                // 同时匹配中文和英文，因为DataFormatter可能返回原始值
                boolean containsExchangeRate = (displayValue != null && 
                    (displayValue.trim().contains("汇率") || displayValue.trim().contains("Exchange Rate")));
                
                if (containsExchangeRate) {
                    System.out.println("[汇率调试] A3包含'汇率'或'Exchange Rate'，开始提取B3的值");
                    log.info("A3包含'汇率'或'Exchange Rate'，开始提取B3的值");
                    
                    // 检查B3单元格（右侧）
                    Cell cellB3 = row3.getCell(1);
                    if (cellB3 != null) {
                        String valueB3 = dataFormatter.formatCellValue(cellB3);
                        System.out.println("[汇率调试] B3单元格存在，类型: " + cellB3.getCellType() + ", 值: '" + valueB3 + "'");
                        log.info("B3单元格 (行索引2, 列索引1):");
                        log.info("  类型: {}", cellB3.getCellType());
                        log.info("  值: '{}'", valueB3);
                        
                        // 尝试解析B3的值并直接返回
                        BigDecimal rate = null;
                        
                        if (cellB3.getCellType() == CellType.NUMERIC) {
                            rate = BigDecimal.valueOf(cellB3.getNumericCellValue())
                                    .setScale(4, RoundingMode.HALF_UP);
                            System.out.println("[汇率调试] ✅ 从A3/B3提取到汇率值: " + rate);
                            log.info("✅ 从A3/B3提取到汇率值: {} (从NUMERIC类型)", rate);
                            return rate;
                        } else if (cellB3.getCellType() == CellType.FORMULA) {
                            try {
                                FormulaEvaluator evaluator = sheet.getWorkbook().getCreationHelper().createFormulaEvaluator();
                                CellValue evaluated = evaluator.evaluate(cellB3);
                                if (evaluated.getCellType() == CellType.NUMERIC) {
                                    rate = BigDecimal.valueOf(evaluated.getNumberValue())
                                            .setScale(4, RoundingMode.HALF_UP);
                                    System.out.println("[汇率调试] ✅ 从A3/B3提取到汇率值: " + rate + " (从FORMULA)");
                                    log.info("✅ 从A3/B3提取到汇率值: {} (从FORMULA计算后的NUMERIC类型)", rate);
                                    return rate;
                                } else {
                                    System.out.println("[汇率调试] B3 FORMULA计算结果不是数值类型: " + evaluated.getCellType());
                                    log.warn("B3 FORMULA计算结果不是数值类型: {}", evaluated.getCellType());
                                }
                            } catch (Exception e) {
                                System.out.println("[汇率调试] B3 公式求值失败: " + e.getMessage());
                                log.warn("B3 公式求值失败: {}", e.getMessage());
                            }
                        } else if (cellB3.getCellType() == CellType.STRING) {
                            try {
                                String strValue = valueB3 != null ? valueB3.trim() : "";
                                rate = new BigDecimal(strValue).setScale(4, RoundingMode.HALF_UP);
                                System.out.println("[汇率调试] ✅ 从A3/B3提取到汇率值: " + rate + " (从STRING解析)");
                                log.info("✅ 从A3/B3提取到汇率值: {} (从STRING类型解析)", rate);
                                return rate;
                            } catch (Exception e) {
                                System.out.println("[汇率调试] B3 字符串无法解析为数值: '" + valueB3 + "', 错误: " + e.getMessage());
                                log.warn("B3 字符串无法解析为数值: '{}', 错误: {}", valueB3, e.getMessage());
                            }
                        } else {
                            // 尝试用getCellValueAsString获取值，然后解析
                            if (valueB3 != null && !valueB3.trim().isEmpty()) {
                                try {
                                    rate = new BigDecimal(valueB3.trim()).setScale(4, RoundingMode.HALF_UP);
                                    System.out.println("[汇率调试] ✅ 从A3/B3提取到汇率值: " + rate + " (从其他类型解析)");
                                    log.info("✅ 从A3/B3提取到汇率值: {} (从其他类型解析)", rate);
                                    return rate;
                                } catch (Exception e) {
                                    System.out.println("[汇率调试] B3 无法解析值: '" + valueB3 + "', 错误: " + e.getMessage());
                                    log.warn("B3 无法解析值: '{}', 错误: {}", valueB3, e.getMessage());
                                }
                            }
                        }
                    } else {
                        System.out.println("[汇率调试] B3单元格为空");
                        log.info("B3单元格为空");
                    }
                } else {
                    // A3不包含"汇率"，只打印信息
                    Cell cellB3 = row3.getCell(1);
                    if (cellB3 != null) {
                        String valueB3 = dataFormatter.formatCellValue(cellB3);
                        log.info("B3单元格 (行索引2, 列索引1):");
                        log.info("  类型: {}", cellB3.getCellType());
                        log.info("  显示值: '{}'", valueB3);
                    } else {
                        log.info("B3单元格为空");
                    }
                }
            } else {
                log.info("A3单元格为空");
            }
        } else {
            System.out.println("[汇率调试] 第3行（索引2）不存在");
            log.info("第3行（索引2）不存在");
        }
        System.out.println("==========================================");
        log.info("==========================================");
        
        int rowCount = 0;
        int scannedCellCount = 0;
        int foundExchangeRateCount = 0;
        String foundLocation = null;
        BigDecimal foundRate = null;
        
        // 从第0行开始扫描（没有标题行）
        for (Row row : sheet) {
            if (row == null) continue;
            rowCount++;

            for (Cell cell : row) {
                if (cell == null) continue;
                scannedCellCount++;

                // 使用DataFormatter获取显示值（formatted value），这才是Excel中实际看到的内容
                String cellValue = dataFormatter.formatCellValue(cell);
                // 去除空格后再匹配
                if (cellValue != null) {
                    String trimmedValue = cellValue.trim();
                    // 同时匹配中文"汇率"和英文"Exchange Rate"（因为DataFormatter可能返回原始值）
                    boolean containsExchangeRate = trimmedValue.contains("汇率") || trimmedValue.contains("Exchange Rate");
                    
                    if (containsExchangeRate) {
                        foundExchangeRateCount++;
                        if (foundLocation == null) {
                            foundLocation = String.format("行%d列%s", row.getRowNum() + 1, getColumnName(cell.getColumnIndex()));
                        }
                        
                        // 找到"汇率"，取右侧单元格的值
                        int nextColIndex = cell.getColumnIndex() + 1;
                        Cell nextCell = row.getCell(nextColIndex);
                        
                        if (nextCell != null && foundRate == null) {
                            CellType nextCellType = nextCell.getCellType();
                            
                            // 处理数值类型（包括公式计算后的数值）
                            BigDecimal rate = null;
                            
                            if (nextCellType == CellType.NUMERIC) {
                                rate = BigDecimal.valueOf(nextCell.getNumericCellValue())
                                        .setScale(4, RoundingMode.HALF_UP);
                                foundRate = rate;
                                return rate;
                            } else if (nextCellType == CellType.FORMULA) {
                                // 如果是公式，获取计算后的值
                                try {
                                    FormulaEvaluator evaluator = sheet.getWorkbook().getCreationHelper().createFormulaEvaluator();
                                    CellValue evaluatedCellValue = evaluator.evaluate(nextCell);
                                    if (evaluatedCellValue.getCellType() == CellType.NUMERIC) {
                                        rate = BigDecimal.valueOf(evaluatedCellValue.getNumberValue())
                                                .setScale(4, RoundingMode.HALF_UP);
                                        foundRate = rate;
                                        return rate;
                                    }
                                } catch (Exception e) {
                                    // 静默处理
                                }
                            } else if (nextCellType == CellType.STRING) {
                                // 尝试从字符串中解析数值
                                try {
                                    String strValue = nextCell.getStringCellValue().trim();
                                    rate = new BigDecimal(strValue).setScale(4, RoundingMode.HALF_UP);
                                    foundRate = rate;
                                    return rate;
                                } catch (Exception e) {
                                    // 静默处理
                                }
                            } else {
                                // 尝试用getCellValueAsString获取值，然后解析
                                String nextCellValue = getCellValueAsString(nextCell);
                                if (nextCellValue != null && !nextCellValue.trim().isEmpty()) {
                                    try {
                                        rate = new BigDecimal(nextCellValue.trim()).setScale(4, RoundingMode.HALF_UP);
                                        foundRate = rate;
                                        return rate;
                                    } catch (Exception e) {
                                        // 静默处理
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        
        if (foundExchangeRateCount > 0 && foundRate == null) {
            log.warn("扫描了{}行，{}个单元格，找到{}个汇率关键字（位置：{}），但无法提取有效汇率值", 
                rowCount, scannedCellCount, foundExchangeRateCount, foundLocation);
        } else {
            log.warn("扫描了{}行，{}个单元格，未找到汇率", rowCount, scannedCellCount);
        }
        return null;
    }
    
    /**
     * 打印指定行的指定列范围的值（用于调试）
     */
    private void printRowCellsForDebug(Sheet sheet, int rowIndex, int startCol, int endCol) {
        Row row = sheet.getRow(rowIndex);
        if (row == null) {
            log.info("行{}（索引{}）不存在", rowIndex + 1, rowIndex);
            return;
        }
        
        log.info("========== 行{}（索引{}）的列{}-{}的值 ==========", rowIndex + 1, rowIndex, startCol, endCol);
        DataFormatter dataFormatter = new DataFormatter();
        
        for (int colIndex = startCol - 1; colIndex < endCol; colIndex++) {
            Cell cell = row.getCell(colIndex);
            String columnName = getColumnName(colIndex);
            
            if (cell == null) {
                log.info("  列{}（{}）: [空]", columnName, colIndex);
            } else {
                String cellValue = dataFormatter.formatCellValue(cell);
                String rawValue = getCellValueAsString(cell);
                log.info("  列{}（{}）: 类型={}, 显示值='{}', 原始值='{}'", 
                    columnName, colIndex, cell.getCellType(), cellValue, rawValue);
            }
        }
        log.info("==========================================");
    }
    
    /**
     * 获取列名（如A, B, C, AA等）
     */
    private String getColumnName(int columnIndex) {
        StringBuilder columnName = new StringBuilder();
        while (columnIndex >= 0) {
            columnName.insert(0, (char)('A' + (columnIndex % 26)));
            columnIndex = columnIndex / 26 - 1;
        }
        return columnName.toString();
    }

    /**
     * 先提取物耗数据（只查找位置和USD值，不计算RMB）
     * 查找包含"物耗"的单元格，取右侧单元格的值作为sub_total_usd
     */
    private List<BudgetYear> extractMaterialDataWithoutRmb(Sheet sheet, Integer year, String version) {
        List<BudgetYear> result = new ArrayList<>();
        int scanCount = 0;
        int foundCount = 0;
        int nonNumericCount = 0;
        int emptyNextCellCount = 0;

        // 从第0行开始扫描（没有标题行）
        for (Row row : sheet) {
            if (row == null) continue;
            scanCount++;

            for (Cell cell : row) {
                if (cell == null) continue;

                String cellValue = getCellValueAsString(cell);
                if (cellValue != null && cellValue.contains("物耗")) {
                    foundCount++;
                    
                    // 找到"物耗"，取右侧单元格的值
                    int nextColIndex = cell.getColumnIndex() + 1;
                    Cell nextCell = row.getCell(nextColIndex);
                    
                    if (nextCell != null) {
                        BigDecimal usdValue = null;
                        
                        // 处理数值类型
                        if (nextCell.getCellType() == CellType.NUMERIC) {
                            usdValue = BigDecimal.valueOf(nextCell.getNumericCellValue())
                                    .setScale(2, RoundingMode.HALF_UP);
                        } 
                        // 处理公式类型（需要先求值）
                        else if (nextCell.getCellType() == CellType.FORMULA) {
                            try {
                                FormulaEvaluator evaluator = sheet.getWorkbook().getCreationHelper().createFormulaEvaluator();
                                CellValue evaluatedValue = evaluator.evaluate(nextCell);
                                if (evaluatedValue.getCellType() == CellType.NUMERIC) {
                                    usdValue = BigDecimal.valueOf(evaluatedValue.getNumberValue())
                                            .setScale(2, RoundingMode.HALF_UP);
                                }
                            } catch (Exception e) {
                                // 公式求值失败，跳过
                            }
                        }
                        
                        if (usdValue != null) {
                            BudgetYear budgetYear = new BudgetYear();
                            budgetYear.setYear(year);
                            budgetYear.setVersion(version);
                            budgetYear.setMainCategory("物耗");
                            budgetYear.setSubCategory("物耗");
                            budgetYear.setSubTotalUsd(usdValue);
                            // RMB值暂时不设置，等汇率找到后再计算

                            result.add(budgetYear);
                        } else {
                            nonNumericCount++;
                        }
                    } else {
                        emptyNextCellCount++;
                    }
                }
            }
        }

        log.info("物耗数据查找完成：扫描{}行，找到{}个物耗关键字，成功提取{}条USD值，非数值{}个，右侧单元格为空{}个", 
            scanCount, foundCount, result.size(), nonNumericCount, emptyNextCellCount);
        return result;
    }

    /**
     * 用汇率计算物耗的RMB值
     */
    private List<BudgetYear> calculateMaterialRmb(List<BudgetYear> materialDataWithoutRmb, BigDecimal exchangeRate) {
        for (BudgetYear budgetYear : materialDataWithoutRmb) {
            BigDecimal usdValue = budgetYear.getSubTotalUsd();
            if (usdValue != null) {
                BigDecimal rmbValue = usdValue.multiply(exchangeRate).setScale(2, RoundingMode.HALF_UP);
                budgetYear.setSubTotalRmb(rmbValue);
                budgetYear.setExchangeRate(exchangeRate);
            }
        }
        return materialDataWithoutRmb;
    }

    /**
     * 提取物耗数据（完整版本，包含RMB计算）
     * 查找包含"物耗"的单元格，该单元格内容作为main_category和sub_category
     * 右侧单元格值作为sub_total_usd，乘以汇率得到sub_total_rmb
     */
    private List<BudgetYear> extractMaterialData(Sheet sheet, Integer year, String version, BigDecimal exchangeRate) {
        List<BudgetYear> result = new ArrayList<>();
        int scanCount = 0;
        int foundCount = 0;
        int nonNumericCount = 0;
        int emptyNextCellCount = 0;

        // 从第0行开始扫描（没有标题行）
        for (Row row : sheet) {
            if (row == null) continue;
            scanCount++;

            for (Cell cell : row) {
                if (cell == null) continue;

                String cellValue = getCellValueAsString(cell);
                if (cellValue != null && cellValue.contains("物耗")) {
                    foundCount++;
                    
                    // 找到"物耗"，取右侧单元格的值
                    int nextColIndex = cell.getColumnIndex() + 1;
                    Cell nextCell = row.getCell(nextColIndex);
                    
                    if (nextCell != null) {
                        if (nextCell.getCellType() == CellType.NUMERIC) {
                            BigDecimal usdValue = BigDecimal.valueOf(nextCell.getNumericCellValue())
                                    .setScale(2, RoundingMode.HALF_UP);
                            BigDecimal rmbValue = usdValue.multiply(exchangeRate)
                                    .setScale(2, RoundingMode.HALF_UP);

                            BudgetYear budgetYear = new BudgetYear();
                            budgetYear.setYear(year);
                            budgetYear.setVersion(version);
                            budgetYear.setMainCategory("物耗");
                            budgetYear.setSubCategory("物耗");
                            budgetYear.setSubTotalUsd(usdValue);
                            budgetYear.setSubTotalRmb(rmbValue);
                            budgetYear.setExchangeRate(exchangeRate);

                            result.add(budgetYear);
                        } else {
                            nonNumericCount++;
                        }
                    } else {
                        emptyNextCellCount++;
                    }
                }
            }
        }

        log.info("物耗数据提取完成：扫描{}行，找到{}个物耗关键字，成功提取{}条，非数值{}个，右侧单元格为空{}个", 
            scanCount, foundCount, result.size(), nonNumericCount, emptyNextCellCount);
        return result;
    }

    /**
     * 提取Fixture数据
     * 查找"Fixture"，在同一行找两个数值，满足 数值1*汇率≈数值2
     * 数值1是sub_total_usd，数值2是sub_total_rmb
     */
    private List<BudgetYear> extractFixtureData(Sheet sheet, Integer year, String version, BigDecimal exchangeRate) {
        List<BudgetYear> result = new ArrayList<>();
        int scanCount = 0;
        int fixtureRowCount = 0;
        int insufficientNumbersCount = 0;
        int noMatchCount = 0;

        for (Row row : sheet) {
            if (row == null) continue;
            scanCount++;

            // 查找是否有"Fixture"（改为包含匹配，更宽松）
            boolean foundFixture = false;
            String fixtureText = null;
            int fixtureColIndex = -1;
            
            for (Cell cell : row) {
                if (cell == null) continue;
                String cellValue = getCellValueAsString(cell);
                // 修改：使用contains而不是equals，更灵活
                if (cellValue != null && cellValue.toLowerCase().contains("fixture")) {
                    foundFixture = true;
                    fixtureText = cellValue;
                    fixtureColIndex = cell.getColumnIndex();
                    fixtureRowCount++;
                    break;
                }
            }

            if (!foundFixture) continue;

            // 在同一行收集所有数值（同时记录列索引）
            // 注意：如果是公式，要获取计算后的值
            List<BigDecimal> numbers = new ArrayList<>();
            List<Integer> columnIndexes = new ArrayList<>();
            
            FormulaEvaluator evaluator = row.getSheet().getWorkbook().getCreationHelper().createFormulaEvaluator();
            
            for (Cell cell : row) {
                if (cell == null) continue;
                
                int colIndex = cell.getColumnIndex();
                CellType cellType = cell.getCellType();
                
                try {
                    BigDecimal value = null;
                    
                    // 如果是公式，先求值
                    if (cellType == CellType.FORMULA) {
                        CellValue cellValue = evaluator.evaluate(cell);
                        if (cellValue.getCellType() == CellType.NUMERIC) {
                            // 四舍五入为整数
                            value = BigDecimal.valueOf(cellValue.getNumberValue())
                                    .setScale(0, RoundingMode.HALF_UP);
                        }
                    } 
                    // 如果直接是数值
                    else if (cellType == CellType.NUMERIC) {
                        // 四舍五入为整数
                        value = BigDecimal.valueOf(cell.getNumericCellValue())
                                .setScale(0, RoundingMode.HALF_UP);
                    }
                    
                    if (value != null) {
                        numbers.add(value);
                        columnIndexes.add(colIndex);
                    }
                } catch (Exception e) {
                    // 静默处理
                }
            }

            if (numbers.size() < 2) {
                insufficientNumbersCount++;
                log.debug("Fixture行（索引{}）数值不足：只找到{}个数值，需要至少2个", row.getRowNum(), numbers.size());
                continue;
            }

            // 找到满足 数值A * 汇率 = 数值B 的组合
            boolean foundMatch = false;
            log.debug("Fixture行（索引{}）找到{}个数值：{}", row.getRowNum(), numbers.size(), numbers);
            
            for (int i = 0; i < numbers.size(); i++) {
                for (int j = 0; j < numbers.size(); j++) {
                    if (i == j) continue;

                    BigDecimal numA = numbers.get(i);  // 可能是USD（整数）
                    BigDecimal numB = numbers.get(j);  // 可能是RMB（整数）
                    int colA = columnIndexes.get(i);
                    int colB = columnIndexes.get(j);
                    
                    // 计算：数值A * 汇率，结果四舍五入为整数
                    BigDecimal calculated = numA.multiply(exchangeRate).setScale(0, RoundingMode.HALF_UP);
                    BigDecimal diff = calculated.subtract(numB).abs();
                    
                    // 修改：只使用百分比容差，避免小数值误匹配
                    // 1. 对于大数值（>1000）：使用1%容差
                    // 2. 对于小数值（<=1000）：使用0.5%容差
                    BigDecimal threshold = BigDecimal.valueOf(1000);
                    BigDecimal percent = numB.abs().compareTo(threshold) > 0 
                        ? BigDecimal.valueOf(0.01)  // 1% for large numbers
                        : BigDecimal.valueOf(0.005); // 0.5% for small numbers
                    
                    BigDecimal tolerance = numB.abs().multiply(percent);
                    
                    // 如果tolerance太小（<1元），设置最小为1元
                    if (tolerance.compareTo(BigDecimal.ONE) < 0) {
                        tolerance = BigDecimal.ONE;
                    }
                    
                    boolean isMatch = diff.compareTo(tolerance) <= 0;

                    if (isMatch) {
                        foundMatch = true;
                        BudgetYear budgetYear = new BudgetYear();
                        budgetYear.setYear(year);
                        budgetYear.setVersion(version);
                        budgetYear.setMainCategory("Fixture");
                        budgetYear.setSubCategory("Fixture");
                        budgetYear.setSubTotalUsd(numA);  // 数值A → USD
                        budgetYear.setSubTotalRmb(numB);  // 数值B → RMB
                        budgetYear.setExchangeRate(exchangeRate);

                        result.add(budgetYear);
                        break; // 找到匹配后退出内层循环
                    }
                }
                if (foundMatch) {
                    break; // 找到匹配后退出外层循环
                }
            }
            
            if (!foundMatch) {
                noMatchCount++;
                log.info("Fixture行（索引{}）未找到匹配的汇率组合，数值列表：{}，汇率：{}", 
                    row.getRowNum(), numbers, exchangeRate);
            }
        }

        log.info("Fixture数据提取完成：扫描{}行，找到{}个Fixture关键字，成功提取{}条，数值不足{}行，无匹配{}行", 
            scanCount, fixtureRowCount, result.size(), insufficientNumbersCount, noMatchCount);
        if (fixtureRowCount > 0 && result.size() == 0) {
            log.warn("⚠️ 找到{}个Fixture关键字但未提取到任何数据，可能原因：数值不足或无法匹配汇率", fixtureRowCount);
        }
        return result;
    }

    /**
     * 获取单元格的字符串值（获取计算后的值，不是公式）
     */
    private String getCellValueAsString(Cell cell) {
        if (cell == null) {
            return null;
        }

        // 创建公式求值器
        FormulaEvaluator evaluator = cell.getSheet().getWorkbook().getCreationHelper().createFormulaEvaluator();

        CellType cellType = cell.getCellType();
        
        // 如果是公式，先求值获取结果类型
        if (cellType == CellType.FORMULA) {
            try {
                CellValue cellValue = evaluator.evaluate(cell);
                // 根据公式计算后的类型处理
                switch (cellValue.getCellType()) {
                    case STRING:
                        return cellValue.getStringValue();
                    case NUMERIC:
                        return String.valueOf(cellValue.getNumberValue());
                    case BOOLEAN:
                        return String.valueOf(cellValue.getBooleanValue());
                    default:
                        return null;
                }
            } catch (Exception e) {
                // 静默处理外部引用错误（Excel中引用了其他工作簿的公式）
                // 这些错误不影响数据提取，只记录debug级别日志
                String errorMsg = e.getMessage();
                if (errorMsg != null && (errorMsg.contains("Could not resolve external workbook") 
                        || errorMsg.contains("WorkbookNotFoundException"))) {
                    // 外部引用错误，静默处理，只记录debug日志
                    log.debug("公式包含外部引用，无法求值（单元格位置：行{} 列{}）: {}", 
                        cell.getRowIndex() + 1, cell.getColumnIndex() + 1, errorMsg);
                } else {
                    // 其他类型的公式错误，记录warn日志
                    log.warn("公式求值失败，单元格位置：行{} 列{}，错误: {}", 
                        cell.getRowIndex() + 1, cell.getColumnIndex() + 1, errorMsg != null ? errorMsg : e.getClass().getSimpleName());
                }
                return null;
            }
        }
        
        // 非公式单元格，直接获取值
        switch (cellType) {
            case STRING:
                return cell.getStringCellValue();
            case NUMERIC:
                return String.valueOf(cell.getNumericCellValue());
            case BOOLEAN:
                return String.valueOf(cell.getBooleanCellValue());
            default:
                return null;
        }
    }
    
    /**
     * 提取Categary和Molding数据（二级表头结构）
     */
    private List<BudgetYear> extractCategaryAndMolding(Sheet sheet, Integer year, String version, BigDecimal exchangeRate) {
        log.info("==================== 开始查找Categary和Molding ====================");
        
        List<BudgetYear> resultList = new ArrayList<>();
        
        int categaryRowIndex = -1;
        int categaryColIndex = -1;
        int moldingColIndex = -1;
        int budgetColIndex = -1;
        int priceColIndex = -1;
        int qtyColIndex = -1;
        
        // 第1步：先找Molding，再找Category
        // 策略1：先找Molding，检查同行是否有Budget($)、Price($)、Qty，如果都有，则Molding前一行就是Category
        // 策略2：如果找不到Molding，或者找不到四个cell，则尝试找Category（兼容旧逻辑）
        log.info("第1步：先查找Molding位置，并验证同行是否有Budget($)、Price($)、Qty...");
        boolean foundByMolding = false;
        boolean foundByCategory = false;
        
        // 策略1：先找Molding
        for (Row row : sheet) {
            if (row == null) continue;
            
            int rowIndex = row.getRowNum();
            
            for (Cell cell : row) {
                if (cell == null) continue;
                
                int colIndex = cell.getColumnIndex();
                String cellValue = getCellValueAsString(cell);
                
                if (cellValue == null || cellValue.isEmpty()) {
                    continue;
                }
                
                // 去空后忽略大小写对比是否为Molding
                String trimmedValue = cellValue.trim();
                if (!"Molding".equalsIgnoreCase(trimmedValue)) {
                    continue;
                }
                
                log.info("  找到可能的Molding - 行索引: {}, 列索引: {}, 原始值: \"{}\"", 
                    rowIndex, colIndex, cellValue);
                
                // 检查同行是否有Budget($)、Price($)、Qty
                int foundBudgetCol = -1;
                int foundPriceCol = -1;
                int foundQtyCol = -1;
                
                for (Cell checkCell : row) {
                    if (checkCell == null) continue;
                    
                    int checkColIndex = checkCell.getColumnIndex();
                    String checkCellValue = getCellValueAsString(checkCell);
                    if (checkCellValue == null || checkCellValue.isEmpty()) {
                        continue;
                    }
                    
                    String trimmedCheckValue = checkCellValue.trim();
                    
                    if ("Budget($)".equalsIgnoreCase(trimmedCheckValue)) {
                        foundBudgetCol = checkColIndex;
                        log.info("    → 同行找到Budget($) - 列索引: {}", checkColIndex);
                    } else if ("Price($)".equalsIgnoreCase(trimmedCheckValue)) {
                        foundPriceCol = checkColIndex;
                        log.info("    → 同行找到Price($) - 列索引: {}", checkColIndex);
                    } else if ("Qty".equalsIgnoreCase(trimmedCheckValue)) {
                        foundQtyCol = checkColIndex;
                        log.info("    → 同行找到Qty - 列索引: {}", checkColIndex);
                    }
                }
                
                // 如果找到了Molding、Budget($)、Price($)、Qty，则确认找到
                if (foundBudgetCol != -1 && foundPriceCol != -1 && foundQtyCol != -1) {
                    moldingColIndex = colIndex;
                    budgetColIndex = foundBudgetCol;
                    priceColIndex = foundPriceCol;
                    qtyColIndex = foundQtyCol;
                    
                    // Molding的前一行就是Category行
                    categaryRowIndex = rowIndex - 1;
                    categaryColIndex = colIndex - 1; // Category列是Molding列-1
                    
                    foundByMolding = true;
                    log.info("✅ 通过Molding确认找到位置 - Molding行索引: {}, Molding列: {}, Category行索引: {}, Category列: {}", 
                        rowIndex, colIndex, categaryRowIndex, categaryColIndex);
                    log.info("✅ Budget($)列: {}, Price($)列: {}, Qty列: {}", 
                        budgetColIndex, priceColIndex, qtyColIndex);
                    break;
                } else {
                    log.info("    → 同行未找到完整的四个cell (Molding={}, Budget={}, Price={}, Qty={})，继续查找", 
                        true, foundBudgetCol != -1, foundPriceCol != -1, foundQtyCol != -1);
                }
            }
            
            if (foundByMolding) {
                break;
            }
        }
        
        // 策略2：如果通过Molding没找到，尝试通过Category找（兼容旧逻辑）
        if (!foundByMolding) {
            log.info("策略2：通过Molding未找到，尝试通过Category查找（兼容旧逻辑）...");
            
            for (Row row : sheet) {
                if (row == null) continue;
                
                int rowIndex = row.getRowNum();
                
                for (Cell cell : row) {
                    if (cell == null) continue;
                    
                    int colIndex = cell.getColumnIndex();
                    String cellValue = getCellValueAsString(cell);
                    
                    if (cellValue == null || cellValue.isEmpty()) {
                        continue;
                    }
                    
                    // 去空后忽略大小写对比
                    String trimmedValue = cellValue.trim();
                    if (!"Categary".equalsIgnoreCase(trimmedValue)) {
                        continue;
                    }
                    
                    log.info("  找到可能的Categary - 行索引: {}, 列索引: {}, 原始值: \"{}\"", 
                        rowIndex, colIndex, cellValue);
                    
                    // 检查同行列+1是否为Molding
                    Cell nextCell = row.getCell(colIndex + 1);
                    if (nextCell == null) {
                        log.info("    → 同行列+1为空，跳过此Categary");
                        continue;
                    }
                    
                    String nextCellValue = getCellValueAsString(nextCell);
                    if (nextCellValue == null || nextCellValue.isEmpty()) {
                        log.info("    → 同行列+1值为空，跳过此Categary");
                        continue;
                    }
                    
                    String trimmedNextValue = nextCellValue.trim();
                    log.info("    → 同行列+1的值: \"{}\" (行:{}, 列:{})", 
                        nextCellValue, rowIndex, colIndex + 1);
                    
                    // 去空后忽略大小写对比是否为Molding
                    if ("Molding".equalsIgnoreCase(trimmedNextValue)) {
                        // 找到了！
                        categaryRowIndex = rowIndex;
                        categaryColIndex = colIndex;
                        moldingColIndex = colIndex + 1;
                        foundByCategory = true;
                        log.info("✅ 通过Category确认找到Categary和Molding - 行索引: {}, Categary列: {}, Molding列: {}", 
                            rowIndex, colIndex, colIndex + 1);
                        break;
                    } else {
                        log.info("    → 同行列+1值\"{}\"不等于Molding，继续查找下一个Categary", trimmedNextValue);
                    }
                }
                
                if (foundByCategory) {
                    break;
                }
            }
        }
        
        if (!foundByMolding && !foundByCategory) {
            log.warn("⚠️  未找到Molding（或同行缺少Budget/Price/Qty），也未找到Categary，跳过此部分数据提取");
            return resultList;
        }
        
        // 第1.5步：从Categary列往下找，找到值为NRE的单元格
        log.info("第1.5步：从Categary列往下查找NRE...");
        int nreRowIndex = -1;
        int nreColIndex = categaryColIndex; // 使用Categary的列索引
        
        // 确保Category行索引有效
        if (categaryRowIndex < 0) {
            log.warn("⚠️  Category行索引无效: {}，无法查找NRE", categaryRowIndex);
        } else {
            log.info("  从Category行索引{}开始往下查找NRE...", categaryRowIndex);
        }
        
        int startSearchRow = Math.max(0, categaryRowIndex + 1); // 确保起始行索引>=0
        for (int i = startSearchRow; i <= sheet.getLastRowNum(); i++) {
            Row row = sheet.getRow(i);
            if (row == null) continue;
            
            Cell cell = row.getCell(nreColIndex);
            if (cell == null) continue;
            
            String cellValue = getCellValueAsString(cell);
            if (cellValue == null || cellValue.isEmpty()) {
                continue;
            }
            
            String trimmedValue = cellValue.trim();
            if ("NRE".equalsIgnoreCase(trimmedValue)) {
                nreRowIndex = i;
                log.info("✅ 找到NRE - 行索引: {}, 列索引: {}, 原始值: \"{}\"", 
                    nreRowIndex, nreColIndex, cellValue);
                break;
            }
        }
        
        if (nreRowIndex == -1) {
            log.warn("⚠️  未找到NRE，继续后续步骤");
        }
        
        // 第2步：如果通过Molding已找到Price($)和Budget($)，则跳过；否则查找Price($)和Budget($)
        if (!foundByMolding) {
            // 只有通过Category找到的情况下，才需要查找Price($)和Budget($)
            log.info("第2步：查找Price($)和Budget($)列...");
            Row categaryRow = sheet.getRow(categaryRowIndex);
            Row nextRow = sheet.getRow(categaryRowIndex + 1);
            
            int priceRowIndex = -1;
            
            // 2.1 查找Price($)
            log.info("  2.1 查找Price($)...");
            for (int rowOffset = 0; rowOffset <= 1; rowOffset++) {
                Row searchRow = (rowOffset == 0) ? categaryRow : nextRow;
                if (searchRow == null) continue;
                
                for (Cell cell : searchRow) {
                    if (cell == null) continue;
                    String cellValue = getCellValueAsString(cell);
                    if (cellValue == null) continue;
                    
                    String trimmed = cellValue.trim();
                    if (!"Price($)".equalsIgnoreCase(trimmed)) {
                        continue;
                    }
                    
                    int foundRowIndex = searchRow.getRowNum();
                    int foundColIndex = cell.getColumnIndex();
                    log.info("    找到可能的Price($) - 行索引: {}, 列索引: {}", foundRowIndex, foundColIndex);
                    
                    // 验证行+1/+2/+3是否有值且不为0
                    boolean isValid = false;
                    for (int checkOffset = 1; checkOffset <= 3; checkOffset++) {
                        Row checkRow = sheet.getRow(foundRowIndex + checkOffset);
                        if (checkRow == null) continue;
                        
                        Cell checkCell = checkRow.getCell(foundColIndex);
                        if (checkCell == null) continue;
                        
                        String checkValue = getCellValueAsString(checkCell);
                        if (checkValue == null || checkValue.trim().isEmpty()) {
                            continue;
                        }
                        
                        try {
                            BigDecimal numValue = new BigDecimal(checkValue.trim());
                            if (numValue.compareTo(BigDecimal.ZERO) != 0) {
                                isValid = true;
                                log.info("      ✅ 验证通过：行+{}有值且不为0，值={}", checkOffset, numValue);
                                break;
                            } else {
                                log.debug("      行+{}的值为0，继续检查", checkOffset);
                            }
                        } catch (NumberFormatException e) {
                            // 不是数字，继续检查
                            log.debug("      行+{}的值不是数字，继续检查", checkOffset);
                        }
                    }
                    
                    if (isValid) {
                        priceColIndex = foundColIndex;
                        priceRowIndex = foundRowIndex;
                        log.info("    ✅ 确认找到Price($) - 行索引: {}, 列索引: {}", priceRowIndex, priceColIndex);
                        break;
                    } else {
                        log.info("    ⚠️  Price($)行+1/+2/+3没有有效值，继续查找");
                    }
                }
                
                if (priceColIndex != -1) {
                    break;
                }
            }
            
            if (priceColIndex == -1) {
                log.warn("    ⚠️  未找到Price($)或验证失败");
            }
            
            // 2.2 查找Budget($)
            log.info("  2.2 查找Budget($)...");
            for (int rowOffset = 0; rowOffset <= 1; rowOffset++) {
                Row searchRow = (rowOffset == 0) ? categaryRow : nextRow;
                if (searchRow == null) continue;
                
                for (Cell cell : searchRow) {
                    if (cell == null) continue;
                    String cellValue = getCellValueAsString(cell);
                    if (cellValue == null) continue;
                    
                    String trimmed = cellValue.trim();
                    if (!"Budget($)".equalsIgnoreCase(trimmed)) {
                        continue;
                    }
                    
                    int foundRowIndex = searchRow.getRowNum();
                    int foundColIndex = cell.getColumnIndex();
                    log.info("    找到可能的Budget($) - 行索引: {}, 列索引: {}", foundRowIndex, foundColIndex);
                    
                    // 验证行+1/+2/+3是否有值且不为0
                    boolean isValid = false;
                    for (int checkOffset = 1; checkOffset <= 3; checkOffset++) {
                        Row checkRow = sheet.getRow(foundRowIndex + checkOffset);
                        if (checkRow == null) continue;
                        
                        Cell checkCell = checkRow.getCell(foundColIndex);
                        if (checkCell == null) continue;
                        
                        String checkValue = getCellValueAsString(checkCell);
                        if (checkValue == null || checkValue.trim().isEmpty()) {
                            continue;
                        }
                        
                        try {
                            BigDecimal numValue = new BigDecimal(checkValue.trim());
                            if (numValue.compareTo(BigDecimal.ZERO) != 0) {
                                isValid = true;
                                log.info("      ✅ 验证通过：行+{}有值且不为0，值={}", checkOffset, numValue);
                                break;
                            } else {
                                log.debug("      行+{}的值为0，继续检查", checkOffset);
                            }
                        } catch (NumberFormatException e) {
                            // 不是数字，继续检查
                            log.debug("      行+{}的值不是数字，继续检查", checkOffset);
                        }
                    }
                    
                    if (isValid) {
                        budgetColIndex = foundColIndex;
                        log.info("    ✅ 确认找到Budget($) - 行索引: {}, 列索引: {}", foundRowIndex, budgetColIndex);
                        break;
                    } else {
                        log.info("    ⚠️  Budget($)行+1/+2/+3没有有效值，继续查找");
                    }
                }
                
                if (budgetColIndex != -1) {
                    break;
                }
            }
            
            if (budgetColIndex == -1) {
                log.warn("⚠️  未找到Budget($)或验证失败，无法提取数据");
                return resultList;
            }
        } else {
            log.info("第2步：通过Molding已找到Price($)和Budget($)，跳过查找");
        }
        
        log.info("✅ Price($)列索引: {}, Budget($)列索引: {}", priceColIndex, budgetColIndex);
        
        // 第3步：从NRE开始提取数据（支持多个category：NRE, Tooling等）
        log.info("第3步：从NRE开始提取数据...");
        log.info("  Category列索引: {}", categaryColIndex);
        log.info("  Molding列索引: {}", moldingColIndex);
        log.info("  Budget($)列索引: {}", budgetColIndex);
        log.info("  NRE行索引: {}", nreRowIndex);
        log.info("========================================");
        
        if (nreRowIndex == -1) {
            log.warn("⚠️  未找到NRE，无法提取数据");
            return resultList;
        }
        
        // 从NRE行开始提取数据
        int currentRow = nreRowIndex;
        int dataCount = 0;
        String currentCategory = null; // 当前处理的category（如NRE, Tooling等）
        int consecutiveFailCount = 0; // 连续失败计数（用于检测是否应该停止提取）
        final int MAX_CONSECUTIVE_FAILS = 3; // 连续失败的最大次数
        
        log.info("开始从行索引{}提取数据...", currentRow);
        
        while (currentRow <= sheet.getLastRowNum()) {
            Row dataRow = sheet.getRow(currentRow);
            if (dataRow == null) {
                currentRow++;
                continue;
            }
            
            // 1. 检查Category列是否有新值（如NRE, Tooling等）
            Cell categoryCell = dataRow.getCell(categaryColIndex);
            String categoryValue = getCellValueAsString(categoryCell);
            
            if (categoryValue != null && !categoryValue.trim().isEmpty()) {
                String trimmedCategory = categoryValue.trim();
                // 如果Category包含"物耗"，跳过（物耗数据由extractMaterialData方法单独处理）
                if (trimmedCategory.contains("物耗")) {
                    currentRow++;
                    continue;
                }
                // 检查是否是新的category（如NRE, Tooling等）
                if (!trimmedCategory.equalsIgnoreCase(currentCategory)) {
                    currentCategory = trimmedCategory;
                }
            }
            
            // 如果还没有找到任何category，跳过
            if (currentCategory == null) {
                consecutiveFailCount++;
                if (consecutiveFailCount >= MAX_CONSECUTIVE_FAILS) {
                    log.warn("  ⚠️  连续{}行未找到Category，停止提取", consecutiveFailCount);
                    break;
                }
                currentRow++;
                continue;
            }
            
            // 2. 获取Molding列的值
            Cell moldingCell = dataRow.getCell(moldingColIndex);
            String moldingValue = getCellValueAsString(moldingCell);
            
            if (moldingValue == null || moldingValue.trim().isEmpty()) {
                consecutiveFailCount++;
                if (consecutiveFailCount >= MAX_CONSECUTIVE_FAILS) {
                    log.warn("  ⚠️  连续{}行Molding为空，当前Category \"{}\" 数据提取完毕，停止提取", 
                        consecutiveFailCount, currentCategory);
                    break;
                }
                currentRow++;
                continue;
            }
            moldingValue = moldingValue.trim();
            
            // 3. 获取Budget($)列的值
            Cell budgetCell = dataRow.getCell(budgetColIndex);
            String budgetStr = getCellValueAsString(budgetCell);
            
            if (budgetStr == null || budgetStr.trim().isEmpty()) {
                consecutiveFailCount++;
                if (consecutiveFailCount >= MAX_CONSECUTIVE_FAILS) {
                    log.warn("  ⚠️  连续{}行Budget($)为空，当前Category \"{}\" 数据提取完毕，停止提取", 
                        consecutiveFailCount, currentCategory);
                    break;
                }
                currentRow++;
                continue;
            }
            
            // 4. 解析Budget($)数值
            BigDecimal budgetUsd;
            try {
                budgetStr = budgetStr.trim();
                budgetUsd = new BigDecimal(budgetStr)
                        .setScale(0, RoundingMode.HALF_UP);
            } catch (NumberFormatException e) {
                // Budget($)值不是数字，检查是否是详情表表头关键词
                String trimmedBudget = budgetStr.trim();
                String[] detailTableKeywords = {"No", "No.", "Belong to", "Program", "Category", 
                    "Status", "Target", "SubTot ($)", "BOM Cost ($)", "Material Loss Qty", 
                    "EV", "PS", "Pilot run", "DVT", "PQT"};
                
                boolean isDetailTableHeader = false;
                for (String keyword : detailTableKeywords) {
                    if (trimmedBudget.equalsIgnoreCase(keyword) || 
                        trimmedBudget.contains(keyword) || 
                        keyword.contains(trimmedBudget)) {
                        isDetailTableHeader = true;
                        // currentRow就是详情表表头行，查找详情表时从currentRow开始即可
                        break;
                    }
                }
                
                if (isDetailTableHeader) {
                    // 停止提取，因为已经到达详情表表头
                    break;
                } else {
                    consecutiveFailCount++;
                    if (consecutiveFailCount >= MAX_CONSECUTIVE_FAILS) {
                        log.warn("  ⚠️  连续{}行Budget($)值不是有效数字且不是表头关键词，当前Category \"{}\" 数据提取完毕，停止提取", 
                            consecutiveFailCount, currentCategory);
                        log.warn("  最后一行Budget($)值: \"{}\"", budgetStr);
                        break;
                    }
                    log.warn("Budget($)值\"{}\"不是有效数字，也不是表头关键词，跳过行{} (连续失败{}次)", 
                        budgetStr, currentRow, consecutiveFailCount);
                    currentRow++;
                    continue;
                }
            }
            
            // 成功提取数据，重置连续失败计数
            consecutiveFailCount = 0;
            
            // 5. 计算RMB
            BigDecimal budgetRmb = budgetUsd.multiply(exchangeRate)
                    .setScale(0, RoundingMode.HALF_UP);
            
            // 6. 创建BudgetYear对象并保存
            BudgetYear budgetYear = new BudgetYear();
            budgetYear.setYear(year);
            budgetYear.setMainCategory(currentCategory); // 固定为当前category（如NRE）
            budgetYear.setSubCategory(moldingValue); // Molding列的值
            budgetYear.setSubTotalUsd(budgetUsd); // Budget($)列的值
            budgetYear.setSubTotalRmb(budgetRmb); // 计算得出
            budgetYear.setExchangeRate(exchangeRate);
            budgetYear.setVersion(version);
            
            resultList.add(budgetYear);
            dataCount++;
            
            // 7. 检查下一行：如果Molding和Budget($)都为空，说明当前category的数据提取完毕，停止提取
            Row nextDataRow = sheet.getRow(currentRow + 1);
            if (nextDataRow != null) {
                Cell nextMoldingCell = nextDataRow.getCell(moldingColIndex);
                Cell nextBudgetCell = nextDataRow.getCell(budgetColIndex);
                String nextMolding = getCellValueAsString(nextMoldingCell);
                String nextBudget = getCellValueAsString(nextBudgetCell);
                
                boolean nextMoldingEmpty = (nextMolding == null || nextMolding.trim().isEmpty());
                boolean nextBudgetEmpty = (nextBudget == null || nextBudget.trim().isEmpty());
                
                if (nextMoldingEmpty && nextBudgetEmpty) {
                    // 停止提取，不再继续遍历（注意：currentRow此时是最后处理的行）
                    break;
                }
            }
            
            currentRow++; // 只有在没有break的情况下才自增
        }
        
        log.info("Categary数据提取完成: 共提取 {} 条数据", dataCount);
        
        // 定位详情表表头
        int maxDataRow = currentRow;
        log.info("========================================");
        log.info("========== [步骤4.3-详情表定位] ==========");
        log.info("开始定位详情表表头...");
        log.info("Category数据提取结束行索引: {}", maxDataRow);
        log.info("Sheet总行数: {}", sheet.getLastRowNum());
        log.info("========================================");
        
        DetailTableHeaderInfo headerInfo = findDetailTableHeader(sheet, maxDataRow);
        
        log.info("========================================");
        log.info("========== [步骤4.3-详情表定位结果] ==========");
        if (headerInfo != null && headerInfo.getHeaderRow() != -1) {
            log.info("✅ 找到详情表表头 - 行索引: {}, 表头行数: {}", 
                headerInfo.getHeaderRow(), headerInfo.isTwoRowHeader() ? 2 : 1);
            this.savedHeaderInfo = headerInfo;
            this.savedSheet = sheet;
            log.info("✅ 已保存详情表表头信息到savedHeaderInfo和savedSheet");
        } else {
            log.error("❌ 未找到详情表表头");
            log.error("❌ headerInfo: {}", headerInfo);
            if (headerInfo != null) {
                log.error("❌ headerRow: {}", headerInfo.getHeaderRow());
            }
            log.error("❌ savedHeaderInfo将保持为null");
            log.error("❌ savedSheet将保持为null");
        }
        log.info("========================================");
        
        return resultList;
    }
    
    /**
     * 详情表表头信息
     */
    private static class DetailTableHeaderInfo {
        private int headerRow; // 表头行索引
        private boolean twoRowHeader; // 是否是两行表头
        private java.util.Map<String, Integer> columnMap; // 关键词 -> 列索引的映射（用于快速查找）
        private java.util.Map<Integer, String> columnHeaderNames; // 列索引 -> 表头名称的映射（所有列）
        
        public DetailTableHeaderInfo(int headerRow, boolean twoRowHeader) {
            this.headerRow = headerRow;
            this.twoRowHeader = twoRowHeader;
            this.columnMap = new java.util.HashMap<>();
            this.columnHeaderNames = new java.util.HashMap<>();
        }
        
        public int getHeaderRow() { return headerRow; }
        public boolean isTwoRowHeader() { return twoRowHeader; }
        public java.util.Map<String, Integer> getColumnMap() { return columnMap; }
        public java.util.Map<Integer, String> getColumnHeaderNames() { return columnHeaderNames; }
    }
    
    /**
     * 查找详情表表头
     * 从第一个不为空的行开始遍历，检查某行或行+1是否包含指定关键词
     * 如果满足四分之三以上（13个关键词中至少10个），则确定表头位置
     * 并判断表头是一行还是两行，记录各列位置
     */
    private DetailTableHeaderInfo findDetailTableHeader(Sheet sheet, int startRow) {
        log.info("==================== 开始查找详情表表头 ====================");
        log.info("输入参数: startRow={}, Sheet总行数={}", startRow, sheet.getLastRowNum());
        log.info("从行索引{}开始查找第一个不为空的行（Category数据提取结束行: {}）...", startRow + 1, startRow);
        
        // 定义需要查找的关键词列表
        String[] keywords = {
            "No",
            "Belong to",
            "Program",
            "Category",
            "SubTot ($)",
            "Status",
            "Target",
            "BOM Cost ($)",
            "Material Loss Qty",
            "EV",
            "PCB/PCBA",
            "PS",
            "Pilot run",
            "DVT",
            "PQT",
            "Housing Mechaning",
            "Housing Molding",
            "Fixture Qty",
            "Cost for fixture ($)",
            "Optical Equip （$)",
            "RF Equip （$)",
            "Test Equip($)",
            "Mechanical Equip($)",
            "Equip Amortize",
            "Lab Maintenance",
            "Auto handling",
            "压条",
            "CB",
            "MIM",
            "Cover",
            "Lens",
            "Optics",
            "Budget"
        };
        int totalKeywords = keywords.length;
        // 降低匹配要求：从50%降到40%，提高容错性（因为不同Excel可能有不同的列）
        int requiredMatches = (int) Math.ceil(totalKeywords * 0.4); // 40%，向上取整
        log.info("关键词总数: {}, 需要匹配数量: {} (40%以上)", totalKeywords, requiredMatches);
        
        // 先找到第一个不为空的行
        int firstNonEmptyRow = -1;
        int checkedRows = 0;
        int maxCheckRows = Math.min(20, sheet.getLastRowNum() - startRow); // 最多检查20行
        
        log.info("开始查找第一个不为空的行，最多检查{}行...", maxCheckRows);
        for (int i = startRow; i <= sheet.getLastRowNum() && checkedRows < maxCheckRows; i++) {
            Row row = sheet.getRow(i);
            checkedRows++;
            
            if (row == null) {
                if (checkedRows <= 5) {
                    log.debug("  行索引{}为null", i);
                }
                continue;
            }
            
            // 检查该行是否有任何非空单元格
            boolean hasContent = false;
            int nonEmptyCellCount = 0;
            for (Cell cell : row) {
                if (cell == null) continue;
                String cellValue = getCellValueAsString(cell);
                if (cellValue != null && !cellValue.trim().isEmpty()) {
                    hasContent = true;
                    nonEmptyCellCount++;
                }
            }
            
            if (hasContent) {
                firstNonEmptyRow = i;
                break;
            }
        }
        
        if (firstNonEmptyRow == -1) {
            log.error("❌ 未找到不为空的行，已检查{}行", checkedRows);
            log.error("❌ 查找范围: 行索引{} 到 {}", startRow + 1, Math.min(startRow + maxCheckRows, sheet.getLastRowNum()));
            return null;
        }
        
        log.info("从行索引{}开始遍历查找表头...", firstNonEmptyRow);
        
        // 从第一个不为空的行开始遍历，继续查找直到找到满足条件的表头
        int bestMatchCount = 0;
        int bestMatchRow = -1;
        java.util.List<String> bestMatchKeywords = new java.util.ArrayList<>();
        
        // 限制查找范围：最多查找100行，避免查找过远
        int maxSearchRows = Math.min(firstNonEmptyRow + 100, sheet.getLastRowNum());
        log.info("查找范围: 行索引{} 到 {} (最多查找100行)", firstNonEmptyRow, maxSearchRows);
        
        for (int i = firstNonEmptyRow; i <= maxSearchRows; i++) {
            Row row = sheet.getRow(i);
            if (row == null) continue;
            
            // 检查当前行
            int matchesInRow = countKeywordMatches(row, keywords);
            
            // 检查行+1
            Row nextRow = sheet.getRow(i + 1);
            int matchesInNextRow = 0;
            if (nextRow != null) {
                matchesInNextRow = countKeywordMatches(nextRow, keywords);
            }
            
            // 合并两行的匹配结果（去重）
            int totalMatches = Math.max(matchesInRow, matchesInNextRow);
            java.util.List<String> matchedKeywords = new java.util.ArrayList<>();
            
            // 如果两行都有匹配，可以合并统计
            if (matchesInRow > 0 && matchesInNextRow > 0) {
                // 合并统计：取两行的并集
                totalMatches = countCombinedMatches(row, nextRow, keywords);
                matchedKeywords = getMatchedKeywords(row, nextRow, keywords);
            } else if (matchesInRow > 0) {
                matchedKeywords = getMatchedKeywords(row, null, keywords);
            } else if (matchesInNextRow > 0) {
                matchedKeywords = getMatchedKeywords(null, nextRow, keywords);
            }
            
            // 记录最佳匹配
            if (totalMatches > bestMatchCount) {
                bestMatchCount = totalMatches;
                bestMatchRow = i;
                bestMatchKeywords = new java.util.ArrayList<>(matchedKeywords);
            }
            
            // 判断是否满足条件
            if (totalMatches >= requiredMatches) {
                // 默认使用两行表头
                DetailTableHeaderInfo headerInfo = new DetailTableHeaderInfo(i, true);
                
                // 记录表头各列位置
                recordHeaderColumns(sheet, headerInfo, keywords);
                
                log.info("找到详情表表头：行索引{}，匹配{}/{}个关键词", i, totalMatches, totalKeywords);
                return headerInfo;
            }
        }
        
        // 如果没找到满足条件的，但找到了最佳匹配，输出信息
        log.error("================================================================");
        log.error("❌ 未找到满足条件的详情表表头");
        log.error("   需要匹配数量: {}", requiredMatches);
        log.error("   关键词总数: {}", totalKeywords);
        
        if (bestMatchCount > 0) {
            log.error("   最佳匹配数量: {} (在行索引{})", bestMatchCount, bestMatchRow);
            log.error("   最佳匹配的关键词 ({}个): {}", bestMatchKeywords.size(), bestMatchKeywords);
            log.error("   差距: 还需要 {} 个关键词匹配", requiredMatches - bestMatchCount);
            
            // 输出未匹配的关键词
            java.util.List<String> unmatchedKeywords = new java.util.ArrayList<>();
            for (String keyword : keywords) {
                if (!bestMatchKeywords.contains(keyword)) {
                    unmatchedKeywords.add(keyword);
                }
            }
            log.error("   未匹配的关键词 ({}个): {}", unmatchedKeywords.size(), unmatchedKeywords);
            
            log.error("   建议：");
            log.error("   1. 检查详情表表头是否在行索引{}附近", bestMatchRow);
            log.error("   2. 检查表头中是否包含未匹配的关键词");
            log.error("   3. 如果表头确实存在，可以降低匹配要求（当前需要{}个，最佳匹配{}个）", requiredMatches, bestMatchCount);
        } else {
            log.error("   未找到任何匹配的详情表表头");
            log.error("   查找范围: 行索引{} 到 {}", firstNonEmptyRow, maxSearchRows);
            log.error("   建议：");
            log.error("   1. 检查详情表是否存在于行索引{}之后", firstNonEmptyRow);
            log.error("   2. 检查表头行是否包含关键词列表中的列名");
            log.error("   3. 检查表头是否被跳过（可能在查找范围之外）");
        }
        log.error("================================================================");
        return null;
    }
    
    /**
     * 记录表头各列位置
     * 处理Excel合并单元格情况：
     * 情况1：一级表头（没有二级表头）- 只有列合并，表头名字 = 行1的内容
     * 情况2：二级表头（有二级表头）- 只有行合并，行1为空时等于前一个cell，表头名字 = 行1内容 + 行2内容
     */
    private void recordHeaderColumns(Sheet sheet, DetailTableHeaderInfo headerInfo, String[] keywords) {
        log.info("  记录表头各列位置...");
        int headerRow = headerInfo.getHeaderRow();
        Row row1 = sheet.getRow(headerRow);
        Row row2 = sheet.getRow(headerRow + 1);
        
        // 判断是否有二级表头：检查行2是否有非空内容
        boolean hasSecondRowHeader = false;
        if (row2 != null) {
            for (Cell cell : row2) {
                if (cell == null) continue;
                String cellValue = getCellValueAsString(cell);
                if (cellValue != null && !cellValue.trim().isEmpty()) {
                    hasSecondRowHeader = true;
                    break;
                }
            }
        }
        
        log.info("  表头类型: {}", hasSecondRowHeader ? "二级表头（行合并）" : "一级表头（列合并）");
        
        // 存储每列的表头名称（用于合并单元格处理）
        java.util.Map<Integer, String> columnHeaderNames = new java.util.HashMap<>();
        
        if (hasSecondRowHeader) {
            // 情况2：二级表头（行合并）
            log.info("  处理二级表头（行合并）...");
            
            // 先处理行1：如果cell为空，等于前一个cell的内容
            String lastRow1Value = null;
            int maxCol = Math.max(
                row1 != null ? (row1.getLastCellNum() > 0 ? row1.getLastCellNum() : 0) : 0,
                row2 != null ? (row2.getLastCellNum() > 0 ? row2.getLastCellNum() : 0) : 0
            );
            
            for (int col = 0; col < maxCol; col++) {
                Cell cell1 = row1 != null ? row1.getCell(col) : null;
                String value1 = getCellValueAsString(cell1);
                
                if (value1 != null && !value1.trim().isEmpty()) {
                    lastRow1Value = value1.trim();
                }
                // 如果value1为空，使用lastRow1Value（前一个cell的内容）
                
                // 获取行2的内容
                Cell cell2 = row2 != null ? row2.getCell(col) : null;
                String value2 = getCellValueAsString(cell2);
                value2 = (value2 != null && !value2.trim().isEmpty()) ? value2.trim() : "";
                
                // 表头名字处理：
                // 如果行1和行2内容相同，只显示一个
                // 如果不同，用"--"连接
                String headerName;
                String row1Value = (lastRow1Value != null ? lastRow1Value : "");
                if (row1Value.equals(value2)) {
                    // 相同，只显示一个
                    headerName = row1Value;
                } else if (value2.isEmpty()) {
                    // 行2为空，只显示行1
                    headerName = row1Value;
                } else if (row1Value.isEmpty()) {
                    // 行1为空，只显示行2
                    headerName = value2;
                } else {
                    // 不同，用"--"连接
                    headerName = row1Value + "--" + value2;
                }
                
                if (!headerName.isEmpty()) {
                    columnHeaderNames.put(col, headerName);
                    log.debug("    列{}: 行1={}, 行2={}, 表头名={}", col, 
                        lastRow1Value != null ? lastRow1Value : "(空)", value2, headerName);
                }
            }
        } else {
            // 情况1：一级表头（列合并）
            log.info("  处理一级表头（列合并）...");
            
            if (row1 != null) {
                for (Cell cell : row1) {
                    if (cell == null) continue;
                    int colIndex = cell.getColumnIndex();
                    String cellValue = getCellValueAsString(cell);
                    if (cellValue != null && !cellValue.trim().isEmpty()) {
                        columnHeaderNames.put(colIndex, cellValue.trim());
                        log.debug("    列{}: 表头名={}", colIndex, cellValue.trim());
                    }
                }
            }
        }
        
        // 打印所有表头信息（用于对比，用"--"间隔）
        log.info("  ========== 所有表头信息 ==========");
        java.util.List<Integer> sortedCols = new java.util.ArrayList<>(columnHeaderNames.keySet());
        java.util.Collections.sort(sortedCols);
        StringBuilder headerInfoStr = new StringBuilder();
        for (int i = 0; i < sortedCols.size(); i++) {
            int col = sortedCols.get(i);
            String headerName = columnHeaderNames.get(col);
            if (i > 0) {
                headerInfoStr.append("--");
            }
            headerInfoStr.append("列").append(col).append(":").append(headerName);
            log.info("    列{}: \"{}\"", col, headerName);
        }
        log.info("  表头信息（用--间隔）: {}", headerInfoStr.toString());
        log.info("  ==================================");
        
        // 保存所有表头名称到headerInfo中
        headerInfo.getColumnHeaderNames().putAll(columnHeaderNames);
        log.info("  已保存所有表头名称，共 {} 列", columnHeaderNames.size());
        
        // 根据表头名称匹配关键词，记录列索引（用于快速查找，但所有列数据都会存储到JSON）
        log.info("  匹配关键词到列索引（用于快速查找）...");
        for (String keyword : keywords) {
            boolean found = false;
            
            // 在表头名称中查找关键词
            for (java.util.Map.Entry<Integer, String> entry : columnHeaderNames.entrySet()) {
                int colIndex = entry.getKey();
                String headerName = entry.getValue();
                
                if (headerName.equalsIgnoreCase(keyword) || 
                    headerName.contains(keyword) || 
                    keyword.contains(headerName)) {
                    headerInfo.getColumnMap().put(keyword, colIndex);
                    log.info("    找到关键词 \"{}\" - 列索引: {}, 表头名: \"{}\"", keyword, colIndex, headerName);
                    found = true;
                    break;
                }
            }
            
            if (!found) {
                log.debug("    未找到关键词: \"{}\"（该列数据仍会存储到JSON中）", keyword);
            }
        }
        
        log.info("  关键词匹配完成，匹配 {} 个关键词，共 {} 列表头", 
            headerInfo.getColumnMap().size(), columnHeaderNames.size());
    }
    
    /**
     * 判断指定列往下是否有内容
     * 用于判断尾列
     */
    private boolean hasContentBelow(Sheet sheet, int startRow, int colIndex) {
        // 检查从startRow开始往下5行，看是否有内容
        for (int i = startRow; i <= Math.min(startRow + 5, sheet.getLastRowNum()); i++) {
            Row row = sheet.getRow(i);
            if (row == null) continue;
            
            Cell cell = row.getCell(colIndex);
            if (cell == null) continue;
            
            String cellValue = getCellValueAsString(cell);
            if (cellValue != null && !cellValue.trim().isEmpty()) {
                return true;
            }
        }
        return false;
    }
    
    /**
     * 统计行中匹配的关键词数量
     */
    private int countKeywordMatches(Row row, String[] keywords) {
        int count = 0;
        List<String> foundKeywords = new ArrayList<>();
        
        for (Cell cell : row) {
            if (cell == null) continue;
            
            String cellValue = getCellValueAsString(cell);
            if (cellValue == null || cellValue.isEmpty()) {
                continue;
            }
            
            String trimmedValue = cellValue.trim();
            
            // 检查是否匹配任何关键词（忽略大小写）
            for (String keyword : keywords) {
                if (trimmedValue.equalsIgnoreCase(keyword) || 
                    trimmedValue.contains(keyword) || 
                    keyword.contains(trimmedValue)) {
                    if (!foundKeywords.contains(keyword)) {
                        foundKeywords.add(keyword);
                        count++;
                    }
                }
            }
        }
        
        return count;
    }
    
    /**
     * 统计两行合并后的匹配关键词数量（去重）
     */
    private int countCombinedMatches(Row row1, Row row2, String[] keywords) {
        java.util.Set<String> matchedKeywords = new java.util.HashSet<>();
        
        // 检查第一行
        if (row1 != null) {
            for (Cell cell : row1) {
                if (cell == null) continue;
                String cellValue = getCellValueAsString(cell);
                if (cellValue == null || cellValue.isEmpty()) continue;
                
                String trimmedValue = cellValue.trim();
                for (String keyword : keywords) {
                    if (trimmedValue.equalsIgnoreCase(keyword) || 
                        trimmedValue.contains(keyword) || 
                        keyword.contains(trimmedValue)) {
                        matchedKeywords.add(keyword);
                    }
                }
            }
        }
        
        // 检查第二行
        if (row2 != null) {
            for (Cell cell : row2) {
                if (cell == null) continue;
                String cellValue = getCellValueAsString(cell);
                if (cellValue == null || cellValue.isEmpty()) continue;
                
                String trimmedValue = cellValue.trim();
                for (String keyword : keywords) {
                    if (trimmedValue.equalsIgnoreCase(keyword) || 
                        trimmedValue.contains(keyword) || 
                        keyword.contains(trimmedValue)) {
                        matchedKeywords.add(keyword);
                    }
                }
            }
        }
        
        return matchedKeywords.size();
    }
    
    /**
     * 获取匹配的关键词列表
     */
    private java.util.List<String> getMatchedKeywords(Row row1, Row row2, String[] keywords) {
        java.util.Set<String> matchedKeywords = new java.util.HashSet<>();
        
        // 检查第一行
        if (row1 != null) {
            for (Cell cell : row1) {
                if (cell == null) continue;
                String cellValue = getCellValueAsString(cell);
                if (cellValue == null || cellValue.isEmpty()) continue;
                
                String trimmedValue = cellValue.trim();
                for (String keyword : keywords) {
                    if (trimmedValue.equalsIgnoreCase(keyword) || 
                        trimmedValue.contains(keyword) || 
                        keyword.contains(trimmedValue)) {
                        matchedKeywords.add(keyword);
                    }
                }
            }
        }
        
        // 检查第二行
        if (row2 != null) {
            for (Cell cell : row2) {
                if (cell == null) continue;
                String cellValue = getCellValueAsString(cell);
                if (cellValue == null || cellValue.isEmpty()) continue;
                
                String trimmedValue = cellValue.trim();
                for (String keyword : keywords) {
                    if (trimmedValue.equalsIgnoreCase(keyword) || 
                        trimmedValue.contains(keyword) || 
                        keyword.contains(trimmedValue)) {
                        matchedKeywords.add(keyword);
                    }
                }
            }
        }
        
        return new java.util.ArrayList<>(matchedKeywords);
    }
    
    /**
     * 读取详情表数据并保存到数据库
     * 从表头行+2开始读取，直到遇到空行或表格结束
     */
    private void readDetailTableData(Sheet sheet, DetailTableHeaderInfo headerInfo, 
                                     Integer year, String version, Integer importId) {
        log.info("开始读取详情表数据...");
        int headerRow = headerInfo.getHeaderRow();
        boolean isTwoRowHeader = headerInfo.isTwoRowHeader();
        
        java.util.Map<String, Integer> columnMap = headerInfo.getColumnMap();
        
        java.util.Map<Integer, String> allColumnHeaders = headerInfo.getColumnHeaderNames(); // 所有表头列
        
        log.info("表头信息: 表头行索引={}, 是否两行表头={}, Sheet最后一行索引={}", 
            headerRow, isTwoRowHeader, sheet.getLastRowNum());
        log.info("列映射信息: columnMap大小={}, allColumnHeaders大小={}", 
            columnMap.size(), allColumnHeaders.size());
        log.info("关键列位置: Belong to列={}, Program列={}", 
            columnMap.get("Belong to"), columnMap.get("Program"));
        
        // 从表头行的下一行开始检查，找到第一个有数据的行
        // 判断标准：Belong to列有值且不等于"Belong to"（不是表头本身），或者Program列有值
        Integer belongToCol = columnMap.get("Belong to");
        Integer programCol = columnMap.get("Program");
        
        log.info("关键列检查: belongToCol={}, programCol={}", belongToCol, programCol);
        if (belongToCol == null && programCol == null) {
            log.error("❌ 无法获取Belong to列和Program列位置，无法查找数据开始行");
            log.error("❌ columnMap内容: {}", columnMap);
            return;
        }
        
        // 从表头行的下一行开始检查（如果是一行表头，从headerRow+1开始；如果是两行表头，从headerRow+2开始）
        int startCheckRow = isTwoRowHeader ? headerRow + 2 : headerRow + 1;
        int actualDataStartRow = -1;
        
        // 检查从表头行下一行开始，找到第一个有数据的行（最多检查10行）
        log.info("从表头行下一行开始检查数据行: 开始行索引={}, 表头行索引={}, 是否两行表头={}", startCheckRow, headerRow, isTwoRowHeader);
        for (int checkRow = startCheckRow; checkRow <= Math.min(startCheckRow + 10, sheet.getLastRowNum()); checkRow++) {
            Row checkDataRow = sheet.getRow(checkRow);
            if (checkDataRow == null) {
                log.debug("检查行索引{}: 为null，继续查找...", checkRow);
                continue;
            }
            
            boolean hasData = false;
            String belongToValue = null;
            String programValue = null;
            
            if (belongToCol != null) {
                Cell belongToCell = checkDataRow.getCell(belongToCol);
                belongToValue = getCellValueAsString(belongToCell);
                if (belongToValue != null && !belongToValue.trim().isEmpty()) {
                    // 如果值不等于"Belong to"（忽略大小写），说明是数据行，不是表头
                    if (!belongToValue.trim().equalsIgnoreCase("Belong to")) {
                        hasData = true;
                    }
                }
            }
            
            if (!hasData && programCol != null) {
                Cell programCell = checkDataRow.getCell(programCol);
                programValue = getCellValueAsString(programCell);
                if (programValue != null && !programValue.trim().isEmpty()) {
                    hasData = true;
                }
            }
            
            if (hasData) {
                actualDataStartRow = checkRow;
                break;
            }
        }
        
        if (actualDataStartRow == -1) {
            log.error("❌ 未找到数据开始行！从行索引{}开始检查，但未找到有效数据行", startCheckRow);
            // 如果没找到，使用原来的计算方式作为备选
            actualDataStartRow = isTwoRowHeader ? headerRow + 3 : headerRow + 2;
            log.warn("使用备选数据开始行: {}", actualDataStartRow);
        } else {
            log.info("✅ 确定数据开始行: 行索引{}", actualDataStartRow);
        }
        
        int rowCount = 0;
        int emptyRowCount = 0;
        int savedCount = 0;
        int errorCount = 0;
        
        int lastRowNum = sheet.getLastRowNum();
        int physicalNumberOfRows = sheet.getPhysicalNumberOfRows();
        log.info("Sheet信息: getLastRowNum()={} (Excel行号={}), getPhysicalNumberOfRows()={}, 数据开始行索引={}", 
            lastRowNum, lastRowNum + 1, physicalNumberOfRows, actualDataStartRow);
        log.info("预计读取行数: {} 行 (从索引{}到索引{})", lastRowNum - actualDataStartRow + 1, actualDataStartRow, lastRowNum);
        
        for (int i = actualDataStartRow; i <= lastRowNum; i++) {
            Row dataRow = sheet.getRow(i);
            if (dataRow == null) {
                emptyRowCount++;
                // 如果是最后一行，即使为null也要检查
                if (i == lastRowNum) {
                    break;
                }
                if (emptyRowCount >= 3) {
                    break;
                }
                continue;
            }
            
            emptyRowCount = 0; // 重置空行计数
            
            // 检查该行是否为空行：必要条件 - "Belong to"和"Program"这两列都为空
            boolean isEmptyRow = true;
            
            String belongToValue = null;
            String programValue = null;
            
            if (belongToCol != null) {
                Cell belongToCell = dataRow.getCell(belongToCol);
                belongToValue = getCellValueAsString(belongToCell);
                if (belongToValue != null && !belongToValue.trim().isEmpty()) {
                    isEmptyRow = false;
                }
            }
            
            if (isEmptyRow && programCol != null) {
                Cell programCell = dataRow.getCell(programCol);
                programValue = getCellValueAsString(programCell);
                if (programValue != null && !programValue.trim().isEmpty()) {
                    isEmptyRow = false;
                }
            }
            
            if (isEmptyRow) {
                // 如果是最后一行，即使判断为空行，也要检查是否真的有数据
                // 因为可能是空行判断逻辑有问题，或者数据在最后一行
                if (i == lastRowNum) {
                    // 强制设置为非空行，继续处理
                    isEmptyRow = false;
                } else {
                    // 检查后续是否还有非空行（最多检查3行）
                    boolean hasMoreData = false;
                    for (int checkNext = i + 1; checkNext <= lastRowNum && checkNext <= i + 3; checkNext++) {
                        Row nextRow = sheet.getRow(checkNext);
                        if (nextRow != null) {
                            String nextBelongTo = null;
                            String nextProgram = null;
                            if (belongToCol != null) {
                                Cell nextBelongToCell = nextRow.getCell(belongToCol);
                                nextBelongTo = getCellValueAsString(nextBelongToCell);
                            }
                            if (programCol != null) {
                                Cell nextProgramCell = nextRow.getCell(programCol);
                                nextProgram = getCellValueAsString(nextProgramCell);
                            }
                            if ((nextBelongTo != null && !nextBelongTo.trim().isEmpty()) || 
                                (nextProgram != null && !nextProgram.trim().isEmpty())) {
                                hasMoreData = true;
                                break;
                            }
                        }
                    }
                    if (!hasMoreData) {
                        break;
                    } else {
                        continue; // 跳过该空行，继续处理下一行
                    }
                }
            }
            
            rowCount++;
            
            // 读取该行的所有列数据（使用所有表头名称，不仅仅是匹配关键词的列）
            java.util.Map<String, String> rowDataMap = new java.util.HashMap<>();
            
            // 遍历所有表头列，读取数据
            for (java.util.Map.Entry<Integer, String> entry : allColumnHeaders.entrySet()) {
                int colIndex = entry.getKey();
                String headerName = entry.getValue(); // 表头名称（可能包含"--"间隔）
                
                Cell cell = dataRow.getCell(colIndex);
                String cellValue = getCellValueAsString(cell);
                String value = (cellValue == null || cellValue.trim().isEmpty()) ? "" : cellValue.trim();
                
                // 使用表头名称作为key（包括需要间隔的列名）
                rowDataMap.put(headerName, value);
            }
            
            // 保存到数据库（所有数据都存储在JSON中）
            try {
                BudgetDetail detail = new BudgetDetail();
                detail.setYear(year);
                detail.setVersion(version);
                String detailDataJson = JSON.toJSONString(rowDataMap);
                detail.setDetailData(detailDataJson); // 所有列数据转为JSON（包括需要间隔的列名和不匹配的表头）
                detail.setExtendJson(null); // 扩展JSON字段，后续使用
                detail.setCreatedAt(LocalDateTime.now());
                
                int insertResult = budgetDetailMapper.insert(detail);
                savedCount++;
                
            } catch (Exception e) {
                errorCount++;
                log.error("❌ 保存详情数据失败，行索引: {}, year={}, version={}, 错误: {}", 
                    i, year, version, e.getMessage(), e);
                throw e;
            }
        }
        
        log.info("详情表数据读取完成: 共读取 {} 行，成功保存 {} 行到数据库", rowCount, savedCount);
        log.info("读取范围: 从索引{}到索引{} (getLastRowNum()={}, 实际Excel行号={})", 
            actualDataStartRow, lastRowNum, lastRowNum, lastRowNum + 1);
        if (errorCount > 0) {
            log.error("❌ 保存失败 {} 行", errorCount);
        }
        if (rowCount == 0) {
            log.warn("⚠️  警告：详情表数据行数为0，可能没有保存任何数据！");
        }
        if (savedCount == 0 && rowCount > 0) {
            log.error("❌ 严重错误：读取了 {} 行数据，但保存数量为0！", rowCount);
        }
    }
    
    /**
     * 按Belong to分组汇总详情数据，保存到budget_year表
     * SQL逻辑：select belong to, sum(SubTot ($)) from 该次导入的详情数据集 group by Belong to
     * 
     * @param year 年份
     * @param version 版本号
     * @param exchangeRate 汇率
     */
    private void aggregateDetailDataByBelongTo(Integer year, String version, BigDecimal exchangeRate) {
        log.info("==================== 开始按Belong to分组汇总 ====================");
        log.info("年份: {}, 版本: {}, 汇率: {}", year, version, exchangeRate);
        
        try {
            // 1. 查询该次导入的所有详情数据
            QueryWrapper<BudgetDetail> wrapper = new QueryWrapper<>();
            wrapper.eq("year", year);
            wrapper.eq("version", version);
            List<BudgetDetail> detailList = budgetDetailMapper.selectList(wrapper);
            
            
            if (detailList.isEmpty()) {
                log.warn("未找到详情数据，跳过汇总");
                return;
            }
            
            // 2. 解析JSON，按Belong to分组，对SubTot ($)求和
            // 使用Map存储：belongTo -> sum(SubTot ($))
            java.util.Map<String, BigDecimal> belongToSumMap = new java.util.HashMap<>();
            // 记录每个分组包含的原始数据条数，用于调试
            java.util.Map<String, Integer> belongToCountMap = new java.util.HashMap<>();
            
            for (BudgetDetail detail : detailList) {
                String detailDataJson = detail.getDetailData();
                if (detailDataJson == null || detailDataJson.trim().isEmpty()) {
                    continue;
                }
                
                try {
                    // 解析JSON
                    java.util.Map<String, Object> dataMap = JSON.parseObject(detailDataJson, 
                        new com.alibaba.fastjson.TypeReference<java.util.Map<String, Object>>() {});
                    
                    // 查找Belong to字段（忽略大小写）
                    String belongTo = null;
                    String subTotKey = null;
                    BigDecimal subTotValue = null;
                    
                    for (String key : dataMap.keySet()) {
                        // 查找Belong to（忽略大小写）
                        if (belongTo == null && key != null && key.trim().equalsIgnoreCase("Belong to")) {
                            belongTo = key;
                        }
                        // 查找SubTot ($)（忽略大小写，可能包含空格）
                        if (subTotKey == null && key != null) {
                            String normalizedKey = key.trim().replaceAll("\\s+", " ");
                            if (normalizedKey.equalsIgnoreCase("SubTot ($)") || 
                                normalizedKey.equalsIgnoreCase("SubTot($)") ||
                                normalizedKey.toLowerCase().contains("subtot") && normalizedKey.contains("$")) {
                                subTotKey = key;
                            }
                        }
                    }
                    
                    // 提取Belong to值
                    String belongToValue = null;
                    if (belongTo != null) {
                        Object belongToObj = dataMap.get(belongTo);
                        if (belongToObj != null) {
                            belongToValue = belongToObj.toString().trim();
                        }
                    }
                    
                    // 提取SubTot ($)值
                    if (subTotKey != null) {
                        Object subTotObj = dataMap.get(subTotKey);
                        if (subTotObj != null) {
                            try {
                                String subTotStr = subTotObj.toString().trim();
                                // 移除可能的货币符号和逗号
                                subTotStr = subTotStr.replace("$", "").replace(",", "").replace(" ", "");
                                if (!subTotStr.isEmpty()) {
                                    // 保持完整精度，不提前四舍五入
                                    // 根据财务计算规范：内部计算全程用BigDecimal，不要提前setScale
                                    subTotValue = new BigDecimal(subTotStr);
                                }
                            } catch (Exception e) {
                                // 解析失败，跳过该条数据
                            }
                        }
                    }
                    
                    // 如果Belong to为空，跳过
                    if (belongToValue == null || belongToValue.isEmpty()) {
                        continue;
                    }
                    
                    // 如果SubTot ($)为空或0，跳过
                    if (subTotValue == null || subTotValue.compareTo(BigDecimal.ZERO) == 0) {
                        continue;
                    }
                    
                    // 标准化belongToValue作为Map的key，确保相同值能正确分组
                    // 统一处理：trim、去除多余空格、统一大小写（可选，根据业务需求决定）
                    String normalizedBelongTo = belongToValue.trim()
                        .replaceAll("\\s+", " ")  // 多个空格替换为单个空格
                        .trim();
                    // 注意：如果业务上需要区分大小写，可以去掉toLowerCase()
                    // 如果业务上不需要区分大小写，使用toLowerCase()可以确保分组正确
                    // 这里先不统一大小写，保持原始值的大小写，但去除多余空格
                    
                    // 累加到Map中（使用标准化后的key）
                    BigDecimal currentSum = belongToSumMap.getOrDefault(normalizedBelongTo, BigDecimal.ZERO);
                    BigDecimal newSum = currentSum.add(subTotValue);
                    belongToSumMap.put(normalizedBelongTo, newSum);
                    
                    // 记录该分组包含的数据条数
                    int count = belongToCountMap.getOrDefault(normalizedBelongTo, 0);
                    belongToCountMap.put(normalizedBelongTo, count + 1);
                    
                } catch (Exception e) {
                    log.warn("解析JSON失败，id: {}, 错误: {}", detail.getId(), e.getMessage());
                }
            }
            
            log.info("分组汇总完成，共 {} 个Belong to分组", belongToSumMap.size());
            
            // 输出分组统计信息
            for (java.util.Map.Entry<String, BigDecimal> entry : belongToSumMap.entrySet()) {
                String belongTo = entry.getKey();
                BigDecimal sum = entry.getValue();
                int count = belongToCountMap.getOrDefault(belongTo, 0);
                log.info("分组统计: belongTo={}, 包含{}条原始数据, 汇总金额={}", belongTo, count, sum);
            }
            
            // 3. 保存到budget_year表
            // 根据财务计算规范：保持完整精度，不提前四舍五入
            // 数据库字段类型为DECIMAL(18,2)或DECIMAL(18,4)，可以存储完整精度
            int savedCount = 0;
            for (java.util.Map.Entry<String, BigDecimal> entry : belongToSumMap.entrySet()) {
                String belongToValue = entry.getKey();
                // 保持累加结果的完整精度，不进行四舍五入
                BigDecimal subTotalUsd = entry.getValue();
                // RMB计算也保持完整精度
                BigDecimal subTotalRmb = subTotalUsd.multiply(exchangeRate);
                int dataCount = belongToCountMap.getOrDefault(belongToValue, 0);
                
                BudgetYear budgetYear = new BudgetYear();
                budgetYear.setYear(year);
                budgetYear.setVersion(version);
                budgetYear.setMainCategory("BOM mtl"); // 固定值
                budgetYear.setSubCategory(belongToValue); // belong to的值（标准化后的值）
                // 保持完整精度，不提前四舍五入
                // 数据库字段类型为DECIMAL，可以存储完整精度
                budgetYear.setSubTotalUsd(subTotalUsd);
                budgetYear.setSubTotalRmb(subTotalRmb);
                budgetYear.setExchangeRate(exchangeRate);
                budgetYear.setStatus("已导入");
                budgetYear.setCreatedAt(LocalDateTime.now());
                
                budgetYearMapper.insert(budgetYear);
                savedCount++;
                
                log.info("保存汇总数据: belongTo={}, 包含{}条原始数据, subTotalUsd={}, subTotalRmb={}", 
                    belongToValue, dataCount, subTotalUsd, subTotalRmb);
            }
            
            log.info("========================================");
            log.info("==================== 分组汇总完成 ====================");
            log.info("✅ 共保存 {} 条汇总数据到budget_year表", savedCount);
            log.info("================================================================");
            
        } catch (Exception e) {
            log.error("❌ 按Belong to分组汇总失败", e);
            // 不抛出异常，避免影响主流程
        }
    }
    
    /**
     * 搜索"辅耗材"并添加主数据
     * 在Excel中模糊搜索"辅耗材"，获取该单元格右侧（列+1）的单元格内容，
     * 将该值像group by belong to一样添加一条主数据到budget_year表，Category设置为"bom mtl"
     * 
     * @param sheet Excel工作表
     * @param year 年份
     * @param version 版本号
     * @param exchangeRate 汇率
     */
    private void addAuxiliaryMaterialData(Sheet sheet, Integer year, String version, BigDecimal exchangeRate) {
        log.info("==================== 开始搜索辅耗材 ====================");
        log.info("年份: {}, 版本: {}, 汇率: {}", year, version, exchangeRate);
        
        try {
            // 搜索包含"辅耗材"的单元格
            String searchText = "辅耗材";
            Cell foundCell = null;
            int foundRowIndex = -1;
            int foundColIndex = -1;
            String foundCellValue = null; // 保存包含'辅耗材'的单元格的值
            
            // 遍历所有行和列，查找包含"辅耗材"的单元格
            for (Row row : sheet) {
                if (row == null) continue;
                
                for (Cell cell : row) {
                    if (cell == null) continue;
                    
                    // 使用DataFormatter获取显示值
                    String cellValue = dataFormatter.formatCellValue(cell);
                    if (cellValue != null && cellValue.contains(searchText)) {
                        foundCell = cell;
                        foundRowIndex = row.getRowNum();
                        foundColIndex = cell.getColumnIndex();
                        foundCellValue = cellValue; // 保存包含'辅耗材'的单元格的值
                        log.info("找到包含'{}'的单元格: 行={}, 列={}, 值={}", 
                            searchText, foundRowIndex + 1, foundColIndex + 1, foundCellValue);
                        break;
                    }
                }
                
                if (foundCell != null) {
                    break;
                }
            }
            
            if (foundCell == null || foundCellValue == null || foundCellValue.trim().isEmpty()) {
                log.warn("未找到包含'{}'的单元格或单元格值为空，跳过辅耗材数据处理", searchText);
                return;
            }
            
            // 获取右侧单元格（列+1）的内容
            Row row = sheet.getRow(foundRowIndex);
            if (row == null) {
                log.warn("无法获取行 {}，跳过辅耗材数据处理", foundRowIndex + 1);
                return;
            }
            
            int rightColIndex = foundColIndex + 1;
            Cell rightCell = row.getCell(rightColIndex);
            
            if (rightCell == null) {
                log.warn("右侧单元格（列 {}）为空，跳过辅耗材数据处理", rightColIndex + 1);
                return;
            }
            
            // 获取右侧单元格的值
            String rightCellValue = dataFormatter.formatCellValue(rightCell);
            log.info("右侧单元格（列 {}）的值: {}", rightColIndex + 1, rightCellValue);
            
            if (rightCellValue == null || rightCellValue.trim().isEmpty()) {
                log.warn("右侧单元格的值为空，跳过辅耗材数据处理");
                return;
            }
            
            // 尝试将右侧单元格的值转换为数字（作为SubTot ($)）
            BigDecimal subTotalUsd = null;
            try {
                String cleanValue = rightCellValue.trim()
                    .replace("$", "")
                    .replace(",", "")
                    .replace(" ", "");
                if (!cleanValue.isEmpty()) {
                    subTotalUsd = new BigDecimal(cleanValue);
                }
            } catch (Exception e) {
                log.warn("无法将右侧单元格的值转换为数字: {}, 错误: {}", rightCellValue, e.getMessage());
                // 如果无法转换为数字，使用0
                subTotalUsd = BigDecimal.ZERO;
            }
            
            // 如果值为0或负数，跳过
            if (subTotalUsd == null || subTotalUsd.compareTo(BigDecimal.ZERO) <= 0) {
                log.warn("右侧单元格的值无效（{}），跳过辅耗材数据处理", subTotalUsd);
                return;
            }
            
            // 计算RMB值
            BigDecimal subTotalRmb = subTotalUsd.multiply(exchangeRate);
            
            // 保存到budget_year表
            BudgetYear budgetYear = new BudgetYear();
            budgetYear.setYear(year);
            budgetYear.setVersion(version);
            budgetYear.setMainCategory("BOM mtl"); // 固定值
            budgetYear.setSubCategory(foundCellValue.trim()); // 包含'辅耗材'的单元格的值作为SubCategory
            budgetYear.setSubTotalUsd(subTotalUsd); // 右侧单元格（列+1）的值作为SubTotalUsd
            budgetYear.setSubTotalRmb(subTotalRmb);
            budgetYear.setExchangeRate(exchangeRate);
            budgetYear.setStatus("已导入");
            budgetYear.setCreatedAt(LocalDateTime.now());
            
            budgetYearMapper.insert(budgetYear);
            
            log.info("✅ 成功保存辅耗材数据: year={}, version={}, mainCategory={}, subCategory={}, subTotalUsd={}, subTotalRmb={}", 
                year, version, "BOM mtl", foundCellValue.trim(), subTotalUsd, subTotalRmb);
            log.info("================================================================");
            log.info("==================== 辅耗材数据处理完成 ====================");
            log.info("================================================================");
            
        } catch (Exception e) {
            log.error("❌ 搜索辅耗材并添加主数据失败", e);
            // 不抛出异常，避免影响主流程
        }
    }
    
    /**
     * 从Sheet生成HTML文件（用于调试查看读取到的内容）
     */
    private void generateHtmlFromSheet(Sheet sheet, String originalFileName) throws Exception {
        log.info("开始生成HTML文件...");
        
        // 先扫描整个表格，确定实际有数据的行列范围
        DataRange dataRange = getDataRange(sheet);
        
        if (dataRange == null || dataRange.isEmpty()) {
            log.warn("工作表 {} 没有数据，跳过HTML生成", sheet.getSheetName());
            return;
        }
        
        log.info("工作表 {} 数据范围: 行[{}-{}], 列[{}-{}]", 
            sheet.getSheetName(), 
            dataRange.minRow, dataRange.maxRow, 
            dataRange.minCol, dataRange.maxCol);
        
        // 生成HTML表格内容
        StringBuilder htmlTableContent = new StringBuilder();
        int rowCount = dataRange.maxRow - dataRange.minRow + 1;
        int colCount = dataRange.maxCol - dataRange.minCol + 1;
        
        if (rowCount > 0 && colCount > 0) {
            htmlTableContent.append("<table>\n");
            
            // 表头行：左上角 + 列标题（A, B, C...）
            htmlTableContent.append("<tr>");
            htmlTableContent.append("<th class=\"corner\"></th>");
            for (int col = dataRange.minCol; col <= dataRange.maxCol; col++) {
                htmlTableContent.append("<th class=\"col-header\">")
                    .append(escapeHtml(getColumnName(col)))
                    .append("</th>");
            }
            htmlTableContent.append("</tr>\n");
            
            // 数据行（只输出有数据的行范围）
            int rowNumber = 0;
            for (int rowIndex = dataRange.minRow; rowIndex <= dataRange.maxRow; rowIndex++) {
                Row row = sheet.getRow(rowIndex);
                rowNumber++;
                
                htmlTableContent.append("<tr>");
                // 行号
                htmlTableContent.append("<td class=\"row-header\">").append(rowNumber).append("</td>");
                
                // 数据单元格
                for (int col = dataRange.minCol; col <= dataRange.maxCol; col++) {
                    Cell cell = row != null ? row.getCell(col) : null;
                    String value = cell != null ? getCellValueForHtml(cell) : "";
                    String cellClass = isNumericForHtml(value) ? "number" : "text";
                    htmlTableContent.append("<td class=\"").append(cellClass).append("\">")
                        .append(escapeHtml(value))
                        .append("</td>");
                }
                htmlTableContent.append("</tr>\n");
            }
            
            htmlTableContent.append("</table>\n");
        }
        
        // 生成完整的HTML文档
        String htmlContent = generateFullHtml(htmlTableContent.toString(), originalFileName);
        
        // 保存HTML文档到本地文件
        saveHtmlToFile(htmlContent, originalFileName);
        
        log.info("✅ HTML文件生成完成");
    }
    
    /**
     * 扫描整个工作表，确定实际有数据的行列范围
     */
    private DataRange getDataRange(Sheet sheet) {
        int minRow = Integer.MAX_VALUE;
        int maxRow = -1;
        int minCol = Integer.MAX_VALUE;
        int maxCol = -1;
        
        boolean hasData = false;
        
        // 扫描所有行
        for (Row row : sheet) {
            if (row == null) {
                continue;
            }
            
            boolean rowHasData = false;
            int rowMinCol = Integer.MAX_VALUE;
            int rowMaxCol = -1;
            
            // 扫描该行的所有单元格
            for (Cell cell : row) {
                if (cell == null) {
                    continue;
                }
                
                String value = getCellValueForHtml(cell);
                // 只统计非空单元格
                if (value != null && !value.trim().isEmpty()) {
                    rowHasData = true;
                    int colIndex = cell.getColumnIndex();
                    rowMinCol = Math.min(rowMinCol, colIndex);
                    rowMaxCol = Math.max(rowMaxCol, colIndex);
                }
            }
            
            // 如果该行有数据，更新范围
            if (rowHasData) {
                hasData = true;
                int rowIndex = row.getRowNum();
                minRow = Math.min(minRow, rowIndex);
                maxRow = Math.max(maxRow, rowIndex);
                minCol = Math.min(minCol, rowMinCol);
                maxCol = Math.max(maxCol, rowMaxCol);
            }
        }
        
        if (!hasData) {
            return null;
        }
        
        return new DataRange(minRow, maxRow, minCol, maxCol);
    }
    
    /**
     * 数据范围类
     */
    private static class DataRange {
        int minRow;
        int maxRow;
        int minCol;
        int maxCol;
        
        DataRange(int minRow, int maxRow, int minCol, int maxCol) {
            this.minRow = minRow;
            this.maxRow = maxRow;
            this.minCol = minCol;
            this.maxCol = maxCol;
        }
        
        boolean isEmpty() {
            return minRow > maxRow || minCol > maxCol;
        }
    }
    
    /**
     * 获取单元格的值（用于HTML显示）
     * 使用DataFormatter读取显示值（formatted value），这才是Excel中实际看到的内容
     * 
     * 注意：始终使用显示值，不使用原始值（cell.getStringCellValue()等）
     */
    private String getCellValueForHtml(Cell cell) {
        if (cell == null) {
            return "";
        }
        
        // 使用DataFormatter获取显示值（formatted value）
        // 这才是Excel中实际看到的内容，而不是原始存储值
        // 例如：原始值可能是"Exchange Rate"，但显示值是"汇率"
        try {
            String displayValue = dataFormatter.formatCellValue(cell);
            
            // 记录包含"汇率"或"Exchange Rate"的单元格（用于调试）
            if (displayValue != null && (displayValue.contains("汇率") || displayValue.contains("Exchange Rate"))) {
                CellType cellType = cell.getCellType();
                log.info("单元格 [行{}列{}]: 显示值='{}', 原始类型={}", 
                    cell.getRowIndex() + 1, cell.getColumnIndex() + 1, displayValue, cellType);
                
                // 如果是公式，也记录公式内容
                if (cellType == CellType.FORMULA) {
                    try {
                        String formula = cell.getCellFormula();
                        log.info("  公式内容: ={}", formula);
                    } catch (Exception e) {
                        // 忽略
                    }
                }
            }
            
            return displayValue != null ? displayValue : "";
        } catch (Exception e) {
            log.warn("格式化单元格失败 [行{}列{}]: {}", 
                cell.getRowIndex() + 1, cell.getColumnIndex() + 1, e.getMessage());
            // 如果格式化失败，返回空字符串（不使用原始值）
            return "";
        }
    }
    
    /**
     * 判断字符串是否为数值（用于HTML）
     * 使用 BigDecimal 进行验证，确保财务计算的精确性
     */
    private boolean isNumericForHtml(String str) {
        if (str == null || str.isEmpty() || str.equals("-")) {
            return false;
        }
        // 移除千分位逗号和负号后判断
        String cleaned = str.replace(",", "").replace("-", "");
        if (cleaned.isEmpty()) {
            return false;
        }
        try {
            // 使用 BigDecimal 验证，而不是 double，确保财务计算的精确性
            new BigDecimal(cleaned);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }
    
    /**
     * 保存HTML文档到本地文件
     */
    private void saveHtmlToFile(String htmlContent, String originalFileName) throws Exception {
        // 创建输出目录
        Path outputPath = Paths.get(mdOutputDirectory);
        if (autoCreateDir && !Files.exists(outputPath)) {
            Files.createDirectories(outputPath);
            log.info("创建输出目录: {}", outputPath.toAbsolutePath());
        }
        
        // 生成文件名：原文件名_时间戳.html
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        String baseFileName = originalFileName != null ? originalFileName.replaceFirst("[.][^.]+$", "") : "excel";
        String htmlFileName = String.format("%s_%s.html", baseFileName, timestamp);
        
        // 保存HTML文件
        Path htmlFilePath = outputPath.resolve(htmlFileName);
        Files.write(htmlFilePath, htmlContent.getBytes("UTF-8"));
        log.info("✅ HTML文档已保存到: {}", htmlFilePath.toAbsolutePath());
    }
    
    /**
     * 生成完整的HTML文档
     */
    private String generateFullHtml(String tableContent, String fileName) {
        StringBuilder html = new StringBuilder();
        
        html.append("<!DOCTYPE html>\n");
        html.append("<html lang=\"zh-CN\">\n");
        html.append("<head>\n");
        html.append("    <meta charset=\"UTF-8\">\n");
        html.append("    <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\">\n");
        html.append("    <title>").append(escapeHtml(fileName != null ? fileName : "Excel")).append("</title>\n");
        html.append("    <style>\n");
        html.append(getHtmlStyle());
        html.append("    </style>\n");
        html.append("</head>\n");
        html.append("<body>\n");
        html.append("<div class=\"excel-container\">\n");
        html.append("<div class=\"table-wrapper\">\n");
        html.append(tableContent);
        html.append("</div>\n");
        html.append("</div>\n");
        html.append("</body>\n");
        html.append("</html>");
        
        return html.toString();
    }
    
    /**
     * 获取Excel风格的HTML样式
     */
    private String getHtmlStyle() {
        return "* {\n" +
                "    margin: 0;\n" +
                "    padding: 0;\n" +
                "    box-sizing: border-box;\n" +
                "}\n" +
                "body {\n" +
                "    font-family: 'Segoe UI', Tahoma, Geneva, Verdana, sans-serif;\n" +
                "    background: #f0f0f0;\n" +
                "    padding: 20px;\n" +
                "}\n" +
                ".excel-container {\n" +
                "    background: white;\n" +
                "    box-shadow: 0 2px 10px rgba(0,0,0,0.1);\n" +
                "    border-radius: 4px;\n" +
                "    overflow: hidden;\n" +
                "}\n" +
                ".table-wrapper {\n" +
                "    overflow: auto;\n" +
                "    max-height: 90vh;\n" +
                "    position: relative;\n" +
                "}\n" +
                "table {\n" +
                "    border-collapse: collapse;\n" +
                "    width: 100%;\n" +
                "    background: white;\n" +
                "    font-size: 11px;\n" +
                "}\n" +
                "th.row-header,\n" +
                "td.row-header {\n" +
                "    background: #f8f9fa;\n" +
                "    color: #666;\n" +
                "    text-align: center;\n" +
                "    font-weight: 600;\n" +
                "    min-width: 40px;\n" +
                "    border-right: 2px solid #d0d0d0;\n" +
                "    position: sticky;\n" +
                "    left: 0;\n" +
                "    z-index: 2;\n" +
                "    font-size: 10px;\n" +
                "}\n" +
                "th.col-header {\n" +
                "    background: #f8f9fa;\n" +
                "    color: #666;\n" +
                "    text-align: center;\n" +
                "    font-weight: 600;\n" +
                "    padding: 6px 8px;\n" +
                "    border: 1px solid #d0d0d0;\n" +
                "    position: sticky;\n" +
                "    top: 0;\n" +
                "    z-index: 1;\n" +
                "    font-size: 11px;\n" +
                "}\n" +
                "th.corner {\n" +
                "    background: #f8f9fa;\n" +
                "    border: 1px solid #d0d0d0;\n" +
                "    border-right: 2px solid #d0d0d0;\n" +
                "    position: sticky;\n" +
                "    left: 0;\n" +
                "    top: 0;\n" +
                "    z-index: 3;\n" +
                "}\n" +
                "td {\n" +
                "    padding: 4px 8px;\n" +
                "    border: 1px solid #e0e0e0;\n" +
                "    min-width: 80px;\n" +
                "    max-width: 300px;\n" +
                "    white-space: nowrap;\n" +
                "    overflow: hidden;\n" +
                "    text-overflow: ellipsis;\n" +
                "    font-family: 'Calibri', 'Arial', sans-serif;\n" +
                "    font-size: 11px;\n" +
                "    color: #000;\n" +
                "}\n" +
                "td.number {\n" +
                "    text-align: right;\n" +
                "    font-family: 'Consolas', 'Courier New', monospace;\n" +
                "}\n" +
                "td.text {\n" +
                "    text-align: left;\n" +
                "}\n" +
                "tr:hover td {\n" +
                "    background: #f0f8ff;\n" +
                "}\n" +
                "td:hover {\n" +
                "    outline: 2px solid #4285f4;\n" +
                "    outline-offset: -1px;\n" +
                "    cursor: cell;\n" +
                "}\n";
    }
    
    /**
     * 转义HTML特殊字符
     */
    private String escapeHtml(String text) {
        if (text == null) return "";
        return text.replace("&", "&amp;")
                   .replace("<", "&lt;")
                   .replace(">", "&gt;")
                   .replace("\"", "&quot;")
                   .replace("'", "&#39;");
    }
}

