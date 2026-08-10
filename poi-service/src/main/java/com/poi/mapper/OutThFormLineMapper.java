package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.OutThFormLine;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface OutThFormLineMapper extends BaseMapper<OutThFormLine> {
    @Select("SELECT * FROM out_th_form_line WHERE form_id = #{formId} ORDER BY line_no ASC, id ASC")
    List<OutThFormLine> selectByFormId(@Param("formId") Long formId);

    @Select("SELECT legacy_detail_id FROM out_th_form_line WHERE legacy_detail_id IS NOT NULL")
    List<Long> selectAllLegacyDetailIds();

    @Delete("DELETE FROM out_th_form_line WHERE form_id = #{formId}")
    int deleteByFormId(@Param("formId") Long formId);
}
