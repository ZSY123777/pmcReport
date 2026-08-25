import json
import time

import requests

H = {"Content-Type": "application/json"}
B = "http://127.0.0.1:18080"
URL = "https://portal.innolight.com:50001/"

requests.post(f"{B}/browser/start", headers=H, json={})
r = requests.post(f"{B}/browser/goto", headers=H, json={"url": URL})
print("goto", json.dumps(r.json(), ensure_ascii=False)[:500])
time.sleep(2)
cur = requests.get(f"{B}/browser/current", headers=H).json()
print("current", json.dumps(cur, ensure_ascii=False))
snap = requests.get(f"{B}/browser/snapshot", headers=H).json()
print("title", snap.get("title"))
print("url", snap.get("url"))
print("count", len(snap.get("elements") or []))
for el in snap.get("elements") or []:
    print(el)
for sel in [
    "input[type='text']",
    "input[type='password']",
    "input[name='username']",
    "input[name='user']",
    "input[name='j_username']",
    "#username",
    "#password",
    "button",
    "input[type='submit']",
    "text=登录",
    "text=iCord",
]:
    r = requests.post(f"{B}/browser/locator", headers=H, json={"selector": sel})
    print(sel, r.status_code, r.text[:250])
