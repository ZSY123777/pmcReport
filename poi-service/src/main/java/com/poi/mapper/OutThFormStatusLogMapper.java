package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.OutThFormStatusLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

@Mapper
public interface OutThFormStatusLogMapper extends BaseMapper<OutThFormStatusLog> {
    @Select("SELECT * FROM out_th_form_status_log WHERE form_id = #{formId} ORDER BY id DESC")
    List<OutThFormStatusLog> selectByFormId(@Param("formId") Long formId);

    @Select("SELECT form_id AS formId, MAX(created_at) AS lastAt FROM out_th_form_status_log GROUP BY form_id")
    List<java.util.Map<String, Object>> selectLatestAtByForm();

    /**
     * 个人看板延期样本（全部单据）：
     * - 已转到「已外发」：出苏州 → 首次已外发
     * - 仍为「待办」（未外发/未结案）：出苏州 → 今天（延期中）
     */
    @Select("SELECT l.id AS lineId, f.id AS formId, f.form_no AS formNo, "
            + "ISNULL(f.status, N'') AS formStatus, "
            + "COALESCE(NULLIF(LTRIM(RTRIM(d.actual_suzhou_date)), N''), NULLIF(LTRIM(RTRIM(f.actual_suzhou_date)), N'')) AS suzhouDate, "
            + "ship.shippedAt AS shippedAt "
            + "FROM out_th_form f "
            + "INNER JOIN out_th_form_line l ON l.form_id = f.id "
            + "LEFT JOIN out_th_detail d ON d.id = l.legacy_detail_id "
            + "LEFT JOIN ( "
            + "  SELECT form_id AS formId, MIN(created_at) AS shippedAt "
            + "  FROM out_th_form_status_log "
            + "  WHERE to_status = N'已外发' "
            + "  GROUP BY form_id "
            + ") ship ON ship.formId = f.id "
            + "WHERE ( "
            + "  ship.shippedAt IS NOT NULL "
            + "  OR ISNULL(f.status, N'') = N'' "
            + "  OR f.status = N'待办' "
            + "  OR f.status = N'处理中' "
            + "  OR f.status = N'进行中' "
            + ")")
    List<java.util.Map<String, Object>> selectAllShipDelayRows();

    /**
     * 个人看板延期样本（指定创建人）：
     * - 已转到「已外发」：出苏州 → 首次已外发
     * - 仍为「待办」（未外发/未结案）：出苏州 → 今天（延期中）
     */
    @Select("SELECT l.id AS lineId, f.id AS formId, f.form_no AS formNo, "
            + "ISNULL(f.status, N'') AS formStatus, "
            + "COALESCE(NULLIF(LTRIM(RTRIM(d.actual_suzhou_date)), N''), NULLIF(LTRIM(RTRIM(f.actual_suzhou_date)), N'')) AS suzhouDate, "
            + "ship.shippedAt AS shippedAt "
            + "FROM out_th_form f "
            + "INNER JOIN out_th_form_line l ON l.form_id = f.id "
            + "LEFT JOIN out_th_detail d ON d.id = l.legacy_detail_id "
            + "LEFT JOIN ( "
            + "  SELECT form_id AS formId, MIN(created_at) AS shippedAt "
            + "  FROM out_th_form_status_log "
            + "  WHERE to_status = N'已外发' "
            + "  GROUP BY form_id "
            + ") ship ON ship.formId = f.id "
            + "WHERE LOWER(LTRIM(RTRIM(f.created_by))) = LOWER(LTRIM(RTRIM(#{createdBy}))) "
            + "AND ( "
            + "  ship.shippedAt IS NOT NULL "
            + "  OR ISNULL(f.status, N'') = N'' "
            + "  OR f.status = N'待办' "
            + "  OR f.status = N'处理中' "
            + "  OR f.status = N'进行中' "
            + ")")
    List<java.util.Map<String, Object>> selectCreatorShipDelayRows(@Param("createdBy") String createdBy);

    @org.apache.ibatis.annotations.Delete("DELETE FROM out_th_form_status_log WHERE form_id = #{formId}")
    int deleteByFormId(@Param("formId") Long formId);
}
