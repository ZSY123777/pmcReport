package com.pva.proddemand;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 周一快照：目标版本=抓取时刻的周区间；源版本=库内最新版。 */
public final class PpWeeklySnapshotPlanner {

    public static final ZoneId ZONE = ZoneId.of("Asia/Shanghai");

    private PpWeeklySnapshotPlanner() {
    }

    public static String targetVersionAt(LocalDateTime at) {
        return PpUploadVersion.from(at);
    }

    public static String findLatestVersionNo(List<String> distinctVersionNos) {
        if (distinctVersionNos == null || distinctVersionNos.isEmpty()) {
            return null;
        }
        String best = null;
        long bestKey = Long.MIN_VALUE;
        for (String v : distinctVersionNos) {
            if (v == null || v.trim().isEmpty()) {
                continue;
            }
            long k = PpUploadVersion.sortKey(v.trim());
            if (k > bestKey) {
                bestKey = k;
                best = v.trim();
            }
        }
        return best;
    }

    /**
     * @return action: skip | clone; sourceVersion; targetVersion; reason
     */
    public static Map<String, Object> plan(String latestVersion, LocalDateTime captureAt) {
        Map<String, Object> out = new LinkedHashMap<>();
        String target = targetVersionAt(captureAt);
        out.put("targetVersion", target);
        out.put("captureAt", captureAt.toString());
        if (latestVersion == null || latestVersion.trim().isEmpty()) {
            out.put("action", "skip");
            out.put("reason", "库内尚无版本");
            return out;
        }
        String source = latestVersion.trim();
        out.put("sourceVersion", source);
        long tk = PpUploadVersion.sortKey(target);
        long sk = PpUploadVersion.sortKey(source);
        if (tk < sk) {
            out.put("action", "skip");
            out.put("reason", "抓取周次早于库内最新版");
            return out;
        }
        if (target.equals(source)) {
            out.put("action", "clone");
            out.put("reason", "同周覆盖（自当前最新版刷新，数值一致）");
            return out;
        }
        if (tk > sk) {
            out.put("action", "clone");
            out.put("reason", "新周次，自上一版克隆");
            return out;
        }
        out.put("action", "skip");
        out.put("reason", "未产生新周次");
        return out;
    }
}
