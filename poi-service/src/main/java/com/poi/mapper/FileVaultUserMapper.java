package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.FileVaultUser;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface FileVaultUserMapper extends BaseMapper<FileVaultUser> {

    @Select("SELECT TOP 1 * FROM file_vault_user WHERE username = #{username}")
    FileVaultUser selectByUsername(@Param("username") String username);

    @Select("SELECT TOP 1 * FROM file_vault_user WHERE LOWER(username) = LOWER(#{username}) ORDER BY id ASC")
    FileVaultUser selectByUsernameIgnoreCase(@Param("username") String username);
}
