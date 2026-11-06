# -*- coding: utf-8 -*-
"""List bitable fields and write one diagnostic row (reads env like restart script)."""
import json
import os
import re
import sys
import time
import urllib.request

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
SECRETS = os.path.join(SCRIPT_DIR, "local-app-secrets.env")


def load_env(path):
    if not os.path.isfile(path):
        return
    with open(path, "r", encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            m = re.match(r"([A-Za-z_][A-Za-z0-9_]*)=(.*)$", line)
            if m:
                k, v = m.group(1), m.group(2)
                if k not in os.environ or not os.environ[k].strip():
                    os.environ[k] = v


def post(url, body, token=None):
    data = json.dumps(body).encode("utf-8")
    req = urllib.request.Request(url, data=data, method="POST")
    req.add_header("Content-Type", "application/json; charset=utf-8")
    if token:
        req.add_header("Authorization", "Bearer " + token)
    with urllib.request.urlopen(req, timeout=30) as resp:
        return json.loads(resp.read().decode("utf-8"))


def get(url, token):
    req = urllib.request.Request(url, method="GET")
    req.add_header("Authorization", "Bearer " + token)
    with urllib.request.urlopen(req, timeout=30) as resp:
        return json.loads(resp.read().decode("utf-8"))


def main():
    load_env(SECRETS)
    app_id = os.environ.get("FEISHU_PROJECT_CHANGE_BITABLE_APP_ID") or os.environ.get("FEISHU_DM_APP_ID")
    secret = os.environ.get("FEISHU_PROJECT_CHANGE_BITABLE_APP_SECRET") or os.environ.get("FEISHU_DM_APP_SECRET")
    base = os.environ.get("FEISHU_PROJECT_CHANGE_BITABLE_APP_TOKEN", "LmIRbcZFWaSpfAsFBhUcVRiknXe")
    table_id = os.environ.get("FEISHU_PROJECT_CHANGE_BITABLE_TABLE_ID", "")
    if not app_id or not secret or not table_id:
        print("FAIL: missing app_id/secret/table_id in local-app-secrets.env", file=sys.stderr)
        sys.exit(1)

    tok = post(
        "https://open.feishu.cn/open-apis/auth/v3/tenant_access_token/internal",
        {"app_id": app_id, "app_secret": secret},
    )
    if tok.get("code") != 0:
        print("FAIL token:", tok, file=sys.stderr)
        sys.exit(1)
    token = tok["tenant_access_token"]

    fields_url = (
        f"https://open.feishu.cn/open-apis/bitable/v1/apps/{base}/tables/{table_id}/fields?page_size=100"
    )
    fr = get(fields_url, token)
    print("list fields code=", fr.get("code"))
    for item in fr.get("data", {}).get("items", []):
        print(" ", item.get("field_name"), "type=", item.get("type"))

    ms = int(time.time() * 1000)
    body = {
        "records": [
            {
                "fields": {
                    "变更人": "pva-diag-test",
                    "物料号": "DIAG-001",
                    "变更后项目": "TEST-DIAG",
                    "MC": "diag",
                    "PC": "diag",
                    "变更时间": ms,
                }
            }
        ]
    }
    create_url = (
        f"https://open.feishu.cn/open-apis/bitable/v1/apps/{base}/tables/{table_id}/records/batch_create"
    )
    cr = post(create_url, body, token)
    print("batch_create:", json.dumps(cr, ensure_ascii=False))
    sys.exit(0 if cr.get("code") == 0 else 1)


if __name__ == "__main__":
    main()
