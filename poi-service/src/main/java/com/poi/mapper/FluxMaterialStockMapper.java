package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.FluxMaterialStock;
import org.apache.ibatis.annotations.Mapper;

/**
 * 材料库存导出明细 Mapper
 */
@Mapper
public interface FluxMaterialStockMapper extends BaseMapper<FluxMaterialStock> {
}