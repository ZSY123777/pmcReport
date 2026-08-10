package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.OutThFormStatusLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface OutThFormStatusLogMapper extends BaseMapper<OutThFormStatusLog> {
    @Select("SELECT * FROM out_th_form_status_log WHERE form_id = #{formId} ORDER BY id DESC")
    List<OutThFormStatusLog> selectByFormId(@Param("formId") Long formId);

    @Select("SELECT form_id AS formId, MAX(created_at) AS lastAt FROM out_th_form_status_log GROUP BY form_id")
    List<java.util.Map<String, Object>> selectLatestAtByForm();

    @org.apache.ibatis.annotations.Delete("DELETE FROM out_th_form_status_log WHERE form_id = #{formId}")
    int deleteByFormId(@Param("formId") Long formId);
}
