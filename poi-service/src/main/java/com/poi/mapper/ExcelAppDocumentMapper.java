package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.ExcelAppDocument;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * Excel 用户端文档 Mapper（独立模块）
 */
@Mapper
public interface ExcelAppDocumentMapper extends BaseMapper<ExcelAppDocument> {

    /** 刷新列表 / 存在性检查：不含 file_data */
    String META_LIST_COLUMNS =
            "id, doc_key, version_no, remark, created_by, is_deleted, created_at, updated_at";

    /** 单条元数据（如用户端拉 meta）：不含 file_data，含展示用文件名与大小 */
    String META_DOC_COLUMNS =
            META_LIST_COLUMNS + ", file_name, file_size, content_type";

    /** 下载当前版本：含 file_data */
    String DOWNLOAD_COLUMNS =
            "id, doc_key, file_name, content_type, file_data, file_size, version_no, updated_at";

    @Select("SELECT TOP 1 " + META_LIST_COLUMNS
            + " FROM excel_app_document WHERE doc_key = #{docKey} AND is_deleted = 0")
    ExcelAppDocument selectActiveMetaByDocKey(@Param("docKey") String docKey);

    @Select("SELECT TOP 1 " + META_DOC_COLUMNS
            + " FROM excel_app_document WHERE doc_key = #{docKey} AND is_deleted = 0")
    ExcelAppDocument selectActiveMetaDocByDocKey(@Param("docKey") String docKey);

    @Select("SELECT TOP 1 " + DOWNLOAD_COLUMNS
            + " FROM excel_app_document WHERE doc_key = #{docKey} AND is_deleted = 0")
    ExcelAppDocument selectActiveWithFileDataByDocKey(@Param("docKey") String docKey);

    @Select("SELECT " + META_LIST_COLUMNS
            + " FROM excel_app_document WHERE is_deleted = 0 ORDER BY updated_at DESC")
    List<ExcelAppDocument> selectListActiveMeta();

    @Select("SELECT " + META_LIST_COLUMNS
            + " FROM excel_app_document WHERE is_deleted = 0 AND doc_key LIKE #{prefix} ORDER BY updated_at DESC")
    List<ExcelAppDocument> selectListMetaByDocKeyPrefix(@Param("prefix") String prefix);

    @Select("SELECT " + META_DOC_COLUMNS
            + " FROM excel_app_document WHERE is_deleted = 0 AND doc_key LIKE #{prefix} ORDER BY updated_at DESC")
    List<ExcelAppDocument> selectListMetaDocByDocKeyPrefix(@Param("prefix") String prefix);
}
