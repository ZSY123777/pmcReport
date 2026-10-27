# -*- coding: utf-8 -*-
import json
from pathlib import Path
from urllib.request import Request, urlopen
from urllib.error import HTTPError

src = next(
    p for p in Path(r"C:\Users\eva.zhan\Downloads").glob("*10.22*.xlsx")
    if "填0" in p.name and not p.name.startswith("~$") and "损坏" not in p.name
)
print("upload", src.name, src.stat().st_size)
boundary = "----PpUploadBoundary7f3a"
body = (
    f"--{boundary}\r\n"
    f'Content-Disposition: form-data; name="file"; filename="{src.name}"\r\n'
    "Content-Type: application/vnd.openxmlformats-officedocument.spreadsheetml.sheet\r\n\r\n"
).encode("utf-8") + src.read_bytes() + f"\r\n--{boundary}--\r\n".encode("ascii")
req = Request(
    "http://127.0.0.1:8082/pva-api/prod-demand-plan/import?mc=admin",
    data=body,
    method="POST",
    headers={"Content-Type": f"multipart/form-data; boundary={boundary}"},
)
try:
    with urlopen(req, timeout=600) as resp:
        raw = resp.read().decode("utf-8", "ignore")
        print("status", resp.status)
        print(raw[:4000])
except HTTPError as e:
    print("status", e.code)
    print(e.read().decode("utf-8", "ignore")[:4000])
