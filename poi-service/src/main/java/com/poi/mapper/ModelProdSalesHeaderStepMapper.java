package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.ModelProdSalesHeaderStep;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface ModelProdSalesHeaderStepMapper extends BaseMapper<ModelProdSalesHeaderStep> {

    @Select("SELECT TOP 1 * FROM model_prod_sales_header_step WHERE step_key = #{stepKey}")
    ModelProdSalesHeaderStep selectByStepKey(String stepKey);
}
