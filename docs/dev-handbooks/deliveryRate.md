# 交付达成率（smtDeliveryRate / pcbDeliveryRate）

> 两个入口共用同一套页面和接口，用 `kind=smt|pcb` 分开版本。盘点结果用 `kind=inventory`，见 [twInventoryBoard.md](./twInventoryBoard.md)。外协调料用 `kind=outsource`，见 [twOutsourceCoord.md](./twOutsourceCoord.md)。过期重检用 `kind=expiry`，见 [mpExpiryRecheck.md](./mpExpiryRecheck.md)。项目BOM清单用 `kind=projbom`，见 [mpProjectBom.md](./mpProjectBom.md)。需求管理用 `kind=reqmgmt`，见 [mpReqMgmt.md](./mpReqMgmt.md)。物料计划用 `kind=plancalc`，见 [mpPlanCalc.md](./mpPlanCalc.md)。下单与交期跟踪用 `kind=orderdlv`，见 [mpOrderDelivery.md](./mpOrderDelivery.md)。瓶颈物料看板用 `kind=bnboard`，见 [mpBottleneckBoard.md](./mpBottleneckBoard.md)。机种对应维护用 `kind=sapmodel`，见 [mpProjSapModel.md](./mpProjSapModel.md)。

| 项 | 内容 |
|----|------|
| pageKey | smtDeliveryRate、pcbDeliveryRate |
| 路由 | /smtDeliveryRate/ 、 /pcbDeliveryRate/ |
| 前端 | budget/src/pages/deliveryRate/ ，两个 main.js 只传 kind 和标题 |
| 后端 | poi-service `/deliveryRate` ，表 `delivery_rate_version` |
| 一句话 | 上传 Excel（含合并单元格、公式、多行表头），按版本看表；线上编辑另存新版本 |

## 约定

- 接受 .xlsx / .xlsm / .xls。只读第一张可见区域：从第一个有内容的单元格到最后一个，中间的空行、空列保留，隐藏行列跳过。整张表按 Excel 的行列原样显示，多行表头保留在上方，不挑一行当表头，不改格子里的字，不删空行。列宽和行高按 Excel。合并单元格按原位置跨行跨列。公式格取计算结果，不执行宏。有内容的列不超过 1024，行不超过 30000。筛选和排序在列标上，不写进 Excel 的表头格子。
- 上传和线上编辑都新增版本，不覆盖旧版本。版本号按 SMT、PCB 各自从 v1 递增。上传时把原文件整份留下。页面上的下载只拿这份原文件，文件名与上传时相同。线上编辑另存的版本、以及改存原文件之前的旧版本，没有原文件，点下载会提示。
- 整张表按 Excel 的行列和单元格样式显示：底色、字体、字号、粗体、对齐。筛选、排序用列上的图标，不写进表头格子。线上 Excel 用同一份样式、列宽和行高。
- 页面只留标题、版本、备注、上传；有版本时再出现下载，有表时再出现编辑和删除。列上的筛选和排序图标平时收起，鼠标移到该列或已启用时才显示。没有版本时中间只放上传。
- 菜单配置里名称是「交付达成率」，或分组名含 SMT 且名称含「达成率」，打开 SMT 页。分组名含 PCB 且名称含「达成率」，打开 PCB 页。
