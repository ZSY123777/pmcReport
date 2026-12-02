# -*- coding: utf-8 -*-
import os
import pyodbc

user = os.environ["POI_DB_USER"]
pwd = os.environ["POI_DB_PASSWORD"]
cn = pyodbc.connect(
    "DRIVER={ODBC Driver 17 for SQL Server};SERVER=10.162.122.141,1433;"
    "DATABASE=BudgetDB;UID=%s;PWD=%s;TrustServerCertificate=yes" % (user, pwd)
)
cur = cn.cursor()
cur.execute("SELECT file_data FROM excel_file_data WHERE file_id=5842")
row = cur.fetchone()
data = bytes(row[0])
path = r"d:\report\tmp-final-xlsx\源_5842.xlsx"
with open(path, "wb") as f:
    f.write(data)
print("bytes", len(data), "head", data[:4], "->", path)
