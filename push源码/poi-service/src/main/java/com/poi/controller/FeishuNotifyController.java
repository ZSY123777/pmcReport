package com.poi.controller;



import com.poi.common.Result;

import com.poi.feishu.BudgetNotifyService;

import com.poi.feishu.DemandPlanScreenshotNotifyService;
import com.poi.feishu.LPlanExportNotifyService;

import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Autowired;

import org.springframework.http.HttpHeaders;

import org.springframework.http.MediaType;

import org.springframework.http.ResponseEntity;

import org.springframework.web.bind.annotation.GetMapping;

import org.springframework.web.bind.annotation.PostMapping;

import org.springframework.web.bind.annotation.RequestMapping;

import org.springframework.web.bind.annotation.RequestParam;

import org.springframework.web.bind.annotation.RestController;

import org.springframework.web.multipart.MultipartFile;



/**

 * 飞书通知手动触发接口（用于联调，不依赖 Cron）

 */

@Slf4j

@RestController

@RequestMapping("/feishu/notify")

public class FeishuNotifyController {



    @Autowired

    private BudgetNotifyService budgetNotifyService;



    @Autowired

    private DemandPlanScreenshotNotifyService demandPlanScreenshotNotifyService;

    @Autowired
    private LPlanExportNotifyService lPlanExportNotifyService;



    @PostMapping("/budget-digest")

    public Result<?> sendBudgetDigest() {

        try {

            boolean sent = budgetNotifyService.sendDigest();

            if (sent) {

                return Result.success("飞书通知已发送");

            }

            return Result.error("飞书通知未发送，请检查 feishu.webhook.enabled 与 webhook url 配置");

        } catch (Exception e) {

            log.error("手动触发预算飞书通知失败", e);

            return Result.error("发送失败: " + e.getMessage());

        }

    }



    /**

     * Demand Plan 页面截图推送飞书

     */

    @PostMapping("/demand-plan-screenshot")

    public Result<?> sendDemandPlanScreenshot(

            @RequestParam("file") MultipartFile file,

            @RequestParam(value = "caption", required = false) String caption) {

        try {

            boolean sent = demandPlanScreenshotNotifyService.sendScreenshot(file, caption);

            if (sent) {

                return Result.success("Demand Plan 截图已推送飞书");

            }

            return Result.error("飞书通知未发送，请检查 feishu.webhook.enabled 与 webhook url 配置");

        } catch (Exception e) {

            log.error("Demand Plan 截图推送飞书失败", e);

            return Result.error("发送失败: " + e.getMessage());

        }

    }



    /** 最近一次 Demand Plan 截图预览（无 app 凭证时的备用链接） */

    @GetMapping("/screenshot/latest")

    public ResponseEntity<byte[]> latestScreenshot() {

        try {

            byte[] bytes = demandPlanScreenshotNotifyService.readLatestScreenshot();

            if (bytes == null || bytes.length == 0) {

                return ResponseEntity.notFound().build();

            }

            return ResponseEntity.ok()

                    .header(HttpHeaders.CACHE_CONTROL, "no-cache")

                    .contentType(MediaType.IMAGE_PNG)

                    .body(bytes);

        } catch (Exception e) {

            log.error("读取最新截图失败", e);

            return ResponseEntity.internalServerError().build();

        }

    }

    /**
     * LPlan 导出推送飞书。可上传页面导出的 xlsx；不传文件则按年份在服务端生成光学/PCBA/BOM。
     */
    @PostMapping("/lplan-export")
    public Result<?> sendLplanExport(
            @RequestParam(value = "file", required = false) MultipartFile file,
            @RequestParam(value = "year", required = false) Integer year,
            @RequestParam(value = "caption", required = false) String caption) {
        try {
            boolean sent;
            if (file != null && !file.isEmpty()) {
                sent = lPlanExportNotifyService.sendUploadedExport(file, caption);
            } else {
                sent = lPlanExportNotifyService.sendGeneratedExport(year, caption);
            }
            if (sent) {
                return Result.success("LPlan 导出已推送飞书");
            }
            return Result.error("飞书通知未发送，请检查飞书 Webhook / 应用权限配置");
        } catch (Exception e) {
            log.error("LPlan 导出推送飞书失败", e);
            return Result.error("发送失败: " + e.getMessage());
        }
    }

}

