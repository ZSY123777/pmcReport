# POI Service API 接口文档

## 基本信息

- **Base URL**: `http://localhost:8080/api`
- **返回格式**: JSON
- **字符编码**: UTF-8

## 统一返回格式

所有接口都遵循统一的返回格式：

```json
{
  "code": 200,
  "message": "操作成功",
  "data": {}
}
```

**字段说明：**
- `code`: 状态码，200表示成功，500表示失败
- `message`: 返回消息
- `data`: 返回数据，可能为对象、数组或null

---

## 测试接口

### 1. 健康检查

检查服务是否正常运行。

**接口地址：** `/test/health`

**请求方式：** GET

**请求示例：**
```bash
curl http://localhost:8080/api/test/health
```

**返回示例：**
```json
{
  "code": 200,
  "message": "操作成功",
  "data": "服务运行正常"
}
```

---

### 2. 获取服务信息

获取服务的基本信息。

**接口地址：** `/test/info`

**请求方式：** GET

**请求示例：**
```bash
curl http://localhost:8080/api/test/info
```

**返回示例：**
```json
{
  "code": 200,
  "message": "操作成功",
  "data": {
    "serviceName": "POI Service",
    "version": "1.0.0",
    "description": "轻量级POI处理服务"
  }
}
```

---

## Excel处理接口

### 3. 上传并读取Excel文件

上传Excel文件并读取其中的数据。

**接口地址：** `/excel/upload`

**请求方式：** POST

**Content-Type:** `multipart/form-data`

**请求参数：**

| 参数名 | 类型 | 必填 | 说明 |
|--------|------|------|------|
| file | File | 是 | Excel文件（.xlsx或.xls格式） |

**请求示例：**
```bash
curl -X POST -F "file=@test.xlsx" http://localhost:8080/api/excel/upload
```

**返回示例：**
```json
{
  "code": 200,
  "message": "文件上传成功",
  "data": [
    {
      "姓名": "张三",
      "年龄": "25",
      "邮箱": "zhangsan@example.com",
      "电话": "13800138001"
    },
    {
      "姓名": "李四",
      "年龄": "28",
      "邮箱": "lisi@example.com",
      "电话": "13800138002"
    }
  ]
}
```

**错误返回：**
```json
{
  "code": 500,
  "message": "只支持Excel文件格式(.xlsx, .xls)",
  "data": null
}
```

---

### 4. 导入Excel到数据库

导入Excel文件数据到数据库。

**接口地址：** `/excel/import`

**请求方式：** POST

**Content-Type:** `multipart/form-data`

**请求参数：**

| 参数名 | 类型 | 必填 | 说明 |
|--------|------|------|------|
| file | File | 是 | Excel文件（.xlsx或.xls格式） |

**请求示例：**
```bash
curl -X POST -F "file=@test.xlsx" http://localhost:8080/api/excel/import
```

**返回示例：**
```json
{
  "code": 200,
  "message": "导入成功，共 10 条数据",
  "data": [
    {
      "姓名": "张三",
      "年龄": "25",
      "邮箱": "zhangsan@example.com"
    }
  ]
}
```

---

### 5. 导出Excel文件

将数据导出为Excel文件。

**接口地址：** `/excel/export`

**请求方式：** POST

**Content-Type:** `application/json`

**请求参数：**

请求体为JSON数组，每个元素是一个对象，代表一行数据。

**请求示例：**
```bash
curl -X POST \
  -H "Content-Type: application/json" \
  -d '[
    {
      "姓名": "张三",
      "年龄": 25,
      "邮箱": "zhangsan@example.com",
      "电话": "13800138001"
    },
    {
      "姓名": "李四",
      "年龄": 28,
      "邮箱": "lisi@example.com",
      "电话": "13800138002"
    }
  ]' \
  http://localhost:8080/api/excel/export
```

**请求体示例：**
```json
[
  {
    "姓名": "张三",
    "年龄": 25,
    "邮箱": "zhangsan@example.com",
    "电话": "13800138001"
  },
  {
    "姓名": "李四",
    "年龄": 28,
    "邮箱": "lisi@example.com",
    "电话": "13800138002"
  },
  {
    "姓名": "王五",
    "年龄": 30,
    "邮箱": "wangwu@example.com",
    "电话": "13800138003"
  }
]
```

**返回结果：**

直接下载Excel文件（.xlsx格式）

**说明：**
- 如果请求体为空，将导出示例数据
- 对象的key将作为Excel的表头
- 所有数据将写入第一个工作表（Sheet1）

---

### 6. 下载Excel模板

下载Excel导入模板文件。

**接口地址：** `/excel/template`

**请求方式：** GET

**请求示例：**
```bash
curl -O http://localhost:8080/api/excel/template
```

**返回结果：**

直接下载Excel模板文件（.xlsx格式）

**模板说明：**

模板包含以下列：
- 姓名
- 年龄
- 邮箱
- 电话

---

## 错误码说明

| 错误码 | 说明 |
|--------|------|
| 200 | 请求成功 |
| 500 | 服务器内部错误 |

---

## 数据模型

### ExcelData（Excel数据实体）

```java
{
  "id": 1,                           // 主键ID
  "fileName": "test.xlsx",           // 文件名
  "filePath": "/upload/test.xlsx",   // 文件路径
  "sheetName": "Sheet1",             // 工作表名称
  "rowNum": 1,                       // 行号
  "colNum": 0,                       // 列号
  "cellValue": "张三",               // 单元格内容
  "createTime": "2024-01-01 12:00:00", // 创建时间
  "remark": "备注信息"               // 备注
}
```

---

## 使用示例

### JavaScript/Axios示例

#### 上传Excel文件
```javascript
const formData = new FormData();
formData.append('file', file);

axios.post('http://localhost:8080/api/excel/upload', formData, {
  headers: {
    'Content-Type': 'multipart/form-data'
  }
})
.then(response => {
  console.log(response.data);
})
.catch(error => {
  console.error(error);
});
```

#### 导出Excel文件
```javascript
const data = [
  {
    "姓名": "张三",
    "年龄": 25,
    "邮箱": "zhangsan@example.com",
    "电话": "13800138001"
  }
];

axios.post('http://localhost:8080/api/excel/export', data, {
  responseType: 'blob'
})
.then(response => {
  const url = window.URL.createObjectURL(new Blob([response.data]));
  const link = document.createElement('a');
  link.href = url;
  link.setAttribute('download', 'export.xlsx');
  document.body.appendChild(link);
  link.click();
})
.catch(error => {
  console.error(error);
});
```

### Java示例

#### 调用上传接口
```java
// 使用RestTemplate
RestTemplate restTemplate = new RestTemplate();
MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
body.add("file", new FileSystemResource(new File("test.xlsx")));

HttpHeaders headers = new HttpHeaders();
headers.setContentType(MediaType.MULTIPART_FORM_DATA);

HttpEntity<MultiValueMap<String, Object>> requestEntity = 
    new HttpEntity<>(body, headers);

String url = "http://localhost:8080/api/excel/upload";
Result result = restTemplate.postForObject(url, requestEntity, Result.class);
```

### Python示例

#### 上传Excel文件
```python
import requests

url = 'http://localhost:8080/api/excel/upload'
files = {'file': open('test.xlsx', 'rb')}
response = requests.post(url, files=files)
print(response.json())
```

#### 导出Excel文件
```python
import requests

url = 'http://localhost:8080/api/excel/export'
data = [
    {
        "姓名": "张三",
        "年龄": 25,
        "邮箱": "zhangsan@example.com",
        "电话": "13800138001"
    }
]

response = requests.post(url, json=data)
with open('export.xlsx', 'wb') as f:
    f.write(response.content)
```

---

## 注意事项

1. **数据库**：本项目使用SQL Server数据库，详细配置请查看 `SQL-Server配置说明.md`
2. **文件大小限制**：默认最大上传文件大小为50MB
3. **文件格式**：仅支持.xlsx和.xls格式
4. **字符编码**：建议使用UTF-8编码
5. **并发限制**：默认数据库连接池最大连接数为20
6. **超时时间**：文件上传请求超时时间建议设置为60秒以上

---

## 常见问题

### Q: 如何修改最大上传文件大小？
A: 修改 `application.yml` 中的配置：
```yaml
spring:
  servlet:
    multipart:
      max-file-size: 100MB
      max-request-size: 100MB
```

### Q: 如何处理大量数据的Excel导入？
A: 建议使用分批处理：
1. 读取Excel时使用流式处理
2. 数据库批量插入（MyBatis-Plus的批量插入功能）
3. 考虑使用异步处理

### Q: 如何自定义Excel样式？
A: 在 `ExcelServiceImpl` 中修改导出方法，使用POI的样式API设置：
```java
CellStyle style = workbook.createCellStyle();
style.setFillForegroundColor(IndexedColors.BLUE.getIndex());
style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
cell.setCellStyle(style);
```

---

## 更新日志

### v1.0.0 (2024-01-01)
- 初始版本发布
- 基础Excel上传、导出功能
- 数据库集成
- API接口实现

---

## 技术支持

如有问题，请查看：
1. 控制台日志
2. 数据库连接状态
3. 端口占用情况
4. 依赖是否完整

---

**文档更新时间**: 2024-12-17

