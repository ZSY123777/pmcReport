package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.OutThFormShare;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface OutThFormShareMapper extends BaseMapper<OutThFormShare> {

    @Select("SELECT * FROM out_th_form_share WHERE form_id = #{formId} ORDER BY id ASC")
    List<OutThFormShare> selectByFormId(@Param("formId") Long formId);

    @Select("SELECT form_id FROM out_th_form_share WHERE LOWER(shared_to) = LOWER(#{username})")
    List<Long> selectFormIdsBySharedTo(@Param("username") String username);

    @Select("SELECT COUNT(1) FROM out_th_form_share WHERE form_id = #{formId} AND LOWER(shared_to) = LOWER(#{username})")
    int countByFormIdAndSharedTo(@Param("formId") Long formId, @Param("username") String username);

    @Delete("DELETE FROM out_th_form_share WHERE form_id = #{formId}")
    int deleteByFormId(@Param("formId") Long formId);
}
