package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.OutThCustomsModel;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface OutThCustomsModelMapper extends BaseMapper<OutThCustomsModel> {
    @Select("SELECT * FROM out_th_customs_model ORDER BY id DESC")
    List<OutThCustomsModel> selectAllOrdered();

    @Select("SELECT TOP 1 * FROM out_th_customs_model WHERE model = #{model}")
    OutThCustomsModel selectByModel(@Param("model") String model);

    @Select("SELECT COUNT(1) FROM out_th_customs_model WHERE confirm_status = N'待确认'")
    int countPendingConfirm();

    @Select("SELECT COUNT(1) FROM out_th_customs_model WHERE confirm_status = N'待确认' AND LOWER(LTRIM(RTRIM(created_by))) = LOWER(LTRIM(RTRIM(#{createdBy})))")
    int countPendingConfirmByCreator(@Param("createdBy") String createdBy);
}
