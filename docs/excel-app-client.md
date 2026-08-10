# Excel 用户端（整本工作簿存取）

与「需求计划」`demand_plan_data`、旧 `excel_files` 等业务**完全解耦**。服务端只负责把整本 `.xlsm/.xlsx/.xls` **原样**写入数据库，下载字节与上传一致（公式、合并、边框、底色、字体、单元格格式、VBA 等均在文件二进制内）。

## 1. 数据库

在 SQL Server（BudgetDB）执行：

`poi-service/sql/excel_app_document.sql`

表：`dbo.excel_app_document`（`file_data` 为 `VARBINARY(MAX)`）。

## 2. 后端 API（独立前缀）

| 方法 | 路径 | 说明 |
|------|------|------|
| POST | `/poi-api/excel-app/documents?docKey=&file=` | multipart 新增 |
| POST | `/poi-api/excel-app/documents/{docKey}/create-raw` | VBA 二进制新增 |
| PUT | `/poi-api/excel-app/documents/{docKey}/content` | multipart 覆盖 |
| PUT | `/poi-api/excel-app/documents/{docKey}/content/raw` | VBA 二进制覆盖 |
| GET | `/poi-api/excel-app/documents/{docKey}` | 元数据 |
| GET | `/poi-api/excel-app/documents` | 列表 |
| GET | `/poi-api/excel-app/documents/{docKey}/download` | 原样下载 |
| DELETE | `/poi-api/excel-app/documents/{docKey}` | 软删 |

默认开发地址：`http://localhost:8081/poi-api`（见 `application-dev.yml`）。

## 3. Excel 模板与宏

```text
templates/
  create_excel_app_client_template.py   # 生成 Excel用户端模板.xlsm
  inject_excel_app_vba.py               # 注入 modExcelAppClient.bas
  vba/modExcelAppClient.bas
```

步骤（先关闭已打开的同名工作簿）：

```powershell
cd d:\report\templates
python create_excel_app_client_template.py
python inject_excel_app_vba.py
```

### Sheet「用户端」

| 单元格 | 含义 |
|--------|------|
| D1 | API 根地址 |
| D2 | **主 docKey**（整本工作簿） |
| D3 | 操作人（可选） |
| D4 | 备注（新增可选） |
| D5–D8 | 查询后显示服务端元数据 |
| A 列左侧 | 操作按钮横向并排（刷新/全选/上传/下载等） |

四个按钮：**新增 / 修改 / 查询 / 删除** → 操作**整本**工作簿字节（不做解析，原样存取）。

### Sheet 白名单 + 勾选（仅「用户端」有按钮）

| 区域 | 作用 |
|------|------|
| **第 6 行 D–J** | 表头：文件表Sheet / 数据库Sheet / 说明 / 版本 / 最近上传时间 / 第一次上传时间 / 上传人 |
| **第 7–26 行 C–J** | 列表数据；C 列 `Y` 勾选，D 列 Sheet 名 |
| **刷新列表** | 对比文件表与数据库，填充说明与版本 |
| **上传选中** | 勾选行各存 `docKey__Sheet名` |
| **下载选中** | 按 E 列版本下载，**插入当前工作簿**新 Sheet |

业务 Sheet 上**无按钮**。

库中对应两条（示例 D2=`demo_workbook`）：

- `demo_workbook` — 整本
- `demo_workbook__业务数据A` — 仅 A 表快照
- `demo_workbook__业务数据B` — 仅 B 表快照

后续数据分析可对 `file_data` 做离线解析；**上传/下载链路不改写内容**。

### 进度提示

所有操作使用 Excel 左下角 **状态栏**（`Application.StatusBar`），例如：`Excel用户端：修改：正在上传 1.2 MB ...`。

### 查询行为

从服务端下载整本文件到 `%TEMP%` 并 **新窗口打开**，保证与库中字节一致；当前编辑中的文件不会被静默覆盖。

## 4. 部署注意

- 单文件上限 **50MB**（可在 `ExcelAppDocumentService.MAX_FILE_SIZE` 调整）。
- `docKey` 建议使用英文字母、数字、下划线，避免 URL 编码问题。
- 修改/新增前请先 **保存** 工作簿；宏使用 `SaveCopyAs` 打包当前磁盘上的副本。
- 需启用宏；WinHttp + ADODB.Stream（与需求计划宏相同环境要求）。

## 5. 与旧方案关系

| 项目 | 需求计划模板 | Excel 用户端 |
|------|--------------|--------------|
| 数据表 | `demand_plan_data` 等 | `excel_app_document` |
| API | `/demand-plan/*` 等 | `/excel-app/*` |
| 存什么 | 行级业务字段 + JSON | 整本工作簿二进制 |
| 用户端 | 各 Sheet 上传/下载变更 | 「用户端」四按钮 CRUD |

两套可并行；后端共用 `poi-service` 进程，代码包独立无交叉依赖。
