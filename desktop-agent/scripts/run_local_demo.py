import json
import sys
import time
from pathlib import Path

import requests

BASE = "http://127.0.0.1:18081"
headers = {"Content-Type": "application/json; charset=utf-8"}
instruction = "打开Chrome，进入百度，搜索“中际旭创”"
task_id = "LOCAL-DEMO-002"

resp = requests.post(f"{BASE}/tasks", headers=headers, json={"taskId": task_id, "instruction": instruction}, timeout=30)
resp.raise_for_status()
print("create:", resp.json())

for i in range(120):
    task = requests.get(f"{BASE}/tasks/{task_id}", headers=headers, timeout=30).json()
    status = task.get("status")
    print(f"poll {i}: {status}")
    if status in {"SUCCESS", "FAILED", "HUMAN_REQUIRED", "CANCELLED"}:
        print(json.dumps(task, ensure_ascii=False, indent=2))
        sys.exit(0 if status == "SUCCESS" else 1)
    time.sleep(2)

print("timeout")
sys.exit(1)
