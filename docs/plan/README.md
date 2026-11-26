# 开发计划索引

## 当前交付

[本轮构建与隔离回归](../review/4.9.1-l/production-regression.md) · [环境验收](../review/4.9.1-l/next-steps.md) · [发布说明](../changelog/README.md)

## 已归档计划

原始答复、设计边界与验证结论位于各计划和[版本审查](../review/README.md)。

| 版本 | 计划 |
| --- | --- |
| 4.9.1-l | [生产结构与回归修复](old/4.9.1-production-regression.md) · [插件调用归属登记修复](old/4.9.1-plugin-ownership.md) · [模型检测与请求时限](old/4.9.1-model-diagnostics.md) · [自主时限与模型传输](old/4.9.1-model-transport.md) · [Gemini 原生代理适配](old/4.9.1-antigravity.md) · [结构化输出核对与纠错](old/4.9.1-json-correction.md) · [配置资源与图片处理边界](old/4.9.1-runtime-boundaries.md) · [表情包独立视觉模型](old/4.9.1-sticker-models.md) · [后台采集与记忆整理修复](old/4.9.1-background-fixes.md) · [插件控制台与模型同步](old/4.9.1-console-polish.md) |
| 4.9.0-l | [LLM 日志与记忆输入整理](old/4.9.0-llm-observation.md) · [扩展声明与目录整理](old/4.9.0-extension-layout.md) · [模块化与插件化重构](old/4.9.0-plugin-refactor.md) |
| 4.8.7-l | [图库迁移与目录体验](old/4.8.7-sticker-portability.md) · [审查问题修复](old/4.8.7-review-fixes.md) |
| 4.8.6-l | [共享记忆与社交组件](old/4.8.6-social-memory.md) · [请求观测与记忆学习](old/4.8.6-observation-memory.md) |
| 4.8.5-l | [观测复核修正](old/4.8.5-observation-review-fixes.md) · [目录、请求观测与存储整理](old/4.8.5-observation-storage.md) |
| 4.8.4-l | [页面扩展收尾](old/4.8.4-console-pages.md) · [控制台编辑与 Agent 管理](old/4.8.4-console-editors-workspace.md) |
| 4.8.3-l | [继承工具代理隔离](old/4.8.3-inherited-tool-proxy.md) · [统一结构化输出](old/4.8.3-structured-output.md) · [记忆领取失败退避](old/4.8.3-memory-scan-retry.md) · [组件复评修正](old/4.8.3-component-review-followup.md) · [表情包工具协议修复](old/4.8.3-sticker-tool-protocol.md) · [Agent 组件修正](old/4.8.3-agent-component-fixes.md) |
| 4.8.2-l | [机器 WS 与独立 WSS 入口](old/4.8.2-machine-ws.md) · [扫描与配置查询审计](old/4.8.2-scanner-audit.md) · [聊天与连接追加修正](old/4.8.2-chat-connection-followup.md) · [模型与聊天补丁](old/4.8.2-web-model-chat.md) |
| 4.8.0-l | [分层与组件目录重构](old/4.8.0-layering.md) · [Agent 可序列化组件装配](old/4.8.0-agent-composition.md) |
| 4.7.7-l | [聊天状态与模型管理](old/4.7.7-console-chat-models.md) |
| 4.7.6-l | [控制台补丁](old/4.7.6-console-polish.md) |
| 4.7.5-l | [聊天室与模型配置](old/4.7.5-web-chat-models.md) |
| 4.7.4-l | [网页聊天与配置补丁](old/4.7.4-web-chat-patch.md) |
| 4.7.3-l | [网页易用性补丁](old/4.7.3-web-usability.md) |
| 4.7.2-l | [模型 token 与上下文策略统一](old/model-token-policy.md) |
| 4.7.1-l | [Web 管理补丁](old/4.7.1-web-operations.md) |
| 4.7.0-l | [Web 控制台](old/4.7.0-web-console.md) |
| 4.6.2-l | [拟人表达与表情包](old/agent-expression-stickers.md) |
| 4.6.1 | [三层自动记忆与观察式人格](old/4.6.1-layered-memory.md) |
| 4.6.0-l | [注解工具](old/4.6.0-annotated-tools.md) · [引用图片工具回填](old/4.6.0-tool-images.md) · [平台上下文与共享记忆修正](old/4.6.0-agent-context.md) · [插件化](old/4.6.0-plugins.md) |
| 4.5.0-l | [Agent](old/4.5.0-agent.md) |

## 后续验收与设计

- [记忆与人格重设计规格归档](old/4.6.1-memory-specification.md)：保留自动三层记忆、观察式人格、持久化契约及采用边界；当前实现及离线验收见同目录实施记录，操作与配置查阅模块说明，项目对照记录仅放在 temp/docs。

- 真实 MySQL、OneBot、模型、完整启动与性能检查继续维护在 [部署验收清单](../development/agent-deployment.md#实机验收清单)，不计入已完成计划的实机通过结论。
- [Web 管理设计](../design/web-management-api.md) 的 v4.7.0-l 实施已完成离线验收，记录见[已归档计划](old/4.7.0-web-console.md)。当前入口及仍需执行的 HTTPS、代理、数据库和平台检查见[部署开发说明](../development/web-console.md)，管理 SPI 见[管理扩展指南](../development/plugins/management.md)。不把后续目标接口或实机检查标为已通过。
- 历史计划中的“当前版本”“下一步”和阶段百分比表示归档时状态；最新版本与操作方式查阅 [发布日志](../changelog/README.md) 及对应模块文档。
