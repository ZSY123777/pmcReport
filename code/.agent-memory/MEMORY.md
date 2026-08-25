# 项目记忆

## drizzle count() 类型与本项目版本不符

- 现象：`db.select({ count: count() })` 结果标注 `Array<{ count: string }>` 时 TS2322，devserver 编译失败、对应模块路由整体 404
- 根因：通用指南说 count() 返回 string（bigint），但本项目 drizzle 版本将其类型推断为 number
- 修复：标注 `Array<{ count: number | string }>` 再用 `Number()` 转换；编译失败不会报 500 而是整模块路由消失，404 时优先查 server-devserver 编译日志

## 聚合文件预填模式

- `client/src/api/index.ts` 用 `export * as ns from './ns'` 命名空间导出；先建各 `client/src/api/<ns>/index.ts` 占位（`export {};`）再预填，避免悬空引用导致编译失败
- 并行派发模块任务时，跨模块的只读接口调用（如历史记录模块取指令下拉选项）在本模块 api 文件内直接调 axiosForBackend，不要 import 其他模块正在并行编写的 api 文件

## 内网接口调用必须走平台转发通道

- 现象：沙箱内 curl 直连客户内网 IP（如 10.162.100.175）超时；服务端调 HttpForwarderService.forward 报 `innerapi proxy/config response missing data.jwtToken`（details 含 PROXY_TOKEN_FETCH_FAILED），接口 502
- 根因：内网地址只能经平台转发：服务端注入 `HttpForwarderService`（@lark-apaas/nestjs-http-forwarder，PlatformModule 已自动装配，禁止再注册 HttpForwarderModule）、前端走 `/api/__platform__/http-forward?targetUrl=`；而该应用尚未绑定内网穿透代理时取不到 jwtToken
- 修复：代码按转发通道实现即可；502 且 message 含 jwtToken / proxy/config 时提示用户「先为应用配置内网穿透」，属环境配置问题，不要反复重试自测

## 外部执行接口（poi-api）对接约定

- 下发与状态查询均为 GET；状态查询按 commandId 维度（`/poi-api/agent/commands/{commandId}`），与执行实例编号无关，终态为 SUCCESS / FAILED
- command_config 用 api_url 存下发地址、status_api_url 存状态查询地址；外部未返回执行编号时用 `commandCode-时间戳` 生成；前端轮询间隔 2 秒
