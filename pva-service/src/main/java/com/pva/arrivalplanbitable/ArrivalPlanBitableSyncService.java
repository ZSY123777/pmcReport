package com.pva.arrivalplanbitable;

import com.pva.config.ArrivalPlanBitableProperties;
import com.pva.feishu.PvaFeishuNotifyClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class ArrivalPlanBitableSyncService {

    private static final Logger log = LoggerFactory.getLogger(ArrivalPlanBitableSyncService.class);

    private final ArrivalPlanBitableProperties properties;
    private final ArrivalPlanBitableFeishuClient feishuClient;
    private final ArrivalPlanBitableStore store;
    private final ArrivalPlanBitableMatrixService matrixService;
    private final PvaFeishuNotifyClient notifyClient;
    private final ArrivalPlanBitableSyncRecovery recovery;
    private final Object syncLock = new Object();

    public ArrivalPlanBitableSyncService(
            ArrivalPlanBitableProperties properties,
            ArrivalPlanBitableFeishuClient feishuClient,
            ArrivalPlanBitableStore store,
            ArrivalPlanBitableMatrixService matrixService,
            PvaFeishuNotifyClient notifyClient,
            @Autowired(required = false) @Lazy ArrivalPlanBitableSyncRecovery recovery) {
        this.properties = properties;
        this.feishuClient = feishuClient;
        this.store = store;
        this.matrixService = matrixService;
        this.notifyClient = notifyClient;
        this.recovery = recovery;
    }

    public Map<String, Object> syncNow(String triggerType, String triggeredBy) {
        synchronized (syncLock) {
            return syncNowUnlocked(triggerType, triggeredBy);
        }
    }

    /** 08:00 定时补跑全部仍失败时由 {@link ArrivalPlanBitableSyncRecovery} 调用 */
    public void notifyMorningScheduleFailure(String err) {
        maybeNotifyFailure(err);
    }

    private Map<String, Object> syncNowUnlocked(String triggerType, String triggeredBy) {
        if (!properties.isEnabled()) {
            throw new IllegalStateException("到料计划飞书同步已关闭（pva.arrival-plan-bitable.enabled=false）");
        }
        if (!properties.isFeishuConfigured()) {
            throw new IllegalStateException("飞书未配置 app-id / secret / app-token");
        }
        long t0 = System.currentTimeMillis();
        String batchId = UUID.randomUUID().toString().replace("-", "");
        LocalDateTime started = LocalDateTime.now();
        long logId = store.startSyncLog(batchId, triggerType, triggeredBy, started);
        int fetched = 0;
        int stored = 0;
        int skipped = 0;
        String status = "OK";
        String message = "";
        String notifyFileName = "";
        try {
            List<Map<String, Object>> records = feishuClient.listAllRecords();
            fetched = records.size();
            List<ArrivalPlanBitableStore.ArrivalPlanBitableRow> rows = new ArrayList<>();
            for (Map<String, Object> rec : records) {
                @SuppressWarnings("unchecked")
                Map<String, Object> fields = (Map<String, Object>) rec.get("fields");
                String pn = ArrivalPlanBitableFieldParser.partNo(fields, properties.getFieldPartNo());
                Integer year = ArrivalPlanBitableFieldParser.planYear(fields, properties.getFieldYear());
                String period = ArrivalPlanBitableFieldParser.periodLabel(
                        fields, properties.getFieldPeriod(), year);
                if (!org.springframework.util.StringUtils.hasText(period)) {
                    java.time.LocalDate arrivalDate = ArrivalPlanBitableFieldParser.arrivalDate(
                            fields, properties.getFieldArrivalDate());
                    if (arrivalDate != null) {
                        period = ArrivalPlanBitablePeriods.periodLabelForArrivalDate(arrivalDate, year);
                    }
                }
                BigDecimal qty = ArrivalPlanBitableFieldParser.quantity(fields, properties.getFieldQuantity());
                if (!org.springframework.util.StringUtils.hasText(pn) || year == null
                        || !org.springframework.util.StringUtils.hasText(period)) {
                    skipped++;
                    continue;
                }
                rows.add(new ArrivalPlanBitableStore.ArrivalPlanBitableRow(
                        String.valueOf(rec.getOrDefault("record_id", "")),
                        pn, year, period, qty));
            }
            stored = rows.size();
            store.replaceAll(batchId, rows, LocalDateTime.now());
            message = "全量同步成功";
            long duration = System.currentTimeMillis() - t0;
            LocalDateTime finished = LocalDateTime.now();
            store.finishSyncLog(logId, status, fetched, stored, skipped, message, finished, duration);
            if (shouldNotifyGroup(triggerType, triggeredBy)) {
                int notifySeq = ArrivalPlanBitableExportNames.notifySequence(
                        triggerType, triggeredBy, store.successfulSyncCountToday());
                notifyFileName = maybeNotifySuccess(stored, skipped, notifySeq);
            }
        } catch (Exception e) {
            status = "FAIL";
            message = e.getMessage() == null ? e.toString() : e.getMessage();
            log.warn("到料计划飞书同步失败: {}", message);
            long duration = System.currentTimeMillis() - t0;
            LocalDateTime finished = LocalDateTime.now();
            store.finishSyncLog(logId, status, fetched, stored, skipped, message, finished, duration);
            boolean notifyGroup = shouldNotifyGroup(triggerType, triggeredBy);
            boolean deferred = notifyGroup && recovery != null
                    && recovery.scheduleIfEligible(triggeredBy, message);
            if (notifyGroup && !deferred) {
                maybeNotifyFailure(message);
            }
        }
        long duration = System.currentTimeMillis() - t0;
        LocalDateTime finished = LocalDateTime.now();
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("status", status);
        out.put("batchId", batchId);
        out.put("rowFetched", fetched);
        out.put("rowStored", stored);
        out.put("rowSkipped", skipped);
        out.put("message", message);
        out.put("durationMs", duration);
        out.put("finishedAt", finished.toString());
        if (!notifyFileName.isEmpty()) {
            out.put("notifyFileName", notifyFileName);
        }
        return out;
    }

    /** 群推送仅正式环境 08:00 定时成功/失败；12:00、手工、本地一律不发群。 */
    private boolean shouldNotifyGroup(String triggerType, String triggeredBy) {
        if (!properties.getNotify().isEnabled()) {
            return false;
        }
        return "schedule".equalsIgnoreCase(triggerType)
                && triggeredBy != null
                && triggeredBy.endsWith("08:00");
    }

    /** 同步成功后：生成矩阵 xlsx 并发到群（文件名到料明细-结果yyyyMMdd01）。 */
    private String maybeNotifySuccess(int stored, int skipped, int sequenceOfDay) {
        ArrivalPlanBitableProperties.Notify n = properties.getNotify();
        if (!n.isEnabled() || !org.springframework.util.StringUtils.hasText(n.getChatId())) {
            return "";
        }
        String fileName = matrixService.exportXlsxFileNameForNotify(sequenceOfDay);
        try {
            byte[] xlsx = matrixService.exportXlsx();
            String fileKey = notifyClient.uploadImFile(
                    properties.getAppId(), properties.getAppSecret(), xlsx, fileName);
            if (!org.springframework.util.StringUtils.hasText(fileKey)) {
                log.warn("到料计划群通知：上传 xlsx 失败 name={}", fileName);
                notifyClient.sendTextToChat(properties.getAppId(), properties.getAppSecret(), n.getChatId(),
                        String.format("到料计划已同步（入库 %d 行，跳过 %d 行），但 Excel 上传失败，请到系统页导出。",
                                stored, skipped));
                return "";
            }
            if (!notifyClient.sendFileToChat(
                    properties.getAppId(), properties.getAppSecret(), n.getChatId(), fileKey)) {
                log.warn("到料计划群通知：发送文件失败 chat={} file={}", n.getChatId(), fileName);
                return "";
            }
            log.info("到料计划群通知：已发送 {} chat={}", fileName, n.getChatId());
            return fileName;
        } catch (Exception ex) {
            log.warn("到料计划群通知异常: {}", ex.getMessage());
            notifyClient.sendTextToChat(properties.getAppId(), properties.getAppSecret(), n.getChatId(),
                    String.format("到料计划已同步（入库 %d 行），Excel 推送失败：%s", stored, ex.getMessage()));
            return "";
        }
    }

    private void maybeNotifyFailure(String err) {
        ArrivalPlanBitableProperties.Notify n = properties.getNotify();
        if (!n.isEnabled() || !org.springframework.util.StringUtils.hasText(n.getChatId())) {
            return;
        }
        String text = String.format("到料计划飞书多维表格同步失败：%s", err == null ? "未知错误" : err);
        if (!notifyClient.sendTextToChat(
                properties.getAppId(), properties.getAppSecret(), n.getChatId(), text)) {
            log.warn("到料计划同步失败群通知发送失败 chat={}", n.getChatId());
        }
    }
}