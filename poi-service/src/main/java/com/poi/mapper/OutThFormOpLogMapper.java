package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.OutThFormOpLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface OutThFormOpLogMapper extends BaseMapper<OutThFormOpLog> {
    @Select("SELECT * FROM out_th_form_op_log WHERE form_id = #{formId} ORDER BY id DESC")
    List<OutThFormOpLog> selectByFormId(@Param("formId") Long formId);

    @org.apache.ibatis.annotations.Delete("DELETE FROM out_th_form_op_log WHERE form_id = #{formId}")
    int deleteByFormId(@Param("formId") Long formId);
}
