# RPA 两个业务在 Ubuntu 上的执行方案（Linux 版本）

> 对应需求：除了 Windows 版本，「外发泰国导出」与「FLUX WMS 材料库存导出」两个 RPA 业务
> 都要能在 Ubuntu 上执行。本文如实说明两条业务在 Linux 上的落地方式与限制。

## 总架构

```
前端(budget Vue3) → poi-service(Java :8081) → ubuntu-agent(Python FastAPI :18081)
                                                        │  按 businessType 路由
                                                        ▼
                                        maa-rpa(Node :18082)
                                        ├── 直连 API 路径（跨平台，Linux 可行）
                                        └── MaaFramework 图像识别路径（仅 Windows 可行）
```

- `ubuntu-agent` 本名即「Ubuntu 侧」宿主，Python 代码天然跨平台，生产即跑在 Ubuntu 上。
- `maa-rpa` 是 Node 服务，内部有两条引擎路径（见下），是否能在 Linux 运行取决于走哪条路径。

## 两个业务在 Linux 上的结论

| 业务 | businessType | 引擎路径 | Linux 可执行 | 说明 |
|------|--------------|----------|:---:|------|
| 外发泰国导出 | `out_th_export`（主）/ `out_th_export_direct` | **直连 API**（纯 `fetch`） | ✅ 是 | 登录换 token → `export-all` 拉 xlsx，不依赖浏览器/Windows |
| FLUX WMS 材料库存导出 | `wms_flux_material_stock` / `wms_material_stock`(旧重定向) | **MaaFramework 图像识别**（Win32Controller） | ❌ 否 | 需要 Windows 交互式桌面 + 可见 Chrome + RSA/图片验证码/iPortal SSO，无 token/API，不能直连导出 |

## 关键结论

### 1. `out_th_export` 在 Linux 上完全可跑

`out_th_export` 主业务已重定向到**直连 API 预设**（`preset_out_th_export_direct`），链路为：

```
POST /poi-api/file-vault/auth/login  {"username":"赖金荣","password":"***"}
    → token(落盘不落日志)
POST /poi-api/out-th/export-all  header X-Budget-Fv-Auth: <token>
    → xlsx 二进制 → staging → poi-service 解压/入库 → 执行记录可下载
```

这条路径只用 Node `fetch`，`outthClient.js` 不含 Windows 原生依赖，Ubuntu 上可直接运行。

### 2. FLUX 只能跑在 Windows

FLUX（`wms.apps.innolight.com:18888`）登录是 RSA + 图片验证码 + iPortal SSO，且查询/导出是多页 DHTMLX
网格，没有可直连的 token/API（见 memory `flux-wms-auth`）。因此它只能由「可见 Chrome 窗口 + 图像识别」
驱动，`MaaFramework` 的 `Win32Controller` 只能在 Windows 交互式桌面会话工作。

Linux 上执行 FLUX 的方式是：**Ubuntu 上的 `ubuntu-agent` 把 `wms_flux_material_stock` 透传给跑在
Windows 主机上的 `maa-rpa`（18082）**，由 Windows 侧完成浏览器图像识别，再把结果文件回传 staging。
即「Linux 编排 + Windows 执行」的既有架构，不改变。

## 本次为 Linux 兼容做的代码改动

1. `maa-rpa/backend/server.js`：`require('./maaRunner')` 与 `maaStepTitle` 改为**懒加载**，
   `@maaxyz/maa-node` 的 Windows 原生绑定不再在服务启动时强加载。Linux 上启动服务只走
   `runner.js`（直连 API），不下发 maa 任务就不会加载 Maa 原生库；下发了 maa 任务则明确报
   「MaaFramework 仅支持 Windows」。
2. `maa-rpa/backend/runner.js`：`require('playwright')` 改为**懒加载**（`chromium()` 函数内 try/catch），
   直连 API 任务（`outthApiLogin`/`outthApiExport`）纯 fetch、不启动浏览器，Linux 上无需 `npx playwright install chromium`。
3. `@maaxyz/maa-node@5.14.3` 本身带 `linux-x64/linux-arm64` 可选依赖，`npm install` 在 Ubuntu 上可正常完成；
   真正的 Windows-only 部分只是运行期的 `Win32Controller`，不在启动期暴露。

## Ubuntu 上部署步骤（仅跑 out_th_export 直连路径）

```bash
# 1. 安装 Node ≥ 18（建议 20+）
# 2. 拉取/同步 maa-rpa 目录，安装依赖
cd desktop-agent/maa-rpa
npm install

# 3. 配置凭据（FILEVAULT_PASSWORD 等）到 backend/data/credentials.json（不落 git）

# 4. 启动（只注册直连 API 业务；maa 任务在 Linux 上会优雅失败而不崩溃）
PORT=18082 node backend/server.js

# 5. 验证健康与业务注册
curl http://127.0.0.1:18082/api/health
curl http://127.0.0.1:18082/api/stats   # businessTypes 应含 out_th_export / out_th_export_direct

# 6. 下发（与前端 poi-service 对接即可）
curl -X POST "http://127.0.0.1:18082/api/agent/commands/dispatch?businessType=out_th_export&commandId=OUTTH-LINUX-001"
```

`ubuntu-agent`（Python）与 `poi-service`（Java）本身跨平台，无需额外改动；只需把
`settings.maa_rpa_url` 指向 Linux 上的 maa-rpa 实例即可。

## 未尽事项 / 边界

- 若 Linux 上误下发 `wms_flux_material_stock` / `out_th_export_ui` 等 maa 任务，run 会以
  `failed` + `error="MaaFramework 仅支持 Windows：..."` 结束，不会拖垮服务进程。
- 生产多主机部署时，FLUX 的 `maa_rpa_url` 应指向 Windows 主机的 18082；outTH 的 `maa_rpa_url`
  可指向任意（本机 Linux 或 Windows 均可，因为直连路径跨平台）。