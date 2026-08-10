package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.OutThFileRecord;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface OutThFileRecordMapper extends BaseMapper<OutThFileRecord> {

    /** 列表不带 file_data，避免大对象拖垮查询 */
    @Select("SELECT id, file_name AS fileName, content_type AS contentType, file_size AS fileSize, "
            + "uploaded_by AS uploadedBy, uploaded_at AS uploadedAt, remark "
            + "FROM out_th_file_record ORDER BY id DESC")
    List<OutThFileRecord> selectMetaListOrdered();
}
