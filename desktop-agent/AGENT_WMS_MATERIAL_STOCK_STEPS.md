# WMS 材料库存导出（server21）Agent 脚本

## 测试页

- 页面：`http://localhost:8091/agentCommand/index.html`
- 卡片：**WMS材料库存导出（旧）**（`businessType=wms_material_stock`，`commandId=WMS-MATERIAL-STOCK-001`）
- 参数：料号（默认 `100-0002`）

## 运行环境

与外发泰国（`out_th_export`）相同，采用 **Scheme B**：

| 环境 | Agent | Executor | 说明 |
|------|-------|----------|------|
| 生产 Ubuntu | `ubuntu-agent` :18081 | **本机** `ubuntu-executor` :18080（无头 Playwright） | 推荐 |
| 本机 Windows 联调 | `ubuntu-agent` | `windows-executor` | `run.ps1` |

Ubuntu 需能解析/访问 `server21`（hosts 或内网 DNS），并配置凭证 `WMS_SERVER21_PASSWORD`。

## 流程

1. Chrome → `http://server21/Default.aspx`
2. 厂区「苏州」（已是则跳过）+ 用户名 `E11073` + 密码（凭证 `WMS_SERVER21_PASSWORD`）→ 登录
3. 在 frameset `main` 内打开材料库存查询页
4. 料号填入、fac=`1000`（已是则跳过）→ 点搜索图标
5. 有结果 → 点 Total 链接 → 新标签「导出All库存」→ 暂存
6. poi-service 用 **PMC 导出机器人** 推群 `oc_359ce8d4f71deb6b4c41f7368c3cc3f3`

### B 方案（主流程步骤失败或判定无结果时自动切换，仅一次）

1. 打开 Chrome  
2. 直开物料追溯：  
   `PartsTraceabilityMain.aspx?strPartNum={料号}&strStoreID=6010&strVendorCode=&fac=1000&Product=`  
3. 同主流程登录（等待登录页 → 厂区苏州 / E11073 → 等待进入）  
4. 「导出All库存」并暂存 → 推飞书  

## 凭证

Ubuntu（`desktop-agent/.env` 或 `data/secrets.env`）：

```text
WMS_SERVER21_PASSWORD=你的密码
```

Windows 联调同样写入 `.env` / secrets。

## 下发示例

```http
POST /poi-api/agent/commands
{
  "commandId": "WMS-MATERIAL-STOCK-001",
  "businessType": "wms_material_stock",
  "source": "debug_console",
  "params": {
    "materialNo": "100-0002",
    "chatId": "oc_359ce8d4f71deb6b4c41f7368c3cc3f3",
    "botKey": "pmc"
  }
}
```

## Ubuntu 验证

```bash
# 1. 按 scripts/ubuntu/start.sh 起 ubuntu-executor + ubuntu-agent
# 2. 确认凭证与 server21 可达
curl -s http://127.0.0.1:18080/health
curl -s http://127.0.0.1:18081/health

# 3. 下发（经 poi-service 或直打 agent）
curl -s -X POST http://127.0.0.1:18081/commands \
  -H 'Content-Type: application/json' \
  -d '{"commandId":"WMS-MATERIAL-STOCK-001","businessType":"wms_material_stock","source":"debug","params":{"materialNo":"100-0002"}}'
```

## 说明

- 有头 Chrome 若弹出「保留」下载提示，可能需人工点一次；Ubuntu 无头 Playwright 一般无此条。
- 改 executor / skill 后需重启 desktop-agent（ubuntu-executor + ubuntu-agent）。
- 飞书推送依赖 `feishu.agent-push.enabled` 与 PMC 机器人 App 配置。
- 技能代码：`ubuntu-agent/skills/wms_material_stock.py`；浏览器动作实现在 `ubuntu-executor`（与 `windows-executor` 同名 API）。
- Ubuntu 侧已对齐 Windows 旧 WMS 能力：`prepare_initial` / 黄页恢复 / CDP 下载轮询 / main 框结果表信号 / `js_click` / `page_screenshot`（**不含** `wms_flux`）。
