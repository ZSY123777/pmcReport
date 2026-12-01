package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.ModelProdSalesTopLayoutRow;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ModelProdSalesTopLayoutMapper extends BaseMapper<ModelProdSalesTopLayoutRow> {

    @Select("SELECT * FROM model_prod_sales_top_layout ORDER BY kind, sort_no, id")
    List<ModelProdSalesTopLayoutRow> selectAllOrdered();

    @Delete("DELETE FROM model_prod_sales_top_layout")
    int deleteAll();
}
