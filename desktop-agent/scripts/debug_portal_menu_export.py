import json
import time

import requests

H = {"Content-Type": "application/json"}
B = "http://127.0.0.1:18080"
URL = "https://portal.innolight.com:50001/"

requests.post(f"{B}/browser/start", headers=H, json={})
requests.post(f"{B}/browser/goto", headers=H, json={"url": URL, "force": True})
time.sleep(2)
requests.post(f"{B}/browser/login_if_needed", headers=H, json={"username": "jinrong.lai", "password_credential_id": "IPORTAL_PASSWORD"})
time.sleep(2)
click = requests.post(f"{B}/browser/click_text", headers=H, json={"text": "iCoRD"})
print("click", click.status_code, click.text[:400])
time.sleep(6)
cur = requests.get(f"{B}/browser/current", headers=H).json()
print("current", json.dumps(cur, ensure_ascii=False))
snap = requests.get(f"{B}/browser/snapshot", headers=H).json()
texts = [str(el.get("text") or "") for el in snap.get("elements") or []]
for key in ("生产", "工单", "苏州", "Excel", "导出"):
    hits = [t for t in texts if key in t]
    print(key, len(hits), hits[:5])
menu = requests.post(f"{B}/browser/navigate_menu", headers=H, json={"parent": "生产", "child": "工单信息(苏州)"})
print("menu", menu.status_code, menu.text[:800])
time.sleep(4)
snap2 = requests.get(f"{B}/browser/snapshot", headers=H).json()
texts2 = [str(el.get("text") or "") for el in snap2.get("elements") or []]
for key in ("工单信息", "苏州", "Excel导出", "Excel"):
    hits = [t for t in texts2 if key in t]
    print("after", key, hits[:8])
dl = requests.post(f"{B}/browser/download_click", headers=H, json={"text": "Excel导出", "pattern": "*.xlsx", "timeout": 90})
print("download", dl.status_code, dl.text[:800])
