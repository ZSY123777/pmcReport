---
name: sql-prod-patch
description: >-
  report 项目生产 SQL 约定：整文件必须可全量执行；增量 PATCH 只追加在最底部、带标题、幂等。
  写/改 poi-service/sql/**、*prod_release*.sql、建表/补列/扩列脚本时必须先读本 skill 并过检查清单。
  禁止启动自动 DDL（SchemaInitializer）；SQL 由用户手动在 BudgetDB 执行。
---

# 生产 SQL 约定（全量可跑 + 底部 PATCH）

## 何时必须执行

改下列任一内容前，先完整过本 skill 检查清单：

- `poi-service/sql/**`（尤其 `*_prod_release.sql`）
- 任何「给已上线库手动跑」的建表 / 补列 / `ALTER COLUMN` 脚本
- （不要再改 Java 启动建表；已删除 SchemaInitializer 自动执行）

## 双路径（都必须成立）

| 路径 | 谁用 | 怎么跑 |
|------|------|--------|
| **全量执行** | 新库 / 一键对齐 | **整文件从头到尾**一次跑完，必须成功 |
| **增量执行** | 已上线库只补本次 | 从最新 `-- ===== PATCH ...` **选到文件末尾** |

**全量可跑是硬要求**：写完 PATCH 后要在脑子里（必要时本地）核对——空库整文件执行、已有库再整文件执行，都不应因非幂等而报错失败。

## 文件结构（强制）

```
开头 PRINT 开始
├── 上半段：历史基线（CREATE IF NOT EXISTS 等）
├── PRINT 基线完成（提示：以下为增量）
├── PATCH …（可多个，越新越靠下；每条仍须幂等）
└── 仅在文件最末尾：PRINT 生产发布完成
```

## 核心约定

1. **整文件必须可全量执行**：基线 + 全部 PATCH 连在一起跑通（新库、重复跑都行）。
2. **增量 SQL 只允许追加在文件最底部**，禁止插进基线中间。
3. **`PRINT '…完成…'` 只能出现在文件真正末尾**；禁止打在中间后又继续加 SQL。
4. 已上线库若只跑本次变更：从最新 `-- ===== PATCH ...` 选中执行到文件末尾。
5. PATCH 与基线一样：**全部幂等**（`IF OBJECT_ID` / `IF COL_LENGTH` / `IF NOT EXISTS`），这样全量和增量都安全。

## PATCH 块写法

在文件最底部追加：

```sql
/* ============================================================
-- ===== PATCH YYYY-MM-DD[-字母]：一句话说明 =====
   全量：无需单独处理（整文件已含）
   增量：从本 PATCH 起选中执行到文件末尾
============================================================ */
-- 幂等 DDL …
GO
```

要求：

- 标题含日期；同日多批用 `-A` / `-B`
- 补列：`COL_LENGTH ... IS NULL` 再 `ADD`
- 扩宽：`COL_LENGTH ... IS NOT NULL` 再 `ALTER COLUMN`
- 建表：`OBJECT_ID ... IS NULL` 再 `CREATE`
- 索引：`IF NOT EXISTS (sys.indexes ...)` 再 `CREATE`
- `GO` 批次合法

## 与 Java SchemaInitializer

- **已废弃**：不要再维护启动时 `ApplicationRunner` 自动建表/补列。
- 结构变更**只改** `sql/*_prod_release.sql`（或对应 sql 文件），由用户手动在 **BudgetDB** 执行。
- **禁止**在启动流程里对库执行 DDL；**禁止**对 **MTRDB_V2** 执行任何业务建表（该库仅料号查询）。

## 写 SQL 前检查清单（必须过）

- [ ] **全量**：空库 / 已有库整文件执行在逻辑上都能过（全幂等）
- [ ] 本次是**追加底部 PATCH**，没有在基线中间夹塞
- [ ] 有清晰 `-- ===== PATCH … =====` 标题
- [ ] 文件中**只有一处**最终「生产发布完成」，且在最末尾
- [ ] 回复用户时同时说明两种跑法：
  - 全量：整文件执行
  - 增量：从哪个 PATCH 执行到末尾
- [ ] **没有**恢复/新增启动自动 DDL（SchemaInitializer）

## 禁止

- 写成「只能增量、整文件会炸」的脚本
- 在「完成」PRINT 之后又加无标题 SQL
- 裸 `ALTER` / 裸 `CREATE INDEX`（无存在性判断）
- NVARCHAR(MAX) 上建 UNIQUE 约束

## 示例

```sql
PRINT '========== OutTH 基线完成（以下为增量 PATCH） ==========';
GO

/* -- ===== PATCH 2026-07-15-B：业务字段放宽 MAX =====
   全量：整文件已含；增量：从此处执行到末尾 */
IF OBJECT_ID(N'dbo.out_th_detail', N'U') IS NOT NULL
    AND COL_LENGTH('dbo.out_th_detail', 'project') IS NOT NULL
    ALTER TABLE dbo.out_th_detail ALTER COLUMN project NVARCHAR(MAX) NULL;
GO

PRINT '========== OutTH 生产发布完成（文件末尾） ==========';
GO
```

参考：`poi-service/sql/out_th_prod_release.sql`。
