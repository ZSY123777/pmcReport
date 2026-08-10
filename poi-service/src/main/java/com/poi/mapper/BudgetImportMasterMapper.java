package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.BudgetImportMaster;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 预算导入主表Mapper
 */
@Mapper
public interface BudgetImportMasterMapper extends BaseMapper<BudgetImportMaster> {
    
    /**
     * 获取指定年份的最大版本号
     * @param year 年份
     * @return 最大版本号（如：v3），如果没有则返回null
     */
    @Select("SELECT TOP 1 version FROM budget_import_master " +
            "WHERE EXISTS (SELECT 1 FROM budget_year WHERE budget_year.version = budget_import_master.version AND budget_year.year = #{year}) " +
            "ORDER BY import_id DESC")
    String getMaxVersionByYear(@Param("year") Integer year);
}

