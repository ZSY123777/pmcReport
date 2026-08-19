package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.OutThWarehouseLocation;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface OutThWarehouseLocationMapper extends BaseMapper<OutThWarehouseLocation> {
    @Select("SELECT * FROM out_th_warehouse_location ORDER BY factory_code, sap_location, id")
    List<OutThWarehouseLocation> selectAllOrdered();

    @Select("SELECT TOP 1 * FROM out_th_warehouse_location WHERE factory_code = #{factoryCode} AND sap_location = #{sapLocation}")
    OutThWarehouseLocation selectByFactoryAndSapLocation(@Param("factoryCode") String factoryCode,
                                                         @Param("sapLocation") String sapLocation);
}
