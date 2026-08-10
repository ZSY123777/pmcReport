package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.FileVaultCategoryAcl;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface FileVaultCategoryAclMapper extends BaseMapper<FileVaultCategoryAcl> {

    @Select("SELECT * FROM file_vault_category_acl WHERE category_id = #{categoryId} ORDER BY username")
    List<FileVaultCategoryAcl> selectByCategoryId(@Param("categoryId") long categoryId);

    @Select("SELECT TOP 1 * FROM file_vault_category_acl WHERE category_id = #{categoryId} AND username = #{username}")
    FileVaultCategoryAcl selectByCategoryAndUser(@Param("categoryId") long categoryId, @Param("username") String username);

    @Select("SELECT DISTINCT category_id FROM file_vault_category_acl WHERE username = #{username}")
    List<Long> selectCategoryIdsByUsername(@Param("username") String username);

    @Delete("DELETE FROM file_vault_category_acl WHERE category_id = #{categoryId}")
    int deleteByCategoryId(@Param("categoryId") long categoryId);
}
