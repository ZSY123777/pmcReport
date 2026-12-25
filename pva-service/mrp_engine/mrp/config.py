# -*- coding: utf-8 -*-
"""运行参数。

所有参数都可以用环境变量覆盖，Java 侧通过 ProcessBuilder 传环境变量或命令行参数，
不把连接串、路径写死在代码里。
"""

from __future__ import annotations

import argparse
import datetime as _dt
import json
import os
from dataclasses import dataclass, field
from typing import Any, Dict, List, Optional, Tuple


# ---------------------------------------------------------------- 数据库连接
@dataclass
class DbConfig:
    server: str = "10.168.0.104"
    port: int = 1433
    database: str = "ProjMTR"
    username: str = "ProjmtrUser"
    password: str = "ProjmtrUser2025"
    driver: str = "ODBC Driver 17 for SQL Server"
    # 长批量写入：与 Java 侧 Druid 的 socketTimeout=3600000 对齐
    timeout_sec: int = 3600

    @classmethod
    def from_env(cls) -> "DbConfig":
        cfg = cls()
        cfg.server = os.getenv("MRP_DB_SERVER", cfg.server)
        cfg.port = int(os.getenv("MRP_DB_PORT", str(cfg.port)))
        cfg.database = os.getenv("MRP_DB_NAME", cfg.database)
        cfg.username = os.getenv("MRP_DB_USER", cfg.username)
        cfg.password = os.getenv("MRP_DB_PASSWORD", cfg.password)
        cfg.driver = os.getenv("MRP_DB_DRIVER", cfg.driver)
        return cfg

    def connection_string(self) -> str:
        return (
            "DRIVER={%s};SERVER=%s,%d;DATABASE=%s;UID=%s;PWD=%s;"
            "Encrypt=no;TrustServerCertificate=yes;"
            % (
                self.driver,
                self.server,
                self.port,
                self.database,
                self.username,
                self.password,
            )
        )

    def masked(self) -> str:
        return "server=%s,%d db=%s user=%s" % (
            self.server,
            self.port,
            self.database,
            self.username,
        )


# ---------------------------------------------------------------- 路径配置
def _default_root() -> str:
    # mrp_engine/mrp/config.py -> mrp_engine
    return os.path.dirname(os.path.dirname(os.path.abspath(__file__)))


@dataclass
class PathConfig:
    root: str = field(default_factory=_default_root)
    data_dir: str = ""      # 输入 Excel 的落地目录（Java 上传时写这里）
    output_dir: str = ""    # 运算产物（导出 xlsx、日志）
    log_dir: str = ""

    def __post_init__(self) -> None:
        if not self.data_dir:
            self.data_dir = os.path.join(self.root, "data", "input")
        if not self.output_dir:
            self.output_dir = os.path.join(self.root, "data", "output")
        if not self.log_dir:
            self.log_dir = os.path.join(self.root, "logs")

    def ensure(self) -> None:
        for path in (self.data_dir, self.output_dir, self.log_dir):
            os.makedirs(path, exist_ok=True)

    @property
    def schema_sql(self) -> str:
        return os.path.join(self.root, "sql", "mrp_schema.sql")

    @property
    def rebuild_production_plan_sql(self) -> str:
        return os.path.join(self.root, "sql", "mrp_rebuild_production_plan.sql")


# ---------------------------------------------------------------- 运算参数
def week_start_of(day: _dt.date) -> _dt.date:
    """取所在周的周一。"""
    return day - _dt.timedelta(days=day.weekday())


def parse_date(text: Optional[str], default: Optional[_dt.date] = None) -> Optional[_dt.date]:
    if not text:
        return default
    text = str(text).strip()
    if not text:
        return default
    for fmt in ("%Y-%m-%d", "%Y/%m/%d", "%Y%m%d", "%Y-%m-%dT%H:%M:%S", "%Y-%m-%d %H:%M:%S"):
        try:
            return _dt.datetime.strptime(text[: len(fmt) + 2].strip(), fmt).date()
        except ValueError:
            continue
    # 兜底：只取前 10 位再试一次
    try:
        return _dt.date.fromisoformat(text[:10])
    except ValueError:
        return default


@dataclass
class RunConfig:
    """一次 MRP 运算的全部入参（对应 mrp_run 一行）。"""

    calc_version: str = "6+6 组合执行版"
    run_type: str = "全量"                 # 全量 / 增量 / 指定项目
    snapshot_date: Optional[_dt.date] = None
    scope_start: Optional[_dt.date] = None
    scope_end: Optional[_dt.date] = None
    operator: str = "system"
    project_scope: List[str] = field(default_factory=list)
    run_no: Optional[str] = None

    # 6+6 组合执行版的切换点：前 6 个月按精准分配、其后按 DP 推演
    combo_split_months: int = 6
    # 计划期上限（月），规划书要求不超过 12 个月
    max_months: int = 12
    # 外购件在瓶颈物料计划之前的固定提前周次（制程参数里没有时的兜底）
    purchase_lead_extra_weeks: int = 0
    # 良率缺失按 100% 处理
    default_yield_rate: float = 100.0
    # 当前联调阶段只算粗需求：写入 mrp_demand，不跑 BOM/库存/净需求。
    # 后续确认机种与 BOM 匹配关系后，可用 --full-run 打开完整旧链路。
    rough_only: bool = True

    # 分页读库的批大小
    fetch_batch: int = 5000
    # 批量插入一次提交的行数
    insert_batch: int = 1000

    def __post_init__(self) -> None:
        today = _dt.date.today()
        if self.snapshot_date is None:
            self.snapshot_date = today - _dt.timedelta(days=1)
        if self.scope_start is None:
            self.scope_start = week_start_of(today)
        if self.scope_end is None:
            months = max(1, min(int(self.max_months or 12), 12))
            self.scope_end = _add_months(self.scope_start, months) - _dt.timedelta(days=1)
        self.scope_start = week_start_of(self.scope_start)
        if self.calc_version not in (
            "光学投产-DP",
            "瓶颈分配-物料",
            "6+6 组合执行版",
        ):
            raise ValueError("未知运算版本：%s" % self.calc_version)

    @property
    def scope_weeks(self) -> List[_dt.date]:
        """计划期内所有周次（周一），含首尾。"""
        out: List[_dt.date] = []
        cur = self.scope_start
        while cur <= self.scope_end:
            out.append(cur)
            cur = cur + _dt.timedelta(days=7)
        return out

    @property
    def combo_split_date(self) -> _dt.date:
        return _add_months(self.scope_start, int(self.combo_split_months or 6))

    def bucket_kind(self, week: _dt.date) -> str:
        """前 N 个月按 week，其后按 month（mrp_result.bucket_kind）。"""
        return "week" if week < self.combo_split_date else "month"

    def monthly_bucket(self, week: _dt.date) -> _dt.date:
        """把周次折算到所属月首日，用于按月汇总。"""
        return week.replace(day=1)

    def to_dict(self) -> Dict[str, Any]:
        return {
            "calcVersion": self.calc_version,
            "runType": self.run_type,
            "snapshotDate": _iso(self.snapshot_date),
            "scopeStart": _iso(self.scope_start),
            "scopeEnd": _iso(self.scope_end),
            "operator": self.operator,
            "projectScope": list(self.project_scope),
            "runNo": self.run_no,
        }


def _iso(day: Optional[_dt.date]) -> Optional[str]:
    return day.isoformat() if day else None


def _add_months(day: _dt.date, months: int) -> _dt.date:
    year = day.year + (day.month - 1 + months) // 12
    month = (day.month - 1 + months) % 12 + 1
    day_of_month = min(day.day, 28)
    return _dt.date(year, month, day_of_month)


# ---------------------------------------------------------------- 命令行
def build_parser() -> argparse.ArgumentParser:
    p = argparse.ArgumentParser(
        prog="mrp_engine",
        description="研发场景 MRP 物料核算引擎",
    )
    sub = p.add_subparsers(dest="command", required=True)

    # 建表
    sub.add_parser("init-schema", help="按 sql/mrp_schema.sql 建表（幂等）")
    sub.add_parser(
        "rebuild-production-plan",
        help="删数重建 mrp_production_plan（规整列序；清空 mrp_mps_plan_period）",
    )

    # 跑运算
    run = sub.add_parser("run", help="执行一次 MRP 运算")
    run.add_argument("--calc-version", default=os.getenv("MRP_CALC_VERSION", "6+6 组合执行版"))
    run.add_argument("--run-type", default="全量", choices=["全量", "增量", "指定项目"])
    run.add_argument("--snapshot-date", default=os.getenv("MRP_SNAPSHOT_DATE"))
    run.add_argument("--scope-start", default=os.getenv("MRP_SCOPE_START"))
    run.add_argument("--scope-end", default=os.getenv("MRP_SCOPE_END"))
    run.add_argument("--operator", default=os.getenv("MRP_OPERATOR", "system"))
    run.add_argument("--run-no", default=os.getenv("MRP_RUN_NO"))
    run.add_argument("--projects", default=os.getenv("MRP_PROJECTS", ""),
                     help="指定项目时用逗号分隔的 project_code")
    run.add_argument("--full-run", action="store_true",
                     help="同时执行完整 BOM/库存/净需求；默认只生成粗需求")
    run.add_argument("--json", default="", help="直接用一段 JSON 覆盖上述参数（含空格时 Windows 易截断，优先 --json-file）")
    run.add_argument("--json-file", default="", help="UTF-8 JSON 文件路径（Java 触发运算用）")

    # 只清洗 Excel（上传链路先验证数据）
    clean = sub.add_parser("clean", help="清洗库存与在途 Excel（剔除汇总行）")
    clean.add_argument("--input", required=True)
    clean.add_argument("--output", default="")

    # 粗需求（不依赖 BOM、不落正式需求表）
    # 正式触发口径与 `run` 一致：一次只算本次 MRP 运算选中的 calc-version。
    # all 仅用于开发时三版本横向核对。
    rough = sub.add_parser(
        "rough-demand",
        help="按本次 MRP 运算版本导出粗需求 Excel",
    )
    rough.add_argument(
        "--calc-version",
        default=os.getenv("MRP_CALC_VERSION", "6+6 组合执行版"),
        help="光学投产-DP / 瓶颈分配-物料 / 6+6 组合执行版；all 仅开发对照",
    )
    rough.add_argument("--projects", default="", help="逗号分隔项目代码")
    rough.add_argument("--output", default="", help="输出 xlsx 路径")
    rough.add_argument("--split-date", default="", help="6+6 切换日 YYYY-MM-DD")

    # 自检
    sub.add_parser("selfcheck", help="检查依赖、DB 连接、表结构")

    return p


def _payload_from_args(args: argparse.Namespace) -> Dict[str, Any]:
    json_file = (getattr(args, "json_file", None) or "").strip()
    if json_file:
        with open(json_file, "r", encoding="utf-8") as fh:
            return json.loads(fh.read())
    raw = getattr(args, "json", None) or ""
    if raw:
        return json.loads(raw)
    return {}


def config_from_args(args: argparse.Namespace) -> RunConfig:
    payload: Dict[str, Any] = _payload_from_args(args)

    def pick(key: str, arg_name: str, default: Any = None) -> Any:
        if key in payload and payload[key] not in (None, ""):
            return payload[key]
        return getattr(args, arg_name, default)

    projects_raw = pick("projects", "projects", "") or ""
    if isinstance(projects_raw, str):
        projects = [x.strip() for x in projects_raw.split(",") if x.strip()]
    else:
        projects = [str(x).strip() for x in projects_raw if str(x).strip()]

    def flag(value: Any) -> bool:
        if isinstance(value, bool):
            return value
        return str(value).strip().lower() in ("1", "true", "yes", "y", "是")

    rough_only = not bool(getattr(args, "full_run", False))
    if "roughOnly" in payload:
        rough_only = flag(payload.get("roughOnly"))
    elif "fullRun" in payload:
        rough_only = not flag(payload.get("fullRun"))

    return RunConfig(
        calc_version=str(pick("calcVersion", "calc_version", "6+6 组合执行版")),
        run_type=str(pick("runType", "run_type", "全量")),
        snapshot_date=parse_date(pick("snapshotDate", "snapshot_date", None)),
        scope_start=parse_date(pick("scopeStart", "scope_start", None)),
        scope_end=parse_date(pick("scopeEnd", "scope_end", None)),
        operator=str(pick("operator", "operator", "system")),
        project_scope=projects,
        run_no=pick("runNo", "run_no", None),
        combo_split_months=int(pick("comboSplitMonths", "combo_split_months", 6)),
        max_months=int(pick("maxMonths", "max_months", 12)),
        purchase_lead_extra_weeks=int(
            pick("purchaseLeadExtraWeeks", "purchase_lead_extra_weeks", 0)
        ),
        rough_only=rough_only,
    )
