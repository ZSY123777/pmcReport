# 各页开发手册（索引）

**约定：每个 MPA 业务页必须有一份开发手册**，文件名与 `vue.config.js` / 门户 `pageKey` 对齐：

```
docs/dev-handbooks/<pageKey>.md
```

改某页产品规则、权限、异步、校验口径时，**同步回写**对应手册；不要只留在聊天记录。

新建 MPA 页时：复制 [`_TEMPLATE.md`](./_TEMPLATE.md) → `<pageKey>.md`，填落点与权限，并在本索引登记。

冲突时以**当前代码**为准，并回写手册。

---

## 全页清单

### 壳与系统

| pageKey | 手册 | 说明 |
|---------|------|------|
| main | [main.md](./main.md) | 管理中心 |
| userManage | [userManage.md](./userManage.md) | 账号 / OutTH 角色 |
| accessMatrix | [accessMatrix.md](./accessMatrix.md) | 权限矩阵（角色/人员×菜单） |
| permReport | [permReport.md](./permReport.md) | 权限报表（角色组/角色/人员 × 三级菜单） |
| botNotify | [botNotify.md](./botNotify.md) | 机器人配置 |
| deployVersion | [deployVersion.md](./deployVersion.md) | 版本中控 |
| sysRecords | [sysRecords.md](./sysRecords.md) | 系统记录中心 |
| scheduledTasks | [scheduledTasks.md](./scheduledTasks.md) | 定时任务一览 |
| fileVault | [fileVault.md](./fileVault.md) | 文件库登录与库 |
| scriptVault | [scriptVault.md](./scriptVault.md) | 宏 Excel 版本库 |
| macroInject | [macroInject.md](./macroInject.md) | 宏注入工具 |
| mtrMirrorProject | [mtrMirrorProject.md](./mtrMirrorProject.md) | 项目关系副本查询 |
| mtrMirrorBasic | [mtrMirrorBasic.md](./mtrMirrorBasic.md) | 物料基础副本查询 |
| mtrMirrorMpn | [mtrMirrorMpn.md](./mtrMirrorMpn.md) | 制造商料号副本查询 |
| mtrMirrorRevs | [mtrMirrorRevs.md](./mtrMirrorRevs.md) | 物料版本副本查询 |
| agentCommand | [agentCommand.md](./agentCommand.md) | Agent 调试 |

### 数据与计划

| pageKey | 手册 | 说明 |
|---------|------|------|
| budget | [budget.md](./budget.md) | 预算总览 |
| materialCost | [materialCost.md](./materialCost.md) | 月度物耗 |
| smtDeliveryRate | [deliveryRate.md](./deliveryRate.md) | SMT 交付达成率 |
| mpExpiryRecheck | [mpExpiryRecheck.md](./mpExpiryRecheck.md) | 过期重检 |
| mpProjectBom | [mpProjectBom.md](./mpProjectBom.md) | 项目BOM清单 |
| mpProjSapModel | [mpProjSapModel.md](./mpProjSapModel.md) | 机种维护 |
| mpReqMgmt | [mpReqMgmt.md](./mpReqMgmt.md) | 需求管理 |
| mpPlanCalc | [mpPlanCalc.md](./mpPlanCalc.md) | 物料计划 |
| mpOrderDelivery | [mpOrderDelivery.md](./mpOrderDelivery.md) | 下单与交期跟踪 |
| mpBottleneckBoard | [mpBottleneckBoard.md](./mpBottleneckBoard.md) | 瓶颈物料看板 |
| pcbDeliveryRate | [deliveryRate.md](./deliveryRate.md) | PCB 达成率 |
| twInventoryBoard | [twInventoryBoard.md](./twInventoryBoard.md) | 盘点结果 |
| twOutsourceCoord | [twOutsourceCoord.md](./twOutsourceCoord.md) | 外协调料 |
| mtrPartQuery | [mtrPartQuery.md](./mtrPartQuery.md) | 料号查询 |
| rdDemandShare | [rdDemandShare.md](./rdDemandShare.md) | RD 需求汇总（共享目录） |
| lplan | [lplan.md](./lplan.md) | 物料总需求 |
| demandPlan | [demandPlan.md](./demandPlan.md) | 产销表（线上） |
| outTH | [outTH.md](./outTH.md) | 外发泰国 |
| order | [order.md](./order.md) | 订单管理 |

### 脚本与工具

| pageKey | 手册 | 说明 |
|---------|------|------|
| bottleneck | [bottleneck.md](./bottleneck.md) | 瓶颈集成 |
| modelProdSales | [modelProdSales.md](./modelProdSales.md) | 机种产销（细则较全） |
| allocate | [allocate.md](./allocate.md) | Allocate / TUV |
| bomCalc | [bomCalc.md](./bomCalc.md) | 替代组分组 |
| gapSwap | [gapSwap.md](./gapSwap.md) | GAP Swap |
| arrivePlanFill | [arrivePlanFill.md](./arrivePlanFill.md) | 到料计划展开 |
| webFetch | [webFetch.md](./webFetch.md) | 工单统计批量 |
| webFetch2 | [webFetch2.md](./webFetch2.md) | 工单制程批量 |
| workOrderFetch | [workOrderFetch.md](./workOrderFetch.md) | 工单 FormID |

### 项目价值分析（PVA）

| pageKey | 手册 | 说明 |
|---------|------|------|
| pvaDashboard | [pvaDashboard.md](./pvaDashboard.md) | 看板 |
| pvaUpload | [pvaUpload.md](./pvaUpload.md) | 原始表上传 |
| pvaAutoFetch | [pvaAutoFetch.md](./pvaAutoFetch.md) | 自动抓取 |
| pvaReport | [pvaReport.md](./pvaReport.md) | 库查询 |
| pvaProjectList | [pvaProjectList.md](./pvaProjectList.md) | 项目清单 |
| pvaInventoryEdit | [pvaInventoryEdit.md](./pvaInventoryEdit.md) | SAP 库存维护 |
| pvaInventoryExport | [pvaInventoryExport.md](./pvaInventoryExport.md) | SAP 库存导出 |
| pvaBottleneckDetail | [pvaBottleneckDetail.md](./pvaBottleneckDetail.md) | 瓶颈明细 |
| pvaOoExcel | [pvaOoExcel.md](./pvaOoExcel.md) | Excel 在线编辑（ONLYOFFICE） |
| pvaDemandSummary | [pvaDemandSummary.md](./pvaDemandSummary.md) | RD 需求汇总 |
| pvaProdDemandPlan | [pvaProdDemandPlan.md](./pvaProdDemandPlan.md) | 投产需求计划 |

---

## 手册最低要求

每份至少包含：

1. **落点**：前端目录、后端包/前缀、pageKey、路由  
2. **权限**：谁能进、普通 vs 管理、超管是否无限制  
3. **会话硬约定**：空值语义、禁假数据、异步/刷新、列表归属等  
4. **改页检查清单**  
5. **修订记录**

细则可从薄到厚：先骨架，会话里敲定规则后立刻补进「会话硬约定」。

---

## 相关

- [项目架构入门](../项目架构入门.md)
- 机种产销文档目录：[model-prod-sales/](../model-prod-sales/README.md)
- 机种产销速查：[model-prod-sales/model-prod-sales.md](../model-prod-sales/model-prod-sales.md)（指向本目录正式手册）
- Cursor 规则：`.cursor/rules/page-dev-handbook.mdc`
