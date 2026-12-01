package com.poi.mapper;

import com.poi.entity.ModelProdSalesUserSuiteRow;
import com.poi.entity.ModelProdSalesUserSuiteVersion;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

public interface ModelProdSalesUserSuiteMapper {

    @Select("SELECT id, username, version_no, source_label, source_file_id, is_current, created_at, updated_at "
            + "FROM dbo.model_prod_sales_user_suite_ver WHERE username = #{username} "
            + "ORDER BY version_no DESC, id DESC")
    List<ModelProdSalesUserSuiteVersion> selectVersions(@Param("username") String username);

    @Select("SELECT id, username, version_no, source_label, source_file_id, is_current, created_at, updated_at "
            + "FROM dbo.model_prod_sales_user_suite_ver WHERE id = #{id} AND username = #{username}")
    ModelProdSalesUserSuiteVersion selectVersion(@Param("id") Long id, @Param("username") String username);

    @Select("SELECT TOP 1 id, username, version_no, source_label, source_file_id, is_current, created_at, updated_at "
            + "FROM dbo.model_prod_sales_user_suite_ver WHERE username = #{username} AND is_current = 1 "
            + "ORDER BY version_no DESC, id DESC")
    ModelProdSalesUserSuiteVersion selectCurrentVersion(@Param("username") String username);

    @Select("SELECT ISNULL(MAX(version_no), 0) FROM dbo.model_prod_sales_user_suite_ver WHERE username = #{username}")
    Integer selectMaxVersionNo(@Param("username") String username);

    @Select("SELECT version_id AS versionId, "
            + "SUM(CASE WHEN delete_mark = 1 THEN 0 ELSE 1 END) AS suiteCount "
            + "FROM dbo.model_prod_sales_user_suite WHERE username = #{username} "
            + "GROUP BY version_id")
    List<java.util.Map<String, Object>> countSuitesByVersion(@Param("username") String username);

    @Select("SELECT version_id, fields_json FROM dbo.model_prod_sales_user_suite "
            + "WHERE username = #{username} AND delete_mark = 0")
    List<ModelProdSalesUserSuiteRow> selectActiveFieldsByUsername(@Param("username") String username);

    @Insert("INSERT INTO dbo.model_prod_sales_user_suite_ver "
            + "(username, version_no, source_label, source_file_id, is_current, created_at, updated_at) "
            + "VALUES (#{username}, #{versionNo}, #{sourceLabel}, #{sourceFileId}, #{isCurrent}, SYSDATETIME(), SYSDATETIME())")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insertVersion(ModelProdSalesUserSuiteVersion version);

    @Update("UPDATE dbo.model_prod_sales_user_suite_ver SET is_current = 0 WHERE username = #{username}")
    int clearCurrent(@Param("username") String username);

    @Update("UPDATE dbo.model_prod_sales_user_suite_ver SET is_current = 1, updated_at = SYSDATETIME() "
            + "WHERE id = #{id} AND username = #{username}")
    int markCurrent(@Param("id") Long id, @Param("username") String username);

    @Update("UPDATE dbo.model_prod_sales_user_suite_ver SET updated_at = SYSDATETIME(), source_label = #{sourceLabel} "
            + "WHERE id = #{id} AND username = #{username}")
    int touchVersion(@Param("id") Long id, @Param("username") String username, @Param("sourceLabel") String sourceLabel);

    @Delete("DELETE FROM dbo.model_prod_sales_user_suite_ver WHERE id = #{id} AND username = #{username}")
    int deleteVersion(@Param("id") Long id, @Param("username") String username);

    @Select("SELECT id, username, version_id, suite_uid, sort_no, delete_mark, fields_json, origin_json, updated_at "
            + "FROM dbo.model_prod_sales_user_suite WHERE version_id = #{versionId} "
            + "ORDER BY sort_no, id")
    List<ModelProdSalesUserSuiteRow> selectByVersionId(@Param("versionId") Long versionId);

    @Delete("DELETE FROM dbo.model_prod_sales_user_suite WHERE version_id = #{versionId}")
    int deleteByVersionId(@Param("versionId") Long versionId);

    @Insert("INSERT INTO dbo.model_prod_sales_user_suite "
            + "(username, version_id, suite_uid, sort_no, delete_mark, fields_json, origin_json, updated_at) "
            + "VALUES (#{username}, #{versionId}, #{suiteUid}, #{sortNo}, #{deleteMark}, #{fieldsJson}, #{originJson}, SYSDATETIME())")
    int insert(ModelProdSalesUserSuiteRow row);
}
