# -*- coding: utf-8 -*-
"""打印 BudgetDB.menu_config 里 MRP 一级分组的当前结构（只读）。"""
import json
import os
import pyodbc

user = os.environ.get("POI_DB_USER", "SA")
pwd = os.environ.get("POI_DB_PASSWORD", "Pmcpassword@1")
conn_str = (
    "DRIVER={ODBC Driver 17 for SQL Server};SERVER=10.162.122.141,1433;"
    "DATABASE=BudgetDB;UID=%s;PWD=%s;Encrypt=no;TrustServerCertificate=yes"
) % (user, pwd)

conn = pyodbc.connect(conn_str)
cur = conn.cursor()
cur.execute("SELECT config_json FROM menu_config WHERE config_key = 'main'")
row = cur.fetchone()
data = json.loads(row[0])
for g in data.get("groups") or []:
    if g.get("title") == "MRP" or g.get("id") == "custom_1793342934014":
        print("GROUP:", g.get("id"), g.get("title"))
        for s in g.get("sections") or []:
            print("  [%s] %s" % (s.get("id"), s.get("title")))
            for it in s.get("items") or []:
                print("      - %-32s %s  (path=%s)" % (it.get("id"), it.get("desc"), it.get("path")))
print()
print("=== all group titles ===")
for g in data.get("groups") or []:
    print(" -", g.get("title"), "| sections:", [s.get("title") for s in (g.get("sections") or [])])
