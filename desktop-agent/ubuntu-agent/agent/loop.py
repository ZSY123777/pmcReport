from __future__ import annotations

import os
import time
from pathlib import Path
from typing import TYPE_CHECKING

from client.maa_rpa_client import MAA_BUSINESS_TYPES, MaaRpaClient, use_maa_engine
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

    def _run_maa(
        self,
        task: TaskRecord,
        logger: TaskLogger,
        manager: TaskManager | None = None,
    ) -> TaskRecord:
        """MaaFramework 业务：透传 maa-rpa（18082）执行，轮询映射进度/暂存文件落库。"""
        from models.actions import ActionStep, TaskPlan

        task.status = TaskStatus.PLANNING
        logger.event(task, "plan", "start", instruction=task.instruction, manager=manager)
        logger.info(task, "路由到 MaaFramework 引擎（maa-rpa 18082）执行", manager=manager)

        client = MaaRpaClient()
        try:
            run = client.dispatch(task.businessType, task.taskId)
        except Exception as exc:
            task.status = TaskStatus.FAILED
            task.error = f"Maa RPA 下发失败：{exc}"
            logger.event(task, "plan", "FAILED", error=task.error, manager=manager)
            logger.save_task(task, manager=manager)
            return task
        run_id = run.get("id")
        if not run_id:
            task.status = TaskStatus.FAILED
            task.error = "Maa RPA 未返回 run id"
            logger.event(task, "plan", "FAILED", error=task.error, manager=manager)
            logger.save_task(task, manager=manager)
            return task
        if run.get("reused"):
            logger.info(task, "Maa RPA 已存在同名成功记录，结果复用", manager=manager)

        steps = [
            ActionStep(
                action=str(s.get("type") or "maa"),
                description=(str(s.get("title") or s.get("type") or "步骤")).strip(),
            )
            for s in (run.get("steps") or [])
        ]
        task.plan = TaskPlan(summary=str(run.get("taskName") or task.instruction), steps=steps)
        logger.event(task, "plan", "SUCCESS", summary=task.plan.summary, steps=len(steps), manager=manager)
        init_progress(task, task.plan)
        task.status = TaskStatus.EXECUTING
        logger.save_task(task, manager=manager)
        if manager:
            manager.clear_cancel(task.taskId)

        deadline = time.time() + settings.maa_rpa_timeout_seconds
        seen: set[tuple[int, str]] = set()
        held = {"trace": "", "shots": set()}
        last_status = str(run.get("status") or "running")
        while True:
            if manager and manager.is_cancel_requested(task.taskId):
                try:
                    run = client.get_run(run_id)
                    self._keep_maa_trace(task, run, client, held, logger, manager)
                except Exception:
                    pass
                task.status = TaskStatus.CANCELLED
                logger.info(task, "任务已停止", manager=manager)
                logger.event(task, "task", "CANCELLED", manager=manager)
                logger.save_task(task, manager=manager)
                return task
            try:
                run = client.get_run(run_id)
            except Exception as exc:
                if time.time() >= deadline:
                    task.status = TaskStatus.FAILED
                    task.error = f"Maa RPA 轮询失败：{exc}"
                    logger.event(task, "task", "FAILED", error=task.error, manager=manager)
                    logger.save_task(task, manager=manager)
                    return task
                logger.info(task, f"Maa RPA 轮询异常（继续等待）：{exc}", manager=manager)
                time.sleep(settings.maa_rpa_poll_seconds)
                continue

            last_status = str(run.get("status") or last_status)
            self._apply_maa_progress(task, run, seen, logger, manager)
            self._keep_maa_trace(task, run, client, held, logger, manager)
            if last_status in ("success", "failed"):
                break
            if time.time() >= deadline:
                task.status = TaskStatus.FAILED
                task.error = "Maa RPA 执行超时（仍在 running）"
                logger.event(task, "task", "FAILED", error=task.error, manager=manager)
                logger.save_task(task, manager=manager)
                return task
            time.sleep(settings.maa_rpa_poll_seconds)

        if last_status == "failed":
            task.status = TaskStatus.FAILED
            task.error = str(run.get("error") or "Maa RPA 执行失败")
            logger.event(task, "task", "FAILED", error=task.error, manager=manager)
            logger.info(task, f"任务失败：{task.error}", manager=manager)
        else:
            task.status = TaskStatus.SUCCESS
            staged_path = self._stage_maa_files(task, run, logger, manager)
            if staged_path:
                task.stagedPath = staged_path
                task.filePath = task.stagedPath if not task.filePath else task.filePath
            logger.event(task, "task", "SUCCESS", manager=manager)
            logger.info(task, "MaaFramework 任务执行成功", manager=manager)

        self._keep_maa_trace(task, run, client, held, logger, manager)
        self._finalize_maa_progress(task, last_status, task.error or "")
        if task.stagedPath:
            logger.info(task, f"暂存文件路径（供后续上传/入库）：{task.stagedPath}", manager=manager)
        logger.save_task(task, manager=manager)
        return task

    def _apply_maa_progress(
        self,
        task: TaskRecord,
        run: dict,
        seen: set[tuple[int, str]],
        logger: TaskLogger,
        manager: TaskManager | None,
    ) -> None:
        if not task.progress or not task.progress.steps:
            return
        items = task.progress.steps
        n = len(items)
        max_step = 0
        for entry in run.get("logs") or []:
            sidx = int(entry.get("step") or 0)
            msg = str(entry.get("message") or "").strip()
            key = (sidx, msg)
            if key in seen:
                continue
            seen.add(key)
            if 1 <= sidx <= n:
                item = items[sidx - 1]
                if msg and msg not in item.logs:
                    item.logs.append(msg)
                item.status = "running"  # type: ignore[assignment]
            max_step = max(max_step, sidx)
            # 错误/警告/步骤标题同步到事件流，便于执行记录定位
            lvl = str(entry.get("level") or "").lower()
            if lvl in ("error", "warn") or (sidx >= 1 and msg.startswith("[")):
                logger.info(task, msg, step=sidx, manager=manager)
        if max_step >= 1:
            for i in range(0, max_step - 1):
                if items[i].status in ("pending", "running"):
                    items[i].status = "success"  # type: ignore[assignment]
            task.progress.current = max_step
            task.progress.currentDescription = items[max_step - 1].description
        logger.save_task(task, manager=manager)

    def _keep_maa_trace(
        self,
        task: TaskRecord,
        run: dict,
        client: MaaRpaClient,
        held: dict,
        logger: TaskLogger,
        manager: TaskManager | None,
    ) -> None:
        """把 MFA 每步截图和 trace.md 留在 data/maa-trace，并把最新一张挂到执行记录。"""
        import base64

        trace_dir = str(run.get("traceDir") or "").strip()
        if trace_dir and trace_dir != held.get("trace"):
            held["trace"] = trace_dir
            logger.info(task, f"MFA 痕迹（截图和 trace.md，可直接打开）：{trace_dir}", manager=manager)
        shots = list(run.get("screenshots") or [])
        if not shots:
            return
        archive = Path(settings.data_dir).resolve().parent.parent / "data" / "maa-trace" / str(task.taskId or run.get("id") or "run")
        archive.mkdir(parents=True, exist_ok=True)
        fresh = None
        lines = [f"# {task.taskId}", "", f"来源：{trace_dir or client.base_url}", ""]
        for shot in shots:
            rel = str(shot.get("path") or "").replace("\\", "/").lstrip("/")
            name = os.path.basename(rel) or f"step{shot.get('stepIndex')}.png"
            dest = archive / name
            if rel and rel not in held["shots"]:
                try:
                    resp = client.session.get(f"{client.base_url}/{rel}", timeout=client.timeout)
                    resp.raise_for_status()
                    dest.write_bytes(resp.content)
                    held["shots"].add(rel)
                    fresh = (shot, resp.content, dest)
                except Exception as exc:
                    logger.info(task, f"保存截图失败 {rel}：{exc}", manager=manager)
            lines.append(f"- 步骤 {shot.get('stepIndex')} {shot.get('name') or ''}：{name}")
        if trace_dir:
            src_trace = Path(trace_dir) / "trace.md"
            if src_trace.is_file():
                (archive / "trace.md").write_text(src_trace.read_text(encoding="utf-8"), encoding="utf-8")
                lines.append("")
                lines.append("详细步骤见 trace.md")
        (archive / "index.md").write_text("\n".join(lines) + "\n", encoding="utf-8")
        if fresh is None:
            return
        shot, raw, dest = fresh
        b64 = base64.b64encode(raw).decode("ascii")
        now_ms = int(time.time() * 1000)
        task.errorScreenshot = b64
        task.errorScreenshotFormat = "png"
        task.errorScreenshotAt = now_ms
        if task.progress and task.progress.steps:
            for item in task.progress.steps:
                item.screenshot = None
                item.screenshotFormat = None
                item.screenshotAt = None
            idx = int(shot.get("stepIndex") or 0)
            if 1 <= idx <= len(task.progress.steps):
                item = task.progress.steps[idx - 1]
                item.screenshot = b64
                item.screenshotFormat = "png"
                item.screenshotAt = now_ms
                if f"截图已保留：{dest}" not in item.logs:
                    item.logs.append(f"截图已保留：{dest}")
        logger.info(task, f"最新截图已保留：{dest}", manager=manager)
        logger.save_task(task, manager=manager)

    def _finalize_maa_progress(self, task: TaskRecord, status: str, error: str) -> None:
        if not task.progress or not task.progress.steps:
            return
        items = task.progress.steps
        n = len(items)
        if status == "success":
            for item in items:
                if item.status in ("pending", "running"):
                    item.status = "success"  # type: ignore[assignment]
            task.progress.current = n
        else:
            target = task.progress.current if 1 <= task.progress.current <= n else 1
            item = items[target - 1]
            item.status = "failed"  # type: ignore[assignment]
            if error and error not in item.logs:
                item.logs.append(error)
            task.progress.current = target
        if 1 <= task.progress.current <= n:
            task.progress.currentDescription = items[task.progress.current - 1].description

    def _stage_maa_files(
        self,
        task: TaskRecord,
        run: dict,
        logger: TaskLogger,
        manager: TaskManager | None,
    ) -> str | None:
        import shutil

        staging_dir = Path(settings.staging_dir)
        staging_dir.mkdir(parents=True, exist_ok=True)
        primary: str | None = None
        for entry in run.get("staged") or []:
            src = entry.get("absPath") or entry.get("path")
            if not src or not os.path.isabs(str(src)) or not os.path.isfile(str(src)):
                continue
            name = os.path.basename(str(src))
            dest = staging_dir / name
            try:
                shutil.copyfile(str(src), str(dest))
                logger.info(task, f"暂存文件已复制：{dest}", manager=manager)
                if primary is None:
                    primary = str(dest)
            except Exception as exc:
                logger.info(task, f"复制暂存文件失败({name})：{exc}", manager=manager)
        return primary

    def run(self, task: TaskRecord, logger: TaskLogger, manager: TaskManager | None = None) -> TaskRecord:
        bt = str(task.businessType or "")
        if use_maa_engine(bt):
            return self._run_maa(task, logger, manager)
        if bt in MAA_BUSINESS_TYPES:
            logger.info(task, "Ubuntu 执行本机浏览器步骤，不转发 127.0.0.1:18082", manager=manager)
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
                        from agent.step_judge import poll_step_met

                        verdict = poll_step_met(self.executor, step, last_reason, step_logs, _live_progress)
                        shot = self.executor.last_screenshot or {}
                        if shot.get("image"):
                            task.errorScreenshot = str(shot.get("image") or "")
                            task.errorScreenshotFormat = str(shot.get("format") or "png")
                            task.errorScreenshotAt = int(shot.get("timestamp") or 0) or task.errorScreenshotAt
                            if task.progress and 1 <= index <= len(task.progress.steps):
                                item = task.progress.steps[index - 1]
                                item.screenshot = task.errorScreenshot
                                item.screenshotFormat = task.errorScreenshotFormat
                                item.screenshotAt = task.errorScreenshotAt
                        if verdict.get("satisfied"):
                            reason = str(verdict.get("reason") or "画面已符合这一步")
                            step_logs.append(reason)
                            ok = True
                            last_reason = ""
                            mark_step(task, index, "success", logs=step_logs)
                            logger.info(
                                task,
                                f"✓ 步骤 {index}/{total} 轮询通过：{reason}",
                                step=index,
                                manager=manager,
                            )
                            logger.save_task(task, manager=manager)
                            break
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
