import json, os, re, urllib.request, urllib.error
from collections import Counter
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
r=get(f"https://open.feishu.cn/open-apis/bitable/v1/apps/{BASE}/tables/{TBL}/records?page_size=500", t)
items=(r.get("data") or {}).get("items") or []
print("count=",len(items))
c_name=Counter(); c_dept=Counter(); c_txt=Counter(); c_grp=Counter(); c_role=Counter()
no_user=0
for it in items:
    f=it.get("fields") or {}
    c_name[str(f.get("姓名"))]+=1
    c_dept[str(f.get("部门"))]+=1
    c_txt[str(f.get("文本 3"))]+=1
    c_grp[str(f.get("小组"))]+=1
    role=f.get("角色")
    nm = role[0].get("name") if isinstance(role,list) and role else None
    if nm is None: no_user+=1
    c_role[str(nm)]+=1
print("\n姓名:", dict(c_name))
print("\n部门:", dict(c_dept))
print("\n文本 3:", dict(c_txt))
print("\n小组:", dict(c_grp))
print("\n角色(User) 空行数:", no_user)
print("角色(User) 去重:", len([k for k in c_role if k!='None']))
