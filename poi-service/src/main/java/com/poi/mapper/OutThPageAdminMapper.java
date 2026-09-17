package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.OutThPageAdmin;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface OutThPageAdminMapper extends BaseMapper<OutThPageAdmin> {

    @Select("SELECT * FROM out_th_page_admin ORDER BY id ASC")
    List<OutThPageAdmin> selectAllOrdered();

    @Select("SELECT COUNT(1) FROM out_th_page_admin WHERE LOWER(username) = LOWER(#{username})")
    int countByUsername(@Param("username") String username);

    @Select("SELECT TOP 1 * FROM out_th_page_admin WHERE LOWER(username) = LOWER(#{username}) ORDER BY id ASC")
    OutThPageAdmin selectFirstByUsername(@Param("username") String username);

    @Select("SELECT * FROM out_th_page_admin WHERE LOWER(ISNULL(role_code, N'')) = N'material_admin' ORDER BY id ASC")
    List<OutThPageAdmin> selectMaterialAdmins();

    @Delete("DELETE FROM out_th_page_admin WHERE LOWER(username) = LOWER(#{username})")
    int deleteByUsername(@Param("username") String username);
}
