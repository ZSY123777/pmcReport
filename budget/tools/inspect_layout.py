import zipfile, re, sys
p = r"d:\new\pmcReport\budget\tools\export_check2.xlsx"
z = zipfile.ZipFile(p)
ss = z.read("xl/sharedStrings.xml").decode("utf-8")
strings = re.findall(r"<t[^>]*>([^<]*)</t>", ss)
xml = z.read("xl/worksheets/sheet7.xml").decode("utf-8")
m = re.search(r"<row r=\"3\"[^>]*>(.*?)</row>", xml, re.S)
headers = {}
for ref, body in re.findall(r"<c [^>]*r=\"([A-Z]+)3\"[^>]*>(.*?)</c>", m.group(1)):
    vm = re.search(r"<v>(\d+)</v>", body)
    tm = re.search(r"<t[^>]*>([^<]*)</t>", body)
    text = ""
    if tm: text = tm.group(1)
    elif vm:
        idx = int(vm.group(1))
        text = strings[idx] if 0 <= idx < len(strings) else "?"
    col0 = 0
    for ch in ref:
        if ch < 'A' or ch > 'Z': break
        col0 = col0*26 + (ord(ch)-ord('A')+1)
    col0 -= 1
    if text not in headers:
        headers[text] = col0
    if any(k in text for k in ["制程","Item","PC","厂区","线别","项目"]):
        print(ref, "col0=", col0, repr(text))

def nameOf(names, fb):
    for t,c in headers.items():
        for n in names:
            if n == t.strip() or n.lower()==t.strip().lower():
                return c
    return fb

item = nameOf(["Item"], 15)
pc = nameOf(["PC"], 4)
pf = nameOf(["产品组","产品族","ProductFamily"], pc+1)
pm = nameOf(["PM"], pf+1)
pn = nameOf(["项目名称","ProjectName"], pm+1)
code = nameOf(["项目代码","ProjectCode"], pn+1)
bq = nameOf(["批量","厂区","厂别","BatchQty"], code+1)
lt = nameOf(["线别","组织","LineType"], bq+1)
ps = nameOf(["制程","ProcessStage"], lt+1)
psub = nameOf(["制程细分","制程周期","ProcessSub"], ps+1)
print(f"item={item} pc={pc} pf={pf} pm={pm} pn={pn} code={code} batch={bq} line={lt} stage={ps} sub={psub}")
def colName(c1):
    s=""
    c=c1
    while c>0:
        c-=1
        s=chr(ord('A')+c%26)+s
        c//=26
    return s
print("formula col =", psub+1, "=", colName(psub+1))
z.close()
