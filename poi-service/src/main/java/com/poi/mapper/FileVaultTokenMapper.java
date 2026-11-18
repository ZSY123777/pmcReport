package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.FileVaultToken;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface FileVaultTokenMapper extends BaseMapper<FileVaultToken> {

    @Select("SELECT TOP 1 * FROM file_vault_token WHERE token = #{token} AND status = N'active'")
    FileVaultToken selectActiveByToken(@Param("token") String token);

    @Select("SELECT TOP 1 * FROM file_vault_token WHERE token = #{token}")
    FileVaultToken selectByToken(@Param("token") String token);

    @Select("SELECT TOP 1 * FROM file_vault_token WHERE user_id = #{userId} AND status = N'active' ORDER BY id DESC")
    FileVaultToken selectLatestActiveByUserId(@Param("userId") Long userId);

    @Select("SELECT TOP 1 * FROM file_vault_token WHERE user_id IS NULL AND username = #{username} AND status = N'active' ORDER BY id DESC")
    FileVaultToken selectLatestActiveByUsername(@Param("username") String username);

    @Select("SELECT * FROM file_vault_token WHERE status = N'active'")
    List<FileVaultToken> selectAllActive();

    @Update("UPDATE file_vault_token SET last_used_at = #{lastUsedAt}, use_count = #{useCount} WHERE id = #{id}")
    int updateUsage(@Param("id") Long id,
                    @Param("lastUsedAt") LocalDateTime lastUsedAt,
                    @Param("useCount") int useCount);
}
