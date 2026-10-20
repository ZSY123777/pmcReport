package com.poi.deploy;

import org.springframework.util.StringUtils;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;

/** 版本列表与保留策略：构建时间新的在前；时间缺失时再按版本号月日序号。 */
public final class DeployReleaseOrder {

    private DeployReleaseOrder() {
    }

    /** 新的在前。{@code fallbackEpoch} 仅在构建时间解析失败时使用（例如目录修改时间）。 */
    public static int compareNewestFirst(String builtAtA, long fallbackEpochA, String versionA,
                                          String builtAtB, long fallbackEpochB, String versionB) {
        int byTime = Long.compare(epochOr(builtAtB, fallbackEpochB), epochOr(builtAtA, fallbackEpochA));
        if (byTime != 0) {
            return byTime;
        }
        return Long.compare(DeployVersionIdFormat.chronologyRank(versionB),
                DeployVersionIdFormat.chronologyRank(versionA));
    }

    private static long epochOr(String builtAt, long fallbackEpoch) {
        long parsed = parseEpoch(builtAt);
        if (parsed != Long.MIN_VALUE) {
            return parsed;
        }
        return fallbackEpoch;
    }

    private static long parseEpoch(String builtAt) {
        if (!StringUtils.hasText(builtAt) || "null".equalsIgnoreCase(builtAt.trim())) {
            return Long.MIN_VALUE;
        }
        String text = builtAt.trim();
        try {
            return OffsetDateTime.parse(text).toInstant().toEpochMilli();
        } catch (Exception ignored) {
        }
        try {
            return Instant.parse(text).toEpochMilli();
        } catch (Exception ignored) {
        }
        try {
            return LocalDateTime.parse(text).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        } catch (Exception ignored) {
        }
        return Long.MIN_VALUE;
    }
}
