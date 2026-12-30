# 到料计划 · 上传存档与按 Sheet 释放

> 页面：`/pvaArrivalPlanArchive/` · pageKey `pvaArrivalPlanArchive`

## 存储位置

上传的文件原样落盘在 **`pva-service/data/arrival-plan-archive/`**（可用环境变量
`ARRIVAL_PLAN_ARCHIVE_DIR` 改）：

| 文件 | 说明 |
|---|---|
| `{32位id}.xlsx` | 上传的原始 Excel，**按原字节保存**，样式/公式/合并/图表全在 |
| `index.json` | 存档索引：文件名、大小、上传人、时间、Sheet 名单 |
| `permissions.json` | Sheet 释放配置：`存档id → 采购名 → 允许的 Sheet 列表` |

当前已存：`aa51a6debb6d468ebb6f9c896e5dddd2.xlsx`（TOP7 瓶颈明细汇总.xlsx，9.2MB，13 个 Sheet）。

## 为什么不用 WPS / Luckysheet / 飞书

| 方案 | 问题 |
|---|---|
| WPS Web 插件 | 需企业授权 + 数据托管在金山云，成本/供应商信息外流；内网也无法访问 |
| Luckysheet（`viewer.html` 老方案） | 依赖 `cdn.jsdelivr.net`，**内网打不开直接白屏** |
| 飞书在线表 | 换链接就废，每次都要重新授权（实测跨 spreadsheet copySheet 不支持） |

本方案用 **POI 服务端渲染 HTML**（`ArrivalPlanSheetHtmlRenderer`）：
颜色、边框、字号、粗体、对齐、底色、合并单元格、列宽、行高全部还原，
**不依赖任何外网资源**，内网直开。

## 使用流程

1. **上传**：页面左上「上传 Excel 存档」（权限同 `PvaUploadAccess`：赵永晓 / 王月娟 / admin）
2. **配置释放**：点某行的「释放配置」，给每个采购勾选能看的 Sheet
3. **采购查看**：登录后只列出被释放的存档与 Sheet，点 Sheet 名在弹窗里原样查看
4. **下载**：管理员/上传人拿整表；采购下载也是整表（按 Sheet 授权，不再裁行）

## 接口

| 方法 | 路径 | 说明 |
|---|---|---|
| GET | `/arrival-plan-archive/scope` | 能否上传、是否管理员 |
| GET | `/arrival-plan-archive/list` | 列表（已按 Sheet 授权过滤，含 `visibleSheets` / `canManage`） |
| POST | `/arrival-plan-archive/upload` | 上传 xlsx。本簿公式保留；链接本地或其它工作簿的公式改成缓存值。视图全部同步完才算完成 |
| GET | `/arrival-plan-archive/{id}/sheet?name=xxx` | **HTML 原格式预览**（未授权的 Sheet 返回 403） |
| GET | `/arrival-plan-archive/{id}/file?download=true` | 下载原始 xlsx |
| GET | `/arrival-plan-archive/{id}/permissions` | 读取释放配置（上传人/管理员） |
| POST | `/arrival-plan-archive/{id}/permissions` | 保存释放配置：`{ grants: { "张三": ["SheetA"] } }` |
| GET | `/arrival-plan-archive/{id}/revision` | 总表版本；汇总页/个人页据此自动刷新；`mc=1` 时返回 MC 视图版本 |
| GET | `/arrival-plan-archive/{id}/submit-logs` | 提交记录：谁、何时、哪一行哪一格从什么改成什么（上传人/管理员） |
| POST | `/arrival-plan-archive/{id}/kit-rate` | 生成齐套率：按项目×周，木桶取最短，写进总表新 sheet「齐套率」（上传人/管理员） |
| DELETE | `/arrival-plan-archive/{id}` | 删除存档（同时清理权限） |

## TOP7瓶颈明细MC填写（pvaArrivalPlanMc）

页面 `/pvaArrivalPlanMc/`，MC 专用入口。结构是「基表 + 每人一份增量」：

| 层 | 内容 | 谁能写 |
|---|---|---|
| 基表 | 上传总表的「RD瓶颈（汇总)」基础包，只读 | 没人直接改 |
| 增量 | 每 MC 一份 `mc-overlay/{存档}/{人}.xlsx`：贴的行（`__MC行` sheet）+ 导入的 sheet | 只有本人 |
| 合并视图 | 基表 + 按名单叠加全部增量（`mc-merge/` 缓存） | 系统自动 |
| 采购视图 | 从合并视图按采购列裁行（OwnerViewService 入口统一走 mergedOrRaw） | 系统自动 |

- 冲突不可能发生：两人同时保存各写各的增量文件；合并视图重建只叠加小增量，秒级。
- MC 保存基线 = `mc-view/{存档}/{人}.xlsx`（打开时下发的视图）；基表区（行 ≤ 基表末行）任何改动 → 整次拒绝。
- 管理员/上传人在汇总页保存 = **固化**：基于合并视图按格合并，结果成为新总表，增量清空。
- 采购保存只把「相对合并视图的格子改动」写回总表基表，MC 行不固化。
- 上传总表时：本簿公式保留；链接本地/其它工作簿的公式转成缓存值。
- 接口：`GET /onlyoffice/{id}/config|download|callback` 均支持 `mc=1`；`revision?mc=1` 返回 max(基表 mtime, 本人视图 mtime)。

## 齐套率算法

汇总表两种布局都支持：

- **列式（新表）**：两组周列，第一组=分配前/用量（分母），第二组=分配后（分子）。
- **行式（旧表）**：一组周列，行类型列标「分配前 / 分配后」成对出现，按料号组求和。

单料单周齐套率 =（需求 + min(0, 分配后)）/ 需求，分配后 ≥ 0 即 100%；
项目取组内最短料（木桶）；输出 sheet「齐套率」：项目 | 整体齐套率 | 各周。

## 保存顺序

1. 采购在个人页改完并保存，只合并本人行进总表。
2. 汇总页若正开着，发现总表版本变了先藏起表格，等汇总视图同步完再显示最新内容。
3. 管理员可以改整表，但保存时只把「相对打开时基线改过的格子」写回当前总表，避免用打开时的旧整表把采购刚保存的格子盖掉。
4. 汇总页展开文件可看提交记录。

## 权限模型

| 角色 | 能看到 |
|---|---|
| 管理员（赵永晓 / 王月娟 / 孙静 / admin） | 全部存档、全部 Sheet |
| 上传人 | 自己上传的存档全部 Sheet；可配置释放、可删除 |
| 采购 | 只有被显式勾选的 Sheet，未勾选连存档都不出现在列表里 |

授权校验在**后端**完成（`/sheet` 接口查 `permissions.json`），前端拿不到未授权的数据。

## 配置

```yaml
pva:
  arrival-plan-archive:
    directory: ${ARRIVAL_PLAN_ARCHIVE_DIR:./data/arrival-plan-archive}
    max-size-mb: ${ARRIVAL_PLAN_ARCHIVE_MAX_MB:120}
    permissions-file: ${ARRIVAL_PLAN_ARCHIVE_PERM:permissions.json}
```

## 测试

```bash
cd pva-service
mvn -o test -Dtest='ArrivalPlanArchive*Test,ArrivalPlanSheetHtmlRendererTest'
```

`ArrivalPlanSheetHtmlRendererTest` 会用 **真实的 9.2MB 存档文件**验证：
13 个 Sheet 正确识别、合并单元格保留、列宽输出、表头文字正确、无脚本注入、隐藏行生效。

## 已知限制

- **不渲染图片、图表、条件格式、数据条**（需要把 OOXML 完整搬到浏览器）。
  这些内容请用「下载」在 Excel/WPS 里看。
- 单个 Sheet 最多渲染 3000 行（`MAX_ROWS`），超出部分不显示。
- 当前是**只读**：采购不能在页面上改值或加行。如需在线编辑回写，需要另做编辑层。
- Sheet 名必须完全匹配（含全角括号等），配置时从下拉里选即可。