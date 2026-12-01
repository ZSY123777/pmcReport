package com.poi.mapper;

import com.poi.entity.ModelProdSalesCapacityRow;
import com.poi.entity.ModelProdSalesCapacityVersion;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

@Mapper
public interface ModelProdSalesCapacityMapper {

    @Select("SELECT id, version_no, source_label, created_by, is_current, created_at, updated_at "
            + "FROM dbo.model_prod_sales_capacity_ver ORDER BY version_no DESC, id DESC")
    List<ModelProdSalesCapacityVersion> selectVersions();

    @Select("SELECT id, version_no, source_label, created_by, is_current, created_at, updated_at "
            + "FROM dbo.model_prod_sales_capacity_ver WHERE id = #{id}")
    ModelProdSalesCapacityVersion selectVersion(@Param("id") Long id);

    @Select("SELECT TOP 1 id, version_no, source_label, created_by, is_current, created_at, updated_at "
            + "FROM dbo.model_prod_sales_capacity_ver WHERE is_current = 1 ORDER BY version_no DESC, id DESC")
    ModelProdSalesCapacityVersion selectCurrentVersion();

    @Select("SELECT ISNULL(MAX(version_no), 0) FROM dbo.model_prod_sales_capacity_ver")
    Integer selectMaxVersionNo();

    @Select("SELECT version_id AS versionId, COUNT(1) AS cnt "
            + "FROM dbo.model_prod_sales_capacity_row GROUP BY version_id")
    List<java.util.Map<String, Object>> countRowsByVersion();

    @Insert("INSERT INTO dbo.model_prod_sales_capacity_ver "
            + "(version_no, source_label, created_by, is_current, created_at, updated_at) "
            + "VALUES (#{versionNo}, #{sourceLabel}, #{createdBy}, #{isCurrent}, SYSDATETIME(), SYSDATETIME())")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insertVersion(ModelProdSalesCapacityVersion version);

    @Update("UPDATE dbo.model_prod_sales_capacity_ver SET is_current = 0")
    int clearCurrent();

    @Update("UPDATE dbo.model_prod_sales_capacity_ver SET is_current = 1, updated_at = SYSDATETIME() WHERE id = #{id}")
    int markCurrent(@Param("id") Long id);

    @Delete("DELETE FROM dbo.model_prod_sales_capacity_ver WHERE id = #{id}")
    int deleteVersion(@Param("id") Long id);

    @Select("SELECT id, version_id, sort_no, plant_name, project_no, major_model, model_name, "
            + "customer_name, config_text, category, months_json, weeks_json "
            + "FROM dbo.model_prod_sales_capacity_row WHERE version_id = #{versionId} ORDER BY sort_no, id")
    List<ModelProdSalesCapacityRow> selectByVersionId(@Param("versionId") Long versionId);

    @Delete("DELETE FROM dbo.model_prod_sales_capacity_row WHERE version_id = #{versionId}")
    int deleteByVersionId(@Param("versionId") Long versionId);

    @Insert("INSERT INTO dbo.model_prod_sales_capacity_row "
            + "(version_id, sort_no, plant_name, project_no, major_model, model_name, customer_name, config_text, "
            + "category, months_json, weeks_json) "
            + "VALUES (#{versionId}, #{sortNo}, #{plantName}, #{projectNo}, #{majorModel}, #{modelName}, "
            + "#{customerName}, #{configText}, #{category}, #{monthsJson}, #{weeksJson})")
    int insertRow(ModelProdSalesCapacityRow row);

    @Update("UPDATE dbo.model_prod_sales_capacity_row SET sort_no = #{sortNo}, plant_name = #{plantName}, "
            + "project_no = #{projectNo}, major_model = #{majorModel}, model_name = #{modelName}, "
            + "customer_name = #{customerName}, config_text = #{configText}, category = #{category}, "
            + "weeks_json = #{weeksJson} WHERE id = #{id} AND version_id = #{versionId}")
    int updateRow(ModelProdSalesCapacityRow row);

    @Delete("DELETE FROM dbo.model_prod_sales_capacity_row WHERE id = #{id} AND version_id = #{versionId}")
    int deleteRow(@Param("id") Long id, @Param("versionId") Long versionId);
}
