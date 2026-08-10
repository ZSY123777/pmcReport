package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.LPlanHistory;
import org.apache.ibatis.annotations.Mapper;

/**
 * LPlan历史表Mapper（用于光学投产基础数据）
 */
@Mapper
public interface LPlanHistoryMapper extends BaseMapper<LPlanHistory> {
}
