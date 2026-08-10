package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.OutThForm;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface OutThFormMapper extends BaseMapper<OutThForm> {
    @Select("SELECT * FROM out_th_form WHERE month_key BETWEEN #{startMonth} AND #{endMonth} ORDER BY id DESC")
    List<OutThForm> selectByMonthRange(@Param("startMonth") String startMonth, @Param("endMonth") String endMonth);

    @Select("SELECT DISTINCT month_key FROM out_th_form WHERE month_key IS NOT NULL AND LTRIM(RTRIM(month_key)) <> '' ORDER BY month_key ASC")
    List<String> selectDistinctMonthKeys();

    @Select("SELECT ISNULL(status, N'') AS statusName, COUNT(1) AS cnt FROM out_th_form GROUP BY status")
    List<Map<String, Object>> countGroupByStatus();

    @Select("SELECT ISNULL(status, N'') AS statusName, COUNT(1) AS cnt FROM out_th_form WHERE created_by = #{createdBy} GROUP BY status")
    List<Map<String, Object>> countGroupByStatusForCreator(@Param("createdBy") String createdBy);

    @Select("SELECT form_no FROM out_th_form WHERE form_no LIKE #{prefix} + N'%'")
    List<String> selectFormNosStartingWith(@Param("prefix") String prefix);
}
