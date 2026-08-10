package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.DemandPlanCellNote;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.Map;
import java.util.List;

@Mapper
public interface DemandPlanCellNoteMapper extends BaseMapper<DemandPlanCellNote> {

    @Select("SELECT * FROM demand_plan_cell_note " +
            "WHERE year = #{year} " +
            "AND ISNULL(pc,'') = ISNULL(#{pc},'') " +
            "AND ISNULL(product_group,'') = ISNULL(#{productGroup},'') " +
            "AND ISNULL(pm,'') = ISNULL(#{pm},'') " +
            "AND ISNULL(project_name,'') = ISNULL(#{projectName},'') " +
            "AND ISNULL(project_code,'') = ISNULL(#{projectCode},'') " +
            "AND ISNULL(site,'') = ISNULL(#{site},'') " +
            "AND ISNULL(line_type,'') = ISNULL(#{lineType},'') " +
            "AND ISNULL(process,'') = ISNULL(#{process},'') " +
            "AND ISNULL(process_cycle,'') = ISNULL(#{processCycle},'') " +
            "AND ISNULL(item,'') = ISNULL(#{item},'') " +
            "AND ISNULL(column_key,'') = ISNULL(#{columnKey},'') " +
            "ORDER BY created_at DESC, id DESC")
    List<DemandPlanCellNote> selectByCellKey(@Param("year") Integer year,
                                             @Param("pc") String pc,
                                             @Param("productGroup") String productGroup,
                                             @Param("pm") String pm,
                                             @Param("projectName") String projectName,
                                             @Param("projectCode") String projectCode,
                                             @Param("site") String site,
                                             @Param("lineType") String lineType,
                                             @Param("process") String process,
                                             @Param("processCycle") String processCycle,
                                             @Param("item") String item,
                                             @Param("columnKey") String columnKey);

    @Select("SELECT DISTINCT year, pc, product_group, pm, project_name, project_code, site, line_type, process, process_cycle, item, column_key " +
            "FROM demand_plan_cell_note WHERE year BETWEEN #{startYear} AND #{endYear}")
    List<Map<String, Object>> selectCellNoteKeysByYearRange(@Param("startYear") Integer startYear,
                                                            @Param("endYear") Integer endYear);

    @Select("SELECT * FROM demand_plan_cell_note " +
            "WHERE year BETWEEN #{startYear} AND #{endYear} " +
            "ORDER BY created_at DESC, id DESC")
    List<DemandPlanCellNote> selectByYearRange(@Param("startYear") Integer startYear,
                                               @Param("endYear") Integer endYear);
}

