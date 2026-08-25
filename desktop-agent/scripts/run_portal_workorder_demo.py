import json
import sys
import time
import uuid
from pathlib import Path

import requests

ROOT = Path(__file__).resolve().parents[1]
BASE = "http://127.0.0.1:18081"
headers = {"Content-Type": "application/json; charset=utf-8"}
instruction = (
    "打开 https://portal.innolight.com:50001/ ，登录后进入 iCoRD，"
    "左侧菜单进入生产-工单信息（苏州），点击 Excel导出 并复制到暂存目录"
)
task_id = f"PORTAL-WORKORDER-{uuid.uuid4().hex[:8].upper()}"

resp = requests.post(f"{BASE}/tasks", headers=headers, json={"taskId": task_id, "instruction": instruction}, timeout=30)
resp.raise_for_status()
print("create:", resp.json())

last_progress = ""
for i in range(180):
    task = requests.get(f"{BASE}/tasks/{task_id}", headers=headers, timeout=30).json()
    status = task.get("status")
    progress = task.get("progress") or {}
    current = progress.get("current") or 0
    total = progress.get("total") or 0
    desc = progress.get("currentDescription") or ""
    progress_line = f"[{current}/{total}] {desc}".strip()
    if progress_line and progress_line != last_progress:
        print(f"poll {i}: {status} | {progress_line}")
        last_progress = progress_line
    else:
        print(f"poll {i}: {status}")
    if status in {"SUCCESS", "FAILED", "HUMAN_REQUIRED", "CANCELLED"}:
        print(json.dumps(task, ensure_ascii=False, indent=2))
        log_path = ROOT / "ubuntu-agent" / "data" / "tasks" / task_id / "step.log"
        staged = task.get("stagedPath") or task.get("filePath")
        print(f"\n业务日志: {log_path}")
        if staged:
            print(f"暂存文件: {staged}")
        sys.exit(0 if status == "SUCCESS" else 1)
    time.sleep(2)

print("timeout")
sys.exit(1)
