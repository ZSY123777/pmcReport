package com.pva.service;

import com.pva.config.PpWeeklySnapshotProperties;
import com.pva.proddemand.PpPlanScope;
import com.pva.proddemand.PpUploadTemplateStore;
import com.pva.proddemand.PpVersionCloner;
import com.pva.proddemand.PpWeekFreeze;
import com.pva.proddemand.PpWeekWindow;
import com.pva.proddemand.PpWeeklySnapshotPlanner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class PpWeeklySnapshotService {

    private static final Logger log = LoggerFactory.getLogger(PpWeeklySnapshotService.class);

    private final JdbcTemplate jdbcTemplate;
    private final PpWeeklySnapshotProperties properties;
    private final PpUploadTemplateStore templateStore;

    public PpWeeklySnapshotService(JdbcTemplate jdbcTemplate, PpWeeklySnapshotProperties properties,
                                   PpUploadTemplateStore templateStore) {
        this.jdbcTemplate = jdbcTemplate;
        this.properties = properties;
        this.templateStore = templateStore;
    }

    /** 定时或手工触发；captureAt 为空则用当前上海时间。 */
    public Map<String, Object> runSnapshot(LocalDateTime captureAt) {
        LocalDateTime at = captureAt == null
                ? LocalDateTime.now(PpWeeklySnapshotPlanner.ZONE)
                : captureAt;
        List<String> versions = jdbcTemplate.queryForList(
                "SELECT DISTINCT VersionNo FROM dbo.PP_ProdDetail", String.class);
        String latest = PpWeeklySnapshotPlanner.findLatestVersionNo(versions);
        Map<String, Object> plan = PpWeeklySnapshotPlanner.plan(latest, at);
        plan.put("actor", properties.getActor());
        if (!"clone".equals(plan.get("action"))) {
            log.info("pp weekly snapshot skip: {}", plan.get("reason"));
            return plan;
        }
        String source = String.valueOf(plan.get("sourceVersion"));
        String target = String.valueOf(plan.get("targetVersion"));
        String uploadUser = PpPlanScope.uploadUserForVersion(jdbcTemplate, source);
        if (uploadUser == null || uploadUser.isEmpty()) {
            plan.put("action", "skip");
            plan.put("reason", "无法解析 UploadUser");
            log.warn("pp weekly snapshot skip: no upload user for {}", source);
            return plan;
        }
        Instant touch = at.atZone(PpWeeklySnapshotPlanner.ZONE).toInstant();
        long batchId = touch.toEpochMilli();
        try {
            PpVersionCloner.cloneVersion(jdbcTemplate, uploadUser, source, target, batchId, touch);
            copyTemplateIfPresent(uploadUser, source, target);
            // 冻结已关闭周的公式值（Plan Output / Module Plan Input）：这些周已不可编辑，
            // 不落库就会永久丢失。
            java.time.LocalDate frozenThrough = PpWeekWindow.editableFrom(at.toLocalDate());
            int frozen = 0;
            if (frozenThrough != null) {
                frozen = PpWeekFreeze.freezeClosedWeeks(jdbcTemplate, uploadUser, target, frozenThrough);
            }
            plan.put("uploadUser", uploadUser);
            plan.put("importBatchId", batchId);
            plan.put("cloned", Boolean.TRUE);
            plan.put("frozenCells", frozen);
            log.info("pp weekly snapshot cloned {} -> {} user={} frozenCells={}", source, target, uploadUser, frozen);
        } catch (Exception e) {
            plan.put("action", "error");
            plan.put("error", e.getMessage());
            log.error("pp weekly snapshot failed {} -> {}: {}", source, target, e.toString());
            throw new IllegalStateException("周快照失败: " + e.getMessage(), e);
        }
        return plan;
    }

    private void copyTemplateIfPresent(String uploadUser, String sourceVersion, String targetVersion) {
        if (!templateStore.hasUpload(uploadUser, sourceVersion)) {
            return;
        }
        try {
            Path root = Path.of("data", "pp-upload");
            Path src = root.resolve(safe(uploadUser)).resolve(safe(sourceVersion) + ".xlsx");
            Path dest = root.resolve(safe(uploadUser)).resolve(safe(targetVersion) + ".xlsx");
            Files.createDirectories(dest.getParent());
            Files.copy(src, dest, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            log.warn("pp weekly snapshot template copy failed: {}", e.toString());
        }
    }

    private static String safe(String s) {
        if (s == null || s.isEmpty()) {
            return "_";
        }
        return s.replaceAll("[\\\\/:*?\"<>|]", "_");
    }
}
