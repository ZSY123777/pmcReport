# Excel 在线编辑（pvaOoExcel）开发手册

> 本页 MPA 开发约定。冲突以**当前代码**为准，并回写本文。
> 全页索引见 [README.md](./README.md)。

---

## 1. 落点

| 项 | 内容 |
|----|------|
| pageKey | `pvaOoExcel` |
| 路由 | `/pvaOoExcel/` |
| 前端 | `budget/src/pages/pvaOoExcel/`，编辑器壳 `budget/public/vendor/luckysheet/oo-excel.html` |
| 后端 | `pva-service`：`/pva-api/oo-excel/**` |
| 一句话 | 上传 Excel，用服务器上的 ONLYOFFICE 打开整本，保存整本回写。 |

---

## 2. 权限与登录

- 能进菜单的人可以上传、查看、编辑、下载、删除列表里的全部文件。
- 菜单在「生产计划」里，排在「产销汇总」前面。已保存的菜单也会在打开管理中心时挪到这个位置。
- 文档服务器拉文件、保存回调不带登录态，用 HMAC token（与到料计划同一套密钥）。

---

## 3. 业务边界

- 只接受 `.xlsx` / `.xlsm`，原字节落在 `pva-service/data/oo-excel/`。
- 在线编辑是整本工作簿，不按采购裁行，也不走到料计划的合并规则。
- 只有点「保存」或 Ctrl+S 才回写（ONLYOFFICE status=6）。自动同步不落盘。
- 回写前保留最近 5 份备份，在 `data/oo-excel/versions/`。列表最多 60 份。
- 本地开发时，文档服务器通过 `http://10.162.122.141/pva-dev-19081` → nginx → 隧道 **19081** → 本机 **8082** 拉文件和回调。旧入口 `/pva-dev` → **19080** 保持不动。隧道没开时，编辑器会报拉取失败或保存超时。

---

## 4. 会话/产品硬约定

- 不复用到料计划存档目录，也不改 TOP7 的按人可见行。
- 保存结果以 `/oo-excel/{id}/last-save` 为准；前端只在用户点保存之后轮询，平时不轮询。
- 机种产销套表在线编辑：工作簿只写 A～T、表头第 1 行；浏览器导出文档服务器文件必须走本服务 `/fetch-export`（或等价代理），禁止页面直连文档服务器导出 URL（CORS）。与产销「项目信息区」定稿联动，细则见 `modelProdSales.md` / `.cursor/rules/model-prod-sales-suite-template.mdc`。

---

## 5. 相关文档

- [项目架构入门](../项目架构入门.md)
- ONLYOFFICE 本地链路注释：`pva-service/src/main/resources/application-dev.yml`

---

## 6. 改本页检查清单

1. 是否只改本页目录、`oo-excel.html/js` 与 `/oo-excel` 接口？
2. 下载 / 回调是否仍在登录拦截之外，并且校验 token？
3. 有无前端假数据？
4. 改后端后是否重启 pva-service？

---

## 7. 修订记录

| 日期 | 说明 |
|------|------|
| 2026-12-03 | 建档：上传 Excel，ONLYOFFICE 整本编辑 |
| 2026-12-03 | 产销套表：A～T；导出走 `/fetch-export`，与项目信息区定稿对齐 |
| 2026-12-30 | 本机开发回调改走 `/pva-dev-19081` → 隧道 19081；旧 `/pva-dev` → 19080 不动 |
