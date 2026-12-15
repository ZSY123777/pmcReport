# -*- coding: utf-8 -*-
"""研发场景 MRP 物料核算 · 计算引擎。

本包只做**计算**，不含任何 Web 层；调用方有两种：

1. Java 侧 `com.pva.mrp.MrpEngineService` → `run_mrp.py`（子进程）
2. 命令行手工跑（排查数据用）

模块划分（与规划书第五章八组公式一一对应）：

    config      运行参数（版本、计划期、快照日、项目范围）
    db          SQL Server 连接与批量写入
    schema      读 sql/mrp_schema.sql 建表（唯一权威 DDL）
    cleaning    原始数据清洗（库存汇总行剔除等）
    readers     从库里读 6 张输入表
    routing     制程周期级联 + 按日良率
    expansion   BOM 展开与毛需求
    supply      供给池（库存 / 在途 / 计划订单）
    netting     净需求扣减 + 供需匹配 pegging
    suggestion  运算结果 / 采购建议 / 生产建议 / 例外信息
    engine      编排，一次 run 的全流程
"""

__version__ = "0.1.0"

CALC_VERSIONS = (
    "光学投产-DP",
    "瓶颈分配-物料",
    "6+6 组合执行版",
)

DEFAULT_CALC_VERSION = "6+6 组合执行版"
