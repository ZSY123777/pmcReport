# 通用报表列设置功能说明

## 📋 功能概述

这是一个通用的报表列设置和分组功能，支持多个报表类型复用。目前支持：
- `materialCost` - 物料成本报表
- `budget` - 预算报表
- 其他报表类型可以轻松扩展

## 🗄️ 数据库表

**表名**: `report_column_settings`

**字段说明**:
- `id` - 主键ID
- `report_type` - 报表类型（如：materialCost、budget等）
- `user_id` - 用户ID（预留，目前为null表示全局设置）
- `selected_columns` - 选中的列（JSON数组）
- `column_groups` - 列分组（JSON数组）
- `current_group_id` - 当前选中的分组ID
- `created_at` - 创建时间
- `updated_at` - 更新时间

**索引**:
- `idx_report_column_settings_report_type` - 报表类型索引
- `idx_report_column_settings_user_id` - 用户ID索引
- `idx_report_column_settings_unique` - 唯一索引（report_type + user_id）

## 📝 创建数据库表

执行SQL脚本：
```sql
-- 文件位置：poi-service/sql/create_report_column_settings_table.sql
```

## 🔧 后端接口

### 1. 通用接口（推荐）

**保存设置**:
```
POST /poi-api/report/settings/{reportType}
Content-Type: application/json

{
  "selectedColumns": ["列1", "列2", ...],
  "columnGroups": [
    {
      "id": "分组ID",
      "name": "分组名称",
      "description": "分组说明",
      "columns": ["列1", "列2", ...]
    }
  ],
  "currentGroupId": "all" 或 "分组ID"
}
```

**加载设置**:
```
GET /poi-api/report/settings/{reportType}
```

### 2. 物耗报表专用接口（向后兼容）

**保存设置**:
```
POST /poi-api/materialCost/settings
```

**加载设置**:
```
GET /poi-api/materialCost/settings
```

## 💻 前端使用

### 方式1：使用通用接口（推荐）

```javascript
import { saveReportColumnSettings, getReportColumnSettings } from '../api/poi'

// 保存设置
const settings = {
  selectedColumns: ['列1', '列2'],
  columnGroups: [...],
  currentGroupId: 'all'
}
await saveReportColumnSettings('materialCost', settings)

// 加载设置
const settings = await getReportColumnSettings('materialCost')
```

### 方式2：使用物耗报表专用接口（向后兼容）

```javascript
import { saveMaterialCostSettings, getMaterialCostSettings } from '../api/poi'

// 保存设置
await saveMaterialCostSettings(settings)

// 加载设置
const settings = await getMaterialCostSettings()
```

## 🆕 在其他报表中使用

### 1. 在API文件中添加通用接口调用

```javascript
// budget/src/pages/budget/api/poi.js
export function saveBudgetColumnSettings(settings) {
  return saveReportColumnSettings('budget', settings)
}

export function getBudgetColumnSettings() {
  return getReportColumnSettings('budget')
}
```

### 2. 在页面中使用

```javascript
import { saveBudgetColumnSettings, getBudgetColumnSettings } from '../api/poi'

// 保存设置
const saveSettings = async () => {
  const settings = {
    selectedColumns: selectedColumnProps.value,
    columnGroups: columnGroups.value,
    currentGroupId: currentGroupId.value
  }
  await saveBudgetColumnSettings(settings)
}

// 加载设置
const loadSettings = async () => {
  const settings = await getBudgetColumnSettings()
  if (settings && settings.data) {
    selectedColumnProps.value = settings.data.selectedColumns || []
    columnGroups.value = settings.data.columnGroups || []
    currentGroupId.value = settings.data.currentGroupId || 'all'
  }
}
```

## 📦 后端代码结构

```
poi-service/
├── sql/
│   └── create_report_column_settings_table.sql  # 数据库表脚本
├── src/main/java/com/poi/
│   ├── entity/
│   │   └── ReportColumnSettings.java            # 实体类
│   ├── mapper/
│   │   └── ReportColumnSettingsMapper.java      # Mapper接口
│   ├── service/
│   │   └── ReportColumnSettingsService.java     # 服务接口
│   ├── service/impl/
│   │   └── ReportColumnSettingsServiceImpl.java # 服务实现
│   └── controller/
│       └── ReportColumnSettingsController.java  # 控制器
```

## ✅ 特性

1. **通用性**: 支持多个报表类型，通过 `reportType` 区分
2. **向后兼容**: 保留了物耗报表的专用接口
3. **扩展性**: 可以轻松添加新的报表类型
4. **降级方案**: 前端支持后端失败时自动降级到 localStorage
5. **多用户支持**: 预留了 `user_id` 字段，未来可以支持多用户

## 🔄 报表类型常量

建议在代码中定义报表类型常量：

```java
// 后端
private static final String REPORT_TYPE_MATERIAL_COST = "materialCost";
private static final String REPORT_TYPE_BUDGET = "budget";
```

```javascript
// 前端
export const REPORT_TYPES = {
  MATERIAL_COST: 'materialCost',
  BUDGET: 'budget'
}
```

