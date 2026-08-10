package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.OutThRemark;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface OutThRemarkMapper extends BaseMapper<OutThRemark> {
    @Select("SELECT TOP 1 * FROM out_th_remark WHERE tab_name = #{tabName} AND ISNULL(start_month,'') = ISNULL(#{startMonth},'') AND ISNULL(end_month,'') = ISNULL(#{endMonth},'') ORDER BY updated_at DESC, id DESC")
    OutThRemark selectLatest(@Param("tabName") String tabName, @Param("startMonth") String startMonth, @Param("endMonth") String endMonth);
}
