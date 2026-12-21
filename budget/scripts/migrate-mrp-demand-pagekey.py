# -*- coding: utf-8 -*-
"""portal_role_page：pvaMrpDemandQuery -> pvaMrpDemandGrid；并为已有其它 MRP 权限的角色补上 Grid。"""
import os
import pyodbc

NEW = "pvaMrpDemandGrid"
OLD = "pvaMrpDemandQuery"
PEER = (
    "pvaMrpPlanInput",
    "pvaMrpRun",
    "pvaMrpDemand",
    "pvaMrpResult",
)

user = os.environ.get("POI_DB_USER", "SA")
pwd = os.environ.get("POI_DB_PASSWORD", "Pmcpassword@1")
cs = (
    "DRIVER={ODBC Driver 17 for SQL Server};SERVER=10.162.122.141,1433;"
    "DATABASE=BudgetDB;UID=%s;PWD=%s;Encrypt=no;TrustServerCertificate=yes"
) % (user, pwd)
conn = pyodbc.connect(cs)
cur = conn.cursor()

cur.execute(
    "SELECT role_id FROM portal_role_page WHERE page_key = ?", OLD
)
old_roles = {r[0] for r in cur.fetchall()}
for rid in old_roles:
    cur.execute(
        "IF NOT EXISTS (SELECT 1 FROM portal_role_page WHERE role_id=? AND page_key=?) "
        "INSERT INTO portal_role_page (role_id, page_key, can_view) VALUES (?, ?, 1)",
        rid,
        NEW,
        rid,
        NEW,
    )
cur.execute("DELETE FROM portal_role_page WHERE page_key = ?", OLD)

placeholders = ",".join("?" * len(PEER))
cur.execute(
    f"SELECT DISTINCT role_id FROM portal_role_page WHERE page_key IN ({placeholders})",
    *PEER,
)
peer_roles = {r[0] for r in cur.fetchall()}
for rid in peer_roles:
    cur.execute(
        "IF NOT EXISTS (SELECT 1 FROM portal_role_page WHERE role_id=? AND page_key=?) "
        "INSERT INTO portal_role_page (role_id, page_key, can_view) VALUES (?, ?, 1)",
        rid,
        NEW,
        rid,
        NEW,
    )

conn.commit()
cur.execute("SELECT COUNT(*) FROM portal_role_page WHERE page_key=?", NEW)
print("pvaMrpDemandGrid role rows:", cur.fetchone()[0])