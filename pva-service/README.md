# PVA 原始表导入服务

与 `poi-service` 并列的独立后端，只负责把四份 Excel 写入 SQL Server：

| 页面上传位 | Excel 来源 | 表名 |
|---|---|---|
| DO工单WIP | DO工单wip*.xlsx | `PVA_DoWip` |
| OPO | OPO *.XLSX（各年度 sheet 一并导入） | `PVA_Opo` |
| RD库存 | RD库存*.xlsx | `PVA_RdInventory` |
| 工单WIP | WIP导出_*.xlsx（Sheet「工单WIP信息汇总」） | `PVA_Wip` |
| BOM清册 | `BOM清册_模板.xlsx` Sheet「BOM清册」23 列（含 Top PN / Parent PN / 描述） | `PVA_BomCatalog` |

按月表每行末尾写入 `UploadTime` 和 `VersionNo`（上传月 YYYYMM，如 `202608`），再次上传只替换当月。
BOM清册没有 `VersionNo`：不是按月传，再次上传整表替换。

## 启动

```bash
cd pva-service
mvn spring-boot:run
```

- 端口：`8082`
- 前缀：`/pva-api`
- 健康检查：http://localhost:8082/pva-api/health
- 数据库：**ProjMTR**（`10.168.0.104`）

前端开发代理：`/pva-api` → `http://localhost:8082`

## 建表

脚本见 `sql/PVA_原始表.sql`。WIP 重建见 `sql/PVA_Wip.sql`。BOM清册重建见 `sql/PVA_BomCatalog.sql`。在 **ProjMTR** 执行。
