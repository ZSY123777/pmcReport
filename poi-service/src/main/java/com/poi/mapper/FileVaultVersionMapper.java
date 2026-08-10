package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.FileVaultVersion;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface FileVaultVersionMapper extends BaseMapper<FileVaultVersion> {

    @Select("SELECT id, item_id, version_no, file_name, content_type, file_size, operator, upload_note, created_at "
            + "FROM file_vault_version WHERE item_id = #{itemId} ORDER BY version_no DESC")
    List<Map<String, Object>> selectMetaListByItemId(@Param("itemId") long itemId);

    @Select("SELECT TOP 1 id, item_id, version_no, file_name, content_type, file_data, file_size, operator, upload_note, created_at "
            + "FROM file_vault_version WHERE item_id = #{itemId} AND version_no = #{versionNo}")
    FileVaultVersion selectWithFileData(@Param("itemId") long itemId, @Param("versionNo") int versionNo);
}
