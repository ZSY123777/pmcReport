package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.DemandPlanChangeDataLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 需求计划「变更数据」修改日志 Mapper
 */
@Mapper
public interface DemandPlanChangeDataLogMapper extends BaseMapper<DemandPlanChangeDataLog> {

    @Select("SELECT TOP(#{limit}) " +
            "id, year, pc, product_group, pm, project_name, project_code, site, line_type, process, process_cycle, item, " +
            "change_type, changed_period_keys, created_at " +
            "FROM demand_plan_change_data_log " +
            "WHERE year = #{year} " +
            "ORDER BY id DESC")
    List<DemandPlanChangeDataLog> selectTopByYear(@Param("year") Integer year, @Param("limit") int limit);

    @Select("SELECT * FROM demand_plan_change_data_log WHERE id = #{id}")
    DemandPlanChangeDataLog selectById(@Param("id") Long id);

    @Select("SELECT * FROM demand_plan_change_data_log WHERE operation_id = #{operationId} ORDER BY id ASC")
    List<DemandPlanChangeDataLog> selectByOperationId(@Param("operationId") String operationId);

    @Select("SELECT * FROM demand_plan_change_data_log " +
            "WHERE is_obsolete = 0 AND id > #{id} " +
            "AND UPPER(ISNULL(change_type,'')) <> 'ROLLBACK' " +
            "ORDER BY id DESC")
    List<DemandPlanChangeDataLog> selectActiveAfterId(@Param("id") Long id);

    @Select("SELECT * FROM demand_plan_change_data_log " +
            "WHERE year >= #{startYear} AND year <= #{endYear} AND created_at > #{cutoffTime} " +
            "ORDER BY id DESC")
    List<DemandPlanChangeDataLog> selectAfterTime(@Param("startYear") Integer startYear,
                                                  @Param("endYear") Integer endYear,
                                                  @Param("cutoffTime") LocalDateTime cutoffTime);

    @Select("SELECT ISNULL(MAX(id), 0) FROM demand_plan_change_data_log")
    long selectMaxId();

    /**
     * 将同一业务行、id 在 (fromId, upToId] 内的日志标为失效（不含恢复操作本身新生成的 id &gt; upToId 的记录）
     */
    @Update("UPDATE demand_plan_change_data_log SET is_obsolete = 1 WHERE is_obsolete = 0 " +
            "AND id > #{fromId} AND id <= #{upToId} AND year = #{year} " +
            "AND ISNULL(pc,'') = ISNULL(#{pc},'') AND ISNULL(product_group,'') = ISNULL(#{productGroup},'') AND ISNULL(pm,'') = ISNULL(#{pm},'') " +
            "AND ISNULL(project_name,'') = ISNULL(#{projectName},'') AND ISNULL(project_code,'') = ISNULL(#{projectCode},'') " +
            "AND ISNULL(site,'') = ISNULL(#{site},'') AND ISNULL(line_type,'') = ISNULL(#{lineType},'') " +
            "AND ISNULL(process,'') = ISNULL(#{process},'') AND ISNULL(process_cycle,'') = ISNULL(#{processCycle},'') " +
            "AND ISNULL(item,'') = ISNULL(#{item},'')")
    int markObsoleteNewerSameRow(
            @Param("fromId") long fromId,
            @Param("upToId") long upToId,
            @Param("year") Integer year,
            @Param("pc") String pc,
            @Param("productGroup") String productGroup,
            @Param("pm") String pm,
            @Param("projectName") String projectName,
            @Param("projectCode") String projectCode,
            @Param("site") String site,
            @Param("lineType") String lineType,
            @Param("process") String process,
            @Param("processCycle") String processCycle,
            @Param("item") String item);

    @Update("UPDATE demand_plan_change_data_log SET is_obsolete = 1 WHERE is_obsolete = 0 AND operation_id = #{operationId}")
    int markObsoleteByOperationId(@Param("operationId") String operationId);

    @Update("UPDATE demand_plan_change_data_log SET is_obsolete = 1 WHERE is_obsolete = 0 AND id = #{id}")
    int markObsoleteById(@Param("id") Long id);
}

