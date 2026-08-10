package com.poi.service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 需求计划服务（demandPlan 页面专用）
 */
public interface DemandPlanService {

    /**
     * 列表：按年份查询
     *
     * @param year 年份（可选，null 则不过滤）
     * @return 列表数据，每项含基础列 + year + period_data 解析后的日期键值
     */
    List<Map<String, Object>> listByYear(Integer year, String pc);

    /**
     * 列表：按年份范围查询，并支持关键字筛选（后端筛选）
     *
     * @param startYear 起始年份（含）
     * @param endYear   结束年份（含）
     * @param keyword   关键字（可选）
     */
    List<Map<String, Object>> listByYearRange(Integer startYear, Integer endYear, String keyword, String pc);

    /**
     * 导入项目保存：批量插入/更新基础列，period_data 可为空
     *
     * @param dataList 每项含 PC、产品组、PM、项目名称、项目代码、厂区、线别、制程、制程周期、Item
     * @param year     年份
     * @return 保存结果（insertCount, updateCount, failCount 等）
     */
    Map<String, Object> saveProjects(List<Map<String, Object>> dataList, Integer year);

    /**
     * 项目信息变更：按旧项目键定位并更新为新项目信息（仅基础字段，不改周期数据）
     */
    Map<String, Object> updateProjects(List<Map<String, Object>> dataList, Integer year);

    /**
     * 变更数据保存：按 year + 项目名称 + 项目代码 + Item 唯一键 upsert，含周期列写入 period_data JSON
     *
     * @param dataList 每项含基础列 + 各日期列（如 2026/1/1）
     * @param year     年份
     * @return 保存结果
     */
    Map<String, Object> saveChangeData(List<Map<String, Object>> dataList, Integer year);

    /**
     * 按与需求计划页一致的规则对该年全部投产明细重算 Plan Output（含良率、光学→模块第二轮）并写回库。
     * 用于良率整年清空等需全表对齐的场景。
     */
    int recalculatePlanOutputFormulasForYear(Integer year);

    /**
     * 仅对与给定五键（良率匹配键）相关的分组及光学↔模块联动涉及分组做内存重算并写回库；手填格由公式引擎保留。
     */
    int recalculatePlanOutputFormulasForYieldKeys(Integer year, Set<String> yieldFiveKeys);

    /**
     * 变更数据修改日志分页列表（不含变更前后明细，仅返回摘要）
     *
     * @return data 含 total、list
     */
    Map<String, Object> listChangeDataLogsPage(Integer startYear, Integer endYear, Integer pageNum, Integer pageSize,
                                               LocalDateTime timeStart, LocalDateTime timeEnd);

    /**
     * 变更数据修改日志明细（返回 period_before / period_after）
     */
    Map<String, Object> getChangeDataLogDetail(Long id);

    /**
     * 恢复预览：从最新一条有效记录回放至目标记录（包含目标记录）后的聚合差异。
     */
    Map<String, Object> previewRestoreFromChangeDataLog(Long id);

    /**
     * 按某条修改记录将 demand_plan_data 恢复至该时刻快照（INSERT/UPDATE 用 period_after，DELETE 用 period_before 重建），
     * 并将同一条业务记录上较新的日志标为失效（is_obsolete），不删记录。
     */
    Map<String, Object> restoreFromChangeDataLog(Long id);

    /**
     * 单元格备注列表（按 created_at/id 倒序）
     */
    List<Map<String, Object>> listCellNotes(Map<String, Object> key);

    /**
     * 备注存在键（用于前端标记有备注的单元格）
     */
    List<Map<String, Object>> listCellNoteKeys(Integer startYear, Integer endYear);

    /**
     * 新增单元格备注
     */
    Map<String, Object> addCellNote(Map<String, Object> payload);

    /**
     * 删除单元格备注
     */
    boolean deleteCellNote(Long id);

    /**
     * 删除项目：按年份 + 项目列表（项目名称、项目代码）删除，会删除该项目下所有 Item 行
     *
     * @param projects 项目列表，每项含 项目名称、项目代码
     * @param year     年份
     * @return 删除结果（deleteCount 等）
     */
    Map<String, Object> deleteProjects(List<Map<String, Object>> projects, Integer year);
}
