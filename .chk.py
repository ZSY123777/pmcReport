import json, os, re, urllib.request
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
    with urllib.request.urlopen(req, timeout=30) as r: return json.loads(r.read())
t=post("https://open.feishu.cn/open-apis/auth/v3/tenant_access_token/internal",
       {"app_id":os.environ["FEISHU_DM_APP_ID"],"app_secret":os.environ["FEISHU_DM_APP_SECRET"]})["tenant_access_token"]
BASE="Ot0ybq57pasOOBsQagscCZXtnFy"; TBL="tblnQFP6tVovIz2w"
items=get(f"https://open.feishu.cn/open-apis/bitable/v1/apps/{BASE}/tables/{TBL}/records?page_size=500", t)["data"]["items"]
def u(f):
    x=f.get("角色"); return x[0].get("name") if isinstance(x,list) and x else None
print("== 战思宇 出现的位置 ==")
for i,it in enumerate(items):
    f=it.get("fields") or {}
    if u(f) and "战思宇" in u(f):
        print(f"  行{i+1}: 部门={f.get('部门')} 小组={f.get('文本 3')} 角色列={f.get('小组')} 姓名={f.get('姓名')} 排序={f.get('排序')}")
print("\n== 硅光 MC 全部 9 行 ==")
for i,it in enumerate(items):
    f=it.get("fields") or {}
    if f.get("部门")=="PMC" and f.get("文本 3")=="硅光" and f.get("小组")=="MC":
        print(f"  行{i+1}: 姓名={f.get('姓名')} 角色={u(f)} 排序={f.get('排序')}")
print("\n== 硅光 PC 全部 10 行 ==")
for i,it in enumerate(items):
    f=it.get("fields") or {}
    if f.get("部门")=="PMC" and f.get("文本 3")=="硅光" and f.get("小组")=="PC":
        print(f"  行{i+1}: 姓名={f.get('姓名')} 角色={u(f)} 排序={f.get('排序')}")
