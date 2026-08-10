# POI Service - 轻量级POI处理服务

## 项目介绍

这是一个基于Spring Boot的轻量级后端服务，主要用于处理Excel文件（POI）和数据库操作。

### 技术栈

- **Spring Boot 2.7.18** - 基础框架
- **MyBatis-Plus 3.5.3.1** - ORM框架
- **Apache POI 5.2.3** - Excel处理
- **SQL Server** - 数据库
- **Druid** - 数据库连接池
- **Lombok** - 简化Java代码
- **Hutool** - Java工具类库

### 主要功能

1. **Excel文件处理**
   - 上传并读取Excel文件
   - 导出Excel文件
   - 下载Excel模板
   - 导入Excel数据到数据库

2. **数据库操作**
   - 基于MyBatis-Plus的CRUD操作
   - 支持MySQL数据库
   - Druid连接池优化

3. **RESTful API**
   - 统一返回结果封装
   - 跨域支持
   - 异常处理

## 快速开始

### 1. 环境要求

- JDK 1.8+
- Maven 3.6+
- SQL Server 2012+ (支持SQL Server Express)

### 2. 数据库配置

执行 `sql/init_sqlserver.sql` 文件创建数据库和表：

**方式一：使用SSMS**
1. 打开SQL Server Management Studio
2. 打开 `sql/init_sqlserver.sql` 文件
3. 点击执行（F5）

**方式二：使用sqlcmd**
```cmd
sqlcmd -S localhost -U sa -P YourPassword123 -i sql\init_sqlserver.sql
```

### 3. 修改配置

编辑 `src/main/resources/application.yml`，修改数据库连接信息：

```yaml
spring:
  datasource:
    url: jdbc:sqlserver://localhost:1433;databaseName=poi_db;encrypt=true;trustServerCertificate=true
    username: sa
    password: your_password
```

> 💡 详细的SQL Server配置说明请查看 `SQL-Server配置说明.md`

### 4. 编译运行

```bash
# 进入项目目录
cd poi-service

# 编译项目
mvn clean package

# 运行项目
java -jar target/poi-service-1.0.0.jar

# 或者使用Maven运行
mvn spring-boot:run
```

### 5. 访问服务

服务启动后，访问地址：`http://localhost:8080/api`

## API接口

### 测试接口

#### 1. 健康检查

```
GET /api/test/health
```

#### 2. 服务信息

```
GET /api/test/info
```

### Excel处理接口

#### 1. 上传并读取Excel

```
POST /api/excel/upload
Content-Type: multipart/form-data

参数：file (Excel文件)
```

#### 2. 导入Excel到数据库

```
POST /api/excel/import
Content-Type: multipart/form-data

参数：file (Excel文件)
```

#### 3. 导出Excel

```
POST /api/excel/export
Content-Type: application/json

请求体：
[
  {
    "姓名": "张三",
    "年龄": 25,
    "邮箱": "zhangsan@example.com"
  }
]
```

#### 4. 下载Excel模板

```
GET /api/excel/template
```

## 项目结构

```
poi-service/
├── src/
│   └── main/
│       ├── java/
│       │   └── com/
│       │       └── poi/
│       │           ├── PoiServiceApplication.java    # 启动类
│       │           ├── config/                        # 配置类
│       │           │   └── CorsConfig.java           # 跨域配置
│       │           ├── common/                        # 通用类
│       │           │   └── Result.java               # 统一返回结果
│       │           ├── controller/                    # 控制器
│       │           │   ├── ExcelController.java      # Excel处理
│       │           │   └── TestController.java       # 测试接口
│       │           ├── service/                       # 服务层
│       │           │   ├── ExcelService.java
│       │           │   └── impl/
│       │           │       └── ExcelServiceImpl.java
│       │           ├── mapper/                        # 数据访问层
│       │           │   └── ExcelDataMapper.java
│       │           └── entity/                        # 实体类
│       │               └── ExcelData.java
│       └── resources/
│           ├── application.yml                        # 配置文件
│           └── mapper/                                # MyBatis XML
│               └── ExcelDataMapper.xml
├── sql/
│   └── init.sql                                       # 初始化SQL
├── pom.xml                                            # Maven配置
└── README.md                                          # 项目说明
```

## 使用示例

### 使用Postman测试

1. **测试健康检查**
   - 方法：GET
   - URL：`http://localhost:8080/api/test/health`

2. **上传Excel文件**
   - 方法：POST
   - URL：`http://localhost:8080/api/excel/upload`
   - Body：form-data，key为`file`，选择Excel文件

3. **导出Excel**
   - 方法：POST
   - URL：`http://localhost:8080/api/excel/export`
   - Body：raw JSON
   ```json
   [
     {
       "姓名": "张三",
       "年龄": 25,
       "邮箱": "zhangsan@example.com",
       "电话": "13800138000"
     },
     {
       "姓名": "李四",
       "年龄": 28,
       "邮箱": "lisi@example.com",
       "电话": "13800138001"
     }
   ]
   ```

### 使用curl测试

```bash
# 健康检查
curl http://localhost:8080/api/test/health

# 上传Excel
curl -X POST -F "file=@test.xlsx" http://localhost:8080/api/excel/upload

# 下载模板
curl -O http://localhost:8080/api/excel/template
```

## 扩展开发

### 添加新的实体类

1. 在 `entity` 包下创建实体类
2. 使用 `@TableName` 注解指定表名
3. 创建对应的 Mapper 接口

### 添加新的API接口

1. 在 `controller` 包下创建控制器
2. 使用 `@RestController` 和 `@RequestMapping` 注解
3. 返回统一的 `Result` 对象

## 注意事项

1. 默认端口为8080，可在配置文件中修改
2. 文件上传大小限制为50MB，可根据需要调整
3. 数据库连接池配置可根据实际情况优化
4. 生产环境请修改数据库密码和其他安全配置

## 许可证

MIT License

