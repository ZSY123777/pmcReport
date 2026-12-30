package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.ModelProdSalesYearWindowRow;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface ModelProdSalesYearWindowMapper extends BaseMapper<ModelProdSalesYearWindowRow> {

    @Select("SELECT TOP 1 * FROM model_prod_sales_year_window ORDER BY id")
    ModelProdSalesYearWindowRow selectOneRow();

    @Delete("DELETE FROM model_prod_sales_year_window")
    int deleteAll();
}
