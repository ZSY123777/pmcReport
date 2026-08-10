package com.poi.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.poi.entity.LPlanBasicData;
import com.poi.entity.LPlanBom;
import com.poi.entity.LPlanPcba;
import com.poi.mapper.LPlanBasicDataMapper;
import com.poi.mapper.LPlanBomMapper;
import com.poi.mapper.LPlanPcbaMapper;
import com.poi.service.LPlanBomService;
import com.poi.service.HistoryAsyncService;
import com.poi.util.LPlanWeekHeaderKeys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * LPlan BOM清单服务实现类
 */
@Slf4j
@Service
public class LPlanBomServiceImpl implements LPlanBomService {

    @Autowired
    private LPlanBomMapper bomMapper;
    
    @Autowired
    private HistoryAsyncService historyAsyncService;

    @Autowired
    private LPlanBasicDataMapper basicDataMapper;

    @Autowired
    private LPlanPcbaMapper pcbaMapper;

    /** 月份列名（与前端一致）：Jan-xx … Dec-xx */
    private static final String[] MONTH_LABELS = {"Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};

    /** 光学基础数据 48 周 getter 方法名（与 LPlanBasicData 字段顺序一致） */
    private static final String[] BASIC_PERIOD_GETTERS = {
            "getPeriod01010107", "getPeriod01080114", "getPeriod01150121", "getPeriod01220131",
            "getPeriod02010207", "getPeriod02080214", "getPeriod02150221", "getPeriod02220228",
            "getPeriod03010307", "getPeriod03080314", "getPeriod03150321", "getPeriod03220331",
            "getPeriod04010407", "getPeriod04080414", "getPeriod04150421", "getPeriod04220430",
            "getPeriod05010507", "getPeriod05080514", "getPeriod05150521", "getPeriod05220531",
            "getPeriod06010607", "getPeriod06080614", "getPeriod06150621", "getPeriod06220630",
            "getPeriod07010707", "getPeriod07080714", "getPeriod07150721", "getPeriod07220731",
            "getPeriod08010807", "getPeriod08080814", "getPeriod08150821", "getPeriod08220831",
            "getPeriod09010907", "getPeriod09080914", "getPeriod09150921", "getPeriod09220930",
            "getPeriod10011007", "getPeriod10081014", "getPeriod10151021", "getPeriod10221031",
            "getPeriod11011107", "getPeriod11081114", "getPeriod11151121", "getPeriod11221130",
            "getPeriod12011207", "getPeriod12081214", "getPeriod12151221", "getPeriod12221231"
    };

    
    /**
     * 批次数据封装类，用于多线程并行处理
     */
    private static class BatchData {
        int batchIndex;
        int totalBatches;
        List<LPlanBomMapper.CompositeKey> compositeKeys;
        LinkedHashMap<String, Map<String, Object>> validDataMap;
        LocalDateTime baseTime;
        int startOrderIndex;
        Integer year; // 年份（与光学投产一致）
        
        BatchData(int batchIndex, int totalBatches, List<LPlanBomMapper.CompositeKey> compositeKeys,
                  LinkedHashMap<String, Map<String, Object>> validDataMap, LocalDateTime baseTime, int startOrderIndex, Integer year) {
            this.batchIndex = batchIndex;
            this.totalBatches = totalBatches;
            this.compositeKeys = compositeKeys;
            this.validDataMap = validDataMap;
            this.baseTime = baseTime;
            this.startOrderIndex = startOrderIndex;
            this.year = year;
        }
    }
    
    /**
     * 截断字符串到指定最大长度
     * @param value 原始字符串
     * @param maxLength 最大长度
     * @return 截断后的字符串
     */
    private String truncateString(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        if (value.length() <= maxLength) {
            return value;
        }
        // 如果超过最大长度，截断并记录警告
        String truncated = value.substring(0, maxLength);
        log.warn("字段值被截断，原始长度: {}, 截断后长度: {}, 截断值: {}", 
                value.length(), maxLength, truncated);
        return truncated;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> saveBomData(List<Map<String, Object>> dataList, Integer year) {
        long startTime = System.currentTimeMillis();
        int totalInput = dataList != null ? dataList.size() : 0;
        log.info("[BOM-IMPORT] saveBomData start, totalInput={}, year={}", totalInput, year);
        if (year == null) {
            Map<String, Object> result = new HashMap<>();
            result.put("insertCount", 0);
            result.put("updateCount", 0);
            result.put("failCount", totalInput);
            result.put("failMessages", Collections.singletonList("年份不能为空"));
            result.put("total", totalInput);
            result.put("totalBatches", 0);
            result.put("duplicateSkipCount", 0);
            return result;
        }

        // 使用线程安全的计数器
        AtomicInteger insertCount = new AtomicInteger(0);
        AtomicInteger updateCount = new AtomicInteger(0);
        AtomicInteger failCount = new AtomicInteger(0);
        AtomicInteger duplicateSkipTotal = new AtomicInteger(0);
        List<String> failMessages = Collections.synchronizedList(new ArrayList<>());
        
        // 分批处理，每批500条数据，避免数据量过大导致超时或内存问题（逻辑批次）
        int batchSize = 500;
        int totalBatches = (int) Math.ceil((double) dataList.size() / batchSize);
        
        // 获取导入序号，用于确保导入顺序
        LocalDateTime baseTime = LocalDateTime.now();
        int globalOrderIndex = 0; // 全局 orderIndex 计数器，用于预分配
        
        // 全局去重：在所有批次间进行去重，确保按从上到下的顺序，保留第一条出现的记录
        Map<String, List<Integer>> globalDuplicateKeyMap = new ConcurrentHashMap<>(); // 使用线程安全的 Map
        Map<String, Integer> globalDuplicateSkipCount = new ConcurrentHashMap<>();
        
        // 第一步：先完成所有批次的验证和去重（单线程，因为需要全局去重）
        List<BatchData> batchDataList = new ArrayList<>();
        for (int batchIndex = 0; batchIndex < totalBatches; batchIndex++) {
            long stepStart = System.currentTimeMillis();
            int start = batchIndex * batchSize;
            int end = Math.min(start + batchSize, dataList.size());
            List<Map<String, Object>> batchData = new ArrayList<>(dataList.subList(start, end));
            
            // 第一步：验证数据并构建复合主键列表，同时检测重复的复合主键
            // 使用 LinkedHashMap 保持插入顺序，确保按从上到下的顺序处理
            List<LPlanBomMapper.CompositeKey> compositeKeys = new ArrayList<>();
            LinkedHashMap<String, Map<String, Object>> validDataMap = new LinkedHashMap<>();
            Map<String, Integer> batchDuplicateSkipCount = new HashMap<>(); // 本批次被跳过的重复数据数量
            int currentRowIndex = start;
            
            // 第一步：构建复合主键 & 全局去重（Java 内存操作）
            for (int i = 0; i < batchData.size(); i++) {
                Map<String, Object> data = batchData.get(i);
                currentRowIndex = start + i + 1; // 1-based行号
                
                try {
                    // 获取复合主键字段，允许为空，使用空字符串作为默认值
                    // 使用 String.valueOf 确保类型转换正确，避免类型不匹配问题
                    String factory = data.get("factory") != null ? String.valueOf(data.get("factory")).trim() : "";
                    String projectListName = data.get("projectListName") != null ? String.valueOf(data.get("projectListName")).trim() : "";
                    String model = data.get("model") != null ? String.valueOf(data.get("model")).trim() : "";
                    String projectCode = data.get("projectCode") != null ? String.valueOf(data.get("projectCode")).trim() : "";
                    String parentPn = data.get("parentPn") != null ? String.valueOf(data.get("parentPn")).trim() : "";
                    String bomPn = data.get("bomPn") != null ? String.valueOf(data.get("bomPn")).trim() : "";
                    String version = data.get("version") != null ? String.valueOf(data.get("version")).trim() : "";

                    // 不再验证字段是否为空，允许空值导入
                    // 构建复合主键（即使为空也使用空字符串）
                    String key = factory + "|" + projectListName + "|" + model + "|" + projectCode + "|" + parentPn + "|" + bomPn + "|" + version;
                    
                    // 检测重复的复合主键（全局检测，跨批次去重）
                    if (globalDuplicateKeyMap.containsKey(key)) {
                        // 如果已经存在（可能是本批次内重复，也可能是跨批次重复），添加当前行号到重复列表，但跳过当前数据（保留第一条）
                        globalDuplicateKeyMap.get(key).add(currentRowIndex);
                        globalDuplicateSkipCount.put(key, globalDuplicateSkipCount.getOrDefault(key, 0) + 1);
                        batchDuplicateSkipCount.put(key, batchDuplicateSkipCount.getOrDefault(key, 0) + 1);
                        duplicateSkipTotal.incrementAndGet();
                        
                        // 跳过重复数据，不添加到 validDataMap 和 compositeKeys
                        continue;
                    } else {
                        // 第一次出现（全局第一次），初始化列表并记录行号
                        globalDuplicateKeyMap.put(key, new ArrayList<>());
                        globalDuplicateKeyMap.get(key).add(currentRowIndex);
                        // 只有第一次出现时才添加到 compositeKeys 和 validDataMap，保持顺序
                        compositeKeys.add(new LPlanBomMapper.CompositeKey(factory, projectListName, model, projectCode, parentPn, bomPn, version));
                        validDataMap.put(key, data);
                    }
                } catch (Exception e) {
                    log.error("验证BOM数据失败，第{}条数据", currentRowIndex, e);
                    failCount.incrementAndGet();
                    failMessages.add("第" + currentRowIndex + "条数据: " + e.getMessage());
                }
            }
            long step1Cost = System.currentTimeMillis() - stepStart;
            log.info("[BOM-IMPORT] step1 validate+dedup batch {}/{} cost={}ms, uniqueKeys={}",
                    batchIndex + 1, totalBatches, step1Cost, compositeKeys.size());
            
            if (compositeKeys.isEmpty()) {
                log.warn("第 {}/{} 批数据中没有有效数据", batchIndex + 1, totalBatches);
                continue;
            }
            
            // 为该批次预分配 orderIndex 范围，确保顺序正确
            int batchStartOrderIndex = globalOrderIndex;
            globalOrderIndex += compositeKeys.size(); // 更新全局计数器
            
            // 收集批次数据，准备并行处理
            batchDataList.add(new BatchData(batchIndex, totalBatches, compositeKeys, validDataMap, baseTime, batchStartOrderIndex, year));
        }
        
        // 第二步：按批次顺序串行处理，确保导入顺序与前端弹窗顺序一致
        // 虽然串行执行会慢一些，但能保证批次1全部完成后再执行批次2，确保数据插入顺序
        for (BatchData batchData : batchDataList) {
            processBatch(batchData, insertCount, updateCount, failCount, failMessages);
        }
        
        Map<String, Object> result = new HashMap<>();
        result.put("insertCount", insertCount.get());
        result.put("updateCount", updateCount.get());
        result.put("failCount", failCount.get());
        result.put("failMessages", failMessages);
        result.put("total", dataList.size());
        result.put("totalBatches", totalBatches);
        result.put("duplicateSkipCount", duplicateSkipTotal.get()); // 被跳过的重复数据数量

        long cost = System.currentTimeMillis() - startTime;
        log.info("[BOM-IMPORT] saveBomData finished, totalInput={}, insertCount={}, updateCount={}, failCount={}, batches={}, cost={}ms",
                totalInput, insertCount.get(), updateCount.get(), failCount.get(), totalBatches, cost);

        return result;
    }
    
    /**
     * 处理单个批次的数据（step2-step5），用于多线程并行执行
     */
    private void processBatch(BatchData batchData, AtomicInteger insertCount, AtomicInteger updateCount,
                               AtomicInteger failCount, List<String> failMessages) {
        long stepStart = System.currentTimeMillis();
        int batchIndex = batchData.batchIndex;
        int totalBatches = batchData.totalBatches;
        List<LPlanBomMapper.CompositeKey> compositeKeys = batchData.compositeKeys;
        LinkedHashMap<String, Map<String, Object>> validDataMap = batchData.validDataMap;
        LocalDateTime baseTime = batchData.baseTime;
        int startOrderIndex = batchData.startOrderIndex;
        int localOrderIndex = 0;
        Integer year = batchData.year;
        
        // 第二步：批量查询已存在的记录（按年+复合主键，分批查询）
        Map<String, LPlanBom> existingMap = new HashMap<>();
        int queryBatchSize = 250;
        int queryBatchCount = (int) Math.ceil((double) compositeKeys.size() / queryBatchSize);
        
        for (int q = 0; q < queryBatchCount; q++) {
            int queryStart = q * queryBatchSize;
            int queryEnd = Math.min(queryStart + queryBatchSize, compositeKeys.size());
            List<LPlanBomMapper.CompositeKey> queryBatch = compositeKeys.subList(queryStart, queryEnd);
            
            try {
                List<LPlanBom> existingRecords = bomMapper.selectByCompositeKeys(queryBatch, year);
                for (LPlanBom bom : existingRecords) {
                    String key = bom.getFactory() + "|" + bom.getProjectListName() + "|" + bom.getModel() + "|" + bom.getProjectCode()
                            + "|" + bom.getParentPn() + "|" + bom.getBomPn() + "|" + bom.getVersion();
                    existingMap.put(key, bom);
                }
            } catch (Exception e) {
                log.error("批量查询BOM数据失败，批次 {}/{}, 第 {}/{} 次批量查询", batchIndex + 1, totalBatches, q + 1, queryBatchCount, e);
            }
        }
        long step2Cost = System.currentTimeMillis() - stepStart;
        log.info("[BOM-IMPORT] step2 batchSelectExisting batch {}/{} cost={}ms, queryBatches={}",
                batchIndex + 1, totalBatches, step2Cost, queryBatchCount);
        
        // 第三步：分离需要插入和更新的数据
        List<LPlanBom> toInsert = new ArrayList<>();
        List<LPlanBom> toUpdate = new ArrayList<>();
        
        for (Map.Entry<String, Map<String, Object>> entry : validDataMap.entrySet()) {
            String key = entry.getKey();
            Map<String, Object> data = entry.getValue();
            
            // 使用批次起始值 + 局部计数器，确保全局顺序正确
            int currentOrderIndex = startOrderIndex + localOrderIndex++;
            LocalDateTime currentTime = baseTime.plusNanos(currentOrderIndex * 1_000_000L);
            
            LPlanBom existing = existingMap.get(key);
            
            if (existing != null) {
                // 更新已有记录
                existing.setYear(year);
                existing.setFactory((String) data.get("factory"));
                existing.setProcess((String) data.get("process"));
                existing.setProjectGroup((String) data.get("projectGroup"));
                existing.setMaterialType((String) data.get("materialType"));
                existing.setModel((String) data.get("model"));
                existing.setProcessPcbaPn((String) data.get("processPcbaPn"));
                existing.setPcbaEvbVersion((String) data.get("pcbaEvbVersion"));
                existing.setTopPn((String) data.get("topPn"));
                existing.setParentPn((String) data.get("parentPn"));
                existing.setVersion((String) data.get("version"));
                existing.setOwner((String) data.get("owner"));
                existing.setPartType((String) data.get("partType"));
                existing.setDescription((String) data.get("description"));
                existing.setQtyBom((String) data.get("qtyBom"));
                String scrapRate = (String) data.get("scrapRate");
                existing.setScrapRate(truncateString(scrapRate, 1000));
                existing.setSupplier((String) data.get("supplier"));
                existing.setRemark((String) data.get("remark"));
                existing.setAlternateGroup((String) data.get("alternateGroup"));
                existing.setPriority((String) data.get("priority"));
                existing.setMaterialPhase((String) data.get("materialPhase"));
                existing.setMainAlternateGroup((String) data.get("mainAlternateGroup"));
                existing.setCreatedAt(currentTime);
                existing.setUpdatedAt(currentTime);
                existing.setUpdatedBy("system");
                toUpdate.add(existing);
            } else {
                // 新增记录
                LPlanBom bom = new LPlanBom();
                bom.setYear(year);
                bom.setFactory((String) data.get("factory"));
                bom.setProcess((String) data.get("process"));
                bom.setProjectListName((String) data.get("projectListName"));
                bom.setProjectGroup((String) data.get("projectGroup"));
                bom.setMaterialType((String) data.get("materialType"));
                bom.setModel((String) data.get("model"));
                bom.setProjectCode((String) data.get("projectCode"));
                bom.setProcessPcbaPn((String) data.get("processPcbaPn"));
                bom.setPcbaEvbVersion((String) data.get("pcbaEvbVersion"));
                bom.setTopPn((String) data.get("topPn"));
                bom.setParentPn((String) data.get("parentPn"));
                bom.setBomPn((String) data.get("bomPn"));
                bom.setVersion((String) data.get("version"));
                bom.setOwner((String) data.get("owner"));
                bom.setPartType((String) data.get("partType"));
                bom.setDescription((String) data.get("description"));
                bom.setQtyBom((String) data.get("qtyBom"));
                String scrapRate = (String) data.get("scrapRate");
                bom.setScrapRate(truncateString(scrapRate, 1000));
                bom.setSupplier((String) data.get("supplier"));
                bom.setRemark((String) data.get("remark"));
                bom.setAlternateGroup((String) data.get("alternateGroup"));
                bom.setPriority((String) data.get("priority"));
                bom.setMaterialPhase((String) data.get("materialPhase"));
                bom.setMainAlternateGroup((String) data.get("mainAlternateGroup"));
                bom.setCreatedAt(currentTime);
                bom.setUpdatedAt(currentTime);
                bom.setCreatedBy("system");
                bom.setUpdatedBy("system");
                toInsert.add(bom);
            }
        }
        long step3Cost = System.currentTimeMillis() - stepStart - step2Cost;
        log.info("[BOM-IMPORT] step3 buildInsertUpdateLists batch {}/{} cost={}ms, toInsert={}, toUpdate={}",
                batchIndex + 1, totalBatches, step3Cost, toInsert.size(), toUpdate.size());
        
        // 第四步：批量插入新数据
        if (!toInsert.isEmpty()) {
            int insertBatchSize = 72;  // 72 * 29 = 2088 < 2100
            int insertBatchCount = (int) Math.ceil((double) toInsert.size() / insertBatchSize);
            
            for (int i = 0; i < insertBatchCount; i++) {
                int insertStart = i * insertBatchSize;
                int insertEnd = Math.min(insertStart + insertBatchSize, toInsert.size());
                List<LPlanBom> insertBatch = toInsert.subList(insertStart, insertEnd);
                
                try {
                    int affectedRows = bomMapper.batchInsert(insertBatch);
                    insertCount.addAndGet(affectedRows);
                } catch (Exception e) {
                    log.error("批量插入BOM数据失败，批次 {}/{}, 第 {}/{} 次批量插入", batchIndex + 1, totalBatches, i + 1, insertBatchCount, e);
                    failCount.addAndGet(insertBatch.size());
                    failMessages.add("批次" + (batchIndex + 1) + "批量插入失败（第" + (i + 1) + "次）: " + e.getMessage());
                }
            }

            // 统一批量查询刚插入的数据，再集中记录历史
            try {
                List<LPlanBomMapper.CompositeKey> insertKeys = new ArrayList<>();
                for (LPlanBom bom : toInsert) {
                    insertKeys.add(new LPlanBomMapper.CompositeKey(
                            bom.getFactory(),
                            bom.getProjectListName(),
                            bom.getModel(),
                            bom.getProjectCode(),
                            bom.getParentPn(),
                            bom.getBomPn(),
                            bom.getVersion()
                    ));
                }

                int historyQueryBatchSize = 250;
                int historyBatchCount = (int) Math.ceil((double) insertKeys.size() / historyQueryBatchSize);

                for (int h = 0; h < historyBatchCount; h++) {
                    int hStart = h * historyQueryBatchSize;
                    int hEnd = Math.min(hStart + historyQueryBatchSize, insertKeys.size());
                    List<LPlanBomMapper.CompositeKey> historyBatchKeys = insertKeys.subList(hStart, hEnd);

                    List<LPlanBom> insertedList = bomMapper.selectByCompositeKeys(historyBatchKeys, year);
                    for (LPlanBom insertedBom : insertedList) {
                        try {
                            historyAsyncService.saveBomHistoryAsync(insertedBom, "INSERT", "system");
                        } catch (Exception ex) {
                            log.warn("记录BOM插入历史失败", ex);
                        }
                    }
                }
            } catch (Exception e) {
                log.warn("批量记录BOM插入历史失败", e);
            }
        }
        
        long step4Cost = System.currentTimeMillis() - stepStart - step2Cost - step3Cost;
        log.info("[BOM-IMPORT] step4 batchInsert batch {}/{} cost={}ms", batchIndex + 1, totalBatches, step4Cost);

        // 第五步：批量更新已有数据
        if (!toUpdate.isEmpty()) {
            int updateBatchSize = 40;  // 约 1960 个参数 < 2100
            int updateBatchCount = (int) Math.ceil((double) toUpdate.size() / updateBatchSize);
            
            for (int i = 0; i < updateBatchCount; i++) {
                int updateStart = i * updateBatchSize;
                int updateEnd = Math.min(updateStart + updateBatchSize, toUpdate.size());
                List<LPlanBom> updateBatch = toUpdate.subList(updateStart, updateEnd);
                
                try {
                    // 更新前先记录历史（异步）
                    for (LPlanBom bom : updateBatch) {
                        LPlanBom existingBom = bomMapper.selectById(bom.getId());
                        if (existingBom != null) {
                            historyAsyncService.saveBomHistoryAsync(existingBom, "UPDATE", "system");
                        }
                    }
                    
                    int affectedRows = bomMapper.batchUpdate(updateBatch);
                    updateCount.addAndGet(affectedRows);
                } catch (Exception e) {
                    log.error("批量更新BOM数据失败，批次 {}/{}, 第 {}/{} 次批量更新", batchIndex + 1, totalBatches, i + 1, updateBatchCount, e);
                    failCount.addAndGet(updateBatch.size());
                    failMessages.add("批次" + (batchIndex + 1) + "批量更新失败（第" + (i + 1) + "次）: " + e.getMessage());
                }
            }
        }
        long step5Cost = System.currentTimeMillis() - stepStart - step2Cost - step3Cost - step4Cost;
        log.info("[BOM-IMPORT] step5 batchUpdate batch {}/{} cost={}ms", batchIndex + 1, totalBatches, step5Cost);
    }

    @Override
    public Map<String, Object> getBomData(Integer year, Integer pageNum, Integer pageSize) {
        QueryWrapper<LPlanBom> queryWrapper = new QueryWrapper<>();
        if (year != null) {
            queryWrapper.eq("year", year);
        }
        queryWrapper.orderByAsc("created_at", "id");

        // 如果不分页，返回全部数据
        if (pageNum == null || pageSize == null) {
            List<LPlanBom> list = bomMapper.selectList(queryWrapper);
            computeRequiredQty(list);
            computeMonthlyFields(list, year);
            Map<String, Object> result = new HashMap<>();
            result.put("list", list);
            result.put("total", list.size());
            return result;
        }

        // 分页查询
        Page<LPlanBom> page = new Page<>(pageNum, pageSize);
        IPage<LPlanBom> pageResult = bomMapper.selectPage(page, queryWrapper);
        computeRequiredQty(pageResult.getRecords());
        computeMonthlyFields(pageResult.getRecords(), year);

        Map<String, Object> result = new HashMap<>();
        result.put("list", pageResult.getRecords());
        result.put("total", pageResult.getTotal());
        result.put("pageNum", pageResult.getCurrent());
        result.put("pageSize", pageResult.getSize());
        result.put("pages", pageResult.getPages());

        return result;
    }

    /**
     * 计算 BOM 派生字段「需求用量」:
     * IF(优先级为空, Qty_BOM, IF(优先级=1, Qty_BOM, 0))
     */
    private void computeRequiredQty(List<LPlanBom> list) {
        if (list == null || list.isEmpty()) {
            return;
        }
        for (LPlanBom bom : list) {
            if (bom == null) continue;
            String priority = bom.getPriority();
            String qtyBom = bom.getQtyBom();

            String result;
            if (priority == null || priority.trim().isEmpty()) {
                result = qtyBom;
            } else if ("1".equals(priority.trim())) {
                result = qtyBom;
            } else {
                result = "0";
            }
            bom.setRequiredQty(result);
        }
    }

    /**
     * 按年构建光学月度 Map：key = 使用机种（与 basicData.project 对齐），value = (月名 -> 数值)。
     * 光学数据来自 lplan_basic_data，48 周按 4 周/月 聚成 12 个月。
     */
    private Map<String, Map<String, BigDecimal>> buildOpticalMonthMap(Integer year) {
        Map<String, Map<String, BigDecimal>> opticalMonthMap = new HashMap<>();
        if (year == null) return opticalMonthMap;
        List<LPlanBasicData> basicList = basicDataMapper.selectByYear(year);
        if (basicList == null || basicList.isEmpty()) return opticalMonthMap;
        String yearSuffix = String.format("%02d", year % 100);
        String[] monthKeys = new String[12];
        for (int m = 0; m < 12; m++) {
            monthKeys[m] = MONTH_LABELS[m] + "-" + yearSuffix;
        }
        for (LPlanBasicData row : basicList) {
            String key = emptyToEmpty(row.getProject());
            BigDecimal[] monthSums = sumBasicPeriodsToMonths(row);
            Map<String, BigDecimal> monthMap = new LinkedHashMap<>();
            for (int m = 0; m < 12; m++) {
                monthMap.put(monthKeys[m], monthSums[m] != null ? monthSums[m] : BigDecimal.ZERO);
            }
            opticalMonthMap.merge(key, monthMap, (a, b) -> {
                for (int m = 0; m < 12; m++) {
                    String k = monthKeys[m];
                    a.put(k, a.getOrDefault(k, BigDecimal.ZERO).add(b.getOrDefault(k, BigDecimal.ZERO)));
                }
                return a;
            });
        }
        return opticalMonthMap;
    }

    /**
     * 将一条光学基础数据的 48 周聚成 12 个月（每 4 周为一月）。
     */
    private BigDecimal[] sumBasicPeriodsToMonths(LPlanBasicData data) {
        BigDecimal[] months = new BigDecimal[12];
        for (int i = 0; i < 12; i++) months[i] = BigDecimal.ZERO;
        try {
            for (int w = 0; w < 48; w++) {
                Method m = LPlanBasicData.class.getMethod(BASIC_PERIOD_GETTERS[w]);
                Object v = m.invoke(data);
                BigDecimal val = parseDecimal(v != null ? v.toString() : null);
                if (val == null) val = BigDecimal.ZERO;
                int monthIndex = w / 4;
                months[monthIndex] = months[monthIndex].add(val);
            }
        } catch (Exception e) {
            log.warn("sumBasicPeriodsToMonths reflection error", e);
        }
        return months;
    }

    /**
     * 将一条光学基础数据的 48 周转成数组（每个周期一个元素），顺序与当年周锚点键 / BASIC_PERIOD_GETTERS 一致。
     */
    private BigDecimal[] getBasicPeriodsArray(LPlanBasicData data) {
        BigDecimal[] weeks = new BigDecimal[48];
        for (int i = 0; i < 48; i++) weeks[i] = BigDecimal.ZERO;
        try {
            for (int w = 0; w < 48; w++) {
                Method m = LPlanBasicData.class.getMethod(BASIC_PERIOD_GETTERS[w]);
                Object v = m.invoke(data);
                BigDecimal val = parseDecimal(v != null ? v.toString() : null);
                if (val == null) val = BigDecimal.ZERO;
                weeks[w] = weeks[w].add(val);
            }
        } catch (Exception e) {
            log.warn("getBasicPeriodsArray reflection error", e);
        }
        return weeks;
    }

    /**
     * 按年构建 PCBA 月度 Map：key = E（pcbaEvbPn & version & project），value = (月名 -> 数值)。
     * PCBA 月度由对应光学基础数据的 48 周相加得到（与前端“周统计相加”一致）。
     */
    private Map<String, Map<String, BigDecimal>> buildPcbaMonthMap(Integer year) {
        Map<String, Map<String, BigDecimal>> pcbaMonthMap = new HashMap<>();
        if (year == null) return pcbaMonthMap;
        QueryWrapper<LPlanPcba> q = new QueryWrapper<>();
        q.eq("year", year);
        List<LPlanPcba> pcbaList = pcbaMapper.selectList(q);
        if (pcbaList == null || pcbaList.isEmpty()) return pcbaMonthMap;
        String yearSuffix = String.format("%02d", year % 100);
        String[] monthKeys = new String[12];
        for (int m = 0; m < 12; m++) monthKeys[m] = MONTH_LABELS[m] + "-" + yearSuffix;
        for (LPlanPcba pcba : pcbaList) {
            LPlanBasicData basic = basicDataMapper.selectByProjectAndYear(
                    pcba.getProject(), pcba.getProjectNo(), year);
            if (basic == null) continue;
            BigDecimal[] monthSums = sumBasicPeriodsToMonths(basic);
            String e = emptyToEmpty(pcba.getPcbaEvbPn()) + emptyToEmpty(pcba.getVersion()) + emptyToEmpty(pcba.getProject());
            Map<String, BigDecimal> monthMap = new LinkedHashMap<>();
            for (int m = 0; m < 12; m++) {
                monthMap.put(monthKeys[m], monthSums[m] != null ? monthSums[m] : BigDecimal.ZERO);
            }
            pcbaMonthMap.put(e, monthMap);
        }
        return pcbaMonthMap;
    }

    /**
     * 按年构建光学周度 Map：key = 使用机种（与 basicData.project 对齐），value = 长度 48 的数组（每周一个值）。
     */
    private Map<String, BigDecimal[]> buildOpticalWeekMap(Integer year) {
        Map<String, BigDecimal[]> opticalWeekMap = new HashMap<>();
        if (year == null) return opticalWeekMap;
        List<LPlanBasicData> basicList = basicDataMapper.selectByYear(year);
        if (basicList == null || basicList.isEmpty()) return opticalWeekMap;
        for (LPlanBasicData row : basicList) {
            String key = emptyToEmpty(row.getProject());
            BigDecimal[] weeks = getBasicPeriodsArray(row);
            opticalWeekMap.merge(key, weeks, (a, b) -> {
                BigDecimal[] merged = new BigDecimal[48];
                for (int i = 0; i < 48; i++) {
                    BigDecimal v1 = a[i] != null ? a[i] : BigDecimal.ZERO;
                    BigDecimal v2 = b[i] != null ? b[i] : BigDecimal.ZERO;
                    merged[i] = v1.add(v2);
                }
                return merged;
            });
        }
        return opticalWeekMap;
    }

    /**
     * 按年构建 PCBA 周度 Map：key = E（pcbaEvbPn & version & project），value = 长度 48 的数组（每周一个值）。
     * PCBA 周度由对应光学基础数据的 48 周直接得到（与当前月度逻辑同源）。
     */
    private Map<String, BigDecimal[]> buildPcbaWeekMap(Integer year) {
        Map<String, BigDecimal[]> pcbaWeekMap = new HashMap<>();
        if (year == null) return pcbaWeekMap;
        QueryWrapper<LPlanPcba> q = new QueryWrapper<>();
        q.eq("year", year);
        List<LPlanPcba> pcbaList = pcbaMapper.selectList(q);
        if (pcbaList == null || pcbaList.isEmpty()) return pcbaWeekMap;
        for (LPlanPcba pcba : pcbaList) {
            LPlanBasicData basic = basicDataMapper.selectByProjectAndYear(
                    pcba.getProject(), pcba.getProjectNo(), year);
            if (basic == null) continue;
            BigDecimal[] weeks = getBasicPeriodsArray(basic);
            String e = emptyToEmpty(pcba.getPcbaEvbPn()) + emptyToEmpty(pcba.getVersion()) + emptyToEmpty(pcba.getProject());
            pcbaWeekMap.put(e, weeks);
        }
        return pcbaWeekMap;
    }

    private static String emptyToEmpty(String s) {
        return s == null ? "" : s.trim();
    }

    private static BigDecimal parseDecimal(String s) {
        if (s == null || s.trim().isEmpty()) return null;
        try {
            return new BigDecimal(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 对 BOM 列表按三条公式计算 12 个月字段并写入 bom.monthValues。
     * H=物料类型, I=使用机种, K=制程端/PCBA料号, L=PCBA/EVB版本, AB=需求用量, U=报废率。
     * E = (H=PCBA 或 EVB 时) K&L&I，否则 H。
     * 1) H=PCBA 或 EVB：BOM_Month = PCBA_Month(E) * AB
     * 2) H=原材料 且 K=COC：BOM_Month = Optical_Month(I)/0.9 * AB * (1+U)
     * 3) H=原材料 其他：BOM_Month = Optical_Month(I) * AB * (1+U)
     */
    private void computeMonthlyFields(List<LPlanBom> list, Integer year) {
        if (list == null || list.isEmpty() || year == null) return;
        // 月度数据：按 12 个月汇总
        Map<String, Map<String, BigDecimal>> opticalMonthMap = buildOpticalMonthMap(year);
        Map<String, Map<String, BigDecimal>> pcbaMonthMap = buildPcbaMonthMap(year);
        // 周度数据：48 个周期
        Map<String, BigDecimal[]> opticalWeekMap = buildOpticalWeekMap(year);
        Map<String, BigDecimal[]> pcbaWeekMap = buildPcbaWeekMap(year);

        String yearSuffix = String.format("%02d", year % 100);
        String[] monthKeys = new String[12];
        for (int m = 0; m < 12; m++) monthKeys[m] = MONTH_LABELS[m] + "-" + yearSuffix;

        for (LPlanBom bom : list) {
            if (bom == null) continue;
            Map<String, BigDecimal> valueMap = bom.getMonthValues();
            if (valueMap == null) {
                valueMap = new LinkedHashMap<>();
                bom.setMonthValues(valueMap);
            }
            valueMap.clear();
            String H = emptyToEmpty(bom.getMaterialType());
            String I = emptyToEmpty(bom.getModel());
            String K = emptyToEmpty(bom.getProcessPcbaPn());
            String L = emptyToEmpty(bom.getPcbaEvbVersion());
            BigDecimal AB = parseDecimal(bom.getRequiredQty());
            if (AB == null) AB = BigDecimal.ZERO;
            BigDecimal U = parseDecimal(bom.getScrapRate());
            if (U == null) U = BigDecimal.ZERO;
            BigDecimal onePlusU = BigDecimal.ONE.add(U);

            String E = ("PCBA".equalsIgnoreCase(H) || "EVB".equalsIgnoreCase(H))
                    ? (K + L + I) : H;

            // 1) 先计算 12 个月字段（保持原有逻辑）
            for (int m = 0; m < 12; m++) {
                String monthKey = monthKeys[m];
                BigDecimal val = BigDecimal.ZERO;
                if ("PCBA".equalsIgnoreCase(H) || "EVB".equalsIgnoreCase(H)) {
                    Map<String, BigDecimal> pcbaMonth = pcbaMonthMap.get(E);
                    BigDecimal pcbaVal = pcbaMonth != null ? pcbaMonth.get(monthKey) : null;
                    if (pcbaVal == null) pcbaVal = BigDecimal.ZERO;
                    val = pcbaVal.multiply(AB);
                } else if ("原材料".equals(H)) {
                    Map<String, BigDecimal> optMonth = opticalMonthMap.get(I);
                    BigDecimal optVal = optMonth != null ? optMonth.get(monthKey) : null;
                    if (optVal == null) optVal = BigDecimal.ZERO;
                    if ("COC".equalsIgnoreCase(K)) {
                        val = optVal.divide(new BigDecimal("0.9"), 10, RoundingMode.HALF_UP).multiply(AB).multiply(onePlusU);
                    } else {
                        val = optVal.multiply(AB).multiply(onePlusU);
                    }
                }
                valueMap.put(monthKey, val);
            }

            // 2) 再计算 48 周字段：key = yyyy/M/d 锚点，值按与月份相同的三条公式，但直接使用周度数据
            String[] weekKeys = LPlanWeekHeaderKeys.anchorKeysForYear(year);
            BigDecimal[] opticalWeeks = opticalWeekMap.get(emptyToEmpty(I));
            BigDecimal[] pcbaWeeks = pcbaWeekMap.get(E);
            for (int w = 0; w < weekKeys.length; w++) {
                String weekKey = weekKeys[w];
                BigDecimal val = BigDecimal.ZERO;
                if ("PCBA".equalsIgnoreCase(H) || "EVB".equalsIgnoreCase(H)) {
                    BigDecimal pcbaVal = (pcbaWeeks != null && w < pcbaWeeks.length && pcbaWeeks[w] != null)
                            ? pcbaWeeks[w] : BigDecimal.ZERO;
                    val = pcbaVal.multiply(AB);
                } else if ("原材料".equals(H)) {
                    BigDecimal optVal = (opticalWeeks != null && w < opticalWeeks.length && opticalWeeks[w] != null)
                            ? opticalWeeks[w] : BigDecimal.ZERO;
                    if ("COC".equalsIgnoreCase(K)) {
                        val = optVal.divide(new BigDecimal("0.9"), 10, RoundingMode.HALF_UP).multiply(AB).multiply(onePlusU);
                    } else {
                        val = optVal.multiply(AB).multiply(onePlusU);
                    }
                }
                valueMap.put(weekKey, val);
            }
        }
    }

    @Override
    public Map<String, Object> getBomByCompositeKey(String factory, String projectListName, String model, String projectCode, String parentPn, String bomPn, String version) {
        // 详情查询不按年过滤，传 null
        LPlanBom bom = bomMapper.selectByCompositeKey(factory, projectListName, model, projectCode, parentPn, bomPn, version, null);

        Map<String, Object> result = new HashMap<>();
        if (bom != null) {
            result.put("data", bom);
            result.put("found", true);
        } else {
            result.put("found", false);
        }

        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> deleteBomData(List<Map<String, Object>> items) {
        log.info("========== BOM删除开始 ==========");
        log.info("收到删除请求，共 {} 条数据", items.size());
        
        // 打印前3条数据的详细信息
        if (!items.isEmpty()) {
            log.info("前3条数据的详细信息:");
            for (int i = 0; i < Math.min(3, items.size()); i++) {
                Map<String, Object> item = items.get(i);
                log.info("第 {} 条数据: {}", i + 1, item);
                log.info("  - factory字段是否存在: {}", item.containsKey("factory"));
                log.info("  - factory字段值: {}", item.get("factory"));
                log.info("  - factory字段类型: {}", item.get("factory") != null ? item.get("factory").getClass().getName() : "null");
                log.info("  - 所有字段列表: {}", item.keySet());
            }
        }
        
        int deleteCount = 0;
        int failCount = 0;
        List<String> failMessages = new ArrayList<>();

        for (int index = 0; index < items.size(); index++) {
            Map<String, Object> item = items.get(index);
            try {
                // 获取复合主键字段（允许为空）
                String factory = item.get("factory") != null ? String.valueOf(item.get("factory")).trim() : "";
                String projectListName = item.get("projectListName") != null ? String.valueOf(item.get("projectListName")).trim() : "";
                String model = item.get("model") != null ? String.valueOf(item.get("model")).trim() : "";
                String projectCode = item.get("projectCode") != null ? String.valueOf(item.get("projectCode")).trim() : "";
                String parentPn = item.get("parentPn") != null ? String.valueOf(item.get("parentPn")).trim() : "";
                String bomPn = item.get("bomPn") != null ? String.valueOf(item.get("bomPn")).trim() : "";
                String version = item.get("version") != null ? String.valueOf(item.get("version")).trim() : "";
                Integer year = item.get("year") != null ? Integer.valueOf(String.valueOf(item.get("year"))) : null;

                // 检查是否所有字段都为空
                if (!StringUtils.hasText(factory) && !StringUtils.hasText(projectListName) && !StringUtils.hasText(model)
                        && !StringUtils.hasText(projectCode) && !StringUtils.hasText(parentPn)
                        && !StringUtils.hasText(bomPn) && !StringUtils.hasText(version)) {
                    failCount++;
                    failMessages.add("第" + (index + 1) + "条数据所有字段都为空，无法删除");
                    continue;
                }

                // 使用动态查询方法，只使用有值的字段作为条件（含年份）
                List<LPlanBom> existingList = bomMapper.selectByCompositeKeyDynamic(
                        StringUtils.hasText(factory) ? factory : null,
                        StringUtils.hasText(projectListName) ? projectListName : null,
                        StringUtils.hasText(model) ? model : null,
                        StringUtils.hasText(projectCode) ? projectCode : null,
                        StringUtils.hasText(parentPn) ? parentPn : null,
                        StringUtils.hasText(bomPn) ? bomPn : null,
                        StringUtils.hasText(version) ? version : null,
                        year
                );
                
                if (existingList != null && !existingList.isEmpty()) {
                    // 物理删除所有匹配的记录（删除操作不记录历史）
                    for (LPlanBom existing : existingList) {
                        // 直接物理删除
                        bomMapper.deleteById(existing.getId());
                        deleteCount++;
                    }
                } else {
                    failCount++;
                    // 构建条件描述（只显示有值的字段）
                    StringBuilder conditionDesc = new StringBuilder();
                    if (StringUtils.hasText(factory)) conditionDesc.append("工厂=").append(factory).append(", ");
                    if (StringUtils.hasText(projectListName)) conditionDesc.append("项目清单名称=").append(projectListName).append(", ");
                    if (StringUtils.hasText(model)) conditionDesc.append("使用机种=").append(model).append(", ");
                    if (StringUtils.hasText(projectCode)) conditionDesc.append("项目代码=").append(projectCode).append(", ");
                    if (StringUtils.hasText(parentPn)) conditionDesc.append("parent PN=").append(parentPn).append(", ");
                    if (StringUtils.hasText(bomPn)) conditionDesc.append("BOM料号=").append(bomPn).append(", ");
                    if (StringUtils.hasText(version)) conditionDesc.append("版本=").append(version).append(", ");
                    if (conditionDesc.length() > 0) {
                        conditionDesc.setLength(conditionDesc.length() - 2); // 移除最后的 ", "
                    }
                    failMessages.add("数据不存在: " + conditionDesc.toString());
                }
            } catch (Exception e) {
                log.error("删除BOM数据失败", e);
                failCount++;
                failMessages.add("第" + (index + 1) + "条数据删除失败: " + e.getMessage());
            }
        }

        Map<String, Object> result = new HashMap<>();
        result.put("deleteCount", deleteCount);
        result.put("failCount", failCount);
        result.put("failMessages", failMessages);
        result.put("total", items.size());

        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> clearAllBomData() {
        log.info("========== 清空BOM表开始 ==========");
        
        try {
            // 查询清空前数据数量（仅用于日志，删除操作不记录历史）
            QueryWrapper<LPlanBom> queryWrapper = new QueryWrapper<>();
            List<LPlanBom> allBomData = bomMapper.selectList(queryWrapper);
            int dataCount = allBomData != null ? allBomData.size() : 0;
            log.info("清空前共有 {} 条BOM数据（删除操作不记录历史）", dataCount);
            
            // 使用TRUNCATE TABLE清空BOM表
            // 注意：TRUNCATE是DDL操作，在事务中执行，但SQL Server支持在事务中TRUNCATE
            int affectedRows = bomMapper.truncateBomTable();
            log.info("BOM表已清空，TRUNCATE执行完成，共清空 {} 条数据", dataCount);
            
            Map<String, Object> result = new HashMap<>();
            result.put("success", true);
            result.put("message", "BOM表已成功清空");
            result.put("affectedRows", affectedRows);
            result.put("deletedCount", dataCount);
            
            log.info("========== 清空BOM表完成 ==========");
            return result;
        } catch (Exception e) {
            log.error("清空BOM表失败", e);
            Map<String, Object> result = new HashMap<>();
            result.put("success", false);
            result.put("message", "清空BOM表失败: " + e.getMessage());
            throw new RuntimeException("清空BOM表失败: " + e.getMessage(), e);
        }
    }
}
