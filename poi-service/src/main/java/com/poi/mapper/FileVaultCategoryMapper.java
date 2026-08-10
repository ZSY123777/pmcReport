package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.FileVaultCategory;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface FileVaultCategoryMapper extends BaseMapper<FileVaultCategory> {

    @Select("SELECT COUNT(1) FROM file_vault_item WHERE category_id = #{categoryId} AND deleted_at IS NULL")
    int countItemsByCategoryId(@Param("categoryId") long categoryId);

    @Select("SELECT COUNT(1) FROM file_vault_item WHERE category_id = #{categoryId}")
    int countAllItemsByCategoryId(@Param("categoryId") long categoryId);

    @Select("SELECT COUNT(1) FROM file_vault_item WHERE category_id IS NULL AND deleted_at IS NULL")
    int countUncategorizedItems();
}
