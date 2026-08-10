package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.LPlanImportMaster;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * LPlan导入主表Mapper
 */
@Mapper
public interface LPlanImportMasterMapper extends BaseMapper<LPlanImportMaster> {
    
    /**
     * 获取指定年月下的最大版本号
     * @param year 年份
     * @param month 月份
     * @return 最大版本号（如：v3），如果没有则返回null
     */
    @Select("SELECT TOP 1 version FROM lplan_import_master " +
            "WHERE year = #{year} AND month = #{month} " +
            "ORDER BY import_id DESC")
    String getMaxVersionByYearAndMonth(@Param("year") Integer year, @Param("month") Integer month);
}

