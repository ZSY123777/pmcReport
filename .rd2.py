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
def post(url, body):
    req=urllib.request.Request(url, data=json.dumps(body).encode(), method="POST")
    req.add_header("Content-Type","application/json")
    with urllib.request.urlopen(req, timeout=30) as r: return json.loads(r.read())
def get(url, token):
    req=urllib.request.Request(url, method="GET"); req.add_header("Authorization","Bearer "+token)
    try:
        with urllib.request.urlopen(req, timeout=30) as r: return json.loads(r.read())
    except urllib.error.HTTPError as e: return {"http_error":e.code,"body":e.read().decode()[:400]}
t=post("https://open.feishu.cn/open-apis/auth/v3/tenant_access_token/internal",
       {"app_id":os.environ["FEISHU_DM_APP_ID"],"app_secret":os.environ["FEISHU_DM_APP_SECRET"]})["tenant_access_token"]
BASE="Ot0ybq57pasOOBsQagscCZXtnFy"; TBL="tblnQFP6tVovIz2w"
r=get(f"https://open.feishu.cn/open-apis/bitable/v1/apps/{BASE}/tables/{TBL}/records?page_size=500", t)
print("records code=", r.get("code"), r.get("msg"))
items=(r.get("data") or {}).get("items") or []
print("count=", len(items))
for it in items[:6]:
    print("----", it.get("record_id"))
    print(json.dumps(it.get("fields"), ensure_ascii=False)[:600])
