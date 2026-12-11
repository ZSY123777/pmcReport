package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.ExcelFile;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;
import java.util.Map;

/**
 * Excel文件Mapper
 */
@Mapper
public interface ExcelFileMapper extends BaseMapper<ExcelFile> {

    /**
     * 写入主表元数据并取回 id。用 OUTPUT INSERTED.id，不走 getGeneratedKeys / SCOPE_IDENTITY
     *（SQL Server 上二者都会出问题）。调用方取回 id 后再 {@link #upsertFileData}。
     */
    @Select("INSERT INTO excel_files (file_name, content_type, upload_time, file_category, elapsed_ms, "
            + "uploader_username, sheet_name, delete_status) "
            + "OUTPUT INSERTED.id VALUES ("
            + "#{fileName}, #{contentType}, #{uploadTime}, #{fileCategory}, "
            + "#{elapsedMs,jdbcType=INTEGER}, #{uploaderUsername,jdbcType=NVARCHAR}, "
            + "#{sheetName,jdbcType=NVARCHAR}, #{deleteStatus,jdbcType=NVARCHAR})")
    Integer insertMeta(ExcelFile row);

    /** 按主表 id 写入/覆盖 excel_file_data。 */
    @Update("MERGE dbo.excel_file_data AS t "
            + "USING (SELECT #{fileId} AS file_id) AS s ON t.file_id = s.file_id "
            + "WHEN MATCHED THEN UPDATE SET file_data = #{fileData} "
            + "WHEN NOT MATCHED THEN INSERT (file_id, file_data) VALUES (#{fileId}, #{fileData});")
    int upsertFileData(@Param("fileId") int fileId, @Param("fileData") byte[] fileData);

    /** 未软删：delete_status 为空或不为「被删除」 */
    String NOT_DELETED = " ISNULL(delete_status, N'') <> N'被删除' ";

    String META_COLS = "id, file_name, content_type, upload_time, file_category, elapsed_ms, "
            + "uploader_username, sheet_name, delete_status";

    /**
     * 文件字节只从 excel_file_data 按主表 id 取。主表上还留着旧字节时才回退读一次，避免列表扫大字段。
     */
    String FILE_BYTES = "COALESCE("
            + "(SELECT d.file_data FROM excel_file_data d WHERE d.file_id = m.id),"
            + "(SELECT e.file_data FROM excel_files e WHERE e.id = m.id "
            + "AND NOT EXISTS (SELECT 1 FROM excel_file_data d2 WHERE d2.file_id = m.id)))";

    String DATA_COLS = "m.id, m.file_name, m.content_type, " + FILE_BYTES + " AS file_data, "
            + "m.upload_time, m.file_category, m.elapsed_ms, m.uploader_username, m.sheet_name, m.delete_status";

    /**
     * 查询文件列表（不查 file_data 字段，仅 ID、文件名、类型、上传时间）
     */
    @Select("SELECT " + META_COLS + " FROM excel_files WHERE " + NOT_DELETED + " ORDER BY upload_time DESC")
    List<ExcelFile> selectListWithoutFileData();

    /**
     * 按业务分类列出文件（不含 file_data）
     */
    @Select("SELECT " + META_COLS + " FROM excel_files WHERE file_category = #{category} AND " + NOT_DELETED
            + " ORDER BY upload_time DESC")
    List<ExcelFile> selectListWithoutFileDataByCategory(@Param("category") String category);

    /**
     * 某分类下最新一条（含二进制），用于 Allocate 公共模板下载
     */
    @Select("SELECT TOP 1 " + DATA_COLS + " FROM excel_files m WHERE file_category = #{category} AND " + NOT_DELETED
            + " ORDER BY id DESC")
    ExcelFile selectLatestWithDataByCategory(@Param("category") String category);

    @Select("SELECT " + META_COLS + " FROM excel_files WHERE file_category = #{category} "
            + "AND uploader_username = #{username} AND " + NOT_DELETED
            + " ORDER BY upload_time DESC, id DESC")
    List<ExcelFile> selectListWithoutFileDataByCategoryAndUploader(@Param("category") String category,
                                                                   @Param("username") String username);

    @Select("SELECT TOP 1 " + META_COLS + " FROM excel_files WHERE file_category = #{category} "
            + "AND uploader_username = #{username} AND " + NOT_DELETED
            + " ORDER BY upload_time DESC, id DESC")
    ExcelFile selectLatestMetaByCategoryAndUploader(@Param("category") String category,
                                                    @Param("username") String username);

    @Select("SELECT TOP 1 " + DATA_COLS + " FROM excel_files m WHERE file_category = #{category} "
            + "AND uploader_username = #{username} AND " + NOT_DELETED + " ORDER BY id DESC")
    ExcelFile selectLatestWithDataByCategoryAndUploader(@Param("category") String category,
                                                        @Param("username") String username);

    @Select("SELECT " + DATA_COLS + " FROM excel_files m WHERE file_category = #{category} "
            + "AND uploader_username = #{username} AND " + NOT_DELETED
            + " ORDER BY upload_time ASC, id ASC")
    List<ExcelFile> selectListWithDataByCategoryAndUploader(@Param("category") String category,
                                                            @Param("username") String username);

    @Select("SELECT " + DATA_COLS + " FROM excel_files m WHERE id = #{id} AND " + NOT_DELETED)
    ExcelFile selectWithDataById(@Param("id") Integer id);

    @Select("SELECT " + DATA_COLS + " FROM excel_files m WHERE file_category = #{category} AND " + NOT_DELETED
            + " ORDER BY upload_time DESC")
    List<ExcelFile> selectListWithDataByCategory(@Param("category") String category);

    @Select("SELECT " + META_COLS + " FROM excel_files WHERE file_category = #{category} "
            + "AND sheet_name = #{sheetName} AND " + NOT_DELETED + " ORDER BY upload_time DESC, id DESC")
    List<ExcelFile> selectListWithoutFileDataByCategoryAndSheet(@Param("category") String category,
                                                                @Param("sheetName") String sheetName);

    @Select("SELECT " + DATA_COLS + " FROM excel_files m WHERE file_category = #{category} "
            + "AND sheet_name = #{sheetName} AND " + NOT_DELETED + " ORDER BY upload_time DESC, id DESC")
    List<ExcelFile> selectListWithDataByCategoryAndSheet(@Param("category") String category,
                                                         @Param("sheetName") String sheetName);

    @Select("SELECT TOP 1 " + DATA_COLS + " FROM excel_files m WHERE file_category = #{category} "
            + "AND sheet_name = #{sheetName} AND uploader_username = #{username} AND " + NOT_DELETED
            + " ORDER BY id DESC")
    ExcelFile selectLatestWithDataByCategorySheetUploader(@Param("category") String category,
                                                          @Param("sheetName") String sheetName,
                                                          @Param("username") String username);

    @Delete("DELETE FROM excel_files WHERE file_category = #{category}")
    int deleteByCategory(@Param("category") String category);

    @Delete("DELETE FROM excel_files WHERE file_category = #{category} AND uploader_username = #{username}")
    int deleteByCategoryAndUploader(@Param("category") String category,
                                    @Param("username") String username);

    @Delete("DELETE FROM excel_files WHERE file_category = #{category} AND sheet_name = #{sheetName}")
    int deleteByCategoryAndSheetName(@Param("category") String category,
                                     @Param("sheetName") String sheetName);

    @Update("UPDATE excel_files SET uploader_username = #{username} WHERE id = #{id}")
    int updateUploaderUsername(@Param("id") int id, @Param("username") String username);

    @Delete("DELETE FROM excel_files WHERE file_category = #{category} AND sheet_name = #{sheetName} "
            + "AND uploader_username = #{username}")
    int deleteByCategorySheetUploader(@Param("category") String category,
                                      @Param("sheetName") String sheetName,
                                      @Param("username") String username);

    @Select("SELECT " + META_COLS + " FROM excel_files WHERE file_category = #{category} "
            + "AND sheet_name = #{sheetName} AND uploader_username = #{username} AND " + NOT_DELETED
            + " ORDER BY upload_time DESC, id DESC")
    List<ExcelFile> selectListWithoutFileDataByCategorySheetUploader(@Param("category") String category,
                                                                     @Param("sheetName") String sheetName,
                                                                     @Param("username") String username);

    /** sheet_name 精确后缀匹配（如个人覆盖历史：|c:123） */
    @Select("SELECT " + META_COLS + " FROM excel_files WHERE file_category = #{category} "
            + "AND RIGHT(sheet_name, LEN(#{sheetSuffix})) = #{sheetSuffix} AND " + NOT_DELETED
            + " ORDER BY upload_time DESC, id DESC")
    List<ExcelFile> selectListWithoutFileDataByCategoryAndSheetSuffix(@Param("category") String category,
                                                                      @Param("sheetSuffix") String sheetSuffix);

    @Delete("DELETE FROM excel_files WHERE file_category = #{category} AND RIGHT(sheet_name, LEN(#{sheetSuffix})) = #{sheetSuffix}")
    int deleteByCategoryAndSheetSuffix(@Param("category") String category,
                                       @Param("sheetSuffix") String sheetSuffix);

    /** 软删只改主表标记。二进制在 excel_file_data，由后台按 id 清掉，避免在主表上改写大字段。 */
    @Update("UPDATE excel_files SET delete_status = N'被删除' "
            + "WHERE id = #{id} AND " + NOT_DELETED)
    int markDeletedById(@Param("id") Integer id);

    @Update("UPDATE excel_files SET delete_status = N'被删除' "
            + "WHERE file_category = #{category} AND sheet_name = #{sheetName} "
            + "AND uploader_username = #{username} AND " + NOT_DELETED)
    int markDeletedByCategorySheetUploader(@Param("category") String category,
                                           @Param("sheetName") String sheetName,
                                           @Param("username") String username);

    @Update("UPDATE excel_files SET delete_status = N'被删除' "
            + "WHERE file_category = #{category} AND RIGHT(sheet_name, LEN(#{sheetSuffix})) = #{sheetSuffix} "
            + "AND " + NOT_DELETED)
    int markDeletedByCategoryAndSheetSuffix(@Param("category") String category,
                                            @Param("sheetSuffix") String sheetSuffix);

    /** 轻量修订指纹：条数 + 最大 id + 最新上传时间（不含 file_data） */
    @Select("SELECT COUNT(1) AS cnt, ISNULL(MAX(id), 0) AS max_id, MAX(upload_time) AS max_time "
            + "FROM excel_files WHERE file_category = #{category} AND " + NOT_DELETED)
    Map<String, Object> selectRevisionByCategory(@Param("category") String category);

    @Select("SELECT COUNT(1) AS cnt, ISNULL(MAX(id), 0) AS max_id, MAX(upload_time) AS max_time "
            + "FROM excel_files WHERE file_category = #{category} AND sheet_name = #{sheetName} AND "
            + NOT_DELETED)
    Map<String, Object> selectRevisionByCategoryAndSheet(@Param("category") String category,
                                                         @Param("sheetName") String sheetName);

    @Select("SELECT COUNT(1) AS cnt, ISNULL(MAX(id), 0) AS max_id, MAX(upload_time) AS max_time "
            + "FROM excel_files WHERE file_category = #{category} AND uploader_username = #{username} AND "
            + NOT_DELETED)
    Map<String, Object> selectRevisionByCategoryAndUploader(@Param("category") String category,
                                                            @Param("username") String username);

    /**
     * 确认副本用 elapsed_ms 存源文件 id；统计仍引用该源的未删确认记录数。
     */
    @Select("SELECT COUNT(1) FROM excel_files WHERE file_category = #{category} "
            + "AND elapsed_ms = #{elapsedMs} AND " + NOT_DELETED)
    int countByCategoryAndElapsedMs(@Param("category") String category,
                                    @Param("elapsedMs") Integer elapsedMs);
}
