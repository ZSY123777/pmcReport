# 版本中控（deployVersion）开发手册

> 本页 MPA 开发约定。冲突以**当前代码**为准，并回写本文。  
> 全页索引见 [README.md](./README.md)。页面隔离：改本页勿整段搬其它页 UI。

---

## 1. 落点

| 项 | 内容 |
|----|------|
| pageKey | deployVersion |
| 路由 | /deployVersion/ |
| 前端 | budget/src/pages/deployVersion/ |
| 后端 | poi-service deployVersion |
| 一句话 | 部署版本信息 |

---

## 2. 权限与登录

仅超管菜单

---

## 3. 业务边界

- **切换**：UI 点某行「切换」→ `POST /deploy/version/activate { version }` → Windows 后台跑精确激活脚本。
- **精确激活**：必须传入列表里的版本号（`MddNNN`）。禁止 `latest` / `new` / 隐式 last-success。
- **回滚按钮**：仍走 `last-success-version.txt`；若要回到列表某一行，请用该行「切换」，不要点顶栏「回滚到上次成功」。
- 本地 Windows：release 常无 `dist.zip`，前端可能仍是当前源码 `npm run dev`；**后端 jar + Agent 标记**必须与所选 version 一致。
- 异步：本地 activate 返回 `pending:true`，前端可轮询 overview.activeVersion（本页例外）。

---

## 4. 会话/产品硬约定

> 在此追加本页会话中确认的规则（权限、空值语义、禁假数据、异步等）。有约定必须写进本节，勿只留在聊天记录。

- **部署私信（2026-11-05）**：页内「部署私信通知」可配置收件人（人员库 username，须有飞书 `open_id`）。仅 **Ubuntu 正式环境**在切换/回滚**完成后**发飞书私信（`feishu.dm` 凭证）；Windows 本地中控不发正式私信，可用「测试私信」联调。配置落盘 **`{deploy-dir}/data/deploy-notify.json`**（不再依赖 JVM cwd；启动脚本需 `cd $DEPLOY_DIR`）。接口：`GET/PUT /deploy/version/notify-config`、`POST /deploy/version/notify-deployed`、`POST /deploy/version/notify-test`。同一批收件人、同一个启用开关，也用于端口保活：正式机端口未监听时私信（掉线当次，持续未恢复每 30 分钟再报）。
- **部署私信须含 Git 提醒**：文案为「本次文件已全部上传git」或「本次部署文件未上传git」。切换/回滚前弹窗确认；构建时 `manifest.gitFilesUploaded`（工作区干净且相对上游无未推送提交）作默认参考。
- **私信触发路径**：① 中控页「切换/回滚」：Ubuntu/Windows local 均 **detached** 返回 `pending:true`，前端轮询完成后调 `notify-deployed`；② **`ubuntu-run` 脚本部署**在重启前写入 `$DEPLOY_DIR/data/deploy-notify-pending.json`，新 poi 启动后 `DeployNotifyPendingRunner` 消费并发私信。页内可「补发当前版本私信」。跳过原因会 toast（未配置收件人/非正式环境等）。
- **时区（2026-11-10）**：飞书文案/Outbox/定时 cron 统一北京时间；生产启动加 `-Duser.timezone=Asia/Shanghai`。
- 切换版本必须精确命中所选 `version`：jar 按名取 `poi-service.jar`；`desktop-agent.tgz` 解压后再写 `DEPLOY_VERSION.json`；成功后校验 Agent health.deployVersion。
- **Ubuntu 第三方 Agent 精确激活脚本（主用）**：
  - `desktop-agent/scripts/activate_exact_version.sh <version>`
  - 核心：`部署脚本/scripts/activate-exact-version.sh`（同步到 `$DEPLOY_DIR/scripts/`）
  - `deploy-control.sh activate <version>` 已委托该脚本
  - 例：`bash /home/l/local/desktop-agent/scripts/activate_exact_version.sh 1014003 --mark-success`
- **Windows 本地**：`lib-win.ps1` → `activate-exact-version.ps1`；**该 ps1 必须 UTF-8 BOM**（Windows PowerShell 5.1 无 BOM 会把中文 throw 解析炸，切换直接失败）。
- **版本列表按构建时间倒序**（新的在上）。版本号是「月+日+序号」（如 `1012001`、`923001`），禁止按版本号字符串倒序，否则 9 月会排在 10 月前面。构建时间缺失时再按月、日、序号。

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
| 2026-11-24 | 部署私信收件人同时接收端口保活告警 |
| 2026-11-10 | 修复正式环境部署私信：配置改绝对路径；Ubuntu 切换改为 detached；时区 JAVA_OPTS + cron 北京时间 |
| 2026-11-05 | ubuntu-run 部署写 pending，启动后自动发私信；页内可补发 |
| 2026-11-05 | 部署私信增加 Git 是否已上传提醒；构建写入 gitFilesUploaded |
| 2026-11-05 | Ubuntu 正式环境切换/回滚完成后飞书私信；收件人可配置 |
| 2026-10-15 | 版本列表按构建时间倒序；版本号不再按字符串排序 |
| 2026-10-15 | 修复 activate-exact-version.ps1 无 BOM 导致切换 ParseException |
| 2026-10-14 | 精确激活脚本；修复切换错位（jar 选取 / Agent 版本标记） |
| 2026-10-12 | 建档（骨架）；细则随改页会话回写 |
