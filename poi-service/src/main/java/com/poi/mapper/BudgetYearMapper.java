package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.BudgetYear;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * 年度预算表Mapper
 */
@Mapper
public interface BudgetYearMapper extends BaseMapper<BudgetYear> {
    
    /**
     * 按年份范围查询预算数据，对于相同的year、main_category、sub_category，只返回最新的一条记录
     * 
     * @param startYear 开始年份
     * @param endYear 结束年份
     * @return 预算数据列表
     */
    @Select("SELECT year, main_category, sub_category, sub_total_usd, sub_total_rmb, " +
            "exchange_rate, status, created_at, created_by, version " +
            "FROM ( " +
            "    SELECT *, " +
            "           ROW_NUMBER() OVER (PARTITION BY year, main_category, sub_category ORDER BY created_at DESC) as rn " +
            "    FROM budget_year " +
            "    WHERE (#{startYear} IS NULL OR year >= #{startYear}) " +
            "      AND (#{endYear} IS NULL OR year <= #{endYear}) " +
            ") t " +
            "WHERE rn = 1 " +
            "ORDER BY year ASC, main_category ASC, sub_category ASC")
    List<BudgetYear> selectLatestByYearRange(@Param("startYear") Integer startYear, @Param("endYear") Integer endYear);
    
    /**
     * 按年份范围和版本查询预算数据，对于相同的year、main_category、sub_category，只返回最新的一条记录
     * 
     * @param startYear 开始年份
     * @param endYear 结束年份
     * @param version 版本号
     * @return 预算数据列表
     */
    @Select("SELECT year, main_category, sub_category, sub_total_usd, sub_total_rmb, " +
            "exchange_rate, status, created_at, created_by, version " +
            "FROM ( " +
            "    SELECT *, " +
            "           ROW_NUMBER() OVER (PARTITION BY year, main_category, sub_category ORDER BY created_at DESC) as rn " +
            "    FROM budget_year " +
            "    WHERE (#{startYear} IS NULL OR year >= #{startYear}) " +
            "      AND (#{endYear} IS NULL OR year <= #{endYear}) " +
            "      AND (#{version} IS NULL OR version = #{version}) " +
            ") t " +
            "WHERE rn = 1 " +
            "ORDER BY year ASC, main_category ASC, sub_category ASC")
    List<BudgetYear> selectLatestByYearRangeAndVersion(@Param("startYear") Integer startYear, 
                                                        @Param("endYear") Integer endYear, 
                                                        @Param("version") String version);
}

