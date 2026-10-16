# PVA 自动抓取（pvaAutoFetch）开发手册

> 本页 MPA 开发约定。冲突以**当前代码**为准，并回写本文。  
> 全页索引见 [README.md](./README.md)。页面隔离：改本页勿整段搬其它页 UI。

---

## 1. 落点

| 项 | 内容 |
|----|------|
| pageKey | pvaAutoFetch |
| 路由 | /pvaAutoFetch/ |
| 前端 | budget/src/pages/pvaAutoFetch/ |
| 后端 | pva-service |
| 一句话 | 原始表自动抓取 |

---

## 2. 权限与登录

PVA 页授权

---

## 3. 业务边界

### 选文件（Windows dev / Linux prod 同一套 Java 规则）

- 目录内匹配 `RD需求汇总*.xlsx`，排除 `*- DP*` / `*-DP*` / `* DP*`
- 取**修改时间最新**的一份 → `importExcelFromPath(bomCatalog)`（Sheet「物料需求(RD)」）
- 与上次 SUCCESS 同名且同修改时间 → **SKIPPED**

### Linux 纯服务器部署（读目录顺序）

1. **`PVA_AUTO_FETCH_BOM_PLAIN_DIR`**（默认 `$REMOTE_DIR/autofetch-inbox`）— 由 Windows 跑 `publish-rd-bom-for-autofetch.ps1` 上传明文
2. **`PVA_AUTO_FETCH_BOM_WATCH_DIR`** / yml `watch-dir`（如 `/mnt/pmc_rd`）
3. 文件非 xlsx zip → **`PVA_BOM_DECRYPT_URL`**（Windows `start-bom-decrypt-helper.ps1 -Lan`）

环境变量由 `部署脚本/scripts/lib-pva-autofetch-env.sh` 在 `restart-pva-remote.sh` / `ubuntu-remote-deploy.sh` 启动 pva 时注入；键写在服务器 `deploy.config`（见 `deploy.config.example`）。

### 触发

- 网页：`/pvaAutoFetch/` 或原始表上传面板「立即抓取」（`mc=admin|赵永晓`）
- API：`POST /pva-api/auto-fetch/run?sourceKey=bom-catalog&mc=admin`
- 定时：prod `pva.auto-fetch.enabled=true`，工作日 08:30

---

## 4. 会话/产品硬约定

> 在此追加本页会话中确认的规则（权限、空值语义、禁假数据、异步等）。有约定必须写进本节，勿只留在聊天记录。

- （暂无额外条目时保留本行，改代码前先扫一眼）

---

## 5. 相关文档

- [项目架构入门](../项目架构入门.md)
- 页内操作说明 / 泳道图（若有）

---

## 6. 改本页检查清单

1. 是否只改本页目录与对应后端包？
2. 权限是否仍符合上表？
3. 有无引入前端假数据 seed？
4. 长任务是否刷新不断、受理≠完成？
5. 改 Java/yml 后是否重启对应后端（poi / pva）？

---

## 7. 修订记录

| 日期 | 说明 |
|------|------|
| 2026-10-12 | 建档（骨架）；细则随改页会话回写 |
| 2026-10-16 | Linux 部署与 dev 选文件规则对齐；lib-pva-autofetch-env.sh |
