package com.poi.service;

import com.alibaba.fastjson.JSON;
import com.poi.entity.LPlanBasicData;
import com.poi.entity.LPlanBom;
import com.poi.entity.LPlanBomHistory;
import com.poi.entity.LPlanHistory;
import com.poi.entity.LPlanPcba;
import com.poi.entity.LPlanPcbaHistory;
import com.poi.mapper.LPlanBomHistoryMapper;
import com.poi.mapper.LPlanHistoryMapper;
import com.poi.mapper.LPlanPcbaHistoryMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * 异步记录历史表的服务
 * 所有历史记录操作采用 fire-and-forget，不影响主流程返回速度
 */
@Slf4j
@Service
public class HistoryAsyncService {

    @Autowired
    private LPlanBomHistoryMapper bomHistoryMapper;

    @Autowired
    private LPlanPcbaHistoryMapper pcbaHistoryMapper;

    @Autowired
    private LPlanHistoryMapper basicHistoryMapper;

    /**
     * 异步记录 BOM 历史
     */
    @Async
    public void saveBomHistoryAsync(LPlanBom bom, String operationType, String operator) {
        if (bom == null) {
            return;
        }
        try {
            LPlanBomHistory history = new LPlanBomHistory();
            history.setId(bom.getId());
            history.setFactory(bom.getFactory());
            history.setProcess(bom.getProcess());
            history.setProjectListName(bom.getProjectListName());
            history.setProjectGroup(bom.getProjectGroup());
            history.setMaterialType(bom.getMaterialType());
            history.setModel(bom.getModel());
            history.setProjectCode(bom.getProjectCode());
            history.setProcessPcbaPn(bom.getProcessPcbaPn());
            history.setPcbaEvbVersion(bom.getPcbaEvbVersion());
            history.setTopPn(bom.getTopPn());
            history.setParentPn(bom.getParentPn());
            history.setBomPn(bom.getBomPn());
            history.setVersion(bom.getVersion());
            history.setOwner(bom.getOwner());
            history.setPartType(bom.getPartType());
            history.setDescription(bom.getDescription());
            history.setQtyBom(bom.getQtyBom());
            history.setScrapRate(bom.getScrapRate());
            history.setSupplier(bom.getSupplier());
            history.setRemark(bom.getRemark());
            history.setAlternateGroup(bom.getAlternateGroup());
            history.setPriority(bom.getPriority());
            history.setMaterialPhase(bom.getMaterialPhase());
            history.setMainAlternateGroup(bom.getMainAlternateGroup());
            history.setOperationType(operationType);
            history.setOperationTime(LocalDateTime.now());
            history.setOperationBy(operator != null ? operator : "system");
            bomHistoryMapper.insert(history);
        } catch (Exception e) {
            log.error("异步记录BOM历史失败，ID: {}, 操作类型: {}", bom.getId(), operationType, e);
        }
    }

    /**
     * 异步记录 PCBA 历史
     */
    @Async
    public void savePcbaHistoryAsync(LPlanPcba pcba, String operationType, String operator) {
        if (pcba == null) {
            return;
        }
        try {
            LPlanPcbaHistory history = new LPlanPcbaHistory();
            history.setId(pcba.getId());
            history.setProject(pcba.getProject());
            history.setProjectNo(pcba.getProjectNo());
            history.setPm(pcba.getPm());
            history.setMc(pcba.getMc());
            history.setSmtType(pcba.getSmtType());
            history.setPcbaEvbPn(pcba.getPcbaEvbPn());
            history.setVersion(pcba.getVersion());
            history.setPcbaUsage(pcba.getPcbaUsage());
            history.setPcbPn(pcba.getPcbPn());
            history.setPcbaStock(pcba.getPcbaStock());
            history.setPcbaOpo(pcba.getPcbaOpo());
            history.setPcbaStock2(pcba.getPcbaStock2());
            history.setPcbaOpo2(pcba.getPcbaOpo2());
            history.setPcbStock(pcba.getPcbStock());
            history.setPcbOpo(pcba.getPcbOpo());
            history.setOperationType(operationType);
            history.setOperationTime(LocalDateTime.now());
            history.setOperationBy(operator != null ? operator : "system");
            pcbaHistoryMapper.insert(history);
        } catch (Exception e) {
            log.error("异步记录PCBA历史失败，ID: {}, 操作类型: {}", pcba.getId(), operationType, e);
        }
    }

    /**
     * 异步记录光学投产基础数据历史
     */
    @Async
    public void saveBasicDataHistoryAsync(LPlanBasicData basicData,
                                          String operationType,
                                          String operator,
                                          String oldDataJson) {
        try {
            LPlanHistory history = new LPlanHistory();
            history.setOperationType(operationType);
            history.setTableName("lplan_basic_data");
            if (basicData != null) {
                history.setRecordId(basicData.getId());
                history.setProject(basicData.getProject());
                history.setProjectNo(basicData.getProjectNo());
                history.setYear(basicData.getYear());
                history.setNewData(JSON.toJSONString(basicData));
            }
            if (oldDataJson != null) {
                history.setOldData(oldDataJson);
            }
            history.setOperationTime(LocalDateTime.now());
            history.setOperator(operator != null ? operator : "system");
            basicHistoryMapper.insert(history);
        } catch (Exception e) {
            log.error("异步记录光学投产历史失败，操作类型: {}", operationType, e);
        }
    }
}

