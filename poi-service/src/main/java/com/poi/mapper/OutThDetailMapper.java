package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.OutThDetail;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface OutThDetailMapper extends BaseMapper<OutThDetail> {
    @Select("SELECT * FROM out_th_detail ORDER BY id ASC")
    List<OutThDetail> selectAll();

    @Select("SELECT * FROM out_th_detail WHERE month_key BETWEEN #{startMonth} AND #{endMonth} ORDER BY id ASC")
    List<OutThDetail> selectByMonthRange(@Param("startMonth") String startMonth, @Param("endMonth") String endMonth);

    @Select("SELECT DISTINCT month_key FROM out_th_detail WHERE month_key IS NOT NULL AND LTRIM(RTRIM(month_key)) <> '' ORDER BY month_key ASC")
    List<String> selectDistinctMonthKeys();

    @Select("SELECT ISNULL(status, N'') AS statusName, COUNT(1) AS cnt FROM out_th_detail GROUP BY status")
    List<Map<String, Object>> countGroupByStatus();

    @Delete("DELETE FROM out_th_detail WHERE month_key BETWEEN #{startMonth} AND #{endMonth}")
    int deleteByMonthRange(@Param("startMonth") String startMonth, @Param("endMonth") String endMonth);
}
