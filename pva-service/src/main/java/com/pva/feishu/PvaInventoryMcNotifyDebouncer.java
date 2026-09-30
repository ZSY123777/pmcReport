package com.pva.feishu;

import org.springframework.stereotype.Component;

import javax.annotation.PreDestroy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * Excel 宏可能多批 import-json；将同一提交人+版本在短时间内的 MC 变更合并为一条飞书推送。
 */
@Component
public class PvaInventoryMcNotifyDebouncer {

    private static final long MERGE_DELAY_MS = 2500L;

    private final PvaInventoryProjectNotifyService notifyService;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "pva-feishu-notify-debounce");
        t.setDaemon(true);
        return t;
    });
    private final ConcurrentHashMap<String, Bucket> buckets = new ConcurrentHashMap<String, Bucket>();

    public PvaInventoryMcNotifyDebouncer(PvaInventoryProjectNotifyService notifyService) {
        this.notifyService = notifyService;
    }

    public void enqueue(String viewer, String versionNo, String submitter,
                        List<PvaInventoryProjectNotifyService.McTransferItem> items) {
        if (items == null || items.isEmpty()) {
            return;
        }
        String key = bucketKey(viewer, versionNo);
        buckets.compute(key, (k, bucket) -> {
            Bucket b = bucket == null ? new Bucket() : bucket;
            if (submitter != null && !submitter.trim().isEmpty()) {
                b.submitter = submitter.trim();
            }
            b.items.addAll(items);
            if (b.future != null) {
                b.future.cancel(false);
            }
            b.future = scheduler.schedule(() -> flush(k), MERGE_DELAY_MS, TimeUnit.MILLISECONDS);
            return b;
        });
    }

    /** 立即发送（网页单行保存等），不走合并窗口。 */
    public void flushNow(String submitter, List<PvaInventoryProjectNotifyService.McTransferItem> items) {
        notifyService.notifyMcTransferBatchAsync(submitter, items);
    }

    public void flushPending(String viewer, String versionNo) {
        flush(bucketKey(viewer, versionNo));
    }

    private void flush(String key) {
        Bucket bucket = buckets.remove(key);
        if (bucket == null || bucket.items.isEmpty()) {
            return;
        }
        if (bucket.future != null) {
            bucket.future.cancel(false);
        }
        notifyService.notifyMcTransferBatchAsync(bucket.submitter, bucket.items);
    }

    private static String bucketKey(String viewer, String versionNo) {
        String who = viewer == null ? "" : viewer.trim();
        String ver = versionNo == null ? "" : versionNo.trim();
        return who + "\t" + ver;
    }

    @PreDestroy
    void shutdown() {
        scheduler.shutdownNow();
    }

    private static final class Bucket {
        private String submitter = "";
        private final List<PvaInventoryProjectNotifyService.McTransferItem> items =
                new ArrayList<PvaInventoryProjectNotifyService.McTransferItem>();
        private ScheduledFuture<?> future;
    }
}
