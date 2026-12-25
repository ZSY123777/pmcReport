# -*- coding: utf-8 -*-
"""SQL Server 连接与批量写入。

不依赖 pandas：全部用 pyodbc + 纯 Python 数据结构，
这样 pva-service 的 venv 只要装 pyodbc 就能跑（openpyxl 用于 Excel 读写）。
"""

from __future__ import annotations

import contextlib
import datetime as _dt
import decimal
import uuid
from typing import Any, Dict, Iterable, Iterator, List, Optional, Sequence, Tuple

from .config import DbConfig


# ---------------------------------------------------------------- 值转换
def to_db(value: Any) -> Any:
    """把 Python 值转成 pyodbc 能接受的类型。"""
    if value is None:
        return None
    if isinstance(value, bool):
        return 1 if value else 0
    if isinstance(value, (int, float, str, bytes)):
        return value
    if isinstance(value, decimal.Decimal):
        return value
    if isinstance(value, _dt.datetime):
        return value
    if isinstance(value, _dt.date):
        return value
    if isinstance(value, uuid.UUID):
        return str(value)
    return str(value)


def new_id() -> str:
    return str(uuid.uuid4()).upper()


def as_decimal(value: Any, default: Optional[decimal.Decimal] = None) -> Optional[decimal.Decimal]:
    """宽松转换：'1,234.50' / '1 234.5' / '' / '-' 都能吃。"""
    if value is None:
        return default
    if isinstance(value, decimal.Decimal):
        return value
    if isinstance(value, bool):
        return decimal.Decimal(1 if value else 0)
    if isinstance(value, (int, float)):
        try:
            return decimal.Decimal(str(value))
        except decimal.InvalidOperation:
            return default
    text = str(value).strip()
    if not text or text in ("-", "--", "N/A", "NA", "nan", "None"):
        return default
    text = text.replace(",", "").replace(" ", "").replace("%", "")
    try:
        return decimal.Decimal(text)
    except (decimal.InvalidOperation, ValueError):
        return default


def as_float(value: Any, default: float = 0.0) -> float:
    d = as_decimal(value)
    return float(d) if d is not None else default


def as_int(value: Any, default: Optional[int] = None) -> Optional[int]:
    d = as_decimal(value)
    if d is None:
        return default
    try:
        return int(d)
    except (ValueError, OverflowError):
        return default


def as_text(value: Any, default: str = "") -> str:
    if value is None:
        return default
    if isinstance(value, bytes):
        try:
            return value.decode("utf-8").strip()
        except UnicodeDecodeError:
            return value.decode("gbk", errors="ignore").strip()
    if isinstance(value, _dt.datetime):
        return value.strftime("%Y-%m-%d %H:%M:%S")
    if isinstance(value, _dt.date):
        return value.isoformat()
    if isinstance(value, float) and value.is_integer():
        return str(int(value))
    text = str(value).strip()
    return "" if text.lower() in ("nan", "none", "nat") else text


# ---------------------------------------------------------------- 连接
def _exec_with_retry(cur, sql: str, chunk: List[List[Any]], attempts: int = 3) -> None:
    """死锁（1205）时退避重试，避免长插入被查询打断。"""
    import time as _time

    for i in range(attempts):
        try:
            cur.executemany(sql, chunk)
            return
        except Exception as exc:
            if "1205" not in str(exc) or i == attempts - 1:
                raise
            _time.sleep(0.5 * (i + 1))


class Database:
    """一个薄封装：连接、查询、批量插入、按块读取。"""

    def __init__(self, cfg: DbConfig):
        self.cfg = cfg
        self._conn = None

    # -- 连接生命周期 --------------------------------------------------
    def connect(self):
        if self._conn is not None:
            return self._conn
        try:
            import pyodbc  # 延迟导入，selfcheck 时才能给出友好提示
        except ImportError as exc:  # pragma: no cover
            raise RuntimeError(
                "缺少 pyodbc：请先执行 pip install pyodbc（pva-service/mrp_engine/requirements.txt）"
            ) from exc
        self._conn = pyodbc.connect(self.cfg.connection_string(), timeout=self.cfg.timeout_sec)
        self._conn.autocommit = False
        return self._conn

    def close(self) -> None:
        if self._conn is not None:
            with contextlib.suppress(Exception):
                self._conn.close()
            self._conn = None

    def __enter__(self) -> "Database":
        self.connect()
        return self

    def __exit__(self, exc_type, exc, tb) -> None:
        if exc_type is None:
            self.commit()
        else:
            self.rollback()
        self.close()

    def commit(self) -> None:
        if self._conn is not None:
            self._conn.commit()

    def rollback(self) -> None:
        if self._conn is not None:
            with contextlib.suppress(Exception):
                self._conn.rollback()

    # -- 查询 ----------------------------------------------------------
    def query(self, sql: str, params: Sequence[Any] = ()) -> List[Dict[str, Any]]:
        conn = self.connect()
        cur = conn.cursor()
        try:
            cur.execute(sql, [to_db(p) for p in params])
            cols = [d[0] for d in cur.description] if cur.description else []
            return [dict(zip(cols, row)) for row in cur.fetchall()]
        finally:
            cur.close()

    def query_iter(self, sql: str, params: Sequence[Any] = (),
                   batch: int = 5000) -> Iterator[List[Dict[str, Any]]]:
        conn = self.connect()
        cur = conn.cursor()
        try:
            cur.execute(sql, [to_db(p) for p in params])
            cols = [d[0] for d in cur.description] if cur.description else []
            while True:
                rows = cur.fetchmany(batch)
                if not rows:
                    break
                yield [dict(zip(cols, row)) for row in rows]
        finally:
            cur.close()

    def scalar(self, sql: str, params: Sequence[Any] = (), default: Any = None) -> Any:
        rows = self.query(sql, params)
        if not rows:
            return default
        for value in rows[0].values():
            return value if value is not None else default
        return default

    # -- 写入 ----------------------------------------------------------
    def execute(self, sql: str, params: Sequence[Any] = ()) -> int:
        conn = self.connect()
        cur = conn.cursor()
        try:
            cur.execute(sql, [to_db(p) for p in params])
            return cur.rowcount
        finally:
            cur.close()

    def executemany(self, sql: str, rows: Iterable[Sequence[Any]]) -> int:
        conn = self.connect()
        cur = conn.cursor()
        total = 0
        try:
            chunk: List[List[Any]] = []
            for row in rows:
                chunk.append([to_db(v) for v in row])
                if len(chunk) >= 500:
                    cur.executemany(sql, chunk)
                    total += len(chunk)
                    chunk = []
            if chunk:
                cur.executemany(sql, chunk)
                total += len(chunk)
            return total
        finally:
            cur.close()

    def insert_rows(self, table: str, columns: Sequence[str],
                    rows: Iterable[Sequence[Any]], batch: int = 1000) -> int:
        """参数化批量插入；分块 executemany + 每块 commit，避免长事务与查询互锁。"""
        if not columns:
            return 0
        placeholders = ",".join("?" for _ in columns)
        sql = "INSERT INTO dbo.%s (%s) VALUES (%s)" % (table, ",".join(columns), placeholders)
        conn = self.connect()
        cur = conn.cursor()
        total = 0
        size = max(1, batch)
        try:
            # fast_executemany 走 SQL Server 的批量协议，16 万行从小时级降到秒级
            with contextlib.suppress(Exception):
                cur.fast_executemany = True
            chunk: List[List[Any]] = []
            for row in rows:
                chunk.append([to_db(v) for v in row])
                if len(chunk) >= size:
                    _exec_with_retry(cur, sql, chunk)
                    total += len(chunk)
                    conn.commit()
                    chunk = []
            if chunk:
                _exec_with_retry(cur, sql, chunk)
                total += len(chunk)
                conn.commit()
            return total
        finally:
            cur.close()

    def insert_dicts(self, table: str, dicts: Iterable[Dict[str, Any]],
                     columns: Optional[Sequence[str]] = None,
                     batch: int = 1000) -> int:
        rows = list(dicts)
        if not rows:
            return 0
        cols = list(columns) if columns else list(rows[0].keys())
        return self.insert_rows(
            table, cols, ([row.get(c) for c in cols] for row in rows), batch=batch
        )

    # -- 事务便捷 ------------------------------------------------------
    @contextlib.contextmanager
    def transaction(self):
        conn = self.connect()
        try:
            yield conn
            conn.commit()
        except Exception:
            with contextlib.suppress(Exception):
                conn.rollback()
            raise


def run_sql_script(db: Database, path: str) -> List[str]:
    """执行 .sql 脚本：按「单独的 ; 一行」切分，跳过 -- 注释。

    这样脚本里可以用普通 UPDATE/DELETE 里的分号而不被错误切段。
    """
    with open(path, "r", encoding="utf-8") as fh:
        content = fh.read()

    statements: List[str] = []
    buffer: List[str] = []
    for raw_line in content.splitlines():
        line = raw_line.rstrip()
        stripped = line.strip()
        if stripped.startswith("--"):
            continue
        if stripped in (";", "GO", "go"):
            sql = "\n".join(buffer).strip()
            if sql:
                statements.append(sql)
            buffer = []
            continue
        buffer.append(line)
    sql = "\n".join(buffer).strip()
    if sql:
        statements.append(sql)

    executed: List[str] = []
    conn = db.connect()
    cur = conn.cursor()
    try:
        for sql in statements:
            cur.execute(sql)
            executed.append(sql.splitlines()[0][:120])
        conn.commit()
    finally:
        cur.close()
    return executed
