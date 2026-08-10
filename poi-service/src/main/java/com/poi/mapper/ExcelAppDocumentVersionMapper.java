package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.ExcelAppDocumentVersion;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface ExcelAppDocumentVersionMapper extends BaseMapper<ExcelAppDocumentVersion> {

    @Select("SELECT TOP 1 id, document_id, doc_key, version_no, file_name, content_type, file_size, created_at "
            + "FROM excel_app_document_version WHERE doc_key = #{docKey} AND version_no = #{versionNo}")
    ExcelAppDocumentVersion selectMetaByDocKeyAndVersion(@Param("docKey") String docKey, @Param("versionNo") int versionNo);

    @Select("SELECT TOP 1 id, document_id, doc_key, version_no, file_name, content_type, file_data, file_size, created_at "
            + "FROM excel_app_document_version WHERE doc_key = #{docKey} AND version_no = #{versionNo}")
    ExcelAppDocumentVersion selectWithFileDataByDocKeyAndVersion(@Param("docKey") String docKey, @Param("versionNo") int versionNo);

    @Select("SELECT id, document_id, doc_key, version_no, file_name, content_type, file_size, created_at "
            + "FROM excel_app_document_version WHERE doc_key = #{docKey} ORDER BY version_no DESC")
    List<ExcelAppDocumentVersion> selectListMetaByDocKey(@Param("docKey") String docKey);
}
