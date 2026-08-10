package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.OutThFormTodo;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface OutThFormTodoMapper extends BaseMapper<OutThFormTodo> {
    @Select("SELECT form_id AS formId, id AS todoId FROM out_th_form_todo")
    List<Map<String, Object>> selectTodoMarks();

    @Select("SELECT COUNT(1) FROM out_th_form_todo")
    int countMarked();

    @Select("SELECT * FROM out_th_form_todo WHERE form_id = #{formId}")
    OutThFormTodo selectByFormId(@Param("formId") Long formId);

    @Delete("DELETE FROM out_th_form_todo WHERE form_id = #{formId}")
    int deleteByFormId(@Param("formId") Long formId);
}
