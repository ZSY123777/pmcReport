from __future__ import annotations

import fnmatch
import time
import uuid
from pathlib import Path
from typing import Any

from client.windows_client import WindowsClient
from config.settings import settings
from models.actions import ActionStep, Target
from ocr.engine import OcrEngine, center_of, find_text
from vision.locator import Locator


class ActionExecutor:
    def __init__(self, client: WindowsClient, ocr: OcrEngine, locator: Locator) -> None:
        self.client = client
        self.ocr = ocr
        self.locator = locator
        self.last_screenshot: dict[str, Any] | None = None
        self.last_ocr: list[dict[str, Any]] = []
        self.task_id: str | None = None
        self._export_clicked_once = False
        self._live_log = None

    def set_live_log(self, callback) -> None:
        """实时进度回调：str -> None，步骤内刷前端日志。"""
        self._live_log = callback

    def _live(self, message: str, *, replace_last: bool = False) -> None:
        text = str(message or "").strip()
        if not text or not self._live_log:
            return
        try:
            self._live_log(text, replace_last=replace_last)
        except TypeError:
            self._live_log(text)

    def observe(self) -> dict[str, Any]:
        shot = self.client.screenshot(wait_stable=True)
        self.last_screenshot = shot
        ocr_items = self.ocr.run_base64(shot["image"])
        # 截图像素 → 屏幕绝对坐标（多显示器 left/top）
        ox = int(shot.get("left") or 0)
        oy = int(shot.get("top") or 0)
        if ox or oy:
            for el in ocr_items or []:
                bbox = el.get("bbox")
                if bbox and len(bbox) >= 4:
                    el["bbox"] = [bbox[0] + ox, bbox[1] + oy, bbox[2] + ox, bbox[3] + oy]
        browser_items = self._browser_text_elements()
        # DOM 文本优先拼在前面，verify/OCR 定位可回退浏览器快照
        self.last_ocr = list(browser_items) + list(ocr_items or [])
        return {
            "screenshot": {"width": shot["width"], "height": shot["height"], "left": ox, "top": oy},
            "ocr": self.last_ocr,
        }

    def capture_failure_screenshot(self) -> dict[str, Any] | None:
        # 优先截 Playwright 当前标签，避免桌面抓到用户正在看的联调页
        try:
            shot = self.client.browser_page_screenshot()
            if shot.get("image"):
                self.last_screenshot = shot
                return {
                    "image": shot.get("image"),
                    "format": shot.get("format") or "png",
                    "timestamp": shot.get("timestamp"),
                    "width": shot.get("width"),
                    "height": shot.get("height"),
                    "url": shot.get("url"),
                }
        except Exception:
            pass
        try:
            shot = self.client.screenshot(wait_stable=False)
        except Exception:
            return None
        image = shot.get("image")
        if not image:
            return None
        self.last_screenshot = shot
        return {
            "image": image,
            "format": shot.get("format") or "png",
            "timestamp": shot.get("timestamp"),
            "width": shot.get("width"),
            "height": shot.get("height"),
        }

    def _browser_text_elements(self) -> list[dict[str, Any]]:
        """仅当浏览器页已打开时取 DOM 文本；未打开则跳过，避免 SAP 任务误拉起 Chrome。"""
        try:
            state = self.client.browser_page_state()
            if not state.get("open"):
                return []
        except Exception:
            return []
        try:
            snap = self.client.browser_snapshot()
        except Exception:
            return []
        items: list[dict[str, Any]] = []
        for el in snap.get("elements") or []:
            text = (el.get("text") or "").strip()
            bbox = el.get("bbox")
            if not text or not bbox or len(bbox) < 4:
                continue
            items.append(
                {
                    "text": text,
                    "bbox": bbox,
                    "confidence": 1.0,
                    "source": "dom",
                }
            )
        return items

    def execute(self, step: ActionStep) -> dict[str, Any]:
        action = step.action.strip().lower()
        action_id = step.actionId or f"ACT-{uuid.uuid4().hex[:12]}"
        if action == "screenshot":
            return self.observe()
        if action == "wait":
            # 任意硬等上限 2 秒
            waited = min(float(getattr(settings, "max_wait_seconds", 2.0) or 2.0), float(step.seconds or settings.wait_after_action))
            self._live(f"等待 {waited:.1f}s")
            time.sleep(waited)
            return {"success": True, "waited": waited, "logs": [f"已等待 {waited:.1f}s"]}
        if action == "ensure_app":
            return self._ensure_app(step.name or "chrome", action_id)
        if action == "open_url":
            # 支持逗号分隔多 URL：主地址失败 / ASP.NET 黄页则依次试备选（旧 WMS 登录页等）
            raw = (step.url or "").strip()
            urls = [u.strip() for u in raw.split(",") if u.strip()] or [raw]
            if len(urls) == 1:
                opened = self.client.open_url(urls[0], action_id=action_id)
                if opened.get("aspnetError") or opened.get("success") is False:
                    title = str(opened.get("title") or "")
                    raise RuntimeError(
                        "打开 URL 后仍是 ASP.NET 黄页（Ubuntu 无会话时 Default.aspx 也可能黄页）："
                        f"{title or urls[0]} | logs={opened.get('logs')}"
                    )
                return opened
            last_exc: Exception | None = None
            logs: list[str] = []
            for i, candidate in enumerate(urls):
                try:
                    opened = self.client.open_url(
                        candidate,
                        action_id=f"{action_id}-u{i}" if i else action_id,
                    )
                    # HTTP 通了但 ASP.NET 黄页：视为失败，试下一个
                    if opened.get("aspnetError") or opened.get("success") is False:
                        title = str(opened.get("title") or "")
                        msg = f"打开后黄页 ({candidate}) title={title!r}"
                        logs.append(msg)
                        logs.extend(list(opened.get("logs") or [])[-4:])
                        last_exc = RuntimeError(msg)
                        if i < len(urls) - 1:
                            self._live(f"黄页，试备选 {i + 2}/{len(urls)}：{urls[i + 1]}")
                        continue
                    if i > 0:
                        logs.append(f"主地址失败后已用备选打开：{candidate}")
                    return {
                        **opened,
                        "fallback": "alt_url" if i > 0 else None,
                        "fallbackUrl": candidate if i > 0 else None,
                        "logs": list(opened.get("logs") or []) + logs,
                    }
                except Exception as exc:
                    last_exc = exc
                    logs.append(f"打开失败 ({candidate})：{exc}")
                    if i < len(urls) - 1:
                        self._live(f"打开失败，试备选 {i + 2}/{len(urls)}：{urls[i + 1]}")
            assert last_exc is not None
            raise RuntimeError(str(last_exc) + " | " + "；".join(logs[-8:])) from last_exc
        if action == "activate_window":
            t = step.target
            return self.client.activate_window(
                title=step.title or (t.value if t else None),
                process=step.process or (t.process if t else None),
                action_id=action_id,
            )
        if action == "close_window":
            t = step.target
            return self.client.close_window(title=step.title or (t.value if t else None), process=step.process, action_id=action_id)
        if action == "find_text":
            self.observe()
            found = self.locator.locate(step.target or Target(type="text", value=step.text), self.last_ocr, self.last_screenshot["image"] if self.last_screenshot else None)
            return {"success": True, "found": found}
        if action == "find_element":
            self.observe()
            target = step.target or Target(type="vision", value=step.text)
            found = self.locator.locate(target, self.last_ocr, self.last_screenshot["image"] if self.last_screenshot else None)
            return {"success": True, "found": found}
        if action in {"click", "double_click", "right_click", "move"}:
            return self._pointer(action, step, action_id)
        if action == "scroll":
            return self.client.scroll(step.amount or -3, action_id=action_id)
        if action == "type":
            if step.target and step.target.type == "selector" and step.target.value:
                selectors = [s.strip() for s in step.target.value.split(",") if s.strip()]
                last_exc: Exception | None = None
                for selector in selectors:
                    try:
                        return self.client.browser_fill(selector, step.text or "", action_id=action_id)
                    except Exception as exc:
                        last_exc = exc
                if last_exc:
                    raise last_exc
            return self.client.type_text(step.text or "", action_id=action_id)
        if action == "press":
            if step.target and step.target.type == "selector":
                return self.client.browser_press(step.key or "Enter", action_id=action_id)
            return self.client.press(step.key or "ENTER", action_id=action_id)
        if action == "hotkey":
            return self.client.hotkey(step.keys or [], action_id=action_id)
        if action == "file_exists":
            return self.client.file_exists(step.path or "", action_id=action_id)
        if action == "wait_file":
            return self.client.wait_file(step.path, step.directory, step.pattern or "*", settings.file_wait_timeout, action_id=action_id)
        if action == "type_credential":
            return self.client.type_credential(step.credential_id or "", action_id=action_id)
        if action == "login_if_needed":
            return self.client.browser_login_if_needed(step.text or "", step.credential_id or "IPORTAL_PASSWORD", action_id=action_id)
        if action == "wms_login":
            return self.client.browser_wms_login(
                step.text or "",
                step.credential_id or "WMS_SERVER21_PASSWORD",
                plant=step.name or "苏州",
                action_id=action_id,
            )
        if action == "flux_open_wms_entry":
            self._live("开始：打开 WMS(新) / 直开 FLUX")
            result = self.client.browser_flux_open_wms_entry(action_id=action_id)
            for line in result.get("logs") or []:
                self._live(str(line))
            return result
        if action == "flux_wms_login":
            self._live(f"开始：FLUX 登录 {step.text or 'E265P4'}")
            result = self.client.browser_flux_wms_login(
                step.text or "E265P4",
                step.credential_id or "WMS_FLUX_PASSWORD",
                action_id=action_id,
            )
            for line in result.get("logs") or []:
                self._live(str(line))
            return result
        if action == "flux_open_pmc_query":
            self._live("开始：打开 PMC 材料库存查询")
            result = self.client.browser_flux_open_pmc_query(action_id=action_id)
            for line in result.get("logs") or []:
                self._live(str(line))
            return result
        if action == "flux_query_plants":
            plants = step.text or "1000,2000,5000,5001"
            self._live(f"开始：勾选厂区并查询 {plants}")
            result = self.client.browser_flux_query_plants(plants, action_id=action_id)
            for line in result.get("logs") or []:
                self._live(str(line))
            return result
        if action == "flux_wait_inventory":
            # 第8步：本地约10分钟 / 生产约20分钟（由 skill 按 REPORT_PROFILE 写入 step.seconds）；
            # 每20秒截图识别；「查询超时」→确认→再查→重置计时；成功=总数N且N>0立刻下一步
            max_total = min(1200.0, float(step.seconds or 600.0))
            slice_s = 20.0
            deadline = time.time() + max_total
            all_logs: list[str] = []
            round_i = 0
            loading_hits = 0
            timeout_retries = 0
            self._live(
                f"开始耐心等待库存出数（每 {slice_s:.0f}s 截图识别底栏「总数/总共/合计 N>0」，"
                f"有数据立刻下一步；最长 {max_total:.0f}s；仅超时弹窗会重查并重置计时）"
            )
            while time.time() < deadline:
                round_i += 1
                chunk = self.client.browser_flux_wait_inventory(0.01, action_id=f"{action_id}-r{round_i}")
                for line in chunk.get("logs") or []:
                    text = str(line)
                    all_logs.append(text)
                    # 轮询态不刷前端堆栈；关键事件才落一条
                    if any(
                        k in text
                        for k in (
                            "查询超时",
                            "已重新点击",
                            "数据已加载成功",
                            "已关闭多余",
                            "等待模式不新建",
                            "等待轮询截图",
                            "当前模块",
                            "已点取消",
                        )
                    ):
                        self._live(text)
                if chunk.get("timeoutRetry"):
                    timeout_retries += 1
                    deadline = time.time() + max_total
                    self._live(
                        f"已处理「查询超时」并重新查询，等待计时已重置（第 {timeout_retries} 次，再等 {max_total:.0f}s）"
                    )
                    # 重查后稍等再截图，避免立刻误判
                    time.sleep(min(2.0, max(0.0, deadline - time.time())))
                    continue
                if chunk.get("ready") and not chunk.get("loading"):
                    total = chunk.get("total") or chunk.get("footer") or "-"
                    self._live(f"库存数据已加载成功（{total}，round={round_i}），立刻进入下一步")
                    return {
                        "success": True,
                        "ready": True,
                        "rounds": round_i,
                        "timeoutRetries": timeout_retries,
                        "logs": all_logs,
                        **{k: v for k, v in chunk.items() if k != "logs"},
                    }
                remain = deadline - time.time()
                elapsed = max_total - max(0.0, remain)
                if chunk.get("loading"):
                    loading_hits += 1
                    self._live(
                        f"查询仍在加载中，{slice_s:.0f}s 后再截图识别…"
                        f" 已等 {elapsed:.0f}/{max_total:.0f}s round={round_i}",
                        replace_last=True,
                    )
                else:
                    self._live(
                        f"未就绪（底栏未见总数>0），{slice_s:.0f}s 后再截图识别…"
                        f" 已等 {elapsed:.0f}/{max_total:.0f}s round={round_i}",
                        replace_last=True,
                    )
                if remain <= 0.05:
                    break
                time.sleep(min(slice_s, remain))
            raise TimeoutError(
                f"等待库存数据超时（本轮 {max_total:.0f}s，查询超时重试 {timeout_retries} 次，加载中 {loading_hits} 次）；"
                "最近日志：" + " | ".join(all_logs[-8:])
            )
        if action == "flux_export_and_stage":
            download_dir = step.directory or settings.browser_download_dir
            pattern = step.pattern or "*"
            # 后台下载数据量大，本地点链 + 轮询落地可到 10 分钟
            max_wait = max(float(settings.file_wait_timeout) * 4, 600.0)
            slice_s = float(getattr(settings, "max_wait_seconds", 2.0) or 2.0)
            self._live(
                "开始：表头全选 → 导出 → 导出所选 → 确认所有页 → 导出配置 → 后台下载（正常尺寸）"
            )
            clicked = self.client.browser_flux_export_selected(
                download_dir,
                pattern,
                max_wait,  # 后台下载等待也放在 executor/click 链路里
                action_id=f"{action_id}-export-click",
                click_only=True,
            )
            for line in clicked.get("logs") or []:
                self._live(str(line))
            self._export_clicked_once = True
            path = clicked.get("path")
            all_logs = list(clicked.get("logs") or [])
            if not path:
                self._live(f"导出已点击，开始轮询下载目录（间隙≤{slice_s:.1f}s，最长 {max_wait:.0f}s）")
                deadline = time.time() + max_wait
                round_i = 0
                while time.time() < deadline and not path:
                    round_i += 1
                    polled = self.client.browser_flux_export_selected(
                        download_dir,
                        pattern,
                        0.01,  # 瞬时检查；间隙在 Agent 侧 ≤2s
                        action_id=f"{action_id}-export-poll-{round_i}",
                        poll_only=True,
                    )
                    for line in polled.get("logs") or []:
                        self._live(str(line))
                        all_logs.append(str(line))
                    path = polled.get("path")
                    if path:
                        clicked = {**clicked, **polled}
                        break
                    remain = deadline - time.time()
                    if remain <= 0.05:
                        break
                    wait_now = min(slice_s, remain)
                    self._live(f"下载未落地，{wait_now:.1f}s 后再查 round={round_i}")
                    time.sleep(wait_now)
            if not path:
                raise RuntimeError("FLUX 导出未返回文件路径；" + " | ".join(all_logs[-8:]))
            filename = clicked.get("filename") or Path(path).name
            if "." not in filename:
                filename = f"{filename}.xlsx"
            prefix = self.task_id or "TASK"
            staged_name = f"{prefix}_{filename}"
            self._live(f"复制到暂存：{staged_name}")
            staged = self.client.copy_file(
                path,
                settings.staging_dir,
                staged_name,
                action_id=f"{action_id}-copy",
            )
            staged_path = staged.get("path")
            if not staged_path:
                raise RuntimeError("staging copy did not return file path")
            info = self.client.file_info(staged_path, action_id=f"{action_id}-info")
            logs = all_logs + list(staged.get("logs") or [])
            logs.append(f"暂存文件校验通过：{info.get('size', 0)} 字节")
            self._live(logs[-1])
            return {
                "success": True,
                "path": staged_path,
                "downloadPath": path,
                "filename": staged.get("filename") or staged_name,
                "size": info.get("size"),
                "filePath": staged_path,
                "stagedPath": staged_path,
                "logs": logs,
            }
        if action == "ensure_select":
            return self.client.browser_ensure_select(
                step.name or step.text or "",
                step.text or "",
                action_id=action_id,
            )
        if action == "click_search":
            return self.client.browser_click_search(step.text or step.name or "每页显示", action_id=action_id)
        if action == "click_total_link":
            return self.client.browser_click_total_link(action_id=action_id)
        if action == "require_results_or_finish":
            # 旧 WMS：点搜索后结果常异步出来；短等会误判「无结果」并标成功
            needles = []
            if step.verify and isinstance(step.verify.get("contains_any"), list):
                needles = [str(x) for x in step.verify["contains_any"]]
            if step.text:
                needles.extend([p.strip() for p in step.text.split(",") if p.strip()])
            # 近义/宽松：列名、合计、常见结果特征
            needles.extend(
                [
                    "StoreID",
                    "storloc",
                    "品名",
                    "料号",
                    "Total",
                    "total",
                    "总数",
                    "总共",
                    "库存",
                    "数量",
                    "电容",
                    "原料仓",
                    "规格",
                ]
            )
            # 去重保序
            seen = set()
            uniq: list[str] = []
            for n in needles:
                if n and n not in seen:
                    seen.add(n)
                    uniq.append(n)
            needles = uniq
            empty_needles = ["暂无数据", "没有数据", "无记录", "查询无结果", "0 条", "共 0"]
            max_total = min(90.0, float(step.seconds or 60.0))
            slice_s = float(getattr(settings, "max_wait_seconds", 2.0) or 2.0)
            deadline = time.time() + max_total
            round_i = 0
            self._live(f"等待查询结果出现（近义匹配表格特征；最长 {max_total:.0f}s）")
            last = {}
            while time.time() < deadline:
                round_i += 1
                checked = self.client.browser_has_any_text(
                    needles,
                    action_id=f"{action_id}-has-{round_i}",
                    exact=False,
                )
                last = checked
                if checked.get("hasAny"):
                    found = checked.get("found") or needles[:1]
                    self._live(f"已检测到结果：{', '.join(found)}")
                    return {
                        "success": True,
                        "found": found,
                        "logs": [f"已检测到结果：{', '.join(found)}"],
                    }
                empty = self.client.browser_has_any_text(
                    empty_needles,
                    action_id=f"{action_id}-empty-{round_i}",
                    exact=False,
                )
                if empty.get("hasAny"):
                    reason = step.name or "表格无查询结果，任务结束"
                    self._live(f"确认空结果：{', '.join(empty.get('found') or [])}")
                    return {
                        "success": True,
                        "earlyComplete": True,
                        "reason": reason,
                        "logs": [reason, f"空结果特征：{', '.join(empty.get('found') or [])}"],
                    }
                remain = deadline - time.time()
                if remain <= 0.05:
                    break
                self._live(
                    f"结果未出现，继续等… round={round_i} 已等 {max_total - remain:.0f}/{max_total:.0f}s",
                    replace_last=True,
                )
                time.sleep(min(slice_s, remain))
            reason = step.name or "表格无查询结果，任务结束"
            self._live(f"等待 {max_total:.0f}s 仍未见结果特征，按无结果结束")
            return {
                "success": True,
                "earlyComplete": True,
                "reason": reason,
                "logs": [
                    reason,
                    f"轮询 {round_i} 次未见：{', '.join(needles[:6])}…",
                    f"最后检测：hasAny={last.get('hasAny')} found={last.get('found')}",
                ],
            }
        if action == "click_text":
            needle = step.text or (step.target.value if step.target else "") or ""
            try:
                return self.client.browser_click_text(needle, action_id=action_id)
            except Exception as browser_exc:
                # DOM 精确/变体失败时：观察 + 模糊 OCR/DOM 文本定位，再坐标点击
                self.observe()
                located = self.locator.locate(
                    Target(type="text", value=needle),
                    self.last_ocr,
                    self.last_screenshot["image"] if self.last_screenshot else None,
                )
                center = located.get("center")
                if not center:
                    raise browser_exc
                clicked = self.client.click(int(center[0]), int(center[1]), action_id=action_id)
                return {
                    **clicked,
                    "fallback": "ocr_fuzzy",
                    "matchedText": located.get("text"),
                    "matchSimilarity": located.get("matchSimilarity"),
                    "browserError": str(browser_exc),
                }
        if action == "navigate_menu":
            parent = step.name or ""
            child = step.text or ""
            fallback_url = (step.url or "").strip()
            try:
                result = self.client.browser_navigate_menu(parent, child, action_id=action_id)
                return {**result, "path": "menu"}
            except Exception as menu_exc:
                if not fallback_url:
                    raise
                # B 方案：iCoRD 找不到菜单项时，直接打开业务 URL
                opened = self.client.open_url(fallback_url, action_id=f"{action_id}-fallback-url")
                return {
                    **opened,
                    "success": True,
                    "path": "direct_url",
                    "fallback": "direct_url",
                    "fallbackUrl": fallback_url,
                    "menuError": str(menu_exc),
                    "logs": list(opened.get("logs") or [])
                    + [
                        f"A 方案菜单「{parent}→{child}」失败：{menu_exc}",
                        f"已启用 B 方案：直接打开 {fallback_url}",
                    ],
                }
        if action == "prepare_icord_home":
            return self.client.browser_prepare_icord_home(action_id=action_id)
        if action == "switch_tab":
            return self.client.browser_switch_tab(step.url or step.text or "", action_id=action_id)
        if action == "frame_goto":
            return self.client.browser_frame_goto(step.name or "main", step.url or "", action_id=action_id)
        if action == "download_and_open":
            return self._download_and_stage(step, action_id, open_file=True)
        if action == "download_and_stage":
            return self._download_and_stage(step, action_id, open_file=False)
        if action == "open_file":
            return self.client.open_file(step.path or "", action_id=action_id)
        if action == "verify_screen":
            return self.observe()
        if action == "sap_login_failover":
            return self._sap_login_failover(step, action_id)
        if action == "sap_open_zppr041":
            return self._sap_open_zppr041(step, action_id)
        if action == "sap_open_connection":
            return self._sap_open_connection(step, action_id)
        if action == "sap_wait_login_dialog":
            return self._sap_wait_login_dialog(step, action_id)
        raise ValueError(f"unsupported action: {step.action}")

    def _sap_wait_login_dialog(self, step: ActionStep, action_id: str) -> dict[str, Any]:
        """等界面出现指定 UIA 文案；默认场景下也认窗口标题「SAP」（登录窗，标签常无 Name）。"""
        raw = (step.text or "").strip()
        needles = [n.strip() for n in raw.split(",") if n.strip()] if raw else []
        default_login = not bool(needles)
        if default_login:
            needles = ["用户", "口令", "客户端", "Client", "Password", "User", "轻松访问", "用户菜单"]
        logs: list[str] = [f"等待界面含：{needles}"]
        for i in range(15):
            # 窗口标题捷径：登录窗标题常为「SAP」；主页含「轻松访问」
            try:
                wins = (self.client.window_list() or {}).get("windows") or []
                for w in wins:
                    title = str(w.get("title") or "")
                    proc = str(w.get("process") or "").lower()
                    if "sap" not in proc:
                        continue
                    if default_login and (title.strip() == "SAP" or "轻松访问" in title or "用户菜单" in title):
                        logs.append(f"第{i + 1}次窗口标题命中「{title}」")
                        try:
                            self.client.activate_window(title=title, process=w.get("process"), action_id=f"{action_id}-fg")
                        except Exception:
                            pass
                        return {"success": True, "needle": title, "logs": logs, "method": "window_title"}
                    if not default_login and any(n in title for n in needles):
                        logs.append(f"第{i + 1}次窗口标题命中「{title}」")
                        return {"success": True, "needle": title, "logs": logs, "method": "window_title"}
            except Exception as exc:
                logs.append(f"window_list: {exc}")
            hit = self._uia_has_any(needles, timeout=0.35)
            if hit:
                logs.append(f"第{i + 1}次 UIA 命中「{hit}」")
                return {"success": True, "needle": hit, "logs": logs}
            time.sleep(0.45)
        self.observe()
        if self._ocr_has_any(needles + ["800"]):
            logs.append("OCR 看到目标文字")
            return {"success": True, "method": "ocr", "logs": logs}
        raise RuntimeError("未等到目标界面：" + " | ".join(logs))

    def _sap_open_connection(self, step: ActionStep, action_id: str) -> dict[str, Any]:
        """图1：在 SAP Logon 中双击连接项（默认 in office）。"""
        needle = (step.text or step.name or "in office").strip()
        logs: list[str] = [f"定位并双击连接「{needle}」"]
        # 优先按进程拉起焦点，避免 IDE 抢前台导致 UIA 扫错窗
        for attempt_title, attempt_proc in (
            ("SAP Logon", "saplogon.exe"),
            ("SAP Logon", "saplogon"),
            ("SAP Logon 740", None),
        ):
            try:
                self.client.activate_window(
                    title=attempt_title,
                    process=attempt_proc,
                    action_id=f"{action_id}-activate",
                )
                logs.append(f"已激活窗口 title={attempt_title} process={attempt_proc}")
                time.sleep(0.25)
                break
            except Exception as exc:
                logs.append(f"激活失败 title={attempt_title}: {exc}")

        # 1) UIA 精确名
        try:
            found = self.client.ui_find(name=needle, timeout=3.0)
            center = found.get("center")
            if center:
                logs.append(f"UIA 精确命中 name={found.get('name')}")
                clicked = self.client.double_click(int(center[0]), int(center[1]), action_id=action_id)
                return {"success": True, "method": "uia_exact", "logs": logs, **clicked}
        except Exception as exc:
            logs.append(f"UIA 精确未命中: {exc}")

        # 2) UIA 子串（桌面根树）
        try:
            found = self.client.ui_find(name_contains=needle, timeout=8.0)
            center = found.get("center")
            if center:
                logs.append(f"UIA 子串命中 name={found.get('name')} candidates={found.get('candidates')}")
                clicked = self.client.double_click(int(center[0]), int(center[1]), action_id=action_id)
                return {"success": True, "method": "uia_contains", "logs": logs, **clicked}
        except Exception as exc:
            logs.append(f"UIA 子串未命中: {exc}")

        # 3) OCR / 文本
        for alt in (needle, "PRO", "10.160.0.25"):
            try:
                logs.append(f"尝试 OCR 文本「{alt}」")
                clicked = self._click_by_text(alt, f"{action_id}-ocr-{alt}", double=True)
                return {"success": True, "method": f"ocr:{alt}", "logs": logs, **clicked}
            except Exception as exc:
                logs.append(f"OCR「{alt}」失败: {exc}")

        raise RuntimeError("无法双击 SAP 连接项：" + " | ".join(logs))

    def _ocr_blob(self) -> str:
        return " ".join(str(el.get("text") or "") for el in (self.last_ocr or []))

    def _ocr_has_any(self, needles: list[str]) -> bool:
        blob = self._ocr_blob()
        for n in needles:
            if not n:
                continue
            if n in blob:
                return True
            try:
                from ocr.engine import find_text

                if find_text(self.last_ocr or [], n):
                    return True
            except Exception:
                pass
        return False

    def _click_by_text(self, needle: str, action_id: str, *, double: bool = False) -> dict[str, Any]:
        self.observe()
        located = self.locator.locate(
            Target(type="text", value=needle),
            self.last_ocr,
            self.last_screenshot["image"] if self.last_screenshot else None,
        )
        center = located.get("center")
        if not center:
            raise LookupError(f"OCR 未找到可点击文本: {needle}")
        x, y = int(center[0]), int(center[1])
        if double:
            return self.client.double_click(x, y, action_id=action_id)
        return self.client.click(x, y, action_id=action_id)

    def _sap_reopen_login_if_needed(self, action_id: str, logs: list[str]) -> None:
        """若登录窗丢失、回到 Logon 列表，再双击 in office。"""
        self.observe()
        if self._ocr_has_any(["用户", "口令", "客户端"]):
            return
        if self._ocr_has_any(["in office", "SAP Logon", "连接"]):
            logs.append("已回到 SAP Logon，再次双击 in office")
            self._click_by_text("in office", f"{action_id}-reopen", double=True)
            time.sleep(3.0)
            self.observe()

    def _uia_has_any(self, needles: list[str], timeout: float = 0.35) -> str | None:
        for needle in needles:
            try:
                found = self.client.ui_find(name_contains=needle, timeout=timeout)
                if found:
                    return needle
            except Exception:
                continue
        return None

    def _sap_window_rect(self) -> list[int] | None:
        try:
            wins = (self.client.window_list() or {}).get("windows") or []
            for w in wins:
                if str(w.get("title") or "").strip() == "SAP":
                    rect = w.get("rect")
                    if rect and len(rect) >= 4:
                        return [int(v) for v in rect[:4]]
        except Exception:
            pass
        return None

    def _sap_activate_login(self, action_id: str, logs: list[str]) -> list[int] | None:
        rect = self._sap_window_rect()
        try:
            self.client.activate_window(title="SAP", process="saplogon.exe", action_id=f"{action_id}-sapwin")
            logs.append("已激活登录窗 SAP")
            time.sleep(0.25)
        except Exception as exc:
            logs.append(f"激活登录窗失败: {exc}")
        return self._sap_window_rect() or rect

    def _ocr_all_hits_in_rect(self, labels: list[str], rect: list[int] | None) -> list[dict[str, Any]]:
        """登录窗内所有匹配标签的 OCR 命中（可有多个「用户」）。"""
        hits: list[dict[str, Any]] = []
        needles = [str(x).strip() for x in labels if str(x).strip()]
        for el in self.last_ocr or []:
            text = str(el.get("text") or "").strip()
            bbox = el.get("bbox") or []
            if not text or len(bbox) < 4:
                continue
            matched = False
            for lab in needles:
                if lab in text or lab.lower() in text.lower():
                    matched = True
                    break
            if not matched:
                continue
            cx, cy = center_of(bbox)
            if rect and len(rect) >= 4:
                left, top, right, bottom = rect
                if not (left - 20 <= cx <= right + 20 and top - 20 <= cy <= bottom + 20):
                    continue
            hits.append(el)
        return hits

    def _ocr_hit_in_rect(self, labels: list[str], rect: list[int] | None) -> dict[str, Any] | None:
        """在登录窗矩形内 OCR 找标签（优先最短精确命中）。"""
        hits = self._ocr_all_hits_in_rect(labels, rect)
        if not hits:
            # 回退 fuzzy 单次
            for label in labels:
                hit = find_text(self.last_ocr or [], label)
                if not hit:
                    continue
                bbox = hit.get("bbox") or []
                if len(bbox) < 4:
                    continue
                cx, cy = center_of(bbox)
                if rect and len(rect) >= 4:
                    left, top, right, bottom = rect
                    if not (left - 20 <= cx <= right + 20 and top - 20 <= cy <= bottom + 20):
                        continue
                return hit
            return None
        hits.sort(key=lambda h: len(str(h.get("text") or "")))
        return hits[0]

    def _ocr_user_nearest_password(
        self, rect: list[int] | None
    ) -> tuple[dict[str, Any] | None, dict[str, Any] | None]:
        """
        同时识别「用户」与「口令」：页面上可能有多个「用户」（菜单 用户(U) vs 登录框），
        取离「口令」最近的那个「用户」作为输入框标签。
        """
        pwd_hits = self._ocr_all_hits_in_rect(["口令", "Password", "密码"], rect)
        user_hits = self._ocr_all_hits_in_rect(["用户", "User"], rect)
        if not pwd_hits:
            pwd_hit = self._ocr_hit_in_rect(["口令", "Password", "密码"], rect)
            pwd_hits = [pwd_hit] if pwd_hit else []
        if not user_hits:
            user_hit = self._ocr_hit_in_rect(["用户", "User"], rect)
            user_hits = [user_hit] if user_hit else []
        if not pwd_hits or not user_hits:
            return (user_hits[0] if user_hits else None, pwd_hits[0] if pwd_hits else None)

        def _cy(h: dict[str, Any]) -> float:
            b = h.get("bbox") or [0, 0, 0, 0]
            return (float(b[1]) + float(b[3])) / 2

        def _cx(h: dict[str, Any]) -> float:
            b = h.get("bbox") or [0, 0, 0, 0]
            return (float(b[0]) + float(b[2])) / 2

        # 口令优先取最靠左栏、文案最短的（登录表单「口令」）
        pwd_hits.sort(key=lambda h: (len(str(h.get("text") or "")), _cx(h)))
        pwd = pwd_hits[0]
        pcx, pcy = _cx(pwd), _cy(pwd)

        def _dist(h: dict[str, Any]) -> float:
            return abs(_cx(h) - pcx) + abs(_cy(h) - pcy)

        # 排除明显是菜单的「用户(U)」（通常在窗口顶部、离口令很远）
        user = min(user_hits, key=_dist)
        return user, pwd

    def _ocr_sap_login_region(self, rect: list[int] | None) -> list[dict[str, Any]]:
        """只对 SAP 登录窗区域 OCR（快），坐标换算为屏幕绝对坐标。"""
        import base64
        import io

        from PIL import Image

        shot = self.client.screenshot(wait_stable=False)
        self.last_screenshot = shot
        ox = int(shot.get("left") or 0)
        oy = int(shot.get("top") or 0)
        raw = base64.b64decode(shot["image"])
        image = Image.open(io.BytesIO(raw)).convert("RGB")
        if rect and len(rect) >= 4:
            left, top, right, bottom = rect
            # 相对截图像素
            x1 = max(0, left - ox)
            y1 = max(0, top - oy)
            x2 = min(image.width, right - ox)
            y2 = min(image.height, bottom - oy)
            if x2 > x1 + 20 and y2 > y1 + 20:
                image = image.crop((x1, y1, x2, y2))
                crop_ox, crop_oy = left, top
            else:
                crop_ox, crop_oy = ox, oy
        else:
            crop_ox, crop_oy = ox, oy
        items = self.ocr.run_image(image)
        for el in items or []:
            bbox = el.get("bbox")
            if bbox and len(bbox) >= 4:
                el["bbox"] = [bbox[0] + crop_ox, bbox[1] + crop_oy, bbox[2] + crop_ox, bbox[3] + crop_oy]
        self.last_ocr = list(items or [])
        return self.last_ocr

    def _sap_click_field_by_ocr(
        self,
        labels: list[str],
        action_id: str,
        logs: list[str],
        *,
        rect: list[int] | None,
    ) -> tuple[int, int]:
        """
        OCR 识别「用户/口令」标签，按当前分辨率点击其右侧输入框。
        不做 SAP Scripting / WM_SETTEXT。
        """
        self._ocr_sap_login_region(rect)
        hit = self._ocr_hit_in_rect(labels, rect)
        if not hit:
            time.sleep(0.25)
            self._ocr_sap_login_region(rect)
            hit = self._ocr_hit_in_rect(labels, rect)
        if not hit:
            raise RuntimeError(f"OCR 未找到标签 {labels}（分辨率/窗口内）")
        bbox = [float(v) for v in hit["bbox"][:4]]
        label_w = max(8.0, bbox[2] - bbox[0])
        # 实测：标签右缘约 622，输入列约 775–817（与「800」同列）→ 右偏约 160px
        click_x = int(bbox[2] + max(140.0, label_w * 4.0))
        click_y = int((bbox[1] + bbox[3]) / 2)
        try:
            col = find_text(self.last_ocr or [], "800")
            if col and col.get("bbox") and len(col["bbox"]) >= 4:
                cb = col["bbox"]
                col_cx = int((cb[0] + cb[2]) / 2)
                if rect is None or (rect[0] <= col_cx <= rect[2]):
                    click_x = col_cx
        except Exception:
            pass
        if rect and len(rect) >= 4:
            left, top, right, bottom = rect
            click_x = min(max(click_x, left + 8), right - 8)
            click_y = min(max(click_y, top + 8), bottom - 8)
        self.client.click(click_x, click_y, action_id=action_id)
        logs.append(
            f"OCR「{hit.get('text')}」bbox={[int(v) for v in bbox]} "
            f"→ 输入框点击 ({click_x},{click_y}) "
            f"窗={rect} 屏="
            f"{self.last_screenshot.get('width') if self.last_screenshot else '?'}x"
            f"{self.last_screenshot.get('height') if self.last_screenshot else '?'}"
        )
        time.sleep(0.15)
        return click_x, click_y

    def _sap_focus_user_edit(self, action_id: str, logs: list[str]) -> None:
        """兼容旧调用：激活 + OCR 点用户框。"""
        rect = self._sap_activate_login(action_id, logs)
        try:
            self._sap_click_field_by_ocr(["用户", "User"], f"{action_id}-user", logs, rect=rect)
        except Exception as exc:
            logs.append(f"OCR 点用户框失败，回退窗口比例: {exc}")
            if rect and len(rect) >= 4:
                left, top, right, bottom = rect
                ux = left + int((right - left) * 0.32)
                uy = top + int((bottom - top) * 0.38)
                self.client.click(ux, uy, action_id=f"{action_id}-user-fallback")
                logs.append(f"回退点击用户框 ({ux},{uy})")
                time.sleep(0.12)

    def _sap_abort_unrecognized(self, action_id: str, logs: list[str], reason: str) -> None:
        """识别不到关键界面时：不乱点，截图并抛错停止（loop 会再挂 errorScreenshot）。"""
        logs.append(f"停止：{reason}")
        try:
            self.capture_failure_screenshot()
            logs.append("已截取失败现场")
        except Exception as exc:
            logs.append(f"截图失败: {exc}")
        raise RuntimeError(reason + " | " + "；".join(logs[-10:]))

    def _sap_multi_logon_window_rect(self) -> list[int] | None:
        try:
            wins = (self.client.window_list() or {}).get("windows") or []
            for w in wins:
                title = str(w.get("title") or "")
                if "多次登录" in title:
                    rect = w.get("rect")
                    if rect and len(rect) >= 4:
                        return [int(v) for v in rect[:4]]
        except Exception:
            pass
        return None

    def _sap_radio_appears_selected(self, text_bbox: list[float]) -> bool:
        """根据第2项文字左侧单选圆区域的暗像素，判断是否已选中。"""
        import base64
        import io

        from PIL import Image

        shot = self.last_screenshot
        if not shot or not shot.get("image") or len(text_bbox) < 4:
            return False
        try:
            ox = int(shot.get("left") or 0)
            oy = int(shot.get("top") or 0)
            raw = base64.b64decode(shot["image"])
            image = Image.open(io.BytesIO(raw)).convert("RGB")
            rx = int(text_bbox[0] - 18) - ox
            ry = int((text_bbox[1] + text_bbox[3]) / 2) - oy
            dark = 0
            total = 0
            for dy in range(-6, 7):
                for dx in range(-6, 7):
                    x, y = rx + dx, ry + dy
                    if x < 0 or y < 0 or x >= image.width or y >= image.height:
                        continue
                    r, g, b = image.getpixel((x, y))
                    total += 1
                    if (r + g + b) < 220:  # 实心黑点
                        dark += 1
            return total > 0 and (dark / total) >= 0.22
        except Exception:
            return False

    def _sap_click_green_check(self, action_id: str, logs: list[str], dialog_rect: list[int] | None) -> None:
        """点击多次登录弹窗右下角绿色 ✔（确认）。"""
        rect = dialog_rect or self._sap_multi_logon_window_rect()
        if not rect or len(rect) < 4:
            self._sap_abort_unrecognized(action_id, logs, "未找到「多次登录许可信息」窗口矩形，无法点击绿色✔")
            return
        left, top, right, bottom = rect
        # 绿勾在右下、红 X 左侧；经验：距右边约 70px、距底边约 32px
        gx = min(max(right - 70, left + 8), right - 8)
        gy = min(max(bottom - 32, top + 8), bottom - 8)
        self.client.click(gx, gy, action_id=f"{action_id}-green-check")
        logs.append(f"已点击右下角绿色✔ ({gx},{gy}) 窗={rect}")
        time.sleep(1.2)

    def _sap_handle_multi_logon(self, action_id: str, logs: list[str]) -> str:
        """
        处理「多次登录许可信息」弹窗。
        必须选第 2 项「继续此登录，但是不结束系统中其他任何登录」；
        禁止第 1 项（结束其他登录）和第 3 项（终止此次登录）。
        选中后 OCR+像素复核，再点右下角绿色 ✔。
        返回 "handled" / "absent"；识别失败则截图并抛错（不乱点）。
        """
        opt2 = "继续此登录，但是不结束系统中其他任何登录"
        opt2_short = "不结束系统中其他任何登录"
        opt1_forbid = "继续此登录并结束系统中其他登录"
        opt3_forbid = "终止此次登录"

        dialog_rect = self._sap_multi_logon_window_rect()
        try:
            self._ocr_sap_login_region(dialog_rect)
        except Exception:
            try:
                self.observe()
            except Exception as exc:
                self._sap_abort_unrecognized(action_id, logs, f"多次登录弹窗 OCR 失败: {exc}")

        has_dialog = self._ocr_has_any(
            ["多次登录许可信息", "多次登录", "已经在客户端", opt2, opt2_short, opt3_forbid]
        )
        if not has_dialog:
            return "absent"

        logs.append("检测到「多次登录许可信息」弹窗")

        opt2_hit = find_text(self.last_ocr or [], opt2) or find_text(self.last_ocr or [], opt2_short)
        if not opt2_hit or not opt2_hit.get("bbox"):
            self._sap_abort_unrecognized(
                action_id,
                logs,
                f"OCR 未识别到第2项「{opt2}」，停止（不选第1/第3项）",
            )
            return "absent"

        # 禁止误点第1/第3：确认点击 y 落在第2项文字行，且远离第1/第3
        opt1_hit = find_text(self.last_ocr or [], opt1_forbid) or find_text(
            self.last_ocr or [], "结束系统中其他登录"
        )
        opt3_hit = find_text(self.last_ocr or [], opt3_forbid)

        bbox = [float(v) for v in opt2_hit["bbox"][:4]]
        radio_x = int(bbox[0] - 18)
        radio_y = int((bbox[1] + bbox[3]) / 2)
        if dialog_rect and len(dialog_rect) >= 4:
            left, top, right, bottom = dialog_rect
            radio_x = min(max(radio_x, left + 8), right - 8)
            radio_y = min(max(radio_y, top + 8), bottom - 8)

        # 安全：点击 y 不得靠近第1/第3行中心
        def _cy(hit: dict[str, Any] | None) -> float | None:
            if not hit or not hit.get("bbox") or len(hit["bbox"]) < 4:
                return None
            b = hit["bbox"]
            return (float(b[1]) + float(b[3])) / 2

        y1, y3 = _cy(opt1_hit), _cy(opt3_hit)
        if y1 is not None and abs(radio_y - y1) < 12:
            self._sap_abort_unrecognized(action_id, logs, "第2项坐标过于靠近第1项，停止以免误选")
        if y3 is not None and abs(radio_y - y3) < 12:
            self._sap_abort_unrecognized(action_id, logs, "第2项坐标过于靠近第3项，停止以免误选")

        self.client.click(radio_x, radio_y, action_id=f"{action_id}-opt2-radio")
        logs.append(f"已点击第2项单选 ({radio_x},{radio_y}) 文本={opt2_hit.get('text')}")
        time.sleep(0.35)

        tx = int((bbox[0] + bbox[2]) / 2)
        ty = int((bbox[1] + bbox[3]) / 2)
        self.client.click(tx, ty, action_id=f"{action_id}-opt2-text")
        logs.append(f"已点击第2项文字 ({tx},{ty})")
        time.sleep(0.45)

        # —— 再次 OCR 复核：仍在弹窗、第2项文字在、单选已实心 ——
        try:
            self._ocr_sap_login_region(dialog_rect or self._sap_multi_logon_window_rect())
        except Exception:
            self.observe()

        if not self._ocr_has_any(["多次登录", "已经在客户端", opt2_short, opt2]):
            self._sap_abort_unrecognized(action_id, logs, "复核失败：弹窗或第2项文字消失")

        verify_hit = find_text(self.last_ocr or [], opt2) or find_text(self.last_ocr or [], opt2_short)
        if not verify_hit or not verify_hit.get("bbox"):
            self._sap_abort_unrecognized(action_id, logs, "复核失败：OCR 再次未找到第2项文字")

        vb = [float(v) for v in verify_hit["bbox"][:4]]
        if not self._sap_radio_appears_selected(vb):
            # 再点一次单选后复检
            rx2 = int(vb[0] - 18)
            ry2 = int((vb[1] + vb[3]) / 2)
            self.client.click(rx2, ry2, action_id=f"{action_id}-opt2-retry")
            time.sleep(0.4)
            try:
                self._ocr_sap_login_region(dialog_rect or self._sap_multi_logon_window_rect())
            except Exception:
                self.observe()
            verify_hit = find_text(self.last_ocr or [], opt2) or find_text(self.last_ocr or [], opt2_short)
            if not verify_hit or not verify_hit.get("bbox"):
                self._sap_abort_unrecognized(action_id, logs, "复核失败：重选后仍无第2项文字")
            vb = [float(v) for v in verify_hit["bbox"][:4]]
            if not self._sap_radio_appears_selected(vb):
                self._sap_abort_unrecognized(
                    action_id,
                    logs,
                    "复核失败：第2项单选圆未呈选中态（暗像素不足），停止不点绿勾",
                )

        logs.append("OCR/像素复核通过：第2项「继续此登录，但是不结束…」已选中")
        self._sap_click_green_check(action_id, logs, dialog_rect or self._sap_multi_logon_window_rect())
        return "handled"

    def _sap_login_success_by_title(self) -> bool:
        try:
            wins = (self.client.window_list() or {}).get("windows") or []
            return any("轻松访问" in str(w.get("title") or "") for w in wins)
        except Exception:
            return False

    def _sap_login_failover(self, step: ActionStep, action_id: str) -> dict[str, Any]:
        users = [u.strip() for u in (step.text or "SUNJ,LIUHX").split(",") if u.strip()]
        creds = [c.strip() for c in (step.name or "SAP_SUNJ_PASSWORD,SAP_LIUHX_PASSWORD").split(",") if c.strip()]
        while len(creds) < len(users):
            creds.append(creds[-1] if creds else "SAP_SUNJ_PASSWORD")
        logs: list[str] = []
        for idx, user in enumerate(users):
            cred = creds[idx]
            logs.append(f"尝试账号 {user}（凭证 {cred}）")
            try:
                wins = (self.client.window_list() or {}).get("windows") or []
                has_login = any(str(w.get("title") or "").strip() == "SAP" for w in wins)
                if not has_login:
                    self._sap_reopen_login_if_needed(action_id, logs)
            except Exception:
                self._sap_reopen_login_if_needed(action_id, logs)

            rect = self._sap_activate_login(f"{action_id}-focus-{idx}", logs)
            try:
                self.client.ensure_english_input(action_id=f"{action_id}-ime-{idx}")
                logs.append("已关闭 IME / 切英文")
            except Exception as exc:
                logs.append(f"切换英文输入失败: {exc}")

            # OCR 同时认「用户」「口令」：多个「用户」时取离「口令」最近的那个
            self._ocr_sap_login_region(rect)
            user_hit, pwd_hit = self._ocr_user_nearest_password(rect)
            if not user_hit or not pwd_hit:
                self._sap_abort_unrecognized(
                    action_id,
                    logs,
                    f"OCR 未齐标签 user={bool(user_hit)} pwd={bool(pwd_hit)} "
                    f"texts={[el.get('text') for el in (self.last_ocr or [])[:24]]}",
                )

            logs.append(
                f"OCR 选中用户「{user_hit.get('text')}」bbox={user_hit.get('bbox')} "
                f"(候选用户数={len(self._ocr_all_hits_in_rect(['用户','User'], rect))})；"
                f"口令「{pwd_hit.get('text')}」bbox={pwd_hit.get('bbox')}"
            )

            def _click_input(hit: dict[str, Any], aid: str, name: str) -> tuple[int, int]:
                bbox = [float(v) for v in hit["bbox"][:4]]
                label_w = max(8.0, bbox[2] - bbox[0])
                click_x = int(bbox[2] + max(140.0, label_w * 4.0))
                click_y = int((bbox[1] + bbox[3]) / 2)
                # 与客户端值「800」同列，对齐输入框水平中心
                col = find_text(self.last_ocr or [], "800")
                if col and col.get("bbox") and len(col["bbox"]) >= 4:
                    cb = col["bbox"]
                    col_cx = int((cb[0] + cb[2]) / 2)
                    if rect is None or (rect[0] <= col_cx <= rect[2]):
                        click_x = col_cx
                if rect and len(rect) >= 4:
                    left, top, right, bottom = rect
                    click_x = min(max(click_x, left + 8), right - 8)
                    click_y = min(max(click_y, top + 8), bottom - 8)
                self.client.click(click_x, click_y, action_id=aid)
                logs.append(
                    f"OCR「{hit.get('text')}」→ 点击{name}框 ({click_x},{click_y}) "
                    f"标签bbox={[int(v) for v in bbox]}"
                )
                time.sleep(0.12)
                return click_x, click_y

            _click_input(user_hit, f"{action_id}-user-{idx}", "用户")
            pasted_user = self.client.paste_text(user, action_id=f"{action_id}-paste-user-{idx}")
            logs.append(f"用户已粘贴 method={pasted_user.get('method')}")

            _click_input(pwd_hit, f"{action_id}-pwd-{idx}", "口令")
            pasted_pwd = self.client.type_credential(cred, action_id=f"{action_id}-paste-pwd-{idx}")
            logs.append(f"口令已粘贴 method={pasted_pwd.get('method')}")

            self.client.press("ENTER", action_id=f"{action_id}-enter-{idx}")
            logs.append("已按 Enter")
            time.sleep(2.0)

            # —— 多层判断：直接进系统 / 多次登录弹窗 / 未知则停 ——
            if self._sap_login_success_by_title():
                logs.append(f"{user} 登录成功（Enter 后直接进入轻松访问）")
                return {"success": True, "user": user, "logs": logs}

            multi = self._sap_handle_multi_logon(f"{action_id}-multi-{idx}", logs)
            if multi == "handled":
                time.sleep(1.5)
                if self._sap_login_success_by_title():
                    logs.append(f"{user} 登录成功（多次登录选第2项 + 绿勾后进系统）")
                    return {"success": True, "user": user, "logs": logs}
                self._sap_abort_unrecognized(
                    action_id,
                    logs,
                    f"{user} 已点绿勾但仍未进入轻松访问",
                )

            # 无弹窗、也未进主页：仍停在登录窗 → 换下一账号；否则未知界面停
            still_login = False
            try:
                wins = (self.client.window_list() or {}).get("windows") or []
                still_login = any(str(w.get("title") or "").strip() == "SAP" for w in wins)
            except Exception:
                pass
            if still_login and not self._sap_multi_logon_window_rect():
                logs.append(f"{user} 仍在登录窗且无多次登录弹窗，换下一账号")
                continue

            self._sap_abort_unrecognized(
                action_id,
                logs,
                f"{user} Enter 后既未进轻松访问、也未识别到多次登录弹窗，停止（不乱点）",
            )

        raise RuntimeError("SAP 全部账号登录失败：" + " | ".join(logs))

    def _sap_open_zppr041(self, step: ActionStep, action_id: str) -> dict[str, Any]:
        folder = (step.text or "生产综合报表查询").strip()
        item = (step.name or "ZPPR041-物料库存综合查询").strip()
        logs: list[str] = []
        # 先滚左侧菜单找文件夹（UIA 优先）
        for attempt in range(12):
            hit_folder = self._uia_has_any([folder], timeout=1.0)
            if hit_folder or self._ocr_has_any([folder]):
                logs.append(f"第{attempt + 1}次找到文件夹「{folder}」，单击展开")
                try:
                    found = self.client.ui_find(name_contains=folder, timeout=2.0)
                    c = found.get("center")
                    if c:
                        self.client.click(int(c[0]), int(c[1]), action_id=f"{action_id}-folder-{attempt}")
                    else:
                        self._click_by_text(folder, f"{action_id}-folder-{attempt}")
                except Exception as exc:
                    logs.append(f"单击文件夹失败: {exc}")
                time.sleep(0.8)
                for needle in (item, "ZPPR041-物料库存", "ZPPR041"):
                    if self._uia_has_any([needle], timeout=1.0) or self._ocr_has_any([needle]):
                        logs.append(f"双击打开「{needle}」")
                        try:
                            found = self.client.ui_find(name_contains=needle, timeout=2.0)
                            c = found.get("center")
                            if c:
                                self.client.double_click(int(c[0]), int(c[1]), action_id=f"{action_id}-item")
                            else:
                                self._click_by_text(needle, f"{action_id}-item", double=True)
                        except Exception:
                            self._click_by_text(needle, f"{action_id}-item", double=True)
                        time.sleep(1.5)
                        return {"success": True, "path": "menu", "logs": logs}
                logs.append("已展开文件夹但未见 ZPPR041 子项，继续滚动")
            try:
                shot = self.last_screenshot or {}
                w = int(shot.get("width") or 1920)
                h = int(shot.get("height") or 1080)
                self.client.move(max(120, w // 6), h // 2, action_id=f"{action_id}-move-{attempt}")
            except Exception:
                pass
            self.client.scroll(-4, action_id=f"{action_id}-scroll-{attempt}")
            time.sleep(0.35)

        logs.append("菜单未找到，回退事务码 /nZPPR041")
        try:
            self.client.hotkey(["CONTROL", "/"], action_id=f"{action_id}-okcd")
        except Exception:
            pass
        time.sleep(0.2)
        self.client.type_text("/nZPPR041", action_id=f"{action_id}-tx")
        self.client.press("ENTER", action_id=f"{action_id}-tx-enter")
        time.sleep(2.0)
        if self._uia_has_any(["ZPPR041", "物料库存", "综合查询", "查询研发"], timeout=2.0):
            logs.append("事务码打开成功（UIA）")
            return {"success": True, "path": "tcode", "logs": logs}
        self.observe()
        if self._ocr_has_any(["ZPPR041", "物料库存", "综合查询", "查询研发"]):
            logs.append("事务码打开成功（OCR）")
            return {"success": True, "path": "tcode", "logs": logs}
        raise RuntimeError("无法打开 ZPPR041：" + " | ".join(logs))

    def _download_and_stage(self, step: ActionStep, action_id: str, *, open_file: bool) -> dict[str, Any]:
        download_dir = step.directory or settings.browser_download_dir
        pattern = step.pattern or "*"
        wait_s = min(float(settings.file_wait_timeout), 60.0)
        # 重试时若刚下过文件，直接暂存，禁止再次点击导出
        fresh = self._recover_recent_download(
            download_dir, pattern, min_size=50_000, max_age_sec=180
        )
        if fresh and getattr(self, "_export_clicked_once", False):
            downloaded = {
                "success": True,
                "path": fresh["path"],
                "filename": fresh["filename"],
                "method": "reuse_recent_download",
                "logs": [f"复用最近导出文件（避免重复点击）：{fresh['filename']}"],
            }
        else:
            try:
                downloaded = self.client.browser_download_click(
                    step.text or "Excel导出",
                    download_dir,
                    pattern,
                    wait_s,
                    action_id=f"{action_id}-download",
                )
                self._export_clicked_once = True
            except Exception as exc:
                self._export_clicked_once = True
                recovered = self._recover_recent_download(
                    download_dir, pattern, min_size=1024, max_age_sec=300
                )
                if not recovered:
                    raise
                downloaded = {
                    "success": True,
                    "path": recovered["path"],
                    "filename": recovered["filename"],
                    "method": "recover_after_timeout",
                    "logs": [f"download_click 超时后从目录回收：{recovered['filename']}", str(exc)],
                }
        path = downloaded.get("path")
        if not path:
            raise RuntimeError("download did not return file path")
        filename = downloaded.get("filename") or Path(path).name
        if "." not in filename:
            filename = f"{filename}.xls"
        prefix = self.task_id or "TASK"
        staged_name = f"{prefix}_{filename}"
        staged = self.client.copy_file(
            path,
            settings.staging_dir,
            staged_name,
            action_id=f"{action_id}-copy",
        )
        staged_path = staged.get("path")
        if not staged_path:
            raise RuntimeError("staging copy did not return file path")
        info = self.client.file_info(staged_path, action_id=f"{action_id}-info")
        merged_logs = list(downloaded.get("logs") or []) + list(staged.get("logs") or [])
        merged_logs.append(f"暂存文件校验通过：{info.get('size', 0)} 字节")
        result = {
            "success": True,
            "path": staged_path,
            "downloadPath": path,
            "filename": staged.get("filename") or staged_name,
            "size": info.get("size"),
            "filePath": staged_path,
            "stagedPath": staged_path,
            "logs": merged_logs,
        }
        if open_file:
            opened = self.client.open_file(staged_path, action_id=f"{action_id}-open")
            result["opened"] = opened.get("opened")
            result["logs"] = merged_logs + list(opened.get("logs") or [])
        return result

    def _recover_recent_download(
        self,
        directory: str,
        pattern: str,
        *,
        min_size: int = 1024,
        max_age_sec: float = 600,
    ) -> dict[str, Any] | None:
        roots: list[Path] = []
        for raw in (
            directory,
            settings.browser_download_dir,
            Path.home() / "Downloads",
        ):
            if not raw:
                continue
            p = Path(raw)
            if not p.is_dir():
                continue
            key = str(p.resolve()).lower()
            if any(str(x.resolve()).lower() == key for x in roots):
                continue
            roots.append(p)
        now = time.time()
        candidates: list[Path] = []
        for root in roots:
            try:
                it = root.iterdir()
            except OSError:
                continue
            for p in it:
                if not p.is_file():
                    continue
                name = p.name
                if name.endswith(".crdownload") or name.endswith(".tmp") or name.endswith(".partial"):
                    continue
                if pattern and pattern not in {"*", "*.*"}:
                    # 允许无扩展名 UUID / Store_*.xlsx
                    if (
                        not fnmatch.fnmatch(name.lower(), pattern.lower())
                        and "." in name
                        and not name.lower().startswith("store_")
                    ):
                        continue
                try:
                    st = p.stat()
                except OSError:
                    continue
                if st.st_size < min_size:
                    continue
                if now - st.st_mtime > max_age_sec:
                    continue
                candidates.append(p)
        if not candidates:
            return None
        newest = max(candidates, key=lambda p: (p.stat().st_mtime, p.stat().st_size))
        return {"path": str(newest.resolve()), "filename": newest.name}
    def _ensure_app(self, name: str, action_id: str) -> dict[str, Any]:
        # 不要激活用户自己的 Chrome（例如 localhost:8091 工作台），避免抢焦点/改窗口大小
        if (name or "").lower() in {"chrome", "msedge", "chromium"}:
            status = self.client.app_running(name)
            if status.get("running"):
                return {"success": True, "alreadyOpen": True, "skippedActivate": True, **status}
            started = self.client.start_app(name, action_id=action_id)
            time.sleep(1.0)
            return started
        status = self.client.app_running(name)
        if status.get("running"):
            windows = status.get("windows") or []
            title = windows[0]["title"] if windows else None
            process = windows[0]["process"] if windows else f"{name}.exe"
            activated = self.client.activate_window(title=title, process=process, action_id=action_id)
            return {"success": True, "alreadyOpen": True, **activated}
        started = self.client.start_app(name, action_id=action_id)
        time.sleep(1.0)
        return started

    def _pointer(self, action: str, step: ActionStep, action_id: str) -> dict[str, Any]:
        x, y = step.x, step.y
        if step.target:
            if (step.target.value or "").startswith(("#", ".", "[", "input", "textarea", "button")) or "," in (step.target.value or ""):
                step.target.type = "selector"
            if not self.last_screenshot:
                self.observe()
            try:
                located = self.locator.locate(
                    step.target,
                    self.last_ocr,
                    self.last_screenshot["image"] if self.last_screenshot else None,
                )
            except LookupError:
                self.observe()
                fallback_text = (step.target.value if step.target else None) or step.text or "登录"
                fallback = Target(type="text", value=fallback_text)
                located = self.locator.locate(
                    fallback,
                    self.last_ocr,
                    self.last_screenshot["image"] if self.last_screenshot else None,
                )
            center = located.get("center")
            if center:
                x, y = int(center[0]), int(center[1])
            if located.get("selector") or step.target.type == "selector":
                if action == "click":
                    selector = step.target.value or located.get("selector")
                    if selector:
                        for sel in [s.strip() for s in selector.split(",") if s.strip()]:
                            try:
                                return self.client.browser_click(sel, action_id=action_id)
                            except Exception:
                                continue
        if x is None or y is None:
            raise LookupError("click target has no coordinates")
        if action == "move":
            return self.client.move(x, y, action_id=action_id)
        if action == "double_click":
            return self.client.double_click(x, y, action_id=action_id)
        if action == "right_click":
            return self.client.click(x, y, button="right", action_id=action_id)
        return self.client.click(x, y, action_id=action_id)
