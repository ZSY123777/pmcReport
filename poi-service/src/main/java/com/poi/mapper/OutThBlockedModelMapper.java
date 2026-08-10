package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.OutThBlockedModel;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface OutThBlockedModelMapper extends BaseMapper<OutThBlockedModel> {
    @Select("SELECT * FROM out_th_blocked_model ORDER BY id DESC")
    List<OutThBlockedModel> selectAllOrdered();

    @Select("SELECT TOP 1 * FROM out_th_blocked_model WHERE model = #{model}")
    OutThBlockedModel selectByModel(@Param("model") String model);
}
