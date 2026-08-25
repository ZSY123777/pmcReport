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

from typing import TYPE_CHECKING


class AgentLoop:
    def __init__(self, client: WindowsClient | None = None) -> None:
        self.client = client or WindowsClient()
        self.ocr = OcrEngine()
        self.locator = Locator(self.client)
        self.executor = ActionExecutor(self.client, self.ocr, self.locator)
        self.planner = Planner()
        self.verifier = Verifier()
        self.recovery = Recovery()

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
        if manager:
            manager.clear_cancel(task.taskId)
        task.status = TaskStatus.EXECUTING
        total = len(task.plan.steps)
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
            mark_step(task, index, "running")
            logger.step_begin(task, index, total, step.description or step.action, manager=manager)
            logger.save_task(task, manager=manager)
            for attempt in range(1, settings.action_max_retry + 1):
                if manager and manager.is_cancel_requested(task.taskId):
                    task.status = TaskStatus.CANCELLED
                    mark_step(task, index, "failed", logs=step_logs + ["已停止执行"])
                    logger.info(task, "任务已停止", step=index, manager=manager)
                    logger.event(task, "task", "CANCELLED", step=index, attempt=attempt, manager=manager)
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
                    if step.action not in {"screenshot", "wait"}:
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
                        logger.event(task, "task", "CANCELLED", step=index, attempt=attempt, manager=manager)
                        logger.save_task(task, manager=manager)
                        return task
                    for line in result_messages(step, result):
                        logger.info(task, line, step=index, action=step.action, manager=manager)
                        step_logs.append(line)
                    if result.get("stagedPath"):
                        task.stagedPath = str(result.get("stagedPath"))
                    if result.get("filePath"):
                        task.filePath = str(result.get("filePath"))
                    elif result.get("path") and step.action in {"download_and_open", "download_and_stage", "open_file", "wait_file"}:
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
                        logger.save_task(task, manager=manager)
                        break
                    if last_reason.startswith("HUMAN_REQUIRED"):
                        task.status = TaskStatus.HUMAN_REQUIRED
                        task.reason = last_reason.split(":", 1)[-1]
                        logger.event(task, "human", "HUMAN_REQUIRED", reason=task.reason, manager=manager)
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
                    logger.info(task, f"步骤失败：{last_reason}", step=index, action=step.action, manager=manager)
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
            if not ok:
                mark_step(task, index, "failed", logs=step_logs + [last_reason or "retry exceeded"])
                task.status = TaskStatus.FAILED
                task.error = last_reason or "retry exceeded"
                logger.info(task, f"任务失败：{task.error}", manager=manager)
                logger.save_task(task, manager=manager)
                return task
        task.status = TaskStatus.SUCCESS
        logger.event(task, "task", "SUCCESS", manager=manager)
        logger.info(task, "全部步骤执行完成，任务成功", manager=manager)
        if task.stagedPath:
            logger.info(task, f"暂存文件路径（供后续上传）：{task.stagedPath}", manager=manager)
        logger.save_task(task, manager=manager)
        return task
