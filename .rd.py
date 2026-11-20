import json, os, re, urllib.request, urllib.error
SCRIPT_DIR = r"d:\new\pmcReport\部署脚本\scripts"
def load_env(path):
    with open(path,"r",encoding="utf-8") as f:
        for line in f:
            line=line.strip()
            if not line or line.startswith("#"): continue
            m=re.match(r"([A-Za-z_][A-Za-z0-9_]*)=(.*)$", line)
            if m: os.environ.setdefault(m.group(1), m.group(2))
load_env(os.path.join(SCRIPT_DIR,"local-app-secrets.env"))
def post(url, body, token=None):
    req=urllib.request.Request(url, data=json.dumps(body).encode(), method="POST")
    req.add_header("Content-Type","application/json")
    if token: req.add_header("Authorization","Bearer "+token)
    try:
        with urllib.request.urlopen(req, timeout=30) as r: return json.loads(r.read())
    except urllib.error.HTTPError as e: return {"http_error":e.code,"body":e.read().decode()[:600]}
def get(url, token):
    req=urllib.request.Request(url, method="GET"); req.add_header("Authorization","Bearer "+token)
    try:
        with urllib.request.urlopen(req, timeout=30) as r: return json.loads(r.read())
    except urllib.error.HTTPError as e: return {"http_error":e.code,"body":e.read().decode()[:600]}

app=os.environ["FEISHU_DM_APP_ID"]; sec=os.environ["FEISHU_DM_APP_SECRET"]
t=post("https://open.feishu.cn/open-apis/auth/v3/tenant_access_token/internal",{"app_id":app,"app_secret":sec})["tenant_access_token"]
BASE="Ot0ybq57pasOOBsQagscCZXtnFy"; TBL="tblnQFP6tVovIz2w"

r=get(f"https://open.feishu.cn/open-apis/bitable/v1/apps/{BASE}/tables/{TBL}/fields?page_size=100", t)
print("fields code=", r.get("code"), r.get("msg"), r.get("http_error",""), (r.get("body") or "")[:300])
for it in ((r.get("data") or {}).get("items") or []):
    print("   ", it.get("field_name"), "type=", it.get("type"), "ui=", it.get("ui_type"))
