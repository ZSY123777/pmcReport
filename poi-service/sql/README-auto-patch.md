# 数据库脚本自动补齐（schema-patch）

## 解决什么问题

以前 `sql/*.sql` 要手工先执行再部署，容易忘。现在：

1. **打包**：Maven 把 `poi-service/sql/**/*.sql` 打进 jar → `classpath:db/patches/`
2. **启动**：自动执行「安全补丁清单」里尚未成功的脚本（幂等 DDL）
3. **报错再补**：接口遇到缺表/缺列时，冷却期内再尝试执行一轮
4. **有记录**：
   - `schema_patch_log`：哪个补丁、校验和、成功/失败
   - `sys_exception_log`：系统异常（异步写入，不影响主业务）

## 开关

`application.yml`：

```yaml
schema-patch:
  enabled: true          # SCHEMA_PATCH_ENABLED
  on-error-retry: true   # SCHEMA_PATCH_ON_ERROR
  on-error-cooldown-seconds: 60
```

## 哪些会自动跑

清单在 `SchemaPatchService.SAFE_PATCHES`（飞书、外发泰国、文件库、门户 RBAC、Agent、需求计划、机种产销表头等）。

**不会**自动跑：一次性数据修复脚本（如改用户名、手工数据订正）。这类仍须人工执行。

## 新增补丁时

1. 把可重复执行的 `.sql` 放进 `poi-service/sql/`
2. 在 `SAFE_PATCHES` 登记 `patchId + 文件名`
3. 脚本须幂等（`IF OBJECT_ID` / `IF COL_LENGTH` / `IF NOT EXISTS`）
4. 部署后看启动日志 `schema-patch 完成` 或查表 `schema_patch_log`

## 注意

- 自动补丁失败**不会**阻止服务启动或主业务提交
- 缺表报错后请**再点一次**业务操作（第一刀可能仍失败，补丁在异步/同请求触发后生效）
- 生产若要关掉：`--schema-patch.enabled=false`
