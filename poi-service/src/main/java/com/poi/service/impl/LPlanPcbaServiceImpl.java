package com.poi.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.poi.entity.LPlanPcba;
import com.poi.mapper.LPlanPcbaMapper;
import com.poi.service.LPlanPcbaService;
import com.poi.service.HistoryAsyncService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.*;

/**
 * LPlan PCBA项目服务实现类
 */
@Slf4j
@Service
public class LPlanPcbaServiceImpl implements LPlanPcbaService {

    @Autowired
    private LPlanPcbaMapper pcbaMapper;
    
    @Autowired
    private HistoryAsyncService historyAsyncService;
    
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> savePcbaProjects(List<Map<String, Object>> dataList, Integer year) {
        int insertCount = 0;
        int updateCount = 0;
        int failCount = 0;
        List<String> failMessages = new ArrayList<>();

        if (year == null) {
            Map<String, Object> result = new HashMap<>();
            result.put("insertCount", 0);
            result.put("updateCount", 0);
            result.put("failCount", dataList != null ? dataList.size() : 0);
            result.put("failMessages", Collections.singletonList("年份不能为空"));
            result.put("total", dataList != null ? dataList.size() : 0);
            return result;
        }

        // 获取导入序号，用于确保导入顺序
        LocalDateTime baseTime = LocalDateTime.now();
        int orderIndex = 0;

        for (Map<String, Object> data : dataList) {
            try {
                // 获取复合主键字段（允许为空，空值统一处理为空字符串）
                String project = data.get("project") != null ? String.valueOf(data.get("project")).trim() : "";
                String projectNo = data.get("projectNo") != null ? String.valueOf(data.get("projectNo")).trim() : "";
                String pcbaEvbPn = data.get("pcbaEvbPn") != null ? String.valueOf(data.get("pcbaEvbPn")).trim() : "";

                // 检查复合主键是否全部为空（如果全部为空则跳过）
                if (!StringUtils.hasText(project) && !StringUtils.hasText(projectNo) && !StringUtils.hasText(pcbaEvbPn)) {
                    failCount++;
                    failMessages.add("项目、项目号和PCBA/EVB料号不能全部为空");
                    continue;
                }

                // 按照导入顺序，给每条数据设置精确的时间戳（精确到毫秒）
                // 每条数据的时间戳递增1毫秒，确保顺序
                LocalDateTime currentTime = baseTime.plusNanos(orderIndex * 1_000_000L); // 每条数据递增1毫秒
                orderIndex++;

                // 查询是否已存在（按年+项目-项目号-PCBA/EVB料号）
                String projectForQuery = StringUtils.hasText(project) ? project : null;
                String projectNoForQuery = StringUtils.hasText(projectNo) ? projectNo : null;
                String pcbaEvbPnForQuery = StringUtils.hasText(pcbaEvbPn) ? pcbaEvbPn : null;
                LPlanPcba existing = pcbaMapper.selectByCompositeKey(projectForQuery, projectNoForQuery, pcbaEvbPnForQuery, year);

                if (existing != null) {
                    // 更新前先记录历史（异步）
                    historyAsyncService.savePcbaHistoryAsync(existing, "UPDATE", "system");
                    
                    // 更新：也更新created_at为当前导入顺序的时间戳，确保导入顺序；保证年份一致
                    existing.setYear(year);
                    existing.setPm((String) data.get("pm"));
                    existing.setMc((String) data.get("mc"));
                    existing.setSmtType((String) data.get("smtType"));
                    existing.setPcbaEvbPn((String) data.get("pcbaEvbPn"));
                    existing.setVersion((String) data.get("version"));
                    existing.setPcbaUsage((String) data.get("pcbaUsage"));
                    existing.setPcbPn((String) data.get("pcbPn"));
                    existing.setPcbaStock((String) data.get("pcbaStock"));
                    existing.setPcbaOpo((String) data.get("pcbaOpo"));
                    existing.setPcbaStock2((String) data.get("pcbaStock2"));
                    existing.setPcbaOpo2((String) data.get("pcbaOpo2"));
                    existing.setPcbStock((String) data.get("pcbStock"));
                    existing.setPcbOpo((String) data.get("pcbOpo"));
                    existing.setCreatedAt(currentTime); // 更新为当前导入顺序的时间戳，确保导入顺序
                    existing.setUpdatedAt(currentTime);
                    existing.setUpdatedBy("system");

                    pcbaMapper.updateById(existing);
                    updateCount++;
                } else {
                    // 新增：使用当前导入顺序的时间戳，并设置年份
                    LPlanPcba pcba = new LPlanPcba();
                    pcba.setProject(project);
                    pcba.setProjectNo(projectNo);
                    pcba.setYear(year);
                    pcba.setPm((String) data.get("pm"));
                    pcba.setMc((String) data.get("mc"));
                    pcba.setSmtType((String) data.get("smtType"));
                    pcba.setPcbaEvbPn((String) data.get("pcbaEvbPn"));
                    pcba.setVersion((String) data.get("version"));
                    pcba.setPcbaUsage((String) data.get("pcbaUsage"));
                    pcba.setPcbPn((String) data.get("pcbPn"));
                    pcba.setPcbaStock((String) data.get("pcbaStock"));
                    pcba.setPcbaOpo((String) data.get("pcbaOpo"));
                    pcba.setPcbaStock2((String) data.get("pcbaStock2"));
                    pcba.setPcbaOpo2((String) data.get("pcbaOpo2"));
                    pcba.setPcbStock((String) data.get("pcbStock"));
                    pcba.setPcbOpo((String) data.get("pcbOpo"));
                    pcba.setCreatedAt(currentTime); // 使用当前导入顺序的时间戳
                    pcba.setUpdatedAt(currentTime);
                    pcba.setCreatedBy("system");
                    pcba.setUpdatedBy("system");

                    pcbaMapper.insert(pcba);
                    // 插入后记录历史（需要重新查询获取ID，异步记录）
                    LPlanPcba insertedPcba = pcbaMapper.selectByCompositeKey(projectForQuery, projectNoForQuery, pcbaEvbPnForQuery, year);
                    if (insertedPcba != null) {
                        historyAsyncService.savePcbaHistoryAsync(insertedPcba, "INSERT", "system");
                    }
                    insertCount++;
                }
            } catch (Exception e) {
                log.error("保存PCBA数据失败", e);
                failCount++;
                failMessages.add(e.getMessage());
            }
        }

        Map<String, Object> result = new HashMap<>();
        result.put("insertCount", insertCount);
        result.put("updateCount", updateCount);
        result.put("failCount", failCount);
        result.put("failMessages", failMessages);
        result.put("total", dataList.size());

        return result;
    }

    @Override
    public Map<String, Object> getPcbaData(Integer year, Integer pageNum, Integer pageSize) {
        QueryWrapper<LPlanPcba> queryWrapper = new QueryWrapper<>();
        if (year != null) {
            queryWrapper.eq("year", year);
        }
        queryWrapper.orderByAsc("created_at", "id");

        // 如果不分页，返回全部数据
        // 如果不分页，返回全部数据（前端当前就是这种用法）
        if (pageNum == null || pageSize == null) {
            List<LPlanPcba> list = pcbaMapper.selectList(queryWrapper);
            // 在服务层为整表数据计算 PCBA 派生字段，前端只负责展示
            computeDerivedFields(list);
            Map<String, Object> result = new HashMap<>();
            result.put("list", list);
            result.put("total", list.size());
            return result;
        }

        // 分页查询：只对当前页记录计算派生字段（出现次数基于当前结果集）
        Page<LPlanPcba> page = new Page<>(pageNum, pageSize);
        IPage<LPlanPcba> pageResult = pcbaMapper.selectPage(page, queryWrapper);
        computeDerivedFields(pageResult.getRecords());

        Map<String, Object> result = new HashMap<>();
        result.put("list", pageResult.getRecords());
        result.put("total", pageResult.getTotal());
        result.put("pageNum", pageResult.getCurrent());
        result.put("pageSize", pageResult.getSize());
        result.put("pages", pageResult.getPages());

        return result;
    }

    @Override
    public Map<String, Object> getPcbaByProject(String project, String projectNo) {
        // 兼容旧接口：根据项目和项目号查询，返回列表（因为可能有多个PCBA/EVB料号）
        List<LPlanPcba> pcbaList = pcbaMapper.selectByProjectAndNo(project, projectNo);

        Map<String, Object> result = new HashMap<>();
        if (pcbaList != null && !pcbaList.isEmpty()) {
            result.put("data", pcbaList);
            result.put("found", true);
        } else {
            result.put("found", false);
        }

        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> deletePcbaProjects(List<Map<String, Object>> projects) {
        int deleteCount = 0;
        int failCount = 0;
        List<String> failMessages = new ArrayList<>();

        for (Map<String, Object> project : projects) {
            try {
                // 根据年份+复合主键删除：年份-项目-项目号-PCBA/EVB料号
                Integer year = project.get("year") != null ? Integer.valueOf(String.valueOf(project.get("year"))) : null;
                String projectName = (String) project.get("project");
                String projectNo = (String) project.get("projectNo");
                String pcbaEvbPn = (String) project.get("pcbaEvbPn");

                // 使用动态查询，只使用有值的字段作为条件（含年份）
                List<LPlanPcba> existingList = pcbaMapper.selectByCompositeKeyDynamic(
                        StringUtils.hasText(projectName) ? projectName : null,
                        StringUtils.hasText(projectNo) ? projectNo : null,
                        StringUtils.hasText(pcbaEvbPn) ? pcbaEvbPn : null,
                        year
                );
                
                if (existingList != null && !existingList.isEmpty()) {
                    // 物理删除所有匹配的记录（删除操作不记录历史）
                    for (LPlanPcba existing : existingList) {
                        // 直接物理删除
                        pcbaMapper.deleteById(existing.getId());
                        deleteCount++;
                    }
                } else {
                    failCount++;
                    // 构建条件描述
                    StringBuilder conditionDesc = new StringBuilder();
                    if (StringUtils.hasText(projectName)) conditionDesc.append("项目=").append(projectName).append(", ");
                    if (StringUtils.hasText(projectNo)) conditionDesc.append("项目号=").append(projectNo).append(", ");
                    if (StringUtils.hasText(pcbaEvbPn)) conditionDesc.append("PCBA/EVB料号=").append(pcbaEvbPn).append(", ");
                    if (conditionDesc.length() > 0) {
                        conditionDesc.setLength(conditionDesc.length() - 2); // 移除最后的 ", "
                    }
                    failMessages.add("数据不存在: " + conditionDesc.toString());
                }
            } catch (Exception e) {
                log.error("删除PCBA项目失败", e);
                failCount++;
                failMessages.add(e.getMessage());
            }
        }

        Map<String, Object> result = new HashMap<>();
        result.put("deleteCount", deleteCount);
        result.put("failCount", failCount);
        result.put("failMessages", failMessages);
        result.put("total", projects.size());

        return result;
    }

    /**
     * 在服务层为 PCBA 数据计算派生字段：
     * 1）PCBA出现次数最大值：同一 PCBA/EVB料号 在结果集中出现的次数
     * 2）库存-调整后：
     *    - 若出现次数 <= 1: RD-PCBA库存 / PCBA用量
     *    - 否则: (RD-PCBA库存 / 出现次数) / PCBA用量
     */
    private void computeDerivedFields(List<LPlanPcba> list) {
        if (list == null || list.isEmpty()) {
            return;
        }

        // 统计每个 PCBA/EVB料号 在当前结果集中出现的次数
        Map<String, Integer> countMap = new HashMap<>();
        for (LPlanPcba row : list) {
            if (row == null) continue;
            String pn = row.getPcbaEvbPn();
            if (pn == null || pn.trim().isEmpty()) continue;
            pn = pn.trim();
            countMap.put(pn, countMap.getOrDefault(pn, 0) + 1);
        }

        // 为每条记录填充出现次数与库存-调整后
        for (LPlanPcba row : list) {
            if (row == null) continue;
            String pn = row.getPcbaEvbPn();
            if (pn != null) pn = pn.trim();

            Integer appearCnt = (pn == null || pn.isEmpty()) ? null : countMap.get(pn);
            if (appearCnt != null) {
                row.setPcbaAppearMax(appearCnt);
            }

            // 计算库存-调整后
            String usageStr = row.getPcbaUsage();
            double usage = 0.0;
            if (usageStr != null && !usageStr.trim().isEmpty()) {
                try {
                    usage = Double.parseDouble(usageStr.replace(",", "").replace("，", "").trim());
                } catch (NumberFormatException ignored) {
                }
            }
            if (usage == 0.0 || appearCnt == null) {
                row.setAdjustedStock(null);
                continue;
            }

            String stock2Str = row.getPcbaStock2();
            double rdPcbaStock = 0.0;
            if (stock2Str != null && !stock2Str.trim().isEmpty()) {
                try {
                    rdPcbaStock = Double.parseDouble(stock2Str.replace(",", "").replace("，", "").trim());
                } catch (NumberFormatException ignored) {
                }
            }

            double adjusted;
            if (appearCnt <= 1) {
                adjusted = rdPcbaStock / usage;
            } else {
                adjusted = (rdPcbaStock / appearCnt) / usage;
            }

            if (!Double.isFinite(adjusted) || adjusted == 0.0) {
                row.setAdjustedStock(null);
            } else {
                row.setAdjustedStock(String.valueOf(adjusted));
            }
        }
    }
}
