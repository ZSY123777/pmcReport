package com.poi.schedule;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ScheduledTaskDefinitions {

    private ScheduledTaskDefinitions() {
    }

    public static List<ScheduledTaskDefinition> all() {
        List<ScheduledTaskDefinition> list = new ArrayList<>();

        list.add(ScheduledTaskDefinition.cron(
                "LogWaterMarkJob#run",
                "日志水位归档",
                "超期系统日志迁入 *_archive，热表只保留近期",
                "poi-service",
                "com.poi.schema.LogWaterMarkJob",
                "run",
                "运维",
                "log-watermark.cron",
                "0 20 3 * * ?",
                "log-watermark.enabled",
                true,
                true));

        list.add(ScheduledTaskDefinition.cron(
                "BudgetNotifyJob#sendBudgetDigestOnSchedule",
                "预算飞书定时通知",
                "工作日定时推送预算摘要到飞书",
                "poi-service",
                "com.poi.feishu.BudgetNotifyJob",
                "sendBudgetDigestOnSchedule",
                "飞书",
                "feishu.notify.budget.cron",
                "0 0 9 * * MON-FRI",
                "feishu.notify.budget.enabled",
                false,
                true));

        list.add(ScheduledTaskDefinition.fixedDelay(
                "AgentFeishuPushJob#pushExportedFiles",
                "Agent 导出推飞书",
                "扫描 Agent 导出 SUCCESS 并推送到飞书群",
                "poi-service",
                "com.poi.feishu.AgentFeishuPushJob",
                "pushExportedFiles",
                "飞书",
                8000L,
                4000L,
                "feishu.agent-push.enabled",
                true,
                true));

        list.add(ScheduledTaskDefinition.fixedDelay(
                "FeishuPushOutboxJob#scanOutbox",
                "飞书 Outbox 扫描",
                "消费 pending / 租约过期的飞书推送 outbox",
                "poi-service",
                "com.poi.feishu.FeishuPushOutboxJob",
                "scanOutbox",
                "飞书",
                8000L,
                5000L,
                null,
                true,
                true));

        list.add(ScheduledTaskDefinition.fixedDelay(
                "FeishuPushFailRetryJob#consumeRetries",
                "飞书失败重试（旧表）",
                "消化历史 feishu_push_fail_log 到期重试",
                "poi-service",
                "com.poi.feishu.FeishuPushFailRetryJob",
                "consumeRetries",
                "飞书",
                10000L,
                15000L,
                null,
                true,
                true));

        list.add(ScheduledTaskDefinition.cron(
                "PvaAutoFetchScheduler#scheduledFetch",
                "PVA 原始表自动抓取",
                "从共享目录读取 Excel 写入 PVA 库（跑在 pva-service；此处仅改元数据）",
                "pva-service",
                "com.pva.service.PvaAutoFetchScheduler",
                "scheduledFetch",
                "PVA",
                "pva.auto-fetch.cron",
                "0 30 8 * * MON-FRI",
                "pva.auto-fetch.enabled",
                true,
                false));

        list.add(ScheduledTaskDefinition.cron(
                "PvaAutoFetchRemoteJob#runMaterialMasterOnce",
                "PVA 物料主数据自动抓取",
                "每周一 07:00 从 server10 SAP 目录取最新 ZMMR001 全表替换 SAP_MAINMATERIAL / BN_MaterialMaster；跑在 pva-service，此处可远程立马执行",
                "pva-service",
                "com.poi.schedule.PvaAutoFetchRemoteJob",
                "runMaterialMasterOnce",
                "PVA",
                "pva.auto-fetch.sources.material-master.cron",
                "0 0 7 * * MON",
                "pva.auto-fetch.enabled",
                true,
                true));

        list.add(ScheduledTaskDefinition.cron(
                "PvaAutoFetchRemoteJob#syncLocationOwnerOnce",
                "PVA 库位归属同步（飞书）",
                "每周一从飞书在线表格全表替换库位归属（全库统一，各人瓶颈共用）；跑在 pva-service，此处可远程立马执行",
                "pva-service",
                "com.poi.schedule.PvaAutoFetchRemoteJob",
                "syncLocationOwnerOnce",
                "PVA",
                "pva.location-owner-feishu.cron",
                "0 30 7 * * MON",
                "pva.auto-fetch.enabled",
                true,
                true));

        list.add(ScheduledTaskDefinition.cron(
                "PvaAutoFetchRemoteJob#runSapInventoryOnce",
                "PVA 库存数据自动抓取（ZPPR041）",
                "每天 07:15 从 server10 SAP 目录取最新 ZPPR041 全表替换 SAP_INVENTORY / BN_Inventory（全工厂）；文件未变则跳过；跑在 pva-service，此处可远程立马执行",
                "pva-service",
                "com.poi.schedule.PvaAutoFetchRemoteJob",
                "runSapInventoryOnce",
                "PVA",
                "pva.auto-fetch.sources.sap-inventory.cron",
                "0 15 7 * * *",
                "pva.auto-fetch.enabled",
                true,
                true));

        list.add(ScheduledTaskDefinition.cron(
                "RdDemandWatchJob#scanOnce",
                "RD共享目录盯盘",
                "扫描共享盘 PMC（物控组&RD物料组) 下 *.xlsx：新文件或大小变化则入库本地并复制生产；密文走 Excel",
                "poi-service",
                "com.poi.rddemand.RdDemandWatchJob",
                "scanOnce",
                "RD",
                "rd-demand.watch.cron",
                "0 0 0/2 * * ?",
                "rd-demand.watch.enabled",
                true,
                true));

        list.add(ScheduledTaskDefinition.fixedDelay(
                "SysPortKeepaliveJob#scanOnce",
                "端口保活巡检",
                "每 5 分钟探测本机端口是否在听，写入系统记录中心；未监听则私信版本中控的部署私信收件人",
                "poi-service",
                "com.poi.schedule.SysPortKeepaliveJob",
                "scanOnce",
                "运维",
                300000L,
                15000L,
                "port-keepalive.enabled",
                true,
                true));

        list.add(ScheduledTaskDefinition.fixedDelay(
                "MaterialCostAnalysisSyncJob#scanOnce",
                "物耗分析汇总预解析",
                "扫描尚未写入物耗的分析汇总-PDM月份并解析入库；已解析的跳过，打开页面不再现算",
                "poi-service",
                "com.poi.schedule.MaterialCostAnalysisSyncJob",
                "scanOnce",
                "物耗",
                600000L,
                20000L,
                "material-cost.analysis-sync.enabled",
                true,
                true));

        list.add(ScheduledTaskDefinition.cron(
                "MtrViewMirrorJob#run",
                "料号视图全量复制",
                "每天凌晨把料号查询库四个视图全量复制到主库，供产销项目号和大机种改写",
                "poi-service",
                "com.poi.schedule.MtrViewMirrorJob",
                "run",
                "料号",
                "mtr.mirror.cron",
                "0 0 2 * * ?",
                "mtr.mirror.enabled",
                true,
                true));

        list.add(ScheduledTaskDefinition.cron(
                "PpWeeklySnapshotScheduler#scheduledSnapshot",
                "投产需求周快照",
                "每周一 03:00 按 yyyyMMWn 区间将上一最新版克隆为新版本（跑在 pva-service）",
                "pva-service",
                "com.pva.service.PpWeeklySnapshotScheduler",
                "scheduledSnapshot",
                "PVA",
                "pva.pp-weekly-snapshot.cron",
                "0 0 3 * * MON",
                "pva.pp-weekly-snapshot.enabled",
                true,
                false));

        list.add(ScheduledTaskDefinition.cron(
                "ArrivalPlanBitableSyncScheduler#syncAtEight",
                "到料计划飞书同步（早）",
                "每日 08:00 全量拉取飞书多维表格到料明细（跑在 pva-service）",
                "pva-service",
                "com.pva.arrivalplanbitable.ArrivalPlanBitableSyncScheduler",
                "syncAtEight",
                "到料",
                "pva.arrival-plan-bitable.cron-morning",
                "0 0 8 * * ?",
                "pva.arrival-plan-bitable.enabled",
                true,
                false));

        list.add(ScheduledTaskDefinition.cron(
                "ArrivalPlanBitableSyncScheduler#syncAtNoon",
                "到料计划飞书同步（午）",
                "每日 12:00 全量拉取飞书多维表格到料明细（跑在 pva-service）",
                "pva-service",
                "com.pva.arrivalplanbitable.ArrivalPlanBitableSyncScheduler",
                "syncAtNoon",
                "到料",
                "pva.arrival-plan-bitable.cron-noon",
                "0 0 12 * * ?",
                "pva.arrival-plan-bitable.enabled",
                true,
                false));

        return Collections.unmodifiableList(list);
    }

    public static Map<String, ScheduledTaskDefinition> byId() {
        Map<String, ScheduledTaskDefinition> map = new LinkedHashMap<>();
        for (ScheduledTaskDefinition d : all()) {
            map.put(d.id, d);
        }
        return Collections.unmodifiableMap(map);
    }

    public static ScheduledTaskDefinition require(String id) {
        ScheduledTaskDefinition d = byId().get(id);
        if (d == null) {
            throw new IllegalArgumentException("未知定时任务: " + id);
        }
        return d;
    }
}
