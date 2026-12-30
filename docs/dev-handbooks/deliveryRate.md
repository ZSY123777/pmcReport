# 交付达成率（smtDeliveryRate / pcbDeliveryRate）

> 两个入口共用同一套页面和接口，用 `kind=smt|pcb` 分开版本。盘点结果用 `kind=inventory`，见 [twInventoryBoard.md](./twInventoryBoard.md)。外协调料用 `kind=outsource`，见 [twOutsourceCoord.md](./twOutsourceCoord.md)。过期重检用 `kind=expiry`，见 [mpExpiryRecheck.md](./mpExpiryRecheck.md)。项目BOM清单用 `kind=projbom`，见 [mpProjectBom.md](./mpProjectBom.md)。需求管理用 `kind=reqmgmt`，见 [mpReqMgmt.md](./mpReqMgmt.md)。物料计划用 `kind=plancalc`，见 [mpPlanCalc.md](./mpPlanCalc.md)。下单与交期跟踪用 `kind=orderdlv`，见 [mpOrderDelivery.md](./mpOrderDelivery.md)。这几页中间也按 PCB 达成率用 ONLYOFFICE 打开整本。瓶颈物料看板用 `kind=bnboard`，见 [mpBottleneckBoard.md](./mpBottleneckBoard.md)。机种对应维护用 `kind=sapmodel`，见 [mpProjSapModel.md](./mpProjSapModel.md)。

| 项 | 内容 |
|----|------|
| pageKey | smtDeliveryRate、pcbDeliveryRate |
| 路由 | /smtDeliveryRate/ 、 /pcbDeliveryRate/ |
| 前端 | budget/src/pages/deliveryRate/ ，SMT、PCB 以及盘点结果等七个入口打开 OnlyOffice |
| 后端 | poi-service `/deliveryRate` ，表 `delivery_rate_version`；打开整本走 pva-service `/oo-excel` |
| 一句话 | 上传 Excel，按版本用 ONLYOFFICE 看整本；编辑后另存新版本 |

## 约定

- 接受 .xlsx / .xlsm / .xls。上传仍按第一张表解析入库。中间用 ONLYOFFICE 打开整本，多张工作表用编辑器自己的页签切换。公式、合并单元格、样式、多行表头按 Excel 原样显示。
- 工具栏有可选的「默认展示的表」。选了之后打开该版本先停在这张表；换选另一张会重新打开并停在新表。这张表不在或已隐藏时，退回工作簿自己的活动表并提示。选择按页、按人记在本机，SMT 和 PCB 互不影响。不选则按工作簿自己的活动表打开。
- 有版本时中间只读打开。点「编辑」改成可编辑。保存后另存为新版本，不覆盖旧版本。取消后回到只读。
- 上传和线上编辑都新增版本。版本号按 SMT、PCB 各自从 v1 递增。上传时把原文件整份留下。页面上的下载只拿这份原文件，文件名与上传时相同。OnlyOffice 另存的新版本会留下这份工作簿，可以下载。改存原文件之前、且没有工作簿的旧版本，点下载会提示。
- 有原文件的版本用原文件打开；`.xls` 打开前转成 xlsx，下载仍给上传原件。没有原文件的旧版本用当时存下的表格生成一份工作簿再打开。
- ONLYOFFICE 未启用或打不开时，中间给出提示，上传、切版本、下载、删除仍可用。临时打开文件不进「Excel 在线编辑」列表。
- 页面只留标题、版本、默认展示的表、备注、上传；有版本时再出现下载，有表时再出现编辑和删除。没有版本时中间只放上传。
- 版本下拉里每条右侧显示上传时间。鼠标停在当前版本框上，提示这一版的上传时间。
- 菜单配置里名称是「交付达成率」，或分组名含 SMT 且名称含「达成率」，打开 SMT 页。分组名含 PCB 且名称含「达成率」，打开 PCB 页。
- 盘点结果、外协调料、过期重检、项目BOM清单、需求管理、物料计划、下单与交期跟踪，中间也按本页用 ONLYOFFICE 打开整本，并有可选的「默认展示的表」。版本下拉同样显示上传时间。版本仍按各自 kind 分开。
- 瓶颈物料看板、机种维护仍按原来的页面，不走这套 OnlyOffice。
