import json
import time

import requests

H = {"Content-Type": "application/json"}
B = "http://127.0.0.1:18080"

requests.post(f"{B}/browser/start", headers=H, json={})
requests.post(f"{B}/browser/goto", headers=H, json={"url": "https://www.baidu.com"})
time.sleep(2)
cur = requests.get(f"{B}/browser/current", headers=H).json()
print("current", json.dumps(cur, ensure_ascii=False))
snap = requests.get(f"{B}/browser/snapshot", headers=H).json()
print("count", len(snap.get("elements", [])))
for el in snap.get("elements", [])[:20]:
    print(el)
for sel in ["#kw", 'input[name="wd"]', "#chat-textarea", "textarea", 'input[type="text"]', "#su"]:
    r = requests.post(f"{B}/browser/locator", headers=H, json={"selector": sel})
    print(sel, r.status_code, r.text[:300])
