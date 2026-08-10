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

    /** 未软删：delete_status 为空或不为「被删除」 */
    String NOT_DELETED = " ISNULL(delete_status, N'') <> N'被删除' ";

    String META_COLS = "id, file_name, content_type, upload_time, file_category, elapsed_ms, "
            + "uploader_username, sheet_name, delete_status";

    String DATA_COLS = "id, file_name, content_type, file_data, upload_time, file_category, elapsed_ms, "
            + "uploader_username, sheet_name, delete_status";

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
    @Select("SELECT TOP 1 " + DATA_COLS + " FROM excel_files WHERE file_category = #{category} AND " + NOT_DELETED
            + " ORDER BY id DESC")
    ExcelFile selectLatestWithDataByCategory(@Param("category") String category);

    @Select("SELECT " + META_COLS + " FROM excel_files WHERE file_category = #{category} "
            + "AND uploader_username = #{username} AND " + NOT_DELETED
            + " ORDER BY upload_time DESC, id DESC")
    List<ExcelFile> selectListWithoutFileDataByCategoryAndUploader(@Param("category") String category,
                                                                   @Param("username") String username);

    @Select("SELECT TOP 1 " + DATA_COLS + " FROM excel_files WHERE file_category = #{category} "
            + "AND uploader_username = #{username} AND " + NOT_DELETED + " ORDER BY id DESC")
    ExcelFile selectLatestWithDataByCategoryAndUploader(@Param("category") String category,
                                                        @Param("username") String username);

    @Select("SELECT " + DATA_COLS + " FROM excel_files WHERE file_category = #{category} "
            + "AND uploader_username = #{username} AND " + NOT_DELETED
            + " ORDER BY upload_time ASC, id ASC")
    List<ExcelFile> selectListWithDataByCategoryAndUploader(@Param("category") String category,
                                                            @Param("username") String username);

    @Select("SELECT " + DATA_COLS + " FROM excel_files WHERE id = #{id} AND " + NOT_DELETED)
    ExcelFile selectWithDataById(@Param("id") Integer id);

    @Select("SELECT " + DATA_COLS + " FROM excel_files WHERE file_category = #{category} AND " + NOT_DELETED
            + " ORDER BY upload_time DESC")
    List<ExcelFile> selectListWithDataByCategory(@Param("category") String category);

    @Select("SELECT " + META_COLS + " FROM excel_files WHERE file_category = #{category} "
            + "AND sheet_name = #{sheetName} AND " + NOT_DELETED + " ORDER BY upload_time DESC, id DESC")
    List<ExcelFile> selectListWithoutFileDataByCategoryAndSheet(@Param("category") String category,
                                                                @Param("sheetName") String sheetName);

    @Select("SELECT " + DATA_COLS + " FROM excel_files WHERE file_category = #{category} "
            + "AND sheet_name = #{sheetName} AND " + NOT_DELETED + " ORDER BY upload_time DESC, id DESC")
    List<ExcelFile> selectListWithDataByCategoryAndSheet(@Param("category") String category,
                                                         @Param("sheetName") String sheetName);

    @Select("SELECT TOP 1 " + DATA_COLS + " FROM excel_files WHERE file_category = #{category} "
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

    /** 软删：标记为「被删除」并清空二进制（0x，因列 NOT NULL 不能写 NULL），列表不再展示 */
    @Update("UPDATE excel_files SET delete_status = N'被删除', file_data = 0x "
            + "WHERE id = #{id} AND " + NOT_DELETED)
    int markDeletedById(@Param("id") Integer id);

    @Update("UPDATE excel_files SET delete_status = N'被删除', file_data = 0x "
            + "WHERE file_category = #{category} AND sheet_name = #{sheetName} "
            + "AND uploader_username = #{username} AND " + NOT_DELETED)
    int markDeletedByCategorySheetUploader(@Param("category") String category,
                                           @Param("sheetName") String sheetName,
                                           @Param("username") String username);

    @Update("UPDATE excel_files SET delete_status = N'被删除', file_data = 0x "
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
