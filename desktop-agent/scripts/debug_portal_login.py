import json
import time

import requests

H = {"Content-Type": "application/json"}
B = "http://127.0.0.1:18080"
URL = "https://portal.innolight.com:50001/"

requests.post(f"{B}/browser/start", headers=H, json={})
requests.post(f"{B}/browser/goto", headers=H, json={"url": URL})
time.sleep(2)
state = requests.get(f"{B}/browser/state", headers=H).json()
print("before", json.dumps(state, ensure_ascii=False))
login = requests.post(
    f"{B}/browser/login_if_needed",
    headers=H,
    json={"username": "jinrong.lai", "password_credential_id": "IPORTAL_PASSWORD"},
)
print("login", login.status_code, json.dumps(login.json(), ensure_ascii=False))
time.sleep(2)
after = requests.get(f"{B}/browser/state", headers=H).json()
print("after", json.dumps(after, ensure_ascii=False))
snap = requests.get(f"{B}/browser/snapshot", headers=H).json()
hits = [el for el in snap.get("elements") or [] if "icord" in str(el.get("text", "")).lower()]
print("icord hits", len(hits))
for el in hits[:5]:
    print(el)
if hits:
    click = requests.post(f"{B}/browser/click_text", headers=H, json={"text": "iCord"})
    print("click", click.status_code, click.text[:300])
