package com.poi.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.poi.entity.FeishuPushOutbox;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface FeishuPushOutboxMapper extends BaseMapper<FeishuPushOutbox> {

    @Select("SELECT TOP 30 * FROM dbo.feishu_push_outbox "
            + "WHERE ("
            + "  (status = N'pending' AND (next_retry_at IS NULL OR next_retry_at <= #{now}) "
            + "   AND retry_count < max_retry)"
            + "  OR (status = N'sending' AND claimed_at IS NOT NULL AND claimed_at < #{stuckBefore})"
            + ") "
            + "ORDER BY CASE WHEN status = N'sending' THEN 0 ELSE 1 END, "
            + "         ISNULL(next_retry_at, created_at), id")
    List<FeishuPushOutbox> selectDue(@Param("now") LocalDateTime now,
                                     @Param("stuckBefore") LocalDateTime stuckBefore);

    /**
     * 抢占领取：仅 pending 且到期 或 卡住的 sending 可被领取。
     * @return 影响行数，1=领取成功，0=已被别人消费/未到期
     */
    @Update("UPDATE dbo.feishu_push_outbox SET "
            + " status = N'sending', "
            + " claim_token = #{token}, "
            + " claimed_at = #{now}, "
            + " updated_at = #{now} "
            + "WHERE id = #{id} "
            + "  AND ("
            + "    (status = N'pending' AND (next_retry_at IS NULL OR next_retry_at <= #{now}) "
            + "     AND retry_count < max_retry)"
            + "    OR (status = N'sending' AND claimed_at IS NOT NULL AND claimed_at < #{stuckBefore})"
            + "  )")
    int tryClaim(@Param("id") Long id,
                 @Param("token") String token,
                 @Param("now") LocalDateTime now,
                 @Param("stuckBefore") LocalDateTime stuckBefore);

    @Update("UPDATE dbo.feishu_push_outbox SET "
            + " status = N'sent', "
            + " sent_at = #{now}, "
            + " last_error = NULL, "
            + " result_detail = #{detail}, "
            + " recipients = #{recipients}, "
            + " claim_token = NULL, "
            + " claimed_at = NULL, "
            + " updated_at = #{now} "
            + "WHERE id = #{id} AND claim_token = #{token} AND status = N'sending'")
    int markSent(@Param("id") Long id,
                 @Param("token") String token,
                 @Param("now") LocalDateTime now,
                 @Param("detail") String detail,
                 @Param("recipients") String recipients);

    @Update("UPDATE dbo.feishu_push_outbox SET "
            + " status = N'pending', "
            + " retry_count = retry_count + 1, "
            + " next_retry_at = #{nextRetryAt}, "
            + " last_error = #{error}, "
            + " result_detail = #{error}, "
            + " recipients = #{recipients}, "
            + " claim_token = NULL, "
            + " claimed_at = NULL, "
            + " updated_at = #{now} "
            + "WHERE id = #{id} AND claim_token = #{token} AND status = N'sending' "
            + "  AND retry_count + 1 < max_retry")
    int markRetry(@Param("id") Long id,
                  @Param("token") String token,
                  @Param("nextRetryAt") LocalDateTime nextRetryAt,
                  @Param("error") String error,
                  @Param("recipients") String recipients,
                  @Param("now") LocalDateTime now);

    @Update("UPDATE dbo.feishu_push_outbox SET "
            + " status = N'failed', "
            + " retry_count = CASE WHEN retry_count + 1 > max_retry THEN max_retry ELSE retry_count + 1 END, "
            + " next_retry_at = NULL, "
            + " last_error = #{error}, "
            + " result_detail = #{error}, "
            + " recipients = #{recipients}, "
            + " claim_token = NULL, "
            + " claimed_at = NULL, "
            + " updated_at = #{now} "
            + "WHERE id = #{id} AND claim_token = #{token} AND status = N'sending'")
    int markFailed(@Param("id") Long id,
                   @Param("token") String token,
                   @Param("error") String error,
                   @Param("recipients") String recipients,
                   @Param("now") LocalDateTime now);

    @Update("UPDATE dbo.feishu_push_outbox SET "
            + " status = N'skipped', "
            + " next_retry_at = NULL, "
            + " last_error = NULL, "
            + " result_detail = #{detail}, "
            + " recipients = #{recipients}, "
            + " claim_token = NULL, "
            + " claimed_at = NULL, "
            + " updated_at = #{now} "
            + "WHERE id = #{id} AND claim_token = #{token} AND status = N'sending'")
    int markSkipped(@Param("id") Long id,
                    @Param("token") String token,
                    @Param("now") LocalDateTime now,
                    @Param("detail") String detail,
                    @Param("recipients") String recipients);

    @Update("UPDATE dbo.feishu_push_outbox SET "
            + " status = N'pending', "
            + " claim_token = NULL, "
            + " claimed_at = NULL, "
            + " last_error = #{error}, "
            + " next_retry_at = #{now}, "
            + " updated_at = #{now} "
            + "WHERE status = N'sending' "
            + "  AND claimed_at IS NOT NULL "
            + "  AND claimed_at < #{stuckBefore}")
    int recycleStuckSending(@Param("stuckBefore") LocalDateTime stuckBefore,
                            @Param("now") LocalDateTime now,
                            @Param("error") String error);

    /**
     * 消费者心跳续约：刷新 claimed_at，证明仍在处理。
     * @return 1=仍持有租约；0=已被回收/token 不匹配
     */
    @Update("UPDATE dbo.feishu_push_outbox SET "
            + " claimed_at = #{now}, "
            + " updated_at = #{now} "
            + "WHERE id = #{id} AND claim_token = #{token} AND status = N'sending'")
    int renewClaim(@Param("id") Long id,
                   @Param("token") String token,
                   @Param("now") LocalDateTime now);

    @Select("SELECT TOP 1 * FROM dbo.feishu_push_outbox WHERE dedupe_key = #{dedupeKey}")
    FeishuPushOutbox selectByDedupeKey(@Param("dedupeKey") String dedupeKey);

    @Select("<script>"
            + "SELECT COUNT(1) FROM dbo.feishu_push_outbox WHERE 1=1 "
            + "<if test='channel != null and channel != \"\"'> AND channel = #{channel}</if> "
            + "<if test='status != null and status != \"\"'> AND status = #{status}</if> "
            + "<if test='formNo != null and formNo != \"\"'> AND form_no LIKE '%' + #{formNo} + '%'</if> "
            + "<if test='eventKey != null and eventKey != \"\"'> AND event_key = #{eventKey}</if> "
            + "</script>")
    long countHistory(@Param("channel") String channel,
                      @Param("status") String status,
                      @Param("formNo") String formNo,
                      @Param("eventKey") String eventKey);

    @Select("<script>"
            + "SELECT * FROM ("
            + "  SELECT ROW_NUMBER() OVER (ORDER BY created_at DESC, id DESC) AS rn, t.* "
            + "  FROM dbo.feishu_push_outbox t WHERE 1=1 "
            + "  <if test='channel != null and channel != \"\"'> AND channel = #{channel}</if> "
            + "  <if test='status != null and status != \"\"'> AND status = #{status}</if> "
            + "  <if test='formNo != null and formNo != \"\"'> AND form_no LIKE '%' + #{formNo} + '%'</if> "
            + "  <if test='eventKey != null and eventKey != \"\"'> AND event_key = #{eventKey}</if> "
            + ") x WHERE rn &gt; #{offset} AND rn &lt;= #{offset} + #{limit} "
            + "ORDER BY rn"
            + "</script>")
    List<FeishuPushOutbox> selectHistory(@Param("channel") String channel,
                                         @Param("status") String status,
                                         @Param("formNo") String formNo,
                                         @Param("eventKey") String eventKey,
                                         @Param("offset") long offset,
                                         @Param("limit") int limit);
}
