package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.DemandPlanData;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 需求计划表 Mapper
 */
@Mapper
public interface DemandPlanDataMapper extends BaseMapper<DemandPlanData> {

    /** 复合主键：year + PC、产品组、PM、项目名称、项目代码、厂区、线别、制程、Item */
    @Select("SELECT * FROM demand_plan_data WHERE year = #{year} " +
            "AND ISNULL(pc,'') = ISNULL(#{pc},'') AND ISNULL(product_group,'') = ISNULL(#{productGroup},'') AND ISNULL(pm,'') = ISNULL(#{pm},'') " +
            "AND ISNULL(project_name,'') = ISNULL(#{projectName},'') AND ISNULL(project_code,'') = ISNULL(#{projectCode},'') " +
            "AND ISNULL(site,'') = ISNULL(#{site},'') AND ISNULL(line_type,'') = ISNULL(#{lineType},'') AND ISNULL(process,'') = ISNULL(#{process},'') " +
            "AND ISNULL(item,'') = ISNULL(#{item},'')")
    DemandPlanData selectByUniqueKey(
            @Param("year") Integer year,
            @Param("pc") String pc,
            @Param("productGroup") String productGroup,
            @Param("pm") String pm,
            @Param("projectName") String projectName,
            @Param("projectCode") String projectCode,
            @Param("site") String site,
            @Param("lineType") String lineType,
            @Param("process") String process,
            @Param("item") String item);

    @Select("SELECT * FROM demand_plan_data WHERE year = #{year} ORDER BY " +
            "ISNULL(project_sort_order, 2147483647), " +
            "ISNULL(pc,''), ISNULL(product_group,''), ISNULL(pm,''), ISNULL(project_name,''), ISNULL(project_code,''), " +
            "ISNULL(site,''), ISNULL(line_type,''), ISNULL(process,''), ISNULL(process_cycle,''), " +
            "CASE LOWER(LTRIM(RTRIM(ISNULL(item,'')))) " +
            "WHEN 'plan input' THEN 1 WHEN 'real input' THEN 2 WHEN 'plan output' THEN 3 ELSE 99 END, " +
            "ISNULL(item,''), id ASC")
    List<DemandPlanData> selectByYear(@Param("year") Integer year);

    @Select("SELECT * FROM demand_plan_data WHERE year BETWEEN #{startYear} AND #{endYear} ORDER BY " +
            "year ASC, ISNULL(project_sort_order, 2147483647), " +
            "ISNULL(pc,''), ISNULL(product_group,''), ISNULL(pm,''), ISNULL(project_name,''), ISNULL(project_code,''), " +
            "ISNULL(site,''), ISNULL(line_type,''), ISNULL(process,''), ISNULL(process_cycle,''), " +
            "CASE LOWER(LTRIM(RTRIM(ISNULL(item,'')))) " +
            "WHEN 'plan input' THEN 1 WHEN 'real input' THEN 2 WHEN 'plan output' THEN 3 ELSE 99 END, " +
            "ISNULL(item,''), id ASC")
    List<DemandPlanData> selectByYearRange(@Param("startYear") Integer startYear, @Param("endYear") Integer endYear);

    /**
     * 按项目级复合键删除：year + PC、产品组、PM、项目名称、项目代码、厂区、线别、制程（不区分 Item）
     */
    @Delete("DELETE FROM demand_plan_data WHERE year = #{year} " +
            "AND ISNULL(pc,'') = ISNULL(#{pc},'') AND ISNULL(product_group,'') = ISNULL(#{productGroup},'') AND ISNULL(pm,'') = ISNULL(#{pm},'') " +
            "AND ISNULL(project_name,'') = ISNULL(#{projectName},'') AND ISNULL(project_code,'') = ISNULL(#{projectCode},'') " +
            "AND ISNULL(site,'') = ISNULL(#{site},'') AND ISNULL(line_type,'') = ISNULL(#{lineType},'') AND ISNULL(process,'') = ISNULL(#{process},'')")
    int deleteByYearAndProject(
            @Param("year") Integer year,
            @Param("pc") String pc,
            @Param("productGroup") String productGroup,
            @Param("pm") String pm,
            @Param("projectName") String projectName,
            @Param("projectCode") String projectCode,
            @Param("site") String site,
            @Param("lineType") String lineType,
            @Param("process") String process,
            @Param("item") String item);

    /**
     * 按项目级复合键查询（不区分 Item，含 Plan Input / Real Input / Plan Output 等全部行）
     */
    @Select("SELECT * FROM demand_plan_data WHERE year = #{year} " +
            "AND ISNULL(pc,'') = ISNULL(#{pc},'') AND ISNULL(product_group,'') = ISNULL(#{productGroup},'') AND ISNULL(pm,'') = ISNULL(#{pm},'') " +
            "AND ISNULL(project_name,'') = ISNULL(#{projectName},'') AND ISNULL(project_code,'') = ISNULL(#{projectCode},'') " +
            "AND ISNULL(site,'') = ISNULL(#{site},'') AND ISNULL(line_type,'') = ISNULL(#{lineType},'') AND ISNULL(process,'') = ISNULL(#{process},'') " +
            "ORDER BY " +
            "CASE LOWER(LTRIM(RTRIM(ISNULL(item,'')))) " +
            "WHEN 'plan input' THEN 1 WHEN 'real input' THEN 2 WHEN 'plan output' THEN 3 ELSE 99 END, " +
            "ISNULL(item,''), id ASC")
    List<DemandPlanData> selectByYearAndProject(
            @Param("year") Integer year,
            @Param("pc") String pc,
            @Param("productGroup") String productGroup,
            @Param("pm") String pm,
            @Param("projectName") String projectName,
            @Param("projectCode") String projectCode,
            @Param("site") String site,
            @Param("lineType") String lineType,
            @Param("process") String process);

    @Select("SELECT ISNULL(MAX(project_sort_order), 0) FROM demand_plan_data WHERE year = #{year}")
    Integer selectMaxProjectSortOrderByYear(@Param("year") Integer year);

    /**
     * 按“旧项目级复合键”更新项目基础信息（影响该项目下全部 Item 行）
     */
    @Update("UPDATE demand_plan_data SET " +
            "pc = #{newPc}, product_group = #{newProductGroup}, pm = #{newPm}, " +
            "project_name = #{newProjectName}, project_code = #{newProjectCode}, " +
            "site = #{newSite}, line_type = #{newLineType}, process = #{newProcess}, process_cycle = #{newProcessCycle}, " +
            "updated_at = GETDATE() " +
            "WHERE year = #{year} " +
            "AND ISNULL(pc,'') = ISNULL(#{oldPc},'') AND ISNULL(product_group,'') = ISNULL(#{oldProductGroup},'') " +
            "AND ISNULL(pm,'') = ISNULL(#{oldPm},'') AND ISNULL(project_name,'') = ISNULL(#{oldProjectName},'') " +
            "AND ISNULL(project_code,'') = ISNULL(#{oldProjectCode},'') AND ISNULL(site,'') = ISNULL(#{oldSite},'') " +
            "AND ISNULL(line_type,'') = ISNULL(#{oldLineType},'') AND ISNULL(process,'') = ISNULL(#{oldProcess},'')")
    int updateProjectByOldKey(
            @Param("year") Integer year,
            @Param("oldPc") String oldPc,
            @Param("oldProductGroup") String oldProductGroup,
            @Param("oldPm") String oldPm,
            @Param("oldProjectName") String oldProjectName,
            @Param("oldProjectCode") String oldProjectCode,
            @Param("oldSite") String oldSite,
            @Param("oldLineType") String oldLineType,
            @Param("oldProcess") String oldProcess,
            @Param("newPc") String newPc,
            @Param("newProductGroup") String newProductGroup,
            @Param("newPm") String newPm,
            @Param("newProjectName") String newProjectName,
            @Param("newProjectCode") String newProjectCode,
            @Param("newSite") String newSite,
            @Param("newLineType") String newLineType,
            @Param("newProcess") String newProcess,
            @Param("newProcessCycle") String newProcessCycle
    );

    @Update("UPDATE demand_plan_data SET project_sort_order = #{projectSortOrder} " +
            "WHERE year = #{year} " +
            "AND ISNULL(pc,'') = ISNULL(#{pc},'') AND ISNULL(product_group,'') = ISNULL(#{productGroup},'') AND ISNULL(pm,'') = ISNULL(#{pm},'') " +
            "AND ISNULL(project_name,'') = ISNULL(#{projectName},'') AND ISNULL(project_code,'') = ISNULL(#{projectCode},'') " +
            "AND ISNULL(site,'') = ISNULL(#{site},'') AND ISNULL(line_type,'') = ISNULL(#{lineType},'') AND ISNULL(process,'') = ISNULL(#{process},'')")
    int updateProjectSortOrderByProject(
            @Param("year") Integer year,
            @Param("pc") String pc,
            @Param("productGroup") String productGroup,
            @Param("pm") String pm,
            @Param("projectName") String projectName,
            @Param("projectCode") String projectCode,
            @Param("site") String site,
            @Param("lineType") String lineType,
            @Param("process") String process,
            @Param("projectSortOrder") Integer projectSortOrder
    );
}
