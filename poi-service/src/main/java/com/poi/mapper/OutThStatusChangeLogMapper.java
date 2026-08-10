package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.OutThStatusChangeLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface OutThStatusChangeLogMapper extends BaseMapper<OutThStatusChangeLog> {

    @Select("SELECT TOP 200 * FROM out_th_status_change_log "
            + "WHERE tab_name = #{tabName} AND record_id = #{recordId} "
            + "ORDER BY id DESC")
    List<OutThStatusChangeLog> selectByRecord(@Param("tabName") String tabName, @Param("recordId") Long recordId);
}
