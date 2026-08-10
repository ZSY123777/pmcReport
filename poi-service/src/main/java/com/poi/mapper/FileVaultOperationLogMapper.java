package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.FileVaultOperationLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

@Mapper
public interface FileVaultOperationLogMapper extends BaseMapper<FileVaultOperationLog> {

    String KEYWORD_FILTER = "<if test='kw != null and kw != \"\"'>"
            + " AND (l.username LIKE #{kw} OR l.action LIKE #{kw} OR l.file_name LIKE #{kw} OR l.detail LIKE #{kw})"
            + "</if>";

    @Select("<script>SELECT l.id, l.item_id, l.category_id, l.action, l.username, l.file_name, l.detail, l.created_at "
            + "FROM file_vault_operation_log l WHERE 1=1 " + KEYWORD_FILTER
            + " ORDER BY l.created_at DESC OFFSET #{offset} ROWS FETCH NEXT #{limit} ROWS ONLY</script>")
    List<Map<String, Object>> selectPage(@Param("kw") String kw,
                                         @Param("offset") int offset,
                                         @Param("limit") int limit);

    @Select("<script>SELECT COUNT(1) FROM file_vault_operation_log l WHERE 1=1 " + KEYWORD_FILTER + "</script>")
    int countPage(@Param("kw") String kw);
}
