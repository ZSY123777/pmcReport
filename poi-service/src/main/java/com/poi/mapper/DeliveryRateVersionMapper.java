package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.DeliveryRateVersion;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.SelectKey;

import java.util.List;

public interface DeliveryRateVersionMapper extends BaseMapper<DeliveryRateVersion> {

    /**
     * SQL Server 的 getGeneratedKeys 会报「必须执行该语句才能获得结果」，改用 SCOPE_IDENTITY。
     */
    @Insert("INSERT INTO delivery_rate_version "
            + "(kind, version_no, file_name, headers_json, rows_json, row_count, remark, created_by, created_at, file_bytes, file_size) "
            + "VALUES (#{kind}, #{versionNo}, #{fileName}, #{headersJson}, #{rowsJson}, #{rowCount}, #{remark}, #{createdBy}, #{createdAt}, "
            + "#{fileBytes,jdbcType=VARBINARY}, #{fileSize,jdbcType=INTEGER})")
    @Options(useGeneratedKeys = false)
    @SelectKey(statement = "SELECT CAST(SCOPE_IDENTITY() AS BIGINT)", keyProperty = "id",
            keyColumn = "id", before = false, resultType = Long.class)
    int insertVersion(DeliveryRateVersion row);

    @Select("SELECT id, kind, version_no, file_name, row_count, remark, created_by, created_at, file_size "
            + "FROM delivery_rate_version WHERE kind = #{kind} ORDER BY version_no DESC")
    List<DeliveryRateVersion> selectMetaByKind(@Param("kind") String kind);

    @Select("SELECT id, kind, version_no, file_name, headers_json, row_count, remark, created_by, created_at, file_size "
            + "FROM delivery_rate_version WHERE kind = #{kind} ORDER BY version_no DESC")
    List<DeliveryRateVersion> selectMetaWithHeadersByKind(@Param("kind") String kind);

    @Select("SELECT id, kind, version_no, file_name, headers_json, rows_json, row_count, remark, created_by, created_at, file_size "
            + "FROM delivery_rate_version WHERE id = #{id}")
    DeliveryRateVersion selectDetail(@Param("id") long id);

    @Select("SELECT id, kind, file_name, file_bytes, file_size "
            + "FROM delivery_rate_version WHERE id = #{id}")
    DeliveryRateVersion selectOriginal(@Param("id") long id);

    @Select("SELECT ISNULL(MAX(version_no), 0) FROM delivery_rate_version WHERE kind = #{kind}")
    Integer selectMaxVersion(@Param("kind") String kind);

    @Delete("DELETE FROM delivery_rate_version WHERE id = #{id} AND kind = #{kind}")
    int deleteByIdAndKind(@Param("id") long id, @Param("kind") String kind);
}
