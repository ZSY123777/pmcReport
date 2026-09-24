# WMS 材料库存导出（server21）Agent 脚本

## 测试页

- 页面：`http://localhost:8091/agentCommand/index.html`
- 卡片：**WMS材料库存导出**（`businessType=wms_material_stock`，`commandId=WMS-MATERIAL-STOCK-001`）
- 参数：料号（默认 `100-0002`）

## 流程（20 步）

1. Chrome → `http://server21/Default.aspx`
2. 厂区「苏州」（已是则跳过）+ 用户名 `E11073` + 密码（凭证 `WMS_SERVER21_PASSWORD`）→ 登录
3. 左侧「原料仓管理」→「材料库存查询」
4. 料号填入、fac=`1000`（已是则跳过）→ 点搜索图标
5. 无表格结果 → 提示结束（SUCCESS 提前结束）
6. 有结果 → 点 Total 链接 →「导出All库存」→ 暂存
7. poi-service 用 **PMC 导出机器人** 推群 `oc_359ce8d4f71deb6b4c41f7368c3cc3f3`

## 凭证

在 `desktop-agent/.env`：

```text
WMS_SERVER21_PASSWORD=你的密码
```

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

## 说明

- 浏览器若弹出「保留」下载提示，需手动点一次。
- 需重启 desktop-agent（windows-executor + ubuntu-agent）后新技能才生效。
- 飞书推送依赖 `feishu.agent-push.enabled` 与 PMC 机器人 App 配置。
