package com.poi.workorder;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.poi.entity.WorkOrderBatchJob;
import com.poi.entity.WorkOrderBatchJobItem;
import com.poi.mapper.WorkOrderBatchJobItemMapper;
import com.poi.mapper.WorkOrderBatchJobMapper;
import com.poi.webfetch.IcordCookieService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

@Slf4j
@Service
public class WorkOrderBatchJobService {

    private static final int BATCH_SIZE = 30;
    private final AtomicInteger threadSeq = new AtomicInteger();

    private final ExecutorService executor = Executors.newFixedThreadPool(8, r -> {
        Thread t = new Thread(r, "work-order-batch-job-" + threadSeq.incrementAndGet());
        t.setDaemon(true);
        return t;
    });

    @Autowired
    private WorkOrderBatchJobMapper jobMapper;

    @Autowired
    private WorkOrderBatchJobItemMapper itemMapper;

    @Autowired
    private WorkOrderResolveService resolveService;

    @Autowired
    private WorkOrderBatchFetchService fetchService;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private IcordCookieService icordCookieService;

    @Autowired
    private WorkOrderExcelExportService excelExportService;

    public WorkOrderBatchJobView submit(WorkOrderBatchSubmitRequest request) {
        String pageType = normalizePageType(request.getPageType());
        List<String> orderNos = request.getOrderNos() == null ? new ArrayList<>() : request.getOrderNos();
        if (orderNos.isEmpty()) {
            throw new IllegalArgumentException("请填写至少一个工单号");
        }

        WorkOrderBatchJob job = new WorkOrderBatchJob();
        job.setJobId(UUID.randomUUID().toString().replace("-", ""));
        job.setPageType(pageType);
        job.setStatus("QUEUED");
        job.setCookies(null);
        job.setOrderNosJson(writeJson(orderNos));
        job.setTotalOrders(orderNos.size());
        job.setFinishedOrders(0);
        job.setSuccessCount(0);
        job.setFailCount(0);
        job.setTotalBatches((orderNos.size() + BATCH_SIZE - 1) / BATCH_SIZE);
        job.setFinishedBatches(0);
        job.setCurrentBatch(0);
        job.setErrorMessage("任务已提交，正在检查 Cookie");
        job.setCreatedAt(LocalDateTime.now());
        job.setUpdatedAt(LocalDateTime.now());
        jobMapper.insert(job);

        executor.submit(() -> runJob(job.getJobId()));
        return toView(job, false);
    }

    public WorkOrderBatchJobView getJobDetail(String jobId) {
        WorkOrderBatchJob job = getJobByJobId(jobId);
        return toView(job, true);
    }

    public org.springframework.http.ResponseEntity<byte[]> exportExcel(String jobId, WorkOrderExcelExportRequest request) throws Exception {
        WorkOrderBatchJobView detail = getJobDetail(jobId);
        List<String> selectedOrderNos = request == null ? null : request.getOrderNos();
        String fileName = request == null ? null : request.getFileName();
        return excelExportService.export(
                detail.getPageType(),
                detail.getItems(),
                selectedOrderNos,
                detail.getOrderNos(),
                fileName);
    }

    public List<WorkOrderBatchJobView> listJobs(String pageType, Integer limit) {
        int size = limit == null || limit <= 0 ? 20 : Math.min(limit, 100);
        LambdaQueryWrapper<WorkOrderBatchJob> wrapper = new LambdaQueryWrapper<WorkOrderBatchJob>()
                .orderByDesc(WorkOrderBatchJob::getCreatedAt)
                .last("OFFSET 0 ROWS FETCH NEXT " + size + " ROWS ONLY");
        if (StringUtils.hasText(pageType)) {
            wrapper.eq(WorkOrderBatchJob::getPageType, normalizePageType(pageType));
        }
        List<WorkOrderBatchJob> jobs = jobMapper.selectList(wrapper);
        List<WorkOrderBatchJobView> views = new ArrayList<>();
        for (WorkOrderBatchJob job : jobs) {
            views.add(toView(job, false));
        }
        return views;
    }

    private void runJob(String jobId) {
        WorkOrderBatchJob job = getJobByJobId(jobId);
        try {
            job.setStatus("QUEUED");
            job.setStartedAt(LocalDateTime.now());
            job.setErrorMessage("正在检查数据库中的 Cookie");
            job.setUpdatedAt(LocalDateTime.now());
            jobMapper.updateById(job);

            job.setCookies(icordCookieService.ensureLiveCookies());
            job.setErrorMessage("Cookie 已就绪，正在解析工单号");
            job.setStatus("RUNNING");
            job.setUpdatedAt(LocalDateTime.now());
            jobMapper.updateById(job);

            List<String> orderNos = readOrderNos(job.getOrderNosJson());
            WorkOrderResolveRequest resolveRequest = new WorkOrderResolveRequest();
            resolveRequest.setOrderNos(orderNos);
            resolveRequest.setCookies(job.getCookies());
            List<WorkOrderResolveItem> mappings = resolveService.resolve(resolveRequest);

            int totalBatches = (mappings.size() + BATCH_SIZE - 1) / BATCH_SIZE;
            job.setTotalOrders(mappings.size());
            job.setTotalBatches(totalBatches);
            job.setUpdatedAt(LocalDateTime.now());
            jobMapper.updateById(job);

            int successCount = 0;
            int failCount = 0;
            int finishedOrders = 0;
            for (int i = 0; i < mappings.size(); i += BATCH_SIZE) {
                int batchIndex = i / BATCH_SIZE;
                int end = Math.min(i + BATCH_SIZE, mappings.size());
                List<WorkOrderResolveItem> chunk = mappings.subList(i, end);
                job.setCookies(icordCookieService.ensureLiveCookies());
                job.setCurrentBatch(batchIndex + 1);
                job.setErrorMessage("Cookie 校验完成，正在执行第 " + (batchIndex + 1) + "/" + totalBatches + " 批");
                job.setUpdatedAt(LocalDateTime.now());
                jobMapper.updateById(job);

                for (WorkOrderResolveItem mapping : chunk) {
                    job.setCurrentOrderNo(mapping.getOrderNo());
                    job.setUpdatedAt(LocalDateTime.now());
                    jobMapper.updateById(job);

                    WorkOrderBatchJobItem item = new WorkOrderBatchJobItem();
                    item.setJobId(jobId);
                    item.setPageType(job.getPageType());
                    item.setBatchIndex(batchIndex);
                    item.setOrderNo(mapping.getOrderNo());
                    item.setFormId(mapping.getFormId());
                    item.setFound(mapping.isFound());
                    item.setPageUrl(mapping.getFormId() != null
                            ? "https://rdcs.innolight.com:20080/WorkOrder/WoDataInfo/FailureAnalysis2.html?FormID=" + mapping.getFormId()
                            : "");
                    item.setCreatedAt(LocalDateTime.now());
                    item.setUpdatedAt(LocalDateTime.now());

                    if (!mapping.isFound() || mapping.getFormId() == null) {
                        item.setSuccess(false);
                        item.setRowCount(0);
                        item.setErrorMessage("工单号未解析");
                        item.setRowsJson("[]");
                        failCount++;
                    } else {
                        try {
                            WorkOrderBatchFetchService.FetchOrderResult fetchResult = fetchService.fetchOrder(
                                    job.getPageType(), mapping.getFormId(), mapping.getOrderNo(), job.getCookies());
                            item.setSuccess(true);
                            item.setRowCount(fetchResult.getRows().size());
                            item.setRowsJson(writeJson(fetchResult.getRows()));
                            item.setPageUrl(fetchResult.getPageUrl());
                            successCount++;
                        } catch (Exception e) {
                            item.setSuccess(false);
                            item.setRowCount(0);
                            item.setErrorMessage(e.getMessage());
                            item.setRowsJson("[]");
                            failCount++;
                        }
                    }

                    item.setFinishedAt(LocalDateTime.now());
                    item.setUpdatedAt(LocalDateTime.now());
                    itemMapper.insert(item);

                    finishedOrders++;
                    job.setFinishedOrders(finishedOrders);
                    job.setSuccessCount(successCount);
                    job.setFailCount(failCount);
                    job.setUpdatedAt(LocalDateTime.now());
                    jobMapper.updateById(job);
                }

                job.setFinishedBatches(batchIndex + 1);
                job.setUpdatedAt(LocalDateTime.now());
                jobMapper.updateById(job);
            }

            job.setStatus("DONE");
            job.setCurrentOrderNo(null);
            job.setErrorMessage("");
            job.setFinishedAt(LocalDateTime.now());
            job.setUpdatedAt(LocalDateTime.now());
            jobMapper.updateById(job);
        } catch (Exception e) {
            log.error("工单后台任务失败 jobId={}", jobId, e);
            job.setStatus("FAILED");
            job.setErrorMessage(e.getMessage());
            job.setFinishedAt(LocalDateTime.now());
            job.setUpdatedAt(LocalDateTime.now());
            jobMapper.updateById(job);
        }
    }

    private WorkOrderBatchJob getJobByJobId(String jobId) {
        WorkOrderBatchJob job = jobMapper.selectOne(new LambdaQueryWrapper<WorkOrderBatchJob>()
                .eq(WorkOrderBatchJob::getJobId, jobId));
        if (job == null) {
            throw new IllegalArgumentException("任务不存在");
        }
        return job;
    }

    private WorkOrderBatchJobView toView(WorkOrderBatchJob job, boolean includeItems) {
        WorkOrderBatchJobView view = new WorkOrderBatchJobView();
        view.setId(job.getId());
        view.setJobId(job.getJobId());
        view.setPageType(job.getPageType());
        view.setStatus(job.getStatus());
        view.setStatusMessage(buildStatusMessage(job));
        view.setTotalOrders(defaultInt(job.getTotalOrders()));
        view.setFinishedOrders(defaultInt(job.getFinishedOrders()));
        view.setSuccessCount(defaultInt(job.getSuccessCount()));
        view.setFailCount(defaultInt(job.getFailCount()));
        view.setTotalBatches(defaultInt(job.getTotalBatches()));
        view.setFinishedBatches(defaultInt(job.getFinishedBatches()));
        view.setCurrentBatch(defaultInt(job.getCurrentBatch()));
        view.setCurrentOrderNo(job.getCurrentOrderNo());
        view.setErrorMessage(job.getErrorMessage());
        view.setCreatedAt(job.getCreatedAt());
        view.setUpdatedAt(job.getUpdatedAt());
        view.setStartedAt(job.getStartedAt());
        view.setFinishedAt(job.getFinishedAt());
        view.setOrderNos(readOrderNosSafe(job.getOrderNosJson()));
        if (includeItems) {
            List<WorkOrderBatchJobItem> items = itemMapper.selectList(new LambdaQueryWrapper<WorkOrderBatchJobItem>()
                    .eq(WorkOrderBatchJobItem::getJobId, job.getJobId())
                    .orderByAsc(WorkOrderBatchJobItem::getId));
            List<WorkOrderBatchJobItemView> itemViews = new ArrayList<>();
            for (WorkOrderBatchJobItem item : items) {
                WorkOrderBatchJobItemView itemView = new WorkOrderBatchJobItemView();
                itemView.setId(item.getId());
                itemView.setJobId(item.getJobId());
                itemView.setPageType(item.getPageType());
                itemView.setBatchIndex(item.getBatchIndex());
                itemView.setOrderNo(item.getOrderNo());
                itemView.setFormId(item.getFormId());
                itemView.setFound(Boolean.TRUE.equals(item.getFound()));
                itemView.setPageUrl(item.getPageUrl());
                itemView.setSuccess(Boolean.TRUE.equals(item.getSuccess()));
                itemView.setRowCount(defaultInt(item.getRowCount()));
                itemView.setErrorMessage(item.getErrorMessage());
                itemView.setRows(readRows(item.getRowsJson()));
                itemView.setCreatedAt(item.getCreatedAt());
                itemView.setUpdatedAt(item.getUpdatedAt());
                itemView.setFinishedAt(item.getFinishedAt());
                itemViews.add(itemView);
            }
            view.setItems(itemViews);
        }
        return view;
    }

    private String buildStatusMessage(WorkOrderBatchJob job) {
        if (job == null) {
            return "";
        }
        if ("FAILED".equalsIgnoreCase(job.getStatus())) {
            return StringUtils.hasText(job.getErrorMessage()) ? job.getErrorMessage() : "执行失败";
        }
        if ("DONE".equalsIgnoreCase(job.getStatus())) {
            return "执行完成";
        }
        if (StringUtils.hasText(job.getErrorMessage())) {
            return job.getErrorMessage();
        }
        if (StringUtils.hasText(job.getCurrentOrderNo())) {
            return "正在处理工单 " + job.getCurrentOrderNo();
        }
        if ("QUEUED".equalsIgnoreCase(job.getStatus())) {
            return "排队中";
        }
        if ("RUNNING".equalsIgnoreCase(job.getStatus())) {
            return "执行中";
        }
        return "";
    }

    private String normalizePageType(String pageType) {
        String normalized = StringUtils.hasText(pageType) ? pageType.trim() : "webFetch";
        if (!"webFetch".equalsIgnoreCase(normalized) && !"webFetch2".equalsIgnoreCase(normalized)) {
            throw new IllegalArgumentException("不支持的 pageType: " + pageType);
        }
        return normalized;
    }

    private List<String> readOrderNos(String json) {
        try {
            return objectMapper.readValue(json, new TypeReference<List<String>>() {});
        } catch (Exception e) {
            throw new IllegalStateException("解析工单列表失败: " + e.getMessage(), e);
        }
    }

    private List<String> readOrderNosSafe(String json) {
        if (!StringUtils.hasText(json)) {
            return new ArrayList<>();
        }
        try {
            List<String> list = objectMapper.readValue(json, new TypeReference<List<String>>() {});
            return list == null ? new ArrayList<>() : list;
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    private List<Map<String, Object>> readRows(String json) {
        if (!StringUtils.hasText(json)) {
            return new ArrayList<>();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<List<Map<String, Object>>>() {});
        } catch (Exception e) {
            return new ArrayList<>();
        }
    }

    private String writeJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (Exception e) {
            throw new IllegalStateException("序列化 JSON 失败: " + e.getMessage(), e);
        }
    }

    private int defaultInt(Integer value) {
        return value == null ? 0 : value;
    }
}
