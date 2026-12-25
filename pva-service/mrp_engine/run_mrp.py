#!/usr/bin/env python
# -*- coding: utf-8 -*-
"""MRP 引擎命令行入口（Java 侧以子进程方式调用）。

用法：

    python run_mrp.py init-schema
    python run_mrp.py run --calc-version "6+6 组合执行版" --operator 张三
    python run_mrp.py run --json-file D:\\temp\\mrp-run.json
    python run_mrp.py run --json '{"calcVersion":"光学投产-DP","operator":"李四"}'
    python run_mrp.py clean --input D:\\in\\stock_opo.xlsx
    python run_mrp.py rough-demand --calc-version "光学投产-DP"
    python run_mrp.py rough-demand --calc-version "6+6 组合执行版" --projects P001,P002
    # all 仅用于开发核对，正式 MRP 运算始终只跑当前选择的版本
    python run_mrp.py selfcheck

约定：**stdout 只输出一行 JSON**，供 Java 解析；过程日志走 stderr 与 logs/ 目录。
"""

from __future__ import annotations

import json
import logging
import os
import sys
import traceback

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))

from mrp import __version__  # noqa: E402
from mrp.cleaning import clean_excel  # noqa: E402
from mrp.config import DbConfig, PathConfig, build_parser, config_from_args, parse_date  # noqa: E402
from mrp.db import Database  # noqa: E402
from mrp.engine import MrpEngine  # noqa: E402
from mrp.rough_demand import VERSIONS, run_rough_demand  # noqa: E402
from mrp.schema import init_schema, rebuild_production_plan  # noqa: E402


def _setup_logging(paths: PathConfig, verbose: bool = True) -> None:
    paths.ensure()
    handlers = [logging.StreamHandler(sys.stderr)]
    try:
        handlers.append(logging.FileHandler(
            os.path.join(paths.log_dir, "mrp_engine.log"), encoding="utf-8"
        ))
    except OSError:
        pass
    logging.basicConfig(
        level=logging.INFO if verbose else logging.WARNING,
        format="%(asctime)s %(levelname)s %(name)s - %(message)s",
        handlers=handlers,
        force=True,
    )


def _emit(payload: dict, code: int = 0) -> int:
    """stdout 只写一行 JSON，Java 端按行解析。"""
    sys.stdout.write(json.dumps(payload, ensure_ascii=False, default=str) + "\n")
    sys.stdout.flush()
    return code


def main(argv=None) -> int:
    parser = build_parser()
    args = parser.parse_args(argv)

    paths = PathConfig()
    db_cfg = DbConfig.from_env()
    _setup_logging(paths)

    if args.command == "init-schema":
        try:
            with Database(db_cfg) as db:
                report = init_schema(db, paths)
            return _emit({"ok": not report.get("missing"), "engineVersion": __version__,
                          **report})
        except Exception as exc:
            logging.getLogger("mrp").exception("建表失败")
            return _emit({"ok": False, "error": str(exc),
                          "trace": traceback.format_exc()[-2000:]}, 1)

    if args.command == "rebuild-production-plan":
        try:
            with Database(db_cfg) as db:
                report = rebuild_production_plan(db, paths)
            return _emit({"ok": True, "engineVersion": __version__, **report})
        except Exception as exc:
            logging.getLogger("mrp").exception("重建 mrp_production_plan 失败")
            return _emit({"ok": False, "error": str(exc),
                          "trace": traceback.format_exc()[-2000:]}, 1)

    if args.command == "clean":
        try:
            report = clean_excel(args.input, args.output)
            return _emit({"ok": True, "engineVersion": __version__, **report})
        except Exception as exc:
            logging.getLogger("mrp").exception("清洗失败")
            return _emit({"ok": False, "error": str(exc)}, 1)

    if args.command == "rough-demand":
        try:
            raw = getattr(args, "calc_version", "all") or "all"
            versions = list(VERSIONS) if raw == "all" else [raw]
            bad = [v for v in versions if v not in VERSIONS]
            if bad:
                return _emit({"ok": False, "error": "未知版本：%s" % bad}, 2)
            projects = [
                x.strip() for x in (getattr(args, "projects", "") or "").split(",")
                if x.strip()
            ]
            split = parse_date(getattr(args, "split_date", "") or None)
            report = run_rough_demand(
                db_cfg=db_cfg,
                paths=paths,
                versions=versions,
                projects=projects,
                output=getattr(args, "output", "") or "",
                split_date=split,
            )
            return _emit({"engineVersion": __version__, **report})
        except Exception as exc:
            logging.getLogger("mrp").exception("粗需求计算失败")
            return _emit({
                "ok": False,
                "error": str(exc),
                "trace": traceback.format_exc()[-2000:],
            }, 1)

    if args.command == "selfcheck":
        return _selfcheck(db_cfg, paths)

    if args.command == "run":
        try:
            cfg = config_from_args(args)
        except Exception as exc:
            return _emit({"ok": False, "error": "参数错误：%s" % exc}, 2)
        try:
            with Database(db_cfg) as db:
                outcome = MrpEngine(db, cfg, paths).run()
            return _emit({"ok": True, **outcome.to_dict()})
        except Exception as exc:
            return _emit({
                "ok": False,
                "status": "失败",
                "error": str(exc),
                "engineVersion": __version__,
            }, 1)

    parser.print_help(sys.stderr)
    return 2


def _selfcheck(db_cfg: DbConfig, paths: PathConfig) -> int:
    report = {
        "ok": False,
        "engineVersion": __version__,
        "python": sys.version.split()[0],
        "db": db_cfg.masked(),
        "checks": {},
    }
    checks = report["checks"]

    # 1) 依赖
    for mod in ("pyodbc", "openpyxl"):
        try:
            __import__(mod)
            checks[mod] = "ok"
        except ImportError as exc:
            checks[mod] = "missing: %s" % exc

    # 2) 建表脚本
    checks["schemaSql"] = "ok" if os.path.exists(paths.schema_sql) else "missing"

    # 3) DB
    try:
        with Database(db_cfg) as db:
            checks["database"] = "ok"
            tables = db.query(
                "SELECT name FROM sys.tables WHERE name LIKE 'mrp[_]%' ORDER BY name"
            )
            checks["tables"] = [str(t["name"]) for t in tables]
    except Exception as exc:
        checks["database"] = "error: %s" % exc

    report["ok"] = all(v == "ok" for k, v in checks.items() if isinstance(v, str))
    return _emit(report, 0 if report["ok"] else 1)


if __name__ == "__main__":
    raise SystemExit(main())
