package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.DemandPlanYieldData;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 需求计划良率表 Mapper
 */
@Mapper
public interface DemandPlanYieldDataMapper extends BaseMapper<DemandPlanYieldData> {

    @Select("SELECT * FROM demand_plan_yield WHERE year = #{year} ORDER BY id ASC")
    List<DemandPlanYieldData> selectByYear(@Param("year") Integer year);

    @Select("SELECT * FROM demand_plan_yield WHERE year BETWEEN #{startYear} AND #{endYear} ORDER BY year ASC, id ASC")
    List<DemandPlanYieldData> selectByYearRange(@Param("startYear") Integer startYear, @Param("endYear") Integer endYear);

    @Delete("DELETE FROM demand_plan_yield WHERE year = #{year}")
    int deleteByYear(@Param("year") Integer year);
}
