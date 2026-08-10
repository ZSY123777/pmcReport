# SQL Server 数据库配置说明

## 一、SQL Server连接配置

本项目已配置为使用SQL Server数据库。

### 1. 数据库配置信息

在 `src/main/resources/application.yml` 中配置：

```yaml
spring:
  datasource:
    driver-class-name: com.microsoft.sqlserver.jdbc.SQLServerDriver
    url: jdbc:sqlserver://localhost:1433;databaseName=poi_db;encrypt=true;trustServerCertificate=true
    username: sa
    password: YourPassword123
```

### 2. 配置参数说明

| 参数 | 说明 | 示例值 |
|------|------|--------|
| localhost | SQL Server服务器地址 | localhost 或 192.168.1.100 |
| 1433 | SQL Server端口号 | 默认1433 |
| databaseName | 数据库名称 | poi_db |
| username | 用户名 | sa |
| password | 密码 | 你的密码 |
| encrypt | 是否加密连接 | true |
| trustServerCertificate | 信任服务器证书 | true |

### 3. 修改配置

根据你的实际环境修改以下内容：

```yaml
# 示例1：本地SQL Server
url: jdbc:sqlserver://localhost:1433;databaseName=poi_db;encrypt=true;trustServerCertificate=true
username: sa
password: YourPassword123

# 示例2：远程SQL Server
url: jdbc:sqlserver://192.168.1.100:1433;databaseName=poi_db;encrypt=true;trustServerCertificate=true
username: your_username
password: your_password

# 示例3：SQL Server Express（命名实例）
url: jdbc:sqlserver://localhost\\SQLEXPRESS;databaseName=poi_db;encrypt=true;trustServerCertificate=true
username: sa
password: YourPassword123

# 示例4：不使用加密连接（不推荐生产环境）
url: jdbc:sqlserver://localhost:1433;databaseName=poi_db;encrypt=false
username: sa
password: YourPassword123
```

## 二、初始化数据库

### 方式一：使用SQL Server Management Studio (SSMS)

1. 打开SSMS，连接到SQL Server
2. 点击"新建查询"
3. 打开 `sql/init_sqlserver.sql` 文件
4. 复制所有内容到查询窗口
5. 点击"执行"（或按F5）

### 方式二：使用sqlcmd命令行工具

```cmd
sqlcmd -S localhost -U sa -P YourPassword123 -i sql\init_sqlserver.sql
```

参数说明：
- `-S` : SQL Server服务器地址
- `-U` : 用户名
- `-P` : 密码
- `-i` : 要执行的SQL脚本文件

### 方式三：使用Azure Data Studio

1. 打开Azure Data Studio
2. 连接到SQL Server
3. 右键点击服务器 -> "新建查询"
4. 打开 `sql/init_sqlserver.sql` 文件
5. 运行查询

## 三、验证数据库连接

### 1. 检查SQL Server服务

```cmd
# Windows服务管理
services.msc

# 查找以下服务并确保正在运行：
# - SQL Server (MSSQLSERVER) 或 SQL Server (实例名)
# - SQL Server Browser（如果使用命名实例）
```

### 2. 测试连接

```cmd
# 使用sqlcmd测试
sqlcmd -S localhost -U sa -P YourPassword123 -Q "SELECT @@VERSION"
```

### 3. 启动项目测试

```bash
# 启动项目
mvn spring-boot:run

# 测试健康检查接口
curl http://localhost:8080/api/test/health
```

## 四、SQL Server 与 MySQL 差异

### 1. 数据类型对应

| MySQL | SQL Server | 说明 |
|-------|------------|------|
| VARCHAR | NVARCHAR | Unicode字符串，支持中文 |
| TEXT | NVARCHAR(MAX) | 大文本 |
| DATETIME | DATETIME | 日期时间 |
| BIGINT | BIGINT | 64位整数 |
| AUTO_INCREMENT | IDENTITY(1,1) | 自增主键 |

### 2. 语法差异

#### 自增主键
```sql
-- MySQL
id BIGINT AUTO_INCREMENT PRIMARY KEY

-- SQL Server
id BIGINT PRIMARY KEY IDENTITY(1,1)
```

#### 当前时间
```sql
-- MySQL
DEFAULT CURRENT_TIMESTAMP

-- SQL Server
DEFAULT GETDATE()
```

#### 字符串函数
```sql
-- MySQL
CONCAT(str1, str2)

-- SQL Server
CONCAT(str1, str2) 或 str1 + str2
```

#### 限制查询结果
```sql
-- MySQL
SELECT * FROM table LIMIT 10

-- SQL Server
SELECT TOP 10 * FROM table
```

## 五、常见问题

### Q1: 连接失败，提示"The TCP/IP connection to the host has failed"

**原因**：SQL Server未启用TCP/IP协议

**解决方法**：
1. 打开"SQL Server配置管理器"
2. 展开"SQL Server网络配置"
3. 点击"MSSQLSERVER的协议"（或你的实例名）
4. 右键点击"TCP/IP" -> "启用"
5. 重启SQL Server服务

### Q2: 登录失败，提示"Login failed for user 'sa'"

**原因**：
1. 密码错误
2. sa账户被禁用
3. 未启用SQL Server身份验证

**解决方法**：
1. 在SSMS中，右键点击服务器 -> "属性"
2. 选择"安全性"
3. 选择"SQL Server和Windows身份验证模式"
4. 点击"确定"
5. 重启SQL Server服务

### Q3: 提示"Cannot open database 'poi_db'"

**原因**：数据库不存在

**解决方法**：
执行 `sql/init_sqlserver.sql` 脚本创建数据库

### Q4: 连接报SSL/TLS错误

**解决方法**：
在连接字符串中添加：
```
encrypt=true;trustServerCertificate=true
```

### Q5: 如何启用SQL Server Browser服务？

**步骤**：
1. 打开"服务"管理器（services.msc）
2. 找到"SQL Server Browser"
3. 右键 -> "属性"
4. 启动类型改为"自动"
5. 点击"启动"

## 六、性能优化建议

### 1. 连接池配置

在 `application.yml` 中已配置Druid连接池：

```yaml
druid:
  initial-size: 5          # 初始连接数
  min-idle: 5              # 最小空闲连接
  max-active: 20           # 最大活动连接
  max-wait: 60000          # 获取连接超时时间（毫秒）
```

根据实际情况调整：
- 小型应用：max-active: 10-20
- 中型应用：max-active: 50-100
- 大型应用：max-active: 100-200

### 2. SQL Server 配置优化

```sql
-- 查看当前最大连接数
SELECT @@MAX_CONNECTIONS;

-- 修改最大连接数（需要重启SQL Server）
EXEC sp_configure 'user connections', 200;
RECONFIGURE;
```

### 3. 索引优化

```sql
-- 查看缺失索引建议
SELECT * FROM sys.dm_db_missing_index_details;

-- 查看索引使用情况
SELECT * FROM sys.dm_db_index_usage_stats;
```

## 七、安全建议

1. **不要使用sa账户**
   - 生产环境创建专用账户
   - 给予最小必要权限

2. **强密码策略**
   - 至少8位字符
   - 包含大小写字母、数字、特殊字符

3. **启用SSL加密**
   - 生产环境配置SSL证书
   - 设置 `encrypt=true`

4. **限制远程访问**
   - 配置防火墙规则
   - 只允许特定IP访问

## 八、开发工具推荐

1. **SQL Server Management Studio (SSMS)**
   - 官方管理工具
   - 功能最全面
   - 下载：https://docs.microsoft.com/sql/ssms/download-sql-server-management-studio-ssms

2. **Azure Data Studio**
   - 跨平台工具
   - 现代化界面
   - 支持扩展
   - 下载：https://docs.microsoft.com/sql/azure-data-studio/download

3. **DBeaver**
   - 免费开源
   - 支持多种数据库
   - 下载：https://dbeaver.io/

4. **DataGrip**
   - JetBrains出品
   - 功能强大
   - 付费软件

## 九、参考资料

- [SQL Server连接字符串语法](https://docs.microsoft.com/sql/connect/jdbc/building-the-connection-url)
- [MSSQL JDBC驱动文档](https://docs.microsoft.com/sql/connect/jdbc/microsoft-jdbc-driver-for-sql-server)
- [MyBatis-Plus配置](https://baomidou.com/)
- [Druid连接池配置](https://github.com/alibaba/druid)

---

**配置完成后，请执行以下步骤：**

1. ✅ 修改 `application.yml` 中的数据库连接信息
2. ✅ 执行 `sql/init_sqlserver.sql` 初始化数据库
3. ✅ 运行 `run.bat` 启动服务
4. ✅ 访问 `http://localhost:8080/api/test/health` 测试

如有问题，请检查：
- SQL Server服务是否启动
- TCP/IP协议是否启用
- 防火墙是否允许1433端口
- 用户名密码是否正确

