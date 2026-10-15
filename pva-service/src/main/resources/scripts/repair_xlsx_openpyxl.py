"""Rewrite xlsx so Apache POI can open zips Excel saved with odd central directories."""
import sys

try:
    import openpyxl
except ImportError:
    print("pip install openpyxl", file=sys.stderr)
    sys.exit(3)

if len(sys.argv) < 3:
    print("usage: repair_xlsx_openpyxl.py <src> <dst>", file=sys.stderr)
    sys.exit(2)

src, dst = sys.argv[1], sys.argv[2]
wb = openpyxl.load_workbook(src, read_only=False, data_only=False)
wb.save(dst)
wb.close()
