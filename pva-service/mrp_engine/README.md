# 研发场景 MRP 物料核算 · 计算引擎（Python）

规划书：《研发场景MRP物料核算系统规划书_20261215》

本目录是 **全部计算逻辑** 的唯一落点。Java 侧（`pva-service/src/main/java/com/pva/mrp/`）
只负责调用、鉴权和结果查询，不实现任何业务公式。

## 目录

```
mrp_engine/
├─ run_mrp.py            命令行入口（Java 以子进程调用，stdout 只输出一行 JSON）
├─ requirements.txt      pyodbc + openpyxl
├─ sql/
│  └─ mrp_schema.sql     15 张表的唯一权威 DDL（Java/Python 都读这一份）
├─ mrp/
│  ├─ config.py          运行参数（版本 / 计划期 / 快照日 / 项目范围）
│  ├─ db.py              SQL Server 连接与批量写入
│  ├─ schema.py          执行建表脚本
│  ├─ cleaning.py        原始数据清洗（剔除物料号为空的工厂小计/全局合计行）
│  ├─ readers.py         读 6 张输入表 + 建低层码/子件索引
│  ├─ routing.py         制程周期级联 + 按日良率
│  ├─ expansion.py       BOM 展开与毛需求
│  ├─ supply.py          供给池（库存 / 在途 / 计划订单）
│  ├─ netting.py         净需求扣减 + 供需匹配 pegging
│  ├─ suggestion.py      运算结果 / 采购建议 / 生产建议 / 例外信息
│  └─ engine.py          全流程编排与落库
└─ tests/smoke.py        离线自测（不连库）
```

## 快速开始

```powershell
cd d:\new\pmcReport\pva-service\mrp_engine
python -m pip install -r requirements.txt

# 1. 建表（幂等，可反复执行）
python run_mrp.py init-schema

# 2. 自检（依赖 / DB / 表结构）
python run_mrp.py selfcheck

# 3. 清洗库存与在途 Excel（导入前必做）
python run_mrp.py clean --input "D:\测试下载\库存OPO.xlsx"

# 4. 跑一次运算
python run_mrp.py run --calc-version "6+6 组合执行版" --operator 张三
```

## 与规划书的对应

| 规划书条目 | 实现位置 |
|---|---|
| 5.2 原始数据清洗（剔除汇总行） | `cleaning.py` |
| 5.2 投产计划归集（只取 Plan Input） | `readers.load_plans` |
| 5.2 制程周期级联（正推 / 负周期 / 同阶取最大） | `routing.py` |
| 5.2 BOM 展开与毛需求 | `expansion.py` |
| 5.2 当周供给计算 | `supply.py` |
| 5.2 缺口计算（净需求 / pegging） | `netting.py` |
| 5.2 建议数量与下单周次 | `suggestion.py` |
| 5.2 替代料 / 真实用量（优先级 1 用量，&gt;1 为 0） | `bom_rules.real_usage_qty` + `expansion._children_of` |
| BOM 与计划 / 制程匹配（项目 / 机种=客户 / PCBA） | `bom_rules.bom_matches_context` |
| 5.1 三种运算版本 | `config.RunConfig.calc_version` + 前端选择 |
| 3.3 输出 9 张表 | `engine._persist` |

## 制程方向（容易读反，务必按这个理解）

制程参数表描述的是**从链起点向成品推进**的时序，规划书 5.2 规则 2 的示例：

```
2027/1/1  最上阶投产（周期 7 周）
2027/2/19 CB 投产 = 上阶产出可用日（周期 12 周）
2027/5/14 BOSA 投产
          …→ Module 出货
```

即 **`上阶` 在时间上更早，`Module` 这类成品位于链末端**。因此：

* `RoutingChain.offsets` 存的是「相对链起点」的绝对偏移，按 `offset(子) = offset(父) + 父周期` 正向累计；
* 而投产计划填的是**成品**的投产周，所以逐层展开时用相邻两层之差
  `偏移(子相对父) = offset(子) − offset(父)`（恒为负 = 子件提前），
  累加结果正好等于规则 6 的「成品需求周 − 下游各阶段周期累计」；
* 负周期（如 `-7`）按规则 3 处理：需求日 = 父阶投产日 + 自身周期；
* 同一大制程下多个制程端并行时，阶段周期只取组内最大值，不逐行累加；
* **外购件（厂内自制=否）不配制程**，需求周 = 父阶开工周；
  交期只影响「建议下单周次」，不把需求周提前，否则缺口会显示在物料还没真正需要的周。

## 两条关键不变量（测试已固化）

1. **后到的在途不能抵消更早的缺口**（在**同一计划期内**逐周滚动时成立）。
2. **计划期外的倒推需求不自动补缺口**。制程/交期把子件需求推到
   `scope_start`（默认「今天所在周」）之前时，需求明细仍会入库，但**不参与**
   净需求扣减；写入「需求逾期」例外，由 **PC 在投产计划里把数量挪到计划期内**
   再运算。期初库存入池周为 `min(快照周, 计划期首周)`，不会为这类需求前置库存。

## 测试

```powershell
# 8 个离线用例（不连库，改逻辑后先跑这个）
python -m tests.smoke

# 16 项真实数据库端到端校验（自动灌数据 → 运算 → 校验 → 清理）
python -m tests.e2e_db
```

`tests/e2e_db.py` 用 `ZZTEST_MRP` 前缀的测试数据，跑完会删除本次全部输出行
与输入行，不影响表结构和其它项目数据。

## 约定

* **stdout 只有一行 JSON**，Java 按行解析；日志走 stderr 与 `logs/mrp_engine.log`。
* 计划期外（早于 `scope_start`）的展开需求**不自动扣减**：记 `mrp_demand` +
  `mrp_exception`（需求逾期），投产侧由 PC 手工调整后再跑批次。
* 替代组内**不自动配比**：按 `alt_priority` 升序取一个，其余写入「替代组冲突」例外，
  由维护方在 BOM 里确认。
* 未维护良率的日期按 100% 处理；`0.6` 与 `60` 两种写法都能吃（≤1 视为小数）。
