# -*- coding: utf-8 -*-
"""
把 RD物料总需求 的「BOM清单&需求-DP」页导入 dbo.BN_BomMaintain。

用法：
    python import_rd_bom.py                     # 只预览，不写库
    python import_rd_bom.py --apply             # 写入（先清掉该提交人的旧行）
    python import_rd_bom.py --apply --user admin

说明：
  * 只取 BOM 固定列（项目组 ~ 材料阶段），月需求/周列等公式列不入库；
  * 表头在第 4 行（前 3 行是标题/辅助行），按列名识别，不依赖列顺序；
  * 机种不在「光学投产汇总」(BN_DemandMaintain) 里的行会被跳过并列出，
    与页面上的校验规则保持一致（BOM 不许出现光学投产没有的机种）；
  * 版本号按「年年年年月月W周」生成，与后端 currentVersionNo() 一致；
  * 写入前先删除该上传人的旧 BOM 行（默认 admin），即「把 120 行清掉」。
"""
import argparse
import datetime
import os
import sys

import openpyxl
import pyodbc

SRC = r'D:\h\RD物料总需求--2026(2).xlsx'
SHEET = 'BOM清单&需求-DP'

DB = dict(
    server='10.168.0.104,1433',
    database='ProjMTR',
    user='ProjmtrUser',
    password='ProjmtrUser2025',
)

# (库列名, 表头别名集合)
COLUMNS = [
    ('ProjectGroup',  {'项目组'}),
    ('MaterialType',  {'物料类型', '类型'}),
    ('ModelName',     {'机种'}),
    ('ProjectCode',   {'项目代码', '项目号'}),
    ('ProcessOrPcba', {'制程端/PCBA料号', '制程端', 'PCBA料号'}),
    ('PcbaEvbVer',    {'PCBA/EVB版本'}),
    ('TopPn',         {'Top PN', 'TopPN'}),
    ('ParentPn',      {'Parent PN', 'ParentPN'}),
    ('BomMaterialNo', {'BOM料号', '料号'}),
    ('VersionRev',    {'版本version', '版本'}),
    ('OwnerName',     {'Owner'}),
    ('PartType',      {'Part Type', 'PartType'}),
    ('Description',   {'描述 Description', '描述', 'Description'}),
    ('QtyBom',        {'Qty-BOM', 'QtyBOM'}),
    ('ScrapRate',     {'报废率'}),
    ('Supplier',      {'Suppier', 'Supplier', '供应商'}),
    ('Remark',        {'Remark', '备注'}),
    ('AltGroup',      {'替代组 AlternateGroup', '替代组', 'AlternateGroup'}),
    ('Priority',      {'优先级 Priority', '优先级', 'Priority'}),
    ('MaterialPhase', {'材料阶段 Material Phase', '材料阶段Material Phase', '材料阶段', 'Material Phase', 'MaterialPhase'}),
]

COL_WIDTH = {
    'ProjectGroup': 80, 'MaterialType': 80, 'ModelName': 300, 'ProjectCode': 80,
    'ProcessOrPcba': 120, 'PcbaEvbVer': 80, 'TopPn': 80, 'ParentPn': 80,
    'BomMaterialNo': 80, 'VersionRev': 40, 'OwnerName': 80, 'PartType': 120,
    'Description': 500, 'QtyBom': 40, 'ScrapRate': 500, 'Supplier': 500,
    'Remark': 500, 'AltGroup': 80, 'Priority': 40, 'MaterialPhase': 80,
}


def norm(v):
    if v is None:
        return ''
    if isinstance(v, datetime.datetime):
        return v.strftime('%Y/%m/%d')
    if isinstance(v, float) and v == int(v):
        return str(int(v))
    # Excel 里常见不间断空格 \xa0，统一成正空格，避免机种名对不上
    return str(v).replace('\xa0', ' ').replace('\u3000', ' ').strip()


def norm_header(v):
    s = norm(v).replace('\n', ' ').replace('\r', ' ')
    return ' '.join(s.split())


def canon(s):
    """机种比对用：全角半角、空格、大小写都不算差异。"""
    import unicodedata
    t = unicodedata.normalize('NFKC', s or '')
    return ''.join(t.split()).lower()


def weekly_version(d=None):
    d = d or datetime.date.today()
    y, w, _ = d.isocalendar()
    monday = d - datetime.timedelta(days=d.weekday())
    return '%d%02dW%02d' % (y, monday.month, w)


def find_header(ws):
    """在前 25 行里找命中最多的一行当表头。"""
    best_row, best_score, best_map = None, -1, {}
    for r_idx, row in enumerate(ws.iter_rows(min_row=1, max_row=25, values_only=True), 1):
        labels = {norm_header(v) for v in row if v is not None}
        mapping = {}
        for db_col, aliases in COLUMNS:
            for c_idx, v in enumerate(row):
                if norm_header(v) in aliases:
                    mapping.setdefault(db_col, c_idx)
                    break
        score = len(mapping)
        if 'BomMaterialNo' in mapping:
            score += 3
        if score > best_score:
            best_row, best_score, best_map = r_idx, score, mapping
    return best_row, best_map


def load_sheet(path, sheet_name):
    wb = openpyxl.load_workbook(path, read_only=True, data_only=True)
    if sheet_name not in wb.sheetnames:
        raise SystemExit('工作表不存在：%s（有：%s）' % (sheet_name, '、'.join(wb.sheetnames)))
    ws = wb[sheet_name]
    header_row, mapping = find_header(ws)
    if header_row is None or 'BomMaterialNo' not in mapping:
        raise SystemExit('没找到 BOM 表头（需要含「BOM料号」）')
    print('[header] 第 %d 行，识别 %d 个固定列' % (header_row, len(mapping)))
    missing = [c for c, _ in COLUMNS if c not in mapping]
    if missing:
        print('[warn] 未识别列（按空值写入）：%s' % '、'.join(missing))

    rows, skipped_blank = [], 0
    for r_idx, row in enumerate(ws.iter_rows(min_row=header_row + 1, values_only=True), header_row + 1):
        rec = {}
        for db_col, _ in COLUMNS:
            c_idx = mapping.get(db_col)
            rec[db_col] = norm(row[c_idx]) if c_idx is not None and c_idx < len(row) else ''
        if not rec.get('BomMaterialNo') and not rec.get('ModelName'):
            skipped_blank += 1
            continue
        rows.append(rec)
    wb.close()
    print('[sheet] %s：数据 %d 行（跳过空行 %d）' % (sheet_name, len(rows), skipped_blank))
    return rows


def connect():
    cn = ('DRIVER={ODBC Driver 18 for SQL Server};SERVER=%s;DATABASE=%s;UID=%s;PWD=%s;'
          'TrustServerCertificate=yes;Encrypt=no;' % (DB['server'], DB['database'], DB['user'], DB['password']))
    return pyodbc.connect(cn, timeout=30, autocommit=False)


def demand_models(cur):
    cur.execute('SELECT DISTINCT LTRIM(RTRIM(ModelName)) FROM dbo.BN_DemandMaintain WHERE ModelName IS NOT NULL')
    return {r[0] for r in cur.fetchall() if r[0]}


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--file', default=SRC)
    ap.add_argument('--sheet', default=SHEET)
    ap.add_argument('--user', default='admin', help='写入的 UploadUser（默认 admin）')
    ap.add_argument('--apply', action='store_true', help='真正写库；不加则只预览')
    ap.add_argument('--keep-old', action='store_true', help='保留该提交人的旧行（默认先清掉）')
    args = ap.parse_args()

    if not os.path.isfile(args.file):
        raise SystemExit('文件不存在：%s' % args.file)

    version_no = weekly_version()
    print('[version] %s' % version_no)

    rows = load_sheet(args.file, args.sheet)
    if not rows:
        raise SystemExit('没有可导入的数据行')

    cn = connect()
    cur = cn.cursor()
    allowed = demand_models(cur)
    print('[demand] 光学投产汇总机种数 = %d' % len(allowed))

    import collections
    models = collections.Counter(r['ModelName'] for r in rows if r['ModelName'])
    # 归一化后再判存在：Excel 里 \xa0 / 多余空格 / 全角半角不算差异
    allowed_key = {canon(m): m for m in allowed}
    remap = {}
    for m in models:
        if m in allowed:
            continue
        canon_name = allowed_key.get(canon(m))
        if canon_name:
            remap[m] = canon_name
    if remap:
        print('[fix] %d 个机种仅空格/全角差异，已按光学投产的名字归一：' % len(remap))
        for old, new in remap.items():
            print('        %r -> %r' % (old, new))
        for r in rows:
            if r['ModelName'] in remap:
                r['ModelName'] = remap[r['ModelName']]
        models = collections.Counter(r['ModelName'] for r in rows if r['ModelName'])

    foreign = sorted({m for m in models if m and m not in allowed})
    if foreign:
        print('[skip] 光学投产里没有的机种 %d 个，对应行不入库：' % len(foreign))
        for m in foreign[:20]:
            print('        %s（%d 行）' % (m, models[m]))
        if len(foreign) > 20:
            print('        …还有 %d 个' % (len(foreign) - 20))
    keep = [r for r in rows if not r['ModelName'] or r['ModelName'] in allowed]
    print('[filter] 可入库 %d 行，涉及机种 %d 个' % (len(keep), len({r['ModelName'] for r in keep})))

    cur.execute('SELECT COUNT(*) FROM dbo.BN_BomMaintain WHERE UploadUser=?', args.user)
    old = cur.fetchone()[0]
    print('[db] %s 现有 BOM 行数 = %d' % (args.user, old))

    if not args.apply:
        print('\n预览模式，未写库。确认后加 --apply 执行。')
        cn.rollback()
        return

    if not args.keep_old:
        cur.execute('DELETE FROM dbo.BN_BomMaintain WHERE UploadUser=?', args.user)
        print('[db] 已删除旧行 %d 条' % cur.rowcount)

    now = datetime.datetime.now()
    sql = ('INSERT INTO dbo.BN_BomMaintain (VersionNo, %s, RowNo, UploadUser, UploadTime) '
           'VALUES (?, %s, ?, ?, ?)' % (
               ', '.join(c for c, _ in COLUMNS),
               ', '.join('?' * len(COLUMNS))))
    row_no_by_model = collections.defaultdict(int)
    payload = []
    for rec in keep:
        model = rec['ModelName']
        row_no_by_model[model] += 1
        payload.append([version_no] + [rec[c][:COL_WIDTH[c]] if rec[c] else None for c, _ in COLUMNS]
                       + [row_no_by_model[model], args.user, now])
    cur.fast_executemany = True
    cur.executemany(sql, payload)
    cn.commit()
    print('[done] 已写入 %d 行，版本 %s' % (len(payload), version_no))

    cur.execute('SELECT COUNT(*), COUNT(DISTINCT ModelName) FROM dbo.BN_BomMaintain WHERE UploadUser=?', args.user)
    n, m = cur.fetchone()
    print('[verify] %s：%d 行，%d 个机种' % (args.user, n, m))
    cn.close()


if __name__ == '__main__':
    sys.exit(main())
