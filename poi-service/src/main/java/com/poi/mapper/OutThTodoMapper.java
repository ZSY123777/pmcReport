package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.OutThTodo;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface OutThTodoMapper extends BaseMapper<OutThTodo> {
    @Select("SELECT * FROM out_th_todo WHERE month_key BETWEEN #{startMonth} AND #{endMonth} ORDER BY id ASC")
    List<OutThTodo> selectByMonthRange(@Param("startMonth") String startMonth, @Param("endMonth") String endMonth);

    @Select("SELECT TOP 1 * FROM out_th_todo WHERE source_detail_id = #{detailId}")
    OutThTodo selectBySourceDetailId(@Param("detailId") Long detailId);

    @Select("SELECT source_detail_id AS sourceDetailId, id AS todoId FROM out_th_todo WHERE source_detail_id IS NOT NULL")
    List<Map<String, Object>> selectTodoMarks();

    @Select("SELECT COUNT(1) FROM out_th_todo WHERE source_detail_id IS NOT NULL")
    int countMarkedByDetail();

    @Select("SELECT DISTINCT month_key FROM out_th_todo WHERE month_key IS NOT NULL AND LTRIM(RTRIM(month_key)) <> '' ORDER BY month_key ASC")
    List<String> selectDistinctMonthKeys();

    @Select("SELECT ISNULL(status, N'') AS statusName, COUNT(1) AS cnt FROM out_th_todo GROUP BY status")
    List<Map<String, Object>> countGroupByStatus();

    @Delete("DELETE FROM out_th_todo WHERE month_key BETWEEN #{startMonth} AND #{endMonth}")
    int deleteByMonthRange(@Param("startMonth") String startMonth, @Param("endMonth") String endMonth);
}
