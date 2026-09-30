#!/usr/bin/env python3
"""Smoke-test WinINet POST the same way as PvaSubmitInventory.bas (direct send, then Ex fallback)."""
from __future__ import annotations

import json
import sys
import urllib.parse
from ctypes import POINTER, Structure, WinDLL, byref, c_char, c_char_p, c_void_p, create_string_buffer, sizeof
from ctypes import wintypes
from typing import Tuple

if sys.platform != "win32":
    print("SKIP: WinINet smoke test only runs on Windows")
    raise SystemExit(0)

wininet = WinDLL("wininet", use_last_error=True)
kernel32 = WinDLL("kernel32", use_last_error=True)

INTERNET_OPEN_TYPE_DIRECT = 1
INTERNET_SERVICE_HTTP = 3
INTERNET_FLAG_RELOAD = 0x80000000
INTERNET_FLAG_NO_CACHE_WRITE = 0x08000000
HTTP_ADDREQ_FLAG_ADD = 0x20000000
HTTP_ADDREQ_FLAG_REPLACE = 0x80000000
HTTP_BATCH_MAX_CHARS = 12000

InternetOpenA = wininet.InternetOpenA
InternetConnectA = wininet.InternetConnectA
HttpOpenRequestA = wininet.HttpOpenRequestA
HttpAddRequestHeadersA = wininet.HttpAddRequestHeadersA
HttpSendRequestA = wininet.HttpSendRequestA
HttpSendRequestExA = wininet.HttpSendRequestExA
HttpEndRequestA = wininet.HttpEndRequestA
InternetWriteFile = wininet.InternetWriteFile
InternetReadFile = wininet.InternetReadFile
InternetCloseHandle = wininet.InternetCloseHandle
InternetSetOptionA = wininet.InternetSetOptionA
GetLastError = kernel32.GetLastError

InternetOpenA.restype = c_void_p
InternetConnectA.restype = c_void_p
HttpOpenRequestA.restype = c_void_p
HttpSendRequestA.argtypes = [c_void_p, c_char_p, wintypes.DWORD, c_void_p, wintypes.DWORD]
HttpSendRequestA.restype = wintypes.BOOL
HttpSendRequestExA.argtypes = [c_void_p, c_void_p, c_void_p, wintypes.DWORD, c_void_p]
HttpSendRequestExA.restype = wintypes.BOOL
HttpEndRequestA.restype = wintypes.BOOL
InternetWriteFile.argtypes = [c_void_p, c_void_p, wintypes.DWORD, POINTER(wintypes.DWORD)]
InternetWriteFile.restype = wintypes.BOOL


class INTERNET_BUFFERS(Structure):
    _fields_ = [
        ("dwStructSize", wintypes.DWORD),
        ("_pad", wintypes.DWORD),
        ("lpcszHeader", c_void_p),
        ("dwHeadersLength", wintypes.DWORD),
        ("dwHeadersTotal", wintypes.DWORD),
        ("lpvBuffer", c_void_p),
        ("dwBufferLength", wintypes.DWORD),
        ("dwBufferTotal", wintypes.DWORD),
        ("dwOffsetLow", wintypes.DWORD),
        ("dwOffsetHigh", wintypes.DWORD),
    ]


def parse_url(url: str) -> Tuple[str, int, str]:
    p = urllib.parse.urlparse(url)
    port = p.port or 80
    resource = p.path or "/"
    if p.query:
        resource += "?" + p.query
    return p.hostname or "127.0.0.1", port, resource


def read_all(h_request: c_void_p) -> bytes:
    chunks = []
    buf = (c_char * 8192)()
    while True:
        read = wintypes.DWORD(0)
        if not InternetReadFile(h_request, buf, 8192, byref(read)) or read.value == 0:
            break
        chunks.append(bytes(buf[: read.value]))
    return b"".join(chunks)


def set_http_timeouts(handle, ms: int) -> None:
    if not handle:
        return
    val = wintypes.DWORD(ms)
    for opt in (2, 5, 6):
        InternetSetOptionA(handle, opt, byref(val), sizeof(val))


def http_request_like_vba(verb: str, url: str, body: bytes, timeout_ms: int = 180000) -> Tuple[bool, int, bytes]:
    """Mirrors HttpRequestUtf8: AddHeaders (optional), HttpSendRequestA any size, then Ex fallback."""
    host, port, resource = parse_url(url)
    body_len = len(body)
    body_buf = create_string_buffer(body, body_len) if body_len > 0 else None

    h_internet = InternetOpenA(b"PVA-InventorySubmit/3.0", INTERNET_OPEN_TYPE_DIRECT, None, None, 0)
    if not h_internet:
        return False, GetLastError(), b""
    set_http_timeouts(h_internet, timeout_ms)

    h_connect = InternetConnectA(h_internet, host.encode("ascii"), port, None, None, INTERNET_SERVICE_HTTP, 0, 0)
    if not h_connect:
        InternetCloseHandle(h_internet)
        return False, GetLastError(), b""
    set_http_timeouts(h_connect, timeout_ms)

    flags = INTERNET_FLAG_RELOAD | INTERNET_FLAG_NO_CACHE_WRITE
    h_request = HttpOpenRequestA(
        h_connect, verb.encode("ascii"), resource.encode("ascii"), b"HTTP/1.1", None, None, flags, 0
    )
    if not h_request:
        InternetCloseHandle(h_connect)
        InternetCloseHandle(h_internet)
        return False, GetLastError(), b""
    set_http_timeouts(h_request, timeout_ms)

    headers = (
        f"Content-Type: application/json; charset=utf-8\r\n"
        f"Content-Length: {body_len}\r\n"
        f"Accept: application/json\r\n"
    ).encode("ascii")
    hdr_added = HttpAddRequestHeadersA(
        h_request, headers, HTTP_ADDREQ_FLAG_ADD | HTTP_ADDREQ_FLAG_REPLACE, wintypes.DWORD(-1)
    )

    sent = False
    if hdr_added:
        if body_len > 0:
            sent = bool(HttpSendRequestA(h_request, None, 0, body_buf, body_len))
        else:
            sent = bool(HttpSendRequestA(h_request, None, 0, None, 0))
    else:
        if body_len > 0:
            sent = bool(HttpSendRequestA(h_request, headers, len(headers), body_buf, body_len))
        else:
            sent = bool(HttpSendRequestA(h_request, headers, len(headers), None, 0))

    if not sent and body_len > 0:
        ib = INTERNET_BUFFERS()
        ib.dwStructSize = sizeof(INTERNET_BUFFERS)
        ib.dwBufferTotal = body_len
        if hdr_added:
            ib.lpcszHeader = None
            ib.dwHeadersLength = 0
        else:
            hdr_buf = create_string_buffer(headers)
            ib.lpcszHeader = c_void_p.from_buffer(hdr_buf)
            ib.dwHeadersLength = len(headers)
        if not HttpSendRequestExA(h_request, byref(ib), None, 0, 0):
            err = GetLastError()
            InternetCloseHandle(h_request)
            InternetCloseHandle(h_connect)
            InternetCloseHandle(h_internet)
            return False, err, b""
        written = wintypes.DWORD(0)
        if not InternetWriteFile(h_request, body_buf, body_len, byref(written)):
            HttpEndRequestA(h_request, None, 0, 0)
            err = GetLastError()
            InternetCloseHandle(h_request)
            InternetCloseHandle(h_connect)
            InternetCloseHandle(h_internet)
            return False, err, b""
        if not HttpEndRequestA(h_request, None, 0, 0):
            err = GetLastError()
            InternetCloseHandle(h_request)
            InternetCloseHandle(h_connect)
            InternetCloseHandle(h_internet)
            return False, err, b""

    if not sent and body_len == 0:
        err = GetLastError()
        InternetCloseHandle(h_request)
        InternetCloseHandle(h_connect)
        InternetCloseHandle(h_internet)
        return False, err, b""

    response = read_all(h_request)
    InternetCloseHandle(h_request)
    InternetCloseHandle(h_connect)
    InternetCloseHandle(h_internet)
    return True, 0, response


def http_post_like_vba(url: str, body: bytes) -> Tuple[bool, int, bytes]:
    return http_request_like_vba("POST", url, body)


def excel_mark_all_empty_put() -> int:
    """宏全部提交最后一步：PUT mark-all 且 body 为空。HttpSendRequest failed (0) 即此步超时。"""
    url = "http://127.0.0.1:8082/pva-api/inventory-export/mark-all?versionNo=202609&mc=admin"
    ok, err, resp = http_request_like_vba("PUT", url, b"", timeout_ms=90000)
    if not ok:
        print(f"FAIL: Excel mark-all WinINet error={err} (0 means send aborted/timeout)")
        return 1
    text = resp.decode("utf-8", errors="replace")
    compact = text.replace(" ", "")
    if '"code":200' not in compact:
        print(f"FAIL: mark-all response: {text[:400]}")
        return 1
    print(f"OK: empty PUT mark-all -> {text[:160]}")
    return 0


def build_large_project_list_json(rows: int) -> str:
    items = []
    for i in range(rows):
        items.append(
            {
                "代码": f"EV{i:05d}",
                "MC": "admin",
                "PC": "pc1",
                "名称": f"研发公用项目-{i}-测试中文payload",
                "备注": "x" * 40,
            }
        )
    return json.dumps(items, ensure_ascii=False)


def main() -> int:
    mark = excel_mark_all_empty_put()
    if mark != 0:
        return mark
    base = "http://127.0.0.1:8082/pva-api/inventory-export/import-project-list-json?mc=admin"
    body_text = build_large_project_list_json(280)
    body = body_text.encode("utf-8")
    print(f"payload utf8 bytes={len(body)} chars={len(body_text)}")

    ok, err, resp = http_post_like_vba(base, body)
    if not ok:
        print(f"FAIL: WinINet POST error={err}")
        return 1
    text = resp.decode("utf-8", errors="replace")
    if '"code":200' not in text.replace(" ", ""):
        print(f"FAIL: unexpected response: {text[:300]}")
        return 1
    print(f"OK: large POST ({len(body)} bytes) -> {text[:120]}...")

    batch = "["
    first = True
    batches = 0
    for i in range(80):
        row = json.dumps(
            {"代码": f"BC{i:04d}", "MC": "admin", "名称": "分批测试" + ("中" * 30)},
            ensure_ascii=False,
        )
        if not first and len(batch) + len(row) + 2 > HTTP_BATCH_MAX_CHARS:
            ok, err, resp = http_post_like_vba(base, (batch + "]").encode("utf-8"))
            if not ok:
                print(f"FAIL: batched POST #{batches} error={err}")
                return 1
            batches += 1
            batch = "["
            first = True
        if not first:
            batch += ","
        batch += row
        first = False
    if not first:
        ok, err, resp = http_post_like_vba(base, (batch + "]").encode("utf-8"))
        if not ok:
            print(f"FAIL: final batch error={err}")
            return 1
        batches += 1
    print(f"OK: {batches} batched POST(s) (macro batch size {HTTP_BATCH_MAX_CHARS} chars)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
