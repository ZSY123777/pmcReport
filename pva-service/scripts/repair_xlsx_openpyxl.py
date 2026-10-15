"""Rewrite xlsx so Apache POI can open zips Excel saved with odd central directories."""
import sys
import openpyxl

if len(sys.argv) < 3:
    sys.exit(2)
src, dst = sys.argv[1], sys.argv[2]
wb = openpyxl.load_workbook(src, read_only=False, data_only=False)
wb.save(dst)
wb.close()
