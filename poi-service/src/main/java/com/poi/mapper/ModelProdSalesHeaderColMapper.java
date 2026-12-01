package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.ModelProdSalesHeaderCol;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ModelProdSalesHeaderColMapper extends BaseMapper<ModelProdSalesHeaderCol> {

    @Select("SELECT * FROM model_prod_sales_header_col "
            + "WHERE enabled = 1 AND scope_key = #{scopeKey} "
            + "ORDER BY sort_order, id")
    List<ModelProdSalesHeaderCol> selectByScope(String scopeKey);

    @Select("SELECT * FROM model_prod_sales_header_col WHERE enabled = 1 ORDER BY scope_key, sort_order, id")
    List<ModelProdSalesHeaderCol> selectEnabled();
}
