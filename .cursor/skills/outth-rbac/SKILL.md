---
name: outth-rbac
description: >-
  OutTH（外发泰国台账）角色权限约定：对外只暴露 PMC / 物料管理员；
  超级管理员不露角色、默认全有、选人/名单查不到。改 OutTH 权限、说明书、
  授权弹窗、pageAdminMe、用户列表过滤时必须遵循。
---

# OutTH 角色权限（RBAC）

## 硬性约定（原文）

超级管理员的角色就不要露出来的，统一默认全有。

而且别人也查不到超级管理员这个用户。

## 对外可见角色

| 角色 | 说明 |
|------|------|
| **PMC** | 新增物料、建单、查列表、拆合单、删除；报关/暂时无法出口只读 |
| **物料管理员** | 建单、改状态、扩展录入、重点待办、维护清单、导出、拆合单等；**无**「新增物料」页；**不可删** |

操作说明书「角色权限」用**表格**写清上表能力对照；**不要**给「超级管理员」单独开列。

「业务逻辑」节说明物料/表单/单号关系、字段分工、状态前置条件、合拆删规则；与操作步骤（怎么做）分开写。

OutTH 页面提示：因纸金暖调与 Element **warning（橙）** 相近，校验/拦截类 tip 统一用 **`ElMessage.error`**（及确认框 `type: 'error'`），勿再用 `ElMessage.warning`。

## 编辑权限（不限创建人）

编辑/改紧急程度等**一律按角色**，禁止「只能编辑自己创建」：

| 操作 | 角色 |
|------|------|
| 编辑表单明细 / 表单紧急程度 | PMC、物料管理员（结案除外） |
| 编辑无表单物料 | PMC（结案除外） |
| 扩展录入、改状态 | 物料管理员 |

实现上：`canOperateForm` / `canOperateRow` 只看角色与结案状态，**不要**比对 `createdBy`。

## 超级管理员（对内实现，对外不露）

| 项 | 要求 |
|----|------|
| **身份来源** | 文件库 `manager-usernames` / bootstrap / 内置「管理员」等（`FileVaultAuthService.isManager`） |
| **能力** | **默认全有**（含新增物料、删除、改状态、扩展录入、权限管控等），不依赖 `out_th_page_admin` 角色行 |
| **UI / 说明书** | **不出现**「超级管理员」角色名、角色列、角色标签；权限管控入口只对具备该能力的账号显示，文案用「权限管控」而非角色名 |
| **名单** | `out_th_page_admin` 列表、授权选人、文件库 ACL 选人、`listUsers` 等 **一律过滤** `isManager` / `isHiddenFromAclPicker` |
| **不可授权** | 禁止把超管账号写入本页角色表；提示勿写「超级管理员」字样 |

## 实现锚点

| 位置 | 注意 |
|------|------|
| `OutThServiceImpl.getPageAdminMe` | `can*` 对超管全开；`roleCode`/`roleLabel` 超管留空 |
| `FileVaultAuthServiceImpl.isHiddenFromAclPicker` | 对 `isManager` 账号隐藏 |
| `FileVaultAuthServiceImpl.listUsers` | 不返回隐藏账号 |
| `FormGuideDialog.vue` 角色表 | 仅 PMC / 物料管理员两列；壳层对齐机种产销说明书（放大/拖拽/目录分组） |
| `FormGuideDialog.vue` 结构 | 导图 → 区块 → 角色/对象/字段/状态（表）→ 怎么做（表+定位） |
| `OutTH.vue` 权限管控弹窗 | 候选人与名单再滤一遍兜底 |

## 改权限时检查清单

- [ ] 说明书表格未出现「超级管理员」列/行
- [ ] 超管 `canCreateMaterial` / `canManage` / `canDelete` / `canAccessTodo` 等为全有
- [ ] 选人、授权名单、用户列表 API 查不到超管用户名
- [ ] 用户可见文案优先写「权限管控」，避免宣传「超级管理员」角色
- [ ] 编辑能力不按创建人限制；文案勿再出现「只能编辑自己创建」
