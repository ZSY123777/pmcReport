package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.ModelProdSalesPlant;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ModelProdSalesPlantMapper extends BaseMapper<ModelProdSalesPlant> {

    @Select("SELECT * FROM model_prod_sales_plant "
            + "WHERE enabled = 1 "
            + "ORDER BY sort_no, id")
    List<ModelProdSalesPlant> selectEnabledOrdered();

    @Select("SELECT * FROM model_prod_sales_plant ORDER BY sort_no, id")
    List<ModelProdSalesPlant> selectAllOrdered();

    @Delete("DELETE FROM model_prod_sales_plant")
    int deleteAll();
}
