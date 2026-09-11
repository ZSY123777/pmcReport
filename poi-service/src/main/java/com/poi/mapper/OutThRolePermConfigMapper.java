package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.OutThRolePermConfig;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface OutThRolePermConfigMapper extends BaseMapper<OutThRolePermConfig> {

    @Select("SELECT TOP 1 * FROM out_th_role_perm_config WHERE id = 1")
    OutThRolePermConfig selectConfig();
}
