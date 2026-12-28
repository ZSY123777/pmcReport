#!/usr/bin/env python3
"""本机解密助手：只监听 127.0.0.1。

浏览器点「立即抓取」时访问此服务。Python 读 NAS 时 Windows DLP 会解密，
再由网页把明文 xlsx 上传到 Linux（与手工选文件上传同一条导入接口）。
Linux 自己读 /mnt/pmc_rd 得不到明文。
"""
from __future__ import annotations

import json
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import quote

HOST = __import__("os").environ.get("PVA_BOM_HELPER_BIND", "127.0.0.1")
PORT = int(__import__("os").environ.get("PVA_BOM_HELPER_PORT", "18765"))
TOKEN = __import__("os").environ.get("PVA_BOM_HELPER_TOKEN", "").strip()
NAS_DIR = Path(r"\\sznas01\MFGOA\PMC\PMC（物控组&RD物料组)")


def latest_file(pattern: str, exclude_substr: str = "") -> Path:
    if not NAS_DIR.is_dir():
        raise FileNotFoundError(f"NAS 不可访问: {NAS_DIR}")
    files = [
        p for p in NAS_DIR.glob(pattern)
        if p.is_file() and (not exclude_substr or exclude_substr not in p.name)
    ]
    if not files:
        raise FileNotFoundError(f"未找到 {pattern}")
    return max(files, key=lambda p: p.stat().st_mtime)


def latest_bom() -> Path:
    return latest_file("RD需求汇总*.xlsx", "DP")


def latest_material_master() -> Path:
    return latest_file("物料主数据*.xlsx")


class Handler(BaseHTTPRequestHandler):
    def log_message(self, fmt: str, *args) -> None:
        print("[bom-helper]", fmt % args)

    def _cors(self) -> None:
        self.send_header("Access-Control-Allow-Origin", "*")
        self.send_header("Access-Control-Allow-Private-Network", "true")
        self.send_header("Access-Control-Allow-Methods", "GET, OPTIONS")
        self.send_header("Access-Control-Allow-Headers", "*")

    def do_OPTIONS(self) -> None:
        self.send_response(204)
        self._cors()
        self.end_headers()

    def do_GET(self) -> None:
        if TOKEN and self.headers.get("X-Bom-Token", "") != TOKEN:
            self.send_error(401)
            return
        path = self.path.split("?", 1)[0]
        if path == "/health":
            body = json.dumps({"ok": True}, ensure_ascii=False).encode("utf-8")
            self.send_response(200)
            self._cors()
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
            return
        if path != "/latest":
            self.send_error(404)
            return
        kind = ""
        if "?" in self.path:
            from urllib.parse import parse_qs
            kind = (parse_qs(self.path.split("?", 1)[1]).get("kind") or [""])[0]
        try:
            src = latest_material_master() if kind == "material-master" else latest_bom()
            data = src.read_bytes()
        except Exception as ex:
            body = str(ex).encode("utf-8")
            self.send_response(500)
            self._cors()
            self.send_header("Content-Type", "text/plain; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
            return
        if len(data) < 4 or data[0] != 0x50 or data[1] != 0x4B:
            body = "读到的不是 xlsx 明文".encode("utf-8")
            self.send_response(500)
            self._cors()
            self.send_header("Content-Type", "text/plain; charset=utf-8")
            self.send_header("Content-Length", str(len(body)))
            self.end_headers()
            self.wfile.write(body)
            return
        name = quote(src.name)
        self.send_response(200)
        self._cors()
        self.send_header(
            "Content-Type",
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        )
        self.send_header("Content-Disposition", f"attachment; filename*=UTF-8''{name}")
        self.send_header("X-Bom-File-Name", name)
        self.send_header("Content-Length", str(len(data)))
        self.end_headers()
        self.wfile.write(data)


def main() -> None:
    server = ThreadingHTTPServer((HOST, PORT), Handler)
    print(f"bom decrypt helper http://{HOST}:{PORT}/latest  nas={NAS_DIR}")
    server.serve_forever()


if __name__ == "__main__":
    main()
