package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.FileVaultUser;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface FileVaultUserMapper extends BaseMapper<FileVaultUser> {

    @Select("SELECT TOP 1 * FROM file_vault_user WHERE username = #{username}")
    FileVaultUser selectByUsername(@Param("username") String username);

    @Select("SELECT TOP 1 * FROM file_vault_user WHERE LOWER(username) = LOWER(#{username}) ORDER BY id ASC")
    FileVaultUser selectByUsernameIgnoreCase(@Param("username") String username);

    /**
     * 飞书同名对齐：本名，或历史撞名后缀 {@code 本名#hex}。
     * 例：canon=赖金荣 → 赖金荣 / 赖金荣#95b9d8
     */
    @Select("SELECT * FROM file_vault_user WHERE username = #{canon} OR username LIKE #{canon} + '#%' ORDER BY id ASC")
    List<FileVaultUser> selectByUsernameOrCollisionSuffix(@Param("canon") String canon);

    /**
     * 姓名两端带装饰符号（{@code ★李敏} / {@code 李敏★}）时兜底：先按包含取候选，
     * 再由 {@link com.poi.feishu.FeishuVaultNameMatch#canonicalName} 精确判定，避免误配。
     * 用 CHARINDEX 而非 LIKE，免去 {@code % _ [} 转义问题。
     */
    @Select("SELECT * FROM file_vault_user WHERE CHARINDEX(#{canon}, username) > 0 ORDER BY id ASC")
    List<FileVaultUser> selectByUsernameContaining(@Param("canon") String canon);

    /** 飞书 open_id 存在 file_vault_user.userid */
    @Select("SELECT TOP 1 * FROM file_vault_user WHERE userid = #{userid} ORDER BY id ASC")
    FileVaultUser selectByUserid(@Param("userid") String userid);
}
