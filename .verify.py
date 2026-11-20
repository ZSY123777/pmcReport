import json, os, re, urllib.request
from collections import OrderedDict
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

def txt(v, fallback="未分组"):
    if v is None: return fallback
    if isinstance(v,str): return v.strip() or fallback
    if isinstance(v,list):
        parts=[txt(x,"") for x in v]; parts=[p for p in parts if p]
        return "、".join(parts) or fallback
    if isinstance(v,dict): return v.get("text") or v.get("name") or fallback
    return str(v)

tree=OrderedDict()
for it in items:
    f=it.get("fields") or {}
    dept=txt(f.get("部门"))
    grp=txt(f.get("文本 3"))
    role=txt(f.get("小组"))
    user=f.get("角色")
    name=None; avatar=None
    if isinstance(user,list) and user:
        name=user[0].get("name"); avatar="YES" if user[0].get("avatar_url") else None
    if not name: name=txt(f.get("姓名"),"")
    if not name: continue
    tree.setdefault(dept,OrderedDict()).setdefault(grp,OrderedDict()).setdefault(role,[]).append((name,bool(avatar)))
total=0
for d,gs in tree.items():
    dc=sum(len(p) for g in gs.values() for p in g.values()); total+=dc
    print(f"\n{d}  ({dc}人)")
    for g,rs in gs.items():
        gc=sum(len(p) for p in rs.values())
        print(f"   {g}  [{gc}]")
        for r,ps in rs.items():
            av=sum(1 for _,a in ps if a)
            print(f"      {r}-{len(ps)}人  (头像{av})  " + ", ".join(n for n,_ in ps))
print("\nTOTAL =", total)
