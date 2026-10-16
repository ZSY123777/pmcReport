# RPA Studio

轻量级 RPA（机器人流程自动化）平台：**低代码任务配置 + 执行中心 + 管理台**，数据用本地 JSON 文件存储，无需数据库。

## 功能

- 🧩 **任务配置（低代码）**：可视化搭建自动化流程，支持「打开网页 / 点击 / 输入 / 按键 / 等待 / 截图 / 提取文本」等步骤，支持 `{{变量}}` 引用提取结果。
- ▶️ **执行中心**：一键运行任务，实时查看日志与截图（SSE 推送）。
- 📊 **管理台**：统计看板、任务列表、运行记录、截图库。
- 📷 **截图**：每个步骤可截图，执行结束后在界面回看；失败自动截图留证。

## 快速开始

```bash
npm install                 # 安装依赖
npx playwright install chromium   # 首次需要下载浏览器内核
npm start                   # 启动，默认 http://localhost:3000
```

打开 http://localhost:3000 即可。内置示例页面 `/demo`，也可以直接对任意公网网址配置任务。

## 目录结构

```
backend/
  server.js       # Express 服务 + REST API + SSE
  storage.js      # 本地 JSON 文件存储
  runner.js       # Playwright 任务执行器
  data/           # tasks.json / runs.json / screenshots/ （运行时生成）
frontend/
  index.html demo.html
  css/style.css
  js/             # 前端 SPA（原生 ES Module，无构建步骤）
```

## 步骤类型

| 类型 | 说明 | 关键参数 |
| --- | --- | --- |
| openUrl | 打开网页 | url（以 `/` 开头表示本机示例页） |
| click | 点击元素 | selector（CSS 选择器） |
| input | 输入文本 | selector、text（支持 `{{变量}}`） |
| press | 按键 | selector（可选）、key |
| wait | 等待 | ms |
| screenshot | 截图 | name、fullPage |
| extract | 提取文本 | selector、saveAs（变量名） |

## 环境变量

- `PORT`：服务端口，默认 3000
- `BASE_URL`：以 `/` 开头的相对 URL 解析到的基础地址，默认 `http://127.0.0.1:PORT`