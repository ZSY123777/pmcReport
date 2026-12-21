# -*- coding: utf-8 -*-
"""用 headless Chrome 以固定视口截取 MRP 页面（需先启动 8091 dev server）。

用法：
    python budget/scripts/mrp_shot.py --url /pvaMrpDemandGrid/ --out shot.png \
        --width 1600 --height 950
"""
import argparse
import base64
import json
import os
import shutil
import subprocess
import sys
import tempfile
import time

import websocket  # websocket-client

CHROME = r"C:\Program Files\Google\Chrome\Application\chrome.exe"
BASE = "http://127.0.0.1:8091"
USERNAME = "admin"
PASSWORD = "Admin12345"


class CDP:
    def __init__(self, ws_url):
        self.ws = websocket.create_connection(ws_url, timeout=60)
        self.id = 0

    def send(self, method, **params):
        self.id += 1
        mid = self.id
        self.ws.send(json.dumps({"id": mid, "method": method, "params": params}))
        while True:
            msg = json.loads(self.ws.recv())
            if msg.get("id") == mid:
                if "error" in msg:
                    raise RuntimeError("%s -> %s" % (method, msg["error"]))
                return msg.get("result", {})

    def eval(self, expr, await_promise=False):
        r = self.send("Runtime.evaluate", expression=expr, returnByValue=True,
                      awaitPromise=await_promise)
        return r.get("result", {}).get("value")

    def close(self):
        try:
            self.ws.close()
        except Exception:
            pass


def wait_for_devtools(port, timeout=25):
    import urllib.request
    url = "http://127.0.0.1:%d/json/version" % port
    t0 = time.time()
    while time.time() - t0 < timeout:
        try:
            with urllib.request.urlopen(url, timeout=2) as f:
                return json.load(f)["webSocketDebuggerUrl"]
        except Exception:
            time.sleep(0.4)
    raise SystemExit("chrome devtools not ready")


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--url", default="/pvaMrpDemandGrid/")
    ap.add_argument("--out", default="shot.png")
    ap.add_argument("--width", type=int, default=1600)
    ap.add_argument("--height", type=int, default=950)
    ap.add_argument("--wait", type=float, default=3.0)
    ap.add_argument("--scroll-y", type=int, default=0)
    ap.add_argument("--full", action="store_true", help="整页截图（超出视口部分也截）")
    args = ap.parse_args()

    port = 9333
    profile = tempfile.mkdtemp(prefix="mrpshot-")
    proc = subprocess.Popen([
        CHROME,
        "--headless=new",
        "--disable-gpu",
        "--hide-scrollbars",
        "--remote-debugging-port=%d" % port,
        "--user-data-dir=%s" % profile,
        "--no-first-run",
        "--no-default-browser-check",
        "--window-size=%d,%d" % (args.width, args.height),
        "about:blank",
    ], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)

    try:
        ws_url = wait_for_devtools(port)
        cdp = CDP(ws_url)

        target = cdp.send("Target.createTarget", url="about:blank")
        tid = target["targetId"]
        attach = cdp.send("Target.attachToTarget", targetId=tid, flatten=True)
        sid = attach["sessionId"]

        def s_send(method, **params):
            cdp.id += 1
            mid = cdp.id
            cdp.ws.send(json.dumps({"id": mid, "sessionId": sid,
                                    "method": method, "params": params}))
            while True:
                msg = json.loads(cdp.ws.recv())
                if msg.get("id") == mid:
                    if "error" in msg:
                        raise RuntimeError("%s -> %s" % (method, msg["error"]))
                    return msg.get("result", {})

        def s_eval(expr, wait=False):
            r = s_send("Runtime.evaluate", expression=expr, returnByValue=True,
                       awaitPromise=wait)
            return r.get("result", {}).get("value")

        s_send("Page.enable")
        s_send("Runtime.enable")
        s_send("Log.enable")
        s_send("Emulation.setDeviceMetricsOverride", width=args.width, height=args.height,
               deviceScaleFactor=1, mobile=False)

        # 1. 先到同源页登录拿 Cookie
        s_send("Page.navigate", url=BASE + "/main/")
        time.sleep(2.0)
        login = s_eval(
            "(async()=>{const r=await fetch('/poi-api/file-vault/auth/login',"
            "{method:'POST',headers:{'Content-Type':'application/json'},"
            "body:JSON.stringify({username:'%s',password:'%s'}),credentials:'include'});"
            "const j=await r.json();"
            "if(j.code===200&&j.data){"
            "localStorage.setItem('budget-fv-auth-token',String(j.data.token||''));"
            "localStorage.setItem('budget-fv-auth-username',String(j.data.username||''));"
            "localStorage.setItem('budget-fv-auth-is-manager',(j.data.isManager?'1':'0'));"
            "localStorage.setItem('budget-fv-auth-session','1');"
            "localStorage.setItem('budget-fv-auth-saved-at',String(Date.now()));"
            "if(j.data.roleLabel)localStorage.setItem('budget-fv-auth-role-label',String(j.data.roleLabel));"
            "if(Array.isArray(j.data.pageKeys))localStorage.setItem('budget-fv-auth-page-keys',JSON.stringify(j.data.pageKeys));"
            "}"
            "return j.code})()" % (USERNAME, PASSWORD),
            wait=True,
        )
        print("login code:", login)

        # 2. 打开目标页
        s_send("Page.navigate", url=BASE + args.url)
        time.sleep(args.wait)
        # 等数据表/骨架稳定
        for _ in range(20):
            ready = s_eval(
                "(()=>{const w=document.querySelector('.mrp-wb');"
                "const l=document.querySelector('.el-loading-mask');"
                "return !!(w && w.getBoundingClientRect().width>800 && !l)})()"
            )
            if ready:
                break
            time.sleep(0.5)
        info = s_eval(
            "(()=>{const w=document.querySelector('.mrp-wb');"
            "return JSON.stringify({w:w&&Math.round(w.getBoundingClientRect().width),"
            "iw:window.innerWidth,rows:document.querySelectorAll('.el-table__body-wrapper tbody tr').length,"
            "err:(document.querySelector('.el-alert__title')||{}).textContent||null})})()"
        )
        print("page:", info)

        if args.scroll_y:
            s_eval("window.scrollTo(0,%d)" % args.scroll_y)
            time.sleep(0.4)

        params = {"format": "png"}
        if args.full:
            metrics = s_send("Page.getLayoutMetrics")
            css = metrics.get("cssContentSize") or metrics.get("contentSize")
            params["captureBeyondViewport"] = True
            params["clip"] = {
                "x": 0, "y": 0,
                "width": css["width"], "height": css["height"], "scale": 1,
            }
        shot = s_send("Page.captureScreenshot", **params)
        out = os.path.abspath(args.out)
        with open(out, "wb") as f:
            f.write(base64.b64decode(shot["data"]))
        print("saved:", out, os.path.getsize(out), "bytes")
        cdp.close()
    finally:
        proc.terminate()
        try:
            proc.wait(timeout=10)
        except Exception:
            proc.kill()
        shutil.rmtree(profile, ignore_errors=True)


if __name__ == "__main__":
    main()
