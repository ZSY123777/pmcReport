from __future__ import annotations

from typing import TYPE_CHECKING

from client.windows_client import WindowsClient
from config.settings import settings
from models.actions import TaskRecord, TaskStatus
from agent.executor import ActionExecutor
from agent.planner import Planner
from agent.progress import init_progress, mark_step
from agent.recovery import Recovery
from agent.step_log import result_messages
from agent.verifier import Verifier
from ocr.engine import OcrEngine
from task.logger import TaskLogger
from vision.locator import Locator

if TYPE_CHECKING:
    from task.manager import TaskManager

# 网页/本机确定性动作不需要每步截图 OCR，否则每步多耗数秒
_SKIP_OBSERVE_ACTIONS = {
    "wait",
    "screenshot",
    "ensure_app",
    "open_url",
    "wms_login",
    "flux_open_wms_entry",
    "flux_wms_login",
    "flux_open_pmc_query",
    "flux_query_plants",
    "flux_wait_inventory",
    "flux_export_and_stage",
    "frame_goto",
    "type",
    "fill",
    "ensure_select",
    "click_search",
    "click_total_link",
    "switch_tab",
    "download_and_stage",
    "download_and_open",
    "js_click",
    "click",
    "require_results_or_finish",
    "navigate_menu",
    "login_if_needed",
}


class AgentLoop:
    def __init__(self, client: WindowsClient | None = None) -> None:
        self.client = client or WindowsClient()
        self.ocr = OcrEngine()
        self.locator = Locator(self.client)
        self.executor = ActionExecutor(self.client, self.ocr, self.locator)
        self.planner = Planner()
        self.verifier = Verifier()
        self.recovery = Recovery()

    def _switch_to_wms_failover(
        self,
        task: TaskRecord,
        logger: TaskLogger,
        manager: TaskManager | None,
        *,
        reason: str,
    ) -> bool:
        """旧 WMS 主流程失败/无结果时，切到直开物料追溯 B 方案（仅一次）。"""
        from models.commands import BusinessType
        from skills.wms_material_stock import (
            FAILOVER_FLAG,
            build_wms_material_stock_failover_plan,
            resolve_material_no,
        )

        bt = task.businessType
        allowed = {
            BusinessType.WMS_MATERIAL_STOCK,
            BusinessType.WMS_MATERIAL_STOCK.value,
            "wms_material_stock",
        }
        if bt not in allowed:
            return False
        params = dict(task.params or {})
        if params.get(FAILOVER_FLAG):
            return False
        material = resolve_material_no(task.instruction or "", params)
        params[FAILOVER_FLAG] = True
        task.params = params
        alt = build_wms_material_stock_failover_plan(material)
        logger.info(task, f"⚠ 主流程未完成：{reason}", manager=manager)
        logger.info(task, f"切换 B 方案：{alt.summary}", manager=manager)
        logger.event(
            task,
            "plan",
            "FAILOVER",
            reason=reason,
            summary=alt.summary,
            steps=len(alt.steps),
            manager=manager,
        )
        task.plan = alt
        task.error = None
        task.reason = f"A方案中止后切B：{reason}"
        task.status = TaskStatus.EXECUTING
        init_progress(task, task.plan)
        self.executor._export_clicked_once = False
        logger.info(task, f"B 方案共 {len(alt.steps)} 步，开始执行", manager=manager)
        logger.save_task(task, manager=manager)
        return True

    def run(self, task: TaskRecord, logger: TaskLogger, manager: TaskManager | None = None) -> TaskRecord:
        task.status = TaskStatus.PLANNING
        logger.event(task, "plan", "start", instruction=task.instruction, manager=manager)
        try:
            business_type = task.businessType
            task.plan = self.planner.plan(task.instruction, business_type=business_type)
        except Exception as exc:
            task.status = TaskStatus.FAILED
            task.error = str(exc)
            logger.event(task, "plan", "FAILED", error=str(exc), manager=manager)
            logger.save_task(task, manager=manager)
            return task
        logger.event(task, "plan", "SUCCESS", summary=task.plan.summary, steps=len(task.plan.steps), manager=manager)
        logger.info(task, f"任务计划：{task.plan.summary}", manager=manager)
        logger.info(task, f"共 {len(task.plan.steps)} 个步骤，开始执行", manager=manager)
        init_progress(task, task.plan)
        self.executor.task_id = task.taskId
        self.executor._export_clicked_once = False
        if manager:
            manager.clear_cancel(task.taskId)
        # 立刻标为执行中并落库，避免 prepare/首步阻塞时前端一直显示「排队中」
        task.status = TaskStatus.EXECUTING
        logger.save_task(task, manager=manager)

        while True:
            assert task.plan is not None
            total = len(task.plan.steps)
            switched = False
            for index, step in enumerate(task.plan.steps, start=1):
                if manager and manager.is_cancel_requested(task.taskId):
                    task.status = TaskStatus.CANCELLED
                    mark_step(task, index, "failed", logs=["已停止执行"])
                    logger.info(task, "任务已停止", manager=manager)
                    logger.event(task, "task", "CANCELLED", step=index, manager=manager)
                    logger.save_task(task, manager=manager)
                    return task
                ok = False
                last_reason = ""
                step_logs: list[str] = []
                early_complete = False
                early_reason = ""

                def _live_progress(
                    message: str,
                    *,
                    replace_last: bool = False,
                    _idx: int = index,
                    _logs: list[str] = step_logs,
                ) -> None:
                    """步骤内实时刷日志；轮询状态 replace_last 覆盖最新一条，避免无限追加。"""
                    from datetime import datetime

                    text = str(message or "").strip()
                    if not text:
                        return
                    if not text.startswith("["):
                        text = f"[{datetime.now().strftime('%H:%M:%S')}] {text}"
                    if replace_last and _logs:
                        _logs[-1] = text
                        if task.progress and 1 <= _idx <= len(task.progress.steps):
                            item = task.progress.steps[_idx - 1]
                            if item.logs:
                                item.logs[-1] = text
                            else:
                                item.logs.append(text)
                            item.status = "running"  # type: ignore[assignment]
                            task.progress.current = _idx
                            task.progress.currentDescription = item.description
                    else:
                        if text not in _logs:
                            _logs.append(text)
                        mark_step(task, _idx, "running", logs=[text])
                    logger.info(task, text, step=_idx, manager=manager)
                    logger.save_task(task, manager=manager)

                self.executor.set_live_log(_live_progress)
                mark_step(task, index, "running")
                logger.step_begin(task, index, total, step.description or step.action, manager=manager)
                logger.save_task(task, manager=manager)
                for attempt in range(1, settings.action_max_retry + 1):
                    if manager and manager.is_cancel_requested(task.taskId):
                        task.status = TaskStatus.CANCELLED
                        mark_step(task, index, "failed", logs=step_logs + ["已停止执行"])
                        logger.info(task, "任务已停止", step=index, manager=manager)
                        logger.event(
                            task, "task", "CANCELLED", step=index, attempt=attempt, manager=manager
                        )
                        logger.save_task(task, manager=manager)
                        return task
                    task.status = TaskStatus.RETRY if attempt > 1 else TaskStatus.EXECUTING
                    task.retryCount = attempt - 1
                    if attempt > 1:
                        logger.info(
                            task,
                            f"第 {attempt} 次重试：{step.description or step.action}",
                            step=index,
                            attempt=attempt,
                            manager=manager,
                        )
                    try:
                        if step.action not in _SKIP_OBSERVE_ACTIONS:
                            observe = self.executor.observe()
                            logger.event(
                                task,
                                "screenshot",
                                "SUCCESS",
                                step=index,
                                ocrCount=len(observe["ocr"]),
                                manager=manager,
                            )
                        result = self.executor.execute(step)
                        if manager and manager.is_cancel_requested(task.taskId):
                            task.status = TaskStatus.CANCELLED
                            mark_step(task, index, "failed", logs=step_logs + ["已停止执行"])
                            logger.info(task, "任务已停止", step=index, manager=manager)
                            logger.event(
                                task,
                                "task",
                                "CANCELLED",
                                step=index,
                                attempt=attempt,
                                manager=manager,
                            )
                            logger.save_task(task, manager=manager)
                            return task
                        for line in result_messages(step, result):
                            logger.info(task, line, step=index, action=step.action, manager=manager)
                            step_logs.append(line)
                        if result.get("stagedPath"):
                            task.stagedPath = str(result.get("stagedPath"))
                        if result.get("filePath"):
                            task.filePath = str(result.get("filePath"))
                        elif result.get("path") and step.action in {
                            "download_and_open",
                            "download_and_stage",
                            "open_file",
                            "wait_file",
                        }:
                            task.filePath = str(result.get("path"))
                        task.status = TaskStatus.VERIFYING
                        ok, last_reason = self.verifier.verify(step, result, self.executor.last_ocr)
                        logger.event(
                            task,
                            step.action,
                            "SUCCESS" if ok else "FAILED",
                            step=index,
                            attempt=attempt,
                            target=step.target.model_dump() if step.target else None,
                            error=None if ok else last_reason,
                            manager=manager,
                        )
                        if ok:
                            mark_step(task, index, "success", logs=step_logs)
                            logger.info(
                                task,
                                f"✓ 步骤 {index}/{total} 成功：{step.description or step.action}",
                                step=index,
                                manager=manager,
                            )
                            logger.save_task(task, manager=manager)
                            if result.get("earlyComplete"):
                                early_complete = True
                                early_reason = str(result.get("reason") or "提前结束")
                            break
                        if last_reason.startswith("HUMAN_REQUIRED"):
                            task.status = TaskStatus.HUMAN_REQUIRED
                            task.reason = last_reason.split(":", 1)[-1]
                            logger.event(
                                task, "human", "HUMAN_REQUIRED", reason=task.reason, manager=manager
                            )
                            logger.save_task(task, manager=manager)
                            return task
                        self.recovery.recover(self.client, step, last_reason)
                    except Exception as exc:
                        last_reason = str(exc)
                        failure_shot = self.executor.capture_failure_screenshot()
                        if failure_shot:
                            task.errorScreenshot = str(failure_shot.get("image") or "")
                            task.errorScreenshotFormat = str(failure_shot.get("format") or "png")
                            task.errorScreenshotAt = int(failure_shot.get("timestamp") or 0) or None
                            if task.progress and 1 <= index <= len(task.progress.steps):
                                item = task.progress.steps[index - 1]
                                item.screenshot = task.errorScreenshot
                                item.screenshotFormat = task.errorScreenshotFormat
                                item.screenshotAt = task.errorScreenshotAt
                            step_logs.append("已保留失败现场截图，可在执行反馈中查看")
                        logger.info(
                            task,
                            f"步骤失败：{last_reason}",
                            step=index,
                            action=step.action,
                            manager=manager,
                        )
                        logger.event(
                            task,
                            step.action,
                            "FAILED",
                            step=index,
                            attempt=attempt,
                            error=last_reason,
                            manager=manager,
                        )
                        self.recovery.recover(self.client, step, last_reason)

                if early_complete:
                    for rest in range(index + 1, total + 1):
                        mark_step(task, rest, "skipped", logs=["主流程无结果，尝试 B 方案"])
                    if self._switch_to_wms_failover(
                        task, logger, manager, reason=early_reason or "表格无查询结果"
                    ):
                        switched = True
                        break
                    task.reason = early_reason
                    task.status = TaskStatus.SUCCESS
                    logger.info(task, early_reason, step=index, manager=manager)
                    logger.event(task, "task", "SUCCESS", reason=early_reason, manager=manager)
                    logger.info(task, "任务成功（无结果提前结束）", manager=manager)
                    logger.save_task(task, manager=manager)
                    return task

                if not ok:
                    mark_step(
                        task, index, "failed", logs=step_logs + [last_reason or "retry exceeded"]
                    )
                    fail_msg = last_reason or "retry exceeded"
                    logger.info(
                        task,
                        f"× 步骤 {index}/{total} 失败：{fail_msg}",
                        step=index,
                        manager=manager,
                    )
                    if self._switch_to_wms_failover(task, logger, manager, reason=fail_msg):
                        switched = True
                        break
                    task.status = TaskStatus.FAILED
                    task.error = fail_msg
                    logger.info(task, f"任务失败：{task.error}", manager=manager)
                    logger.save_task(task, manager=manager)
                    return task

            if switched:
                continue

            task.status = TaskStatus.SUCCESS
            logger.event(task, "task", "SUCCESS", manager=manager)
            logger.info(task, "全部步骤执行完成，任务成功", manager=manager)
            if task.stagedPath:
                logger.info(
                    task, f"暂存文件路径（供后续上传）：{task.stagedPath}", manager=manager
                )
            logger.save_task(task, manager=manager)
            return task
