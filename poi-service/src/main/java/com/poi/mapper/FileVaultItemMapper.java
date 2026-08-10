package com.poi.mapper;



import com.baomidou.mybatisplus.core.mapper.BaseMapper;

import com.poi.entity.FileVaultItem;

import org.apache.ibatis.annotations.Mapper;

import org.apache.ibatis.annotations.Param;

import org.apache.ibatis.annotations.Select;



import java.util.List;

import java.util.Map;



@Mapper

public interface FileVaultItemMapper extends BaseMapper<FileVaultItem> {



    String ITEM_SELECT = "SELECT i.id AS item_id, i.category_id, i.owner_username, i.remark AS item_remark, "

            + "i.current_version_no, i.created_at AS item_created_at, i.updated_at AS item_updated_at, "

            + "i.deleted_at, i.deleted_by, "

            + "c.name AS category_name, "

            + "v.version_no, v.file_name, v.content_type, v.file_size, v.operator, v.upload_note, "

            + "v.created_at AS version_created_at, "

            + "(SELECT COUNT(1) FROM file_vault_version vv WHERE vv.item_id = i.id) AS version_count "

            + "FROM file_vault_item i "

            + "INNER JOIN file_vault_version v ON v.item_id = i.id AND v.version_no = i.current_version_no "

            + "LEFT JOIN file_vault_category c ON c.id = i.category_id ";



    String ACTIVE = " AND i.deleted_at IS NULL ";



    String TRASH = " AND i.deleted_at IS NOT NULL ";



    String KEYWORD_FILTER = "<if test='kw != null and kw != \"\"'>"

            + " AND (v.file_name LIKE #{kw} OR i.remark LIKE #{kw} OR i.owner_username LIKE #{kw} "

            + " OR v.operator LIKE #{kw} OR c.name LIKE #{kw} OR i.deleted_by LIKE #{kw})"

            + "</if>";



    String TRASH_VISIBILITY = "<choose>"

            + "<when test='manager'> AND 1=1 </when>"

            + "<otherwise> AND (i.deleted_by = #{username} OR i.owner_username = #{username}) </otherwise>"

            + "</choose>";



    @Select(ITEM_SELECT + "WHERE i.deleted_at IS NULL ORDER BY i.updated_at DESC")

    List<Map<String, Object>> selectListWithCurrentVersion();



    @Select(ITEM_SELECT + "WHERE i.category_id IS NULL AND i.deleted_at IS NULL ORDER BY i.updated_at DESC")

    List<Map<String, Object>> selectListUncategorized();



    @Select(ITEM_SELECT + "WHERE i.category_id = #{categoryId} AND i.deleted_at IS NULL ORDER BY i.updated_at DESC")

    List<Map<String, Object>> selectListByCategoryId(@Param("categoryId") long categoryId);



    @Select("<script>" + ITEM_SELECT

            + "WHERE i.category_id IS NULL " + ACTIVE + KEYWORD_FILTER

            + " ORDER BY i.updated_at DESC OFFSET #{offset} ROWS FETCH NEXT #{limit} ROWS ONLY"

            + "</script>")

    List<Map<String, Object>> selectPageUncategorized(@Param("kw") String kw,

                                                       @Param("offset") int offset,

                                                       @Param("limit") int limit);



    @Select("<script>" + ITEM_SELECT

            + "WHERE i.category_id = #{categoryId} " + ACTIVE + KEYWORD_FILTER

            + " ORDER BY i.updated_at DESC OFFSET #{offset} ROWS FETCH NEXT #{limit} ROWS ONLY"

            + "</script>")

    List<Map<String, Object>> selectPageByCategoryId(@Param("categoryId") long categoryId,

                                                      @Param("kw") String kw,

                                                      @Param("offset") int offset,

                                                      @Param("limit") int limit);



    @Select("<script>SELECT COUNT(1) FROM file_vault_item i "

            + "INNER JOIN file_vault_version v ON v.item_id = i.id AND v.version_no = i.current_version_no "

            + "LEFT JOIN file_vault_category c ON c.id = i.category_id "

            + "WHERE i.category_id IS NULL " + ACTIVE + KEYWORD_FILTER + "</script>")

    int countUncategorized(@Param("kw") String kw);



    @Select("<script>SELECT COUNT(1) FROM file_vault_item i "

            + "INNER JOIN file_vault_version v ON v.item_id = i.id AND v.version_no = i.current_version_no "

            + "LEFT JOIN file_vault_category c ON c.id = i.category_id "

            + "WHERE i.category_id = #{categoryId} " + ACTIVE + KEYWORD_FILTER + "</script>")

    int countByCategoryId(@Param("categoryId") long categoryId, @Param("kw") String kw);



    @Select(ITEM_SELECT + "WHERE i.id = #{itemId}")

    Map<String, Object> selectOneWithCurrentVersion(@Param("itemId") long itemId);



    @Select("<script>" + ITEM_SELECT + "WHERE 1=1 " + TRASH + TRASH_VISIBILITY + KEYWORD_FILTER

            + " ORDER BY i.deleted_at DESC OFFSET #{offset} ROWS FETCH NEXT #{limit} ROWS ONLY</script>")

    List<Map<String, Object>> selectTrashPage(@Param("kw") String kw,

                                              @Param("offset") int offset,

                                              @Param("limit") int limit,

                                              @Param("username") String username,

                                              @Param("manager") boolean manager);



    @Select("<script>SELECT COUNT(1) FROM file_vault_item i "

            + "INNER JOIN file_vault_version v ON v.item_id = i.id AND v.version_no = i.current_version_no "

            + "LEFT JOIN file_vault_category c ON c.id = i.category_id "

            + "WHERE 1=1 " + TRASH + TRASH_VISIBILITY + KEYWORD_FILTER + "</script>")

    int countTrash(@Param("kw") String kw,

                   @Param("username") String username,

                   @Param("manager") boolean manager);

}

