package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.DemandPlanBetaRamp;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface DemandPlanBetaRampMapper extends BaseMapper<DemandPlanBetaRamp> {

    @Select("SELECT * FROM demand_plan_beta_ramp WHERE year = #{year} ORDER BY " +
            "ISNULL(pc,''), ISNULL(product_group,''), ISNULL(pm,''), ISNULL(project_name,''), ISNULL(project_code,''), " +
            "ISNULL(site,''), ISNULL(line_type,''), ISNULL(process,''), id ASC")
    List<DemandPlanBetaRamp> selectByYear(@Param("year") Integer year);

    @Select("SELECT * FROM demand_plan_beta_ramp WHERE year BETWEEN #{startYear} AND #{endYear} ORDER BY " +
            "year ASC, ISNULL(pc,''), ISNULL(product_group,''), ISNULL(pm,''), ISNULL(project_name,''), ISNULL(project_code,''), " +
            "ISNULL(site,''), ISNULL(line_type,''), ISNULL(process,''), id ASC")
    List<DemandPlanBetaRamp> selectByYearRange(@Param("startYear") Integer startYear, @Param("endYear") Integer endYear);

    @Delete("DELETE FROM demand_plan_beta_ramp WHERE year = #{year}")
    int deleteByYear(@Param("year") Integer year);
}
