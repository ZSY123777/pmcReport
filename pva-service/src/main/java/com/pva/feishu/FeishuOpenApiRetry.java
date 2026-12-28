package com.pva.feishu;

/**
 * 飞书开放平台 GET 的通用重试口径（限流、数据未就绪等）。
 * Sheets / Bitable 共用，避免各处各写一套。
 */
public final class FeishuOpenApiRetry {

    /** 大表公式重算、导出中等场景飞书会短暂返回 Data not ready */
    public static final int DATA_NOT_READY = 90235;
    public static final int TOO_MANY_REQUEST = 1254290;
    public static final int TOO_MANY_REQUEST_ALT = 1254291;
    public static final int GET_RETRY_MAX = 12;

    private FeishuOpenApiRetry() {
    }

    public static boolean shouldRetryHttpGet(int code) {
        return code == DATA_NOT_READY || code == TOO_MANY_REQUEST || code == TOO_MANY_REQUEST_ALT;
    }

    /** attempt 从 1 开始；限流用更长退避。 */
    public static long backoffMs(int attempt, int code) {
        long step = (code == TOO_MANY_REQUEST || code == TOO_MANY_REQUEST_ALT) ? 1200L : 600L;
        long capped = Math.min(30_000L, step * attempt);
        long jitter = (attempt * 41L) % 500L;
        return capped + jitter;
    }

    /** 同步任务是否值得延迟补跑（整次拉取失败时的 message）。 */
    public static boolean isRetriableMessage(String message) {
        if (message == null || message.isEmpty()) {
            return false;
        }
        return message.contains(String.valueOf(TOO_MANY_REQUEST))
                || message.contains(String.valueOf(TOO_MANY_REQUEST_ALT))
                || message.contains("TooManyRequest")
                || message.contains(String.valueOf(DATA_NOT_READY))
                || message.contains("Data not ready")
                || message.contains("数据尚未就绪");
    }
}