# -*- coding: utf-8 -*-
"""一次 MRP 运算的全流程编排。

    mrp_run(运算中)
      → 读 6 张输入表
      → 制程周期级联（RoutingBook）
      → BOM 展开（毛需求）
      → 供给池（库存 + 在途）
      → 净需求扣减 + pegging
      → 运算结果 / 建议 / 例外
      → 批量落 9 张输出表
      → mrp_run(完成)

任何一步抛异常都会把批次置为「失败」并写 message，不让页面停在「运算中」。
"""

from __future__ import annotations

import datetime as _dt
import json
import logging
import os
import time
from dataclasses import dataclass, field
from typing import Any, Dict, List, Optional

from . import __version__
from .config import DbConfig, PathConfig, RunConfig, week_start_of
from .db import Database, new_id
from .expansion import Expander
from .netting import Netter
from .bom_fine_demand import expand_from_rough_rows
from .readers import InputData, build_indexes, load_all, load_bom, load_yields
from .rough_demand import calculate as calculate_rough_demand
from .rough_demand import write_workbook as write_rough_workbook
from .routing import build_book
from .suggestion import build_outputs
from .supply import build_pool

LOG = logging.getLogger("mrp.engine")


@dataclass
class RunOutcome:
    run_no: str = ""
    run_id: str = ""
    status: str = "完成"
    message: str = ""
    summary: Dict[str, Any] = field(default_factory=dict)
    counts: Dict[str, int] = field(default_factory=dict)

    def to_dict(self) -> Dict[str, Any]:
        return {
            "runNo": self.run_no,
            "runId": self.run_id,
            "status": self.status,
            "message": self.message,
            "summary": self.summary,
            "counts": self.counts,
            "engineVersion": __version__,
        }


class MrpEngine:
    def __init__(self, db: Database, cfg: RunConfig, paths: PathConfig):
        self.db = db
        self.cfg = cfg
        self.paths = paths

    # ------------------------------------------------------------ 主入口
    def run(self) -> RunOutcome:
        started = time.time()
        run_no = self.cfg.run_no or self._next_run_no()
        run_id = new_id()
        outcome = RunOutcome(run_no=run_no, run_id=run_id, status="运算中")

        self._insert_run(run_id, run_no, "运算中")
        LOG.info("MRP 运算开始 run=%s version=%s scope=%s..%s",
                 run_no, self.cfg.calc_version, self.cfg.scope_start, self.cfg.scope_end)

        try:
            # 粗需求与本次 MRP 运算同触发、同版本：页面选 DP/瓶颈/6+6，
            # 就只按该版本取计划输入。
            rough_result, rough_info = self._export_rough_demand(run_no)

            if self.cfg.rough_only:
                if rough_result is None:
                    raise RuntimeError(
                        "粗需求计算失败：%s" % rough_info.get("error", "未知错误")
                    )
                bom_data = InputData()
                bom_data.bom = load_bom(self.db, self.cfg.project_scope)
                build_indexes(bom_data)
                fine_rows = expand_from_rough_rows(
                    rough_result.rows, bom_data, warnings=rough_result.warnings
                )
                counts = {
                    "demand": self._persist_demands(
                        run_id, rough_result.rows, fine_rows
                    ),
                    "bomDemand": len(fine_rows),
                }
                elapsed = time.time() - started
                summary = {
                    "calcVersion": self.cfg.calc_version,
                    "scopeStart": self.cfg.scope_start.isoformat(),
                    "scopeEnd": self.cfg.scope_end.isoformat(),
                    "snapshotDate": (
                        self.cfg.snapshot_date or self.cfg.scope_start
                    ).isoformat(),
                    "projects": len({
                        r.project_code for r in rough_result.rows
                    }),
                    "demandRows": counts["demand"],
                    "roughOnly": True,
                    "roughDemand": rough_info,
                    "elapsedSeconds": round(elapsed, 2),
                    "counts": counts,
                }
                self._finish_run(run_id, "完成", summary, "")
                outcome.status = "完成"
                outcome.message = (
                    "需求计算完成，写入 %d 行（含 BOM 细需求 %d 行），用时 %.1f 秒"
                    % (counts["demand"], counts.get("bomDemand", 0), elapsed)
                )
                outcome.summary = summary
                outcome.counts = counts
                LOG.info(
                    "粗需求运算完成 run=%s 用时 %.1fs %s",
                    run_no, elapsed, counts,
                )
                return outcome

            data = load_all(self.db, self.cfg)
            LOG.info("输入装载完成：item=%d bom=%d plan=%d stock=%d routing=%d",
                     len(data.items), len(data.bom), len(data.plans),
                     len(data.stock), len(data.routing))

            if not data.plans:
                raise RuntimeError(
                    "计划期 %s ~ %s 没有投产计划（mrp_production_plan，item_type=Plan Input）。"
                    "请先导入投产需求计划再执行运算。"
                    % (self.cfg.scope_start, self.cfg.scope_end)
                )

            yields = load_yields(self.db, self.cfg.project_scope)
            book = build_book(data.routing, yields)

            expander = Expander(data, book, self.cfg)
            expansion = expander.expand()
            LOG.info("BOM 展开完成：需求 %d 条，缺 BOM %d 个项目",
                     len(expansion.demands), len(expansion.missing_bom))

            pool = build_pool(data, self.cfg)
            LOG.info("供给池：%d 笔（库存入池周 %s）",
                     len(pool.lots), week_start_of(self.cfg.snapshot_date or self.cfg.scope_start))

            netter = Netter(data, pool, self.cfg)
            netting = netter.run(expansion.demands)
            LOG.info("净需求扣减完成：%d 行，缺口物料 %d 个",
                     len(netting.rows), len(netting.shortage_by_material))

            outputs = build_outputs(
                data, book, self.cfg, expansion.demands, netting,
                expansion.missing_bom, expander.alt_skipped,
            )

            counts = self._persist(run_id, expansion.demands, pool, netting, outputs)
            elapsed = time.time() - started

            summary = {
                "calcVersion": self.cfg.calc_version,
                "scopeStart": self.cfg.scope_start.isoformat(),
                "scopeEnd": self.cfg.scope_end.isoformat(),
                "snapshotDate": (self.cfg.snapshot_date or self.cfg.scope_start).isoformat(),
                "projects": len({p.project_code for p in data.plans}),
                "demandRows": len(expansion.demands),
                "gapMaterials": len(netting.shortage_by_material),
                "purchaseSuggestions": len(outputs.purchases),
                "productionSuggestions": len(outputs.productions),
                "exceptions": len(outputs.exceptions),
                "missingBomProjects": len(expansion.missing_bom),
                "roughDemand": rough_info,
                "elapsedSeconds": round(elapsed, 2),
                "counts": counts,
            }
            self._finish_run(run_id, "完成", summary, "")
            outcome.status = "完成"
            outcome.message = "运算完成，用时 %.1f 秒" % elapsed
            outcome.summary = summary
            outcome.counts = counts
            LOG.info("MRP 运算完成 run=%s 用时 %.1fs %s", run_no, elapsed, counts)
            return outcome

        except Exception as exc:  # 任何异常都要把批次置失败
            LOG.exception("MRP 运算失败 run=%s", run_no)
            self.db.rollback()
            message = str(exc) or exc.__class__.__name__
            try:
                self.db.execute(
                    "UPDATE dbo.mrp_run SET status=?, message=?, finished_at=? WHERE id=?",
                    ["失败", message[:1000], _dt.datetime.now(), run_id],
                )
                self.db.commit()
            except Exception:
                LOG.exception("标记批次失败时出错 run=%s", run_no)
            outcome.status = "失败"
            outcome.message = message
            raise

    # ------------------------------------------------------------ 粗需求
    def _export_rough_demand(self, run_no: str):
        """按本次 RunConfig.calc_version 计算粗需求并导出 Excel。"""
        try:
            self.paths.ensure()
            result = calculate_rough_demand(
                self.db, self.cfg, self.cfg.calc_version
            )
            output = os.path.join(
                self.paths.output_dir, "粗需求_%s.xlsx" % run_no
            )
            write_rough_workbook(output, {self.cfg.calc_version: result})
            warnings = list(dict.fromkeys(result.warnings))
            LOG.info(
                "粗需求导出完成 run=%s version=%s rows=%d warnings=%d -> %s",
                run_no, self.cfg.calc_version, len(result.rows),
                len(warnings), output,
            )
            info = {
                "ok": True,
                "calcVersion": self.cfg.calc_version,
                "output": output,
                "rows": len(result.rows),
                "warnings": warnings[:30],
                "warningCount": len(warnings),
            }
            return result, info
        except Exception as exc:
            LOG.exception("粗需求导出失败 run=%s", run_no)
            return None, {"ok": False, "error": str(exc)}

    def _persist_demands(self, run_id: str, rough_rows, fine_rows) -> int:
        """粗需求 + BOM 细需求写入 mrp_demand（按客户 machine_model 区分）。"""
        now = _dt.datetime.now()
        out = []
        seq = 0
        stamp = (self.cfg.snapshot_date or self.cfg.scope_start).strftime("%Y%m%d")

        def append_row(
            material_no: str,
            week_start: _dt.date,
            level: int,
            demand_type: str,
            demand_qty: float,
            parent_material_no: Optional[str],
            project_code: str,
            machine_model: str,
            bom_version: Optional[str],
            requirement_date: _dt.date,
            source_date,
            source_metric: str,
            process_stage: str,
            process_plant: str,
            cycle_weeks,
            plant_share,
            yield_rate,
            parent_qty,
            parent_date,
            source_qty,
        ) -> None:
            nonlocal seq
            if demand_qty <= 0:
                return
            seq += 1
            out.append([
                new_id(),
                run_id,
                "DEM-%s-%04d" % (stamp, seq),
                material_no,
                week_start,
                int(level),
                demand_type,
                round(demand_qty, 4),
                None,
                parent_material_no,
                project_code,
                machine_model,
                bom_version,
                requirement_date,
                now,
                source_date,
                source_metric,
                process_stage,
                process_plant,
                cycle_weeks,
                plant_share,
                yield_rate,
                parent_qty,
                parent_date,
                source_qty,
            ])

        for r in rough_rows:
            if r.demand_qty <= 0 or r.demand_date is None:
                continue
            if r.kind == "成品需求":
                material_no = "成品需求"
                parent_material_no = None
            else:
                material_no = (r.process_end_part or r.stage or r.project_code).strip()
                parent_material_no = r.parent_stage or None
            append_row(
                material_no,
                r.demand_date,
                r.level,
                r.kind,
                r.demand_qty,
                parent_material_no,
                r.project_code,
                r.machine_model or "",
                None,
                r.demand_date,
                r.source_date,
                r.source_metric or "",
                r.stage or "",
                r.process_plant or "",
                r.cycle_weeks,
                r.share,
                r.yield_rate,
                r.parent_qty,
                r.parent_date,
                r.source_qty,
            )

        for f in fine_rows:
            append_row(
                f.material_no,
                f.requirement_date,
                f.level,
                "BOM需求",
                f.demand_qty,
                f.parent_material_no,
                f.project_code,
                f.machine_model or "",
                f.bom_version or None,
                f.requirement_date,
                f.source_date,
                f.source_metric or "",
                f.process_stage or "",
                f.process_plant or "",
                None,
                None,
                None,
                f.parent_qty,
                f.parent_date,
                f.source_qty,
            )

        columns = [
            "id", "run_id", "demand_no", "material_no", "week_start",
            "level", "demand_type", "demand_qty", "source_plan_id",
            "parent_material_no", "project_code", "machine_model", "bom_version",
            "requirement_date", "created_at", "source_date",
            "source_metric", "process_stage", "process_plant",
            "cycle_weeks", "plant_share", "yield_rate", "parent_qty",
            "parent_date", "source_qty",
        ]
        if not out:
            return 0
        try:
            return self.db.insert_rows(
                "mrp_demand", columns, out, batch=self.cfg.insert_batch,
            )
        except Exception:
            # 旧库未补 machine_model 列时回退（不含客户字段）
            slim = [row[:11] + row[12:] for row in out]
            slim_cols = [c for c in columns if c != "machine_model"]
            return self.db.insert_rows(
                "mrp_demand", slim_cols, slim, batch=self.cfg.insert_batch,
            )

    # ------------------------------------------------------------ 批次
    def _next_run_no(self) -> str:
        stamp = _dt.date.today().strftime("%Y%m%d")
        prefix = "MRP%s-" % stamp
        existing = self.db.scalar(
            "SELECT COUNT(1) FROM dbo.mrp_run WHERE run_no LIKE ?", [prefix + "%"], default=0
        )
        seq = int(existing or 0) + 1
        for _ in range(999):
            candidate = "%s%03d" % (prefix, seq)
            hit = self.db.scalar(
                "SELECT COUNT(1) FROM dbo.mrp_run WHERE run_no = ?", [candidate], default=0
            )
            if not int(hit or 0):
                return candidate
            seq += 1
        return "%s%03d" % (prefix, int(time.time()) % 1000)

    def _insert_run(self, run_id: str, run_no: str, status: str) -> None:
        self.db.execute(
            """
            INSERT INTO dbo.mrp_run
                (id, run_no, calc_version, run_type, run_date, snapshot_date,
                 scope_start, scope_end, status, operator, project_scope,
                 started_at, message)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)
            """,
            [
                run_id, run_no, self.cfg.calc_version, self.cfg.run_type,
                _dt.datetime.now(), self.cfg.snapshot_date,
                self.cfg.scope_start, self.cfg.scope_end, status, self.cfg.operator,
                json.dumps(self.cfg.project_scope, ensure_ascii=False)
                if self.cfg.project_scope else None,
                _dt.datetime.now(), "",
            ],
        )
        self.db.commit()

    def _finish_run(self, run_id: str, status: str, summary: Dict[str, Any],
                    message: str) -> None:
        self.db.execute(
            "UPDATE dbo.mrp_run SET status=?, summary=?, message=?, finished_at=? WHERE id=?",
            [status, json.dumps(summary, ensure_ascii=False, default=str),
             message or "", _dt.datetime.now(), run_id],
        )
        self.db.commit()

    # ------------------------------------------------------------ 落库
    def _persist(self, run_id: str, demands, pool, netting, outputs) -> Dict[str, int]:
        now = _dt.datetime.now()
        counts: Dict[str, int] = {}

        # 1) 需求明细
        demand_ids: List[str] = []
        rows = []
        for idx, node in enumerate(demands, start=1):
            did = new_id()
            demand_ids.append(did)
            rows.append([
                did, run_id, "DEM-%s-%04d" % (self.cfg.snapshot_date.strftime("%Y%m%d"), idx),
                node.material_no, node.week_start, node.level, node.demand_type,
                round(node.demand_qty, 6), node.source_plan_id, node.parent_material_no or None,
                node.project_code or None, node.bom_version or None,
                node.requirement_date, now,
            ])
        counts["demand"] = self.db.insert_rows(
            "mrp_demand",
            ["id", "run_id", "demand_no", "material_no", "week_start", "level",
             "demand_type", "demand_qty", "source_plan_id", "parent_material_no",
             "project_code", "bom_version", "requirement_date", "created_at"],
            rows, batch=self.cfg.insert_batch,
        )

        # 2) 供给明细
        #    注意：id 必须在插入前就生成并**按 pool.lots 的下标记住**，
        #    不能让 SELECT 返回顺序来推算 —— SQL Server 不保证 SELECT 顺序，
        #    那样 pegging 的 supply_id 会错位到别的物料上。
        #    available_qty 记扣减后的余额（规划书：可用数量 = 扣除已分配后的可动用数量），
        #    supply_qty 保留原始供给量，两者配合 pegging 可完整还原扣减过程。
        supply_ids: List[str] = []
        rows = []
        for lot in pool.lots:
            sid = new_id()
            supply_ids.append(sid)
            rows.append([
                sid, run_id, lot.material_no, lot.week_start, lot.supply_type,
                round(lot.supply_qty, 6), round(lot.available_qty, 6),
                lot.source_ref or None, now,
            ])
        counts["supply"] = self.db.insert_rows(
            "mrp_supply",
            ["id", "run_id", "material_no", "week_start", "supply_type",
             "supply_qty", "available_qty", "source_ref", "created_at"],
            rows, batch=self.cfg.insert_batch,
        )

        # 3) 净需求扣减
        rows = [
            [new_id(), run_id, r.material_no, r.week_start, r.level,
             r.opening_inventory, r.gross_req_qty, r.supply_qty, r.net_req_qty,
             r.planned_order_qty, r.ending_inventory, r.shortage_qty]
            for r in netting.rows
        ]
        counts["netting"] = self.db.insert_rows(
            "mrp_netting",
            ["id", "run_id", "material_no", "week_start", "level", "opening_inventory",
             "gross_req_qty", "supply_qty", "net_req_qty", "planned_order_qty",
             "ending_inventory", "shortage_qty"],
            rows, batch=self.cfg.insert_batch,
        )

        # 4) 供需匹配（demand_id / supply_id 需要真实主键）
        #    supply_ids 是插入供给明细时按 pool.lots 下标记录的主键，
        #    不能用 SELECT 顺序推算（SQL Server 不保证顺序）。
        supply_id_by_index = supply_ids
        rows = []
        for peg in netting.pegging:
            if peg.demand_index >= len(demand_ids):
                continue
            if peg.supply_index >= len(supply_id_by_index):
                continue
            rows.append([
                new_id(), run_id, demand_ids[peg.demand_index],
                supply_id_by_index[peg.supply_index], peg.matched_qty,
                peg.match_type, now,
            ])
        counts["pegging"] = self.db.insert_rows(
            "mrp_pegging",
            ["id", "run_id", "demand_id", "supply_id", "matched_qty", "match_type", "matched_at"],
            rows, batch=self.cfg.insert_batch,
        ) if rows else 0

        # 5) 运算结果
        rows = [
            [new_id(), run_id, r.material_no, r.description or None, r.low_level_code,
             r.week_start, r.bucket_kind, r.gross_req_qty, r.on_hand_qty, r.in_transit_qty,
             r.supply_qty, r.gap_qty, r.suggested_qty, r.suggested_release_week,
             r.demand_week, r.parent_material_no or None, r.project_code or None,
             r.action_type or None, r.exception_code or None]
            for r in outputs.results
        ]
        counts["result"] = self.db.insert_rows(
            "mrp_result",
            ["id", "run_id", "material_no", "description", "low_level_code", "week_start",
             "bucket_kind", "gross_req_qty", "on_hand_qty", "in_transit_qty", "supply_qty",
             "gap_qty", "suggested_qty", "suggested_release_week", "demand_week",
             "parent_material_no", "project_code", "action_type", "exception_code"],
            rows, batch=self.cfg.insert_batch,
        )

        # 6) 采购建议
        rows = [
            [new_id(), p.suggestion_no, run_id, p.material_no, p.description or None,
             p.supplier or None, p.suggest_qty, p.suggest_week, p.required_week,
             p.gap_reason or None, p.status, None, None, None]
            for p in outputs.purchases
        ]
        counts["purchaseSuggestion"] = self.db.insert_rows(
            "mrp_purchase_suggestion",
            ["id", "suggestion_no", "run_id", "material_no", "description", "supplier",
             "suggest_qty", "suggest_week", "required_week", "gap_reason", "status",
             "confirmed_by", "confirmed_at", "remark"],
            rows, batch=self.cfg.insert_batch,
        ) if rows else 0

        # 7) 生产建议
        rows = [
            [new_id(), p.suggestion_no, run_id, p.material_no, p.description or None,
             p.process or None, p.suggest_qty, p.start_week, p.due_week,
             p.gap_reason or None, p.status, None, None, None]
            for p in outputs.productions
        ]
        counts["productionSuggestion"] = self.db.insert_rows(
            "mrp_production_suggestion",
            ["id", "suggestion_no", "run_id", "material_no", "description", "process",
             "suggest_qty", "start_week", "due_week", "gap_reason", "status",
             "confirmed_by", "confirmed_at", "remark"],
            rows, batch=self.cfg.insert_batch,
        ) if rows else 0

        # 8) 例外信息
        rows = [
            [new_id(), run_id, e.material_no or None, e.week_start,
             e.exception_code, e.severity, e.message or None, now]
            for e in outputs.exceptions
        ]
        counts["exception"] = self.db.insert_rows(
            "mrp_exception",
            ["id", "run_id", "material_no", "week_start", "exception_code",
             "severity", "message", "created_at"],
            rows, batch=self.cfg.insert_batch,
        ) if rows else 0

        self.db.commit()
        return counts


# ---------------------------------------------------------------- 便捷函数
def run_once(cfg: RunConfig, db_cfg: Optional[DbConfig] = None,
             paths: Optional[PathConfig] = None) -> RunOutcome:
    db_cfg = db_cfg or DbConfig.from_env()
    paths = paths or PathConfig()
    paths.ensure()
    with Database(db_cfg) as db:
        return MrpEngine(db, cfg, paths).run()
