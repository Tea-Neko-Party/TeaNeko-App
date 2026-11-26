# 实例共享表情包素材库

v4.9.0-l 起由 `agent.expression` 插件提供；组件 ID 为 `sticker`。插件停用后菜单、工具和采集入口隐藏，原素材及配置保留。

初始功能归属 4.6.2-l，见[功能日志](../../../../../../../../../docs/changelog/4.6.2-l.md)；本次采集与诊断修正见 [v4.8.3-l](../../../../../../../../../docs/changelog/4.8.3-l.md)。

已实现主动/被动采集、受限下载、内容去重、有界视觉分析、持久作业、容量维护、类别查询、STICKER/FACE 独立发送，以及全局管理 SPI 和受限事件。机器人只从本轮实际提供的资源中选择，不保证每次收藏后立即使用该图。进度见[实施入口](../../../../../../../../../docs/plan/old/agent-expression-stickers.md)。

## 启用与配置

本地文件为 config/agent/stickers.yml，字段和注释见[模板](../../../../../../../resources/templates/config/agent/stickers.yml)。已有部署只补缺少的文件，避免覆盖已有模型凭据。v4.9.1-l 起，识图默认跟随当前聊天 LLM 组件，独立选择与备用模型见下一节。模型必须明确声明 USER 图片能力；缺少视觉路由时作业每五分钟检查一次，最长保留一天，不启动普通聊天或额外工具循环。

已登记且 enabled=true 的 Agent scope 默认 stickerCollectEnabled=true。收到真实人类普通图片即可入队，无须先提及机器人，不依赖 memoryLearningEnabled、historyCaptureEnabled 或 expressionEnabled。每条入站最多观察前四张图片，排除机器人自身与 OTHER 消息；客户端原生表情不会仅因带有 URL 而混入图库。

- enabled 控制图库功能；collect-enabled 控制主动/被动采集，passive-enabled 单独控制被动采集。
- 单区域可用 `/cfg set agent stickerCollectEnabled false` 停止采集。关闭本地采集仍会回收待处理作业和暂存，已有有效图库保留；正常维护不等于清空图库。
- catalog-id 默认 main，是部署实例的稳定身份。全实例共享，不按 client、scope、人格或记忆 namespace 分库；clear/reset 记忆不触及素材域。
- storage-root 默认 data/agent/stickers；多副本必须同时共享目录和数据库。目录中的身份文件与数据库绑定，换盘或丢失身份时拒绝自动接管，不删除对方看不到的文件。

默认原图位于 `data/agent/stickers/main/assets/`。v4.8.7-l 起，描述与分类保存在本地文件；数据库的 `agent.sticker.v1` 域只保留文件引用、状态、租约、额度与删除决定。收藏仅表示后台作业已提交，`SAVED` 才表示保存成功。当前没有可发送素材时，模型会收到空类别事实；插画不会因用户要求收藏而自动成为表情包。

| 预算 | 默认值及含义 |
| --- | --- |
| max-active / max-per-category | 全实例 200 项 / 每主类别 32 项，硬上限分别 1000 / 64 |
| max-pending / max-pending-bytes | 最多 32 项待处理及待清理作业，共 64MiB 最坏文件预约 |
| max-storage-bytes / max-file-bytes | 共 512MiB / 单图 6MiB；预约、有效与待删文件共同占用预算，短时保守重复计数 |
| downloads-per-hour / scope-downloads-per-hour | 实例每小时 120 次、单 scope 30 次；主动请求不绕过额度 |
| analyses-per-hour / scope-analyses-per-hour | 实例每小时 20 次、单 scope 5 次；已有同图结果复用，不占第二次分析额度 |
| timeout-seconds / maintenance-seconds | 每次模型请求 60 秒；配置备用时总作业最多两倍时限；无后台作业时每 60 秒回收及轮转校验，单轮各最多八项 |
| min-confidence / min-quality | 0.85 / 0.65；质量是一次模型给出的综合分数，不是客观测量 |
| probation-days / replacement-margin | 入库后三天保护期，新项竞争分数至少高出旧项 0.08 才替换 |
| score-weights | 质量 0.40、独立人类 0.20、衰减频率 0.20、近期使用 0.10、类别稀缺 0.10；五项非负且总和为一 |

categories 可配置至多 32 个稳定 ID 到中文说明的映射；缺省为开心、伤心、生气、疑惑、惊讶、赞同、拒绝、安慰、感谢、尴尬、调侃、等待。每图只有一个主类别和至多四个次级标签。

## 独立识图模型与检测

聊天配置 → Agent 组件 → 表情包 → 采集识图模型，可以跟随 LLM 组件、选择已记录模型路由，或单独填写私有模型。继承完整保留聊天 LLM 的路由及私有参数；选择独立模型不修改聊天使用的模型。私有凭据只留在原聊天配置中，页面只显示保留标记，运行实体不携带私有连接和 metadata。

插件配置 → 表情包识图模型提供全实例备用模型，对应 `config/agent/sticker-model.yml`，文件配置区为 `agent.sticker-model`。保存并应用后，新作业读取该选择。`fallback.source` 支持 `none`、`system`、`custom`，后两项分别使用 `route` 或 `configuration`，字段与 LLM 组件一致。未设置新备用时兼容旧 `stickers.yml` 的非空 `model-id`；若要完全关闭旧备用，请同时清空旧字段。旧字段不再覆盖组件首选模型。

主模型路由、凭据或图片能力不可用时可直接使用备用；已经发起的主请求失败后，等待请求资源实际结束，再最多发起一次备用请求。第二次请求重新预约全局及聊天分析额度，并占用共享模型预算；备用也失败时不会继续重试。主备实际解析为相同路由不重复调用。取消、插件停用、聊天资格撤销及配置变更均停止当前作业，不触发备用。正常模型结果判为非表情包不属于调用失败。

两处“检测已保存模型识图”只检测本处选定模型，不调用备用。先保存设置，再点击检测：发送随程序打包的 `src/main/resources/llm/vision-test.png`（96×64、红方块与蓝圆）及固定问题，零工具、一次请求、60 秒时限，实例最多两个并发。只有完整回答正确识别颜色、形状及左右顺序才显示成功；普通 OK、错误识别、拒绝与截断均失败。检测不发送聊天记录，也不生成图库素材；资源实际结束后才释放临时凭据和并发槽。

OpenAI Responses 及兼容 Chat Completions 的自定义视觉型号，可在模型配置或私有模型表单设置 `image-input: true`；`false` 禁止图片，省略按已知型号判断。检测可对尚未声明的兼容型号临时试送图片，成功后仍需明确保存“允许图片输入”，不自动改写模型文件。此字段只在本地准入使用，不作为未知 API 字段传给服务端。实际协议仍须支持图片输入，识图通过也不证明复杂业务输出和工具调用已通过验收。

## 自动解析概率

在本地配置的“表情包采集与容量”中修改。概率只决定是否为**自动采集的新图片**调用视觉模型；明确收藏、管理端重新分析、已有同图结果复用不抽样。下载、权限与模型额度仍独立生效。

| 字段 | 默认值 | 作用 |
| --- | --- | --- |
| analysis-probability-mode | DYNAMIC | DYNAMIC 使用动态曲线，STATIC 使用固定概率 |
| analysis-probability-min / max | 0.10 / 1.00 | 动态最低 10%、最高 100% |
| analysis-probability-decay | 0.01 | 动态变化率，越大越早降低概率，必须为有限正数 |
| analysis-probability-static | 0.20 | 静态模式固定 20% |

两套参数均保留并校验。动态公式为 `p(n) = min + (max - min) × exp(-(decay × n)²)`，`n` 为当前有效素材数。默认 0、50、100、200 张时约为 100%、80%、43%、12%；前期衰减逐渐加快，接近下限后趋于平缓。概率均填写 0–1，不填写百分数。

同一作业使用固定抽样值。未命中返回 `PROBABILITY_SKIPPED`，不占用模型额度、不记录分析失败，也不阻止之后显式收藏同一消息。抽样在下载去重后执行，因此仍占用下载额度。

## 本地描述与复制迁移

| 默认位置 | 内容 |
| --- | --- |
| `data/agent/stickers/main/assets/<图片摘要>.<格式>` | 保留动画的原图 |
| 同目录 `<图片摘要>.sticker.json` | 可复制的描述、分类、图片校验信息及启用状态 |
| `data/agent/stickers/main/descriptions/<描述摘要>.json` | 数据库引用的不可变描述版本，用于事务安全与恢复 |
| `data/agent/stickers/main/.teaneko-sticker-store` | 素材卷身份，多副本必须共享 |

只迁移图库：先启动目标实例，让它建立自己的素材卷身份；将原图及同摘要的 `.sticker.json` 一起复制到目标 `assets/`。后台空闲维护默认每 60 秒校验一批，最多 32 项，不重新调用模型。可复制整个实例目录到全新目标，包含身份文件。合并到已运行的目标时只复制图文对，不覆盖其身份文件。

导入按图片摘要去重，不覆盖目标已有条目，也不会复活已删除素材。原来停用、当前类别不支持、质量不足或有效数量超额的素材以停用状态保留；总文件预算不足则保留源文件并报告，调整预算后可再次巡检。坏文件报告具体摘要且不阻塞同批其他素材；原图仍须通过文件大小、解码和摘要校验。

旧活动目录在首次访问时先安全保存描述文件，再提交引用；旧删除记录在访问或低频维护时分批迁移。编辑通过新描述版本切换引用，便携文件在下一次目录访问时发布，通常由一秒一次的后台轮询完成；发布失败保留待办。未提交版本不会进入便携导入目录。复制前确认 `.sticker.json` 已生成；不要手改 `descriptions/` 内文件，描述修正使用管理功能。

恢复或回退原实例须一起恢复数据库、完整素材目录和配套程序；只恢复数据库会缺少描述。更新前的旧程序不能读取新描述引用，回退必须使用更新前的完整备份。复制图文对仅迁移图库，不迁移历史使用统计、在途作业或删除决定。

## 主动收藏工具

Spring 自动扫描 `StickerCollectionTools` 和 `StickerCollectionStatusTool`，分别提供采集与状态查询，复用相同来源校验：

| 工具 | 参数与行为 |
| --- | --- |
| sticker_collect | messageId：当前消息或其直接引用的原始 ID；imageIndex：从零开始的图片序号。宿主从原 client 消息端口读取并验证同一 scope，只返回持久入队回执 |
| sticker_collection_status | jobId：原回执中的作业 ID。只允许原请求者在原 scope 查询，不暴露源图片 URL、作者或群聊正文 |
| sticker_list | categoryId：本轮类别摘要中的 ID。返回该区域当前全部可用 ID、revision、画面摘要与完整用途；complete=false 时没有可授权条目 |

工具不接受 URL、本地路径、client、scope 或任意作者。主动收藏仍须当前区域允许采集，不强制把画作认定为表情包。模型可以向用户说明“已提交收藏”，只有 SAVED 回执才能说明已入库。

状态为 QUEUED、RUNNING、SAVED、DUPLICATE、REJECTED、FAILED。重复源消息可能返回同一作业；旧回执已回收时 SOURCE_SEEN 仅说明曾处理过该来源，不代表收藏成功。CONTENT_SEEN 且附带 stickerId 才表示复用已有有效素材。PROBABILITY_SKIPPED 表示正常跳过自动分析；BUSY、CAPACITY、DOWNLOAD_RATE、ANALYSIS_RATE、VISUAL_REJECTED、QUALITY_CAPACITY 等原因码区分未受理、限流与分类/容量拒绝。

## 下载、视觉与维护

只处理消息端口给出的 HTTP(S) 或短内联图片引用，持久引用最多 16384 字符。默认信任模板中的平台媒体域名；每跳重定向均校验白名单、端口及 DNS 解析地址，最多三跳，不使用进程代理。私有媒体服务须同时在 allowed-hosts 和 private-hosts 中明确允许。域名白名单表示部署者信任其 DNS 管理，JDK HTTP 客户端不提供本实现可用的地址钉住机制。

已有 `config/agent/stickers.yml` 不会因更新模板自动覆盖；若白名单缺少 `multimedia.nt.qq.com.cn` 或 `gxh.vip.qq.com`，须补入 `allowed-hosts` 并重新加载配置。下载失败会区分主机拒绝、DNS、连接、HTTPS、超时、HTTP 状态和大小限制，不记录图片签名参数或响应正文。

`max-file-bytes` 默认 6291456 字节（6 MiB），允许配置到 8 MiB。响应声明、实际读取和内联解码均检查此上限；超限采集以 `REJECTED / FILE_TOO_LARGE` 正常跳过，记录 INFO 大小对照，不调用视觉模型，也不自动重试或增加上限。清理实际完成后释放容量预约。报告区分响应声明值、流式读取下界和内联编码长度，不将未完整下载的大小冒充完整文件大小。

按实际解码确定 PNG/JPEG/GIF/WebP，缺少解码器则拒绝。画布像素上限 4194304、帧数上限 600、累计实际子帧解码像素上限 33554432；读取每个子帧前也校验尺寸。GIF 处理画布偏移、背景恢复和前帧恢复，最多四幅合成采样帧在同次视觉请求中发送，并带采样时间。原动画字节保持原样；APNG 及不能可靠合成的其他动画首期明确跳过。

视觉端口通过统一 STICKER_ANALYSIS 活动、SYSTEM 身份、一次模型调用、零工具和原执行控制工作，不创建普通会话或记忆。严格 JSON 同时给出类型、置信度、收藏建议、画面/用途、主类别、标签、综合质量与简短依据。宿主再次要求 STICKER、可信阈值、质量阈值及受控类别；插画、照片、截图、其他或不确定结果不会激活。

采集宿主与视觉交互均声明一次模型请求、零工具轮次和零工具执行次数，不使用空预算进入模型交互。分析失败日志保留请求号、模型终止状态和已有的 HTTP、网络诊断。`TRUNCATED` 表示模型输出截断，应检查模型的输出额度与上下文容量；`TIMED_OUT` 检查服务耗时和本文件的 `timeout-seconds`；`INVALID_INPUT` 表示本地预检失败，应按原错误位置检查消息、参数及宿主预算。成功交互但分类 JSON 不完整或字段无效会单独报告，不将失败结果当作普通图片分类或缓存成功。分类已使用[类型化 JSON 服务](../../../../teanekoagent/llm/framework/structured/README.md)，自动发送完整结构说明与原生 JSON 选项；日志包含安全字段路径、行列和脱敏输出结构，原文核对使用该说明中的临时本机归档开关。

同一 SHA-256 与 analysis-version 复用缓存，拒绝与分析不确定结果通常保留 30 天。超时或中断可能已经产生供应商费用；普通重复发送不自动重试这次不确定分析。切换分析器、模型或识别规则时同步递增 analysis-version；它使再次采集的非有效内容重新判断，不对已有图库立即全量重评。缓存总量最多 2048 项，满载优先淘汰无文件且无在途占用的旧项；被淘汰的图再次出现可能按当前额度重新分析。

人类频率只来自已接受的真实入站，按 client/scope/消息 ID/图片序号幂等；同一作者每天评分贡献最多三次，保留近 30 天至多 32 个作者日计数。主动查询旧消息、机器人回显与工具调用不计人类热度。统计是经过采集限流后的观察样本，不能当作全群精确使用总量。

数量或类别满时，确定性评分比较未固定、无有效发送占用、已过保护期的旧项。淘汰和激活在一个根行事务中完成，旧文件随后回收；容量不能低于固定项要求，不会自动解除固定。缩容按分数收敛，文件缺失或损坏立即撤销有效状态。

元数据位于 TeaNekoAgentEasyData 的 agent.sticker.v1，target 为 catalog:<catalog-id>。一行有界状态在原 DTO 写锁下仲裁作业、限流、缓存、目录及回收；没有状态变化时不重复写入。模型预览不持久化，短期来源引用随作业回收，最多保留最近 128 项已清理终态且最长一天；来源去重摘要最长 48 小时、至多 8192 项。

文件与数据库不是同一原子事务：先登记作业并预约，下载暂存、提交内容元数据、原子发布，最后事务激活。失败或重启留下的已知暂存和发布文件由持久作业收敛；后台租约五分钟过期后将原在途任务标为不确定，不重复启动其视觉任务。清理确认前不释放容量预约；不递归删除目录，不接管未知文件。

领取旧队列项前复核来源资格：客户端账号尚未就绪或与原作业不匹配时，保留 `QUEUED` 和容量预约，以 `CLIENT_UNAVAILABLE` 记录原因并在 30 秒后复核，仍受原 24 小时过期限制。聊天组件、采集开关明确关闭时终止并清理；不满足资格的新候选直接拒绝。已开始工作后资格失效，保留具体失败原因并清理暂存与预约，不自动重发可能已经计费的视觉请求。配置或数据库读取故障仍报告真实异常。

## 扩展开发

已有 Spring Bean 实现下列接口并添加对应注解，通过 Core scanner 和注册目录发现；同类重复标识、错误接口和不支持的版本明确失败。目前契约版本为 1，文件配置明确选择标识，不依赖扫描顺序覆盖。

| 端口 | 注解 | 默认实现与配置 |
| --- | --- | --- |
| IStickerAnalyzer | @TeaNekoStickerAnalyzer | LLMStickerAnalyzer，analyzer: llm |
| IStickerAssetStore | @TeaNekoStickerAssets | LocalStickerAssets，assets: local |
| IStickerAdmissionPolicy | @TeaNekoStickerAdmission | WeightedStickerAdmission，admission: weighted |
| IStickerCatalog | @TeaNekoStickerCatalog | EasyDataStickerCatalog，catalog: easydata |

实现继续遵守 @PluginOwned 及原插件启停代次。端口与控制仅在宿主任务上下文中持有，不进入组件或模型。目录事务回调只操作有界状态，文件/网络/模型动作在事务外执行；后端替换必须保留原子仲裁、容量预约、持久身份、租约及提交后才公开结果的合同。文件后端须让相同 catalog-id 的副本看到同一身份和内容，删除必须幂等。

自定义 `StickerLibrary` 装配的来源回调返回 `StickerAccess`，区分允许、明确撤销和客户端未就绪；不再以单个布尔值合并这些状态。

文件后端同时实现 preview：只对已有受控 Blob 返回有界合成 PNG，不重新下载来源、不发布文件。管理刷新复用该能力及原一次视觉分析合同。当前 readers 由实际发送、预览和刷新取得/释放；robotShows 与 lastRobot 仅在真实平台确认后更新，独立于人类评分。

## 全局管理 SPI

通过原 ManagementGateway 注册四个真实资源，不开放 HTTP 或默认管理身份；[管理指南](../../../../../../../../../docs/development/plugins/management.md)说明宿主认证接入。ManagementContext.scopeRef 必须明确为 global，主体来自可信适配器，不能用群管理员身份直接查看整个实例图库。

| 资源 | 请求和权限 | 结果 |
| --- | --- | --- |
| agent.expression:stickers | Query(kind,after,limit,category,state)，agent.stickers.inspect | CATALOG 目录或 JOBS 作业，稳定 ID 游标，1–100 项及同快照容量；category/state 只过滤目录 |
| agent.expression:stickers.preview | Preview(id,expectedRevision)，agent.stickers.preview | 当前有效/停用项第一幅合成 PNG 内联数据，最多 1.5MiB；不返回原路径或来源链接 |
| agent.expression:stickers.change | Change(operationId,id,expectedRevision,action,details,analysisScope)，agent.stickers.manage | 真实提交的条目版本、状态、目录版本，以及刷新 jobId |
| agent.expression:stickers.operation | OperationQuery(operationId)，agent.stickers.inspect | 当前主体本人原操作的持久回执，标为 replayed |

写入使用公开条目 revision 作 CAS；同 operationId、主体和参数在 24 小时内重放真实回执，不重复执行或通知，不要求旧 revision 仍为当前值。相同操作 ID 换参数或主体明确拒绝。回执至多 512 项，窗口已满拒绝新写入；返回失败或取消不证明此前没有提交，应查询原 operationId。它是业务幂等记录，不替代独立安全审计。

| action | 行为及限制 |
| --- | --- |
| PIN / UNPIN | 固定有效/停用项，或解除固定；固定项仍可被明确停用或删除 |
| DISABLE / ENABLE | 人工停用保留文件；普通同图聊天不能重新激活。启用重新检查文件卷、类型、阈值、类别和容量，不自动挤掉其他项 |
| DELETE | 撤销选择并解除固定，保留摘要墓碑；等待已有文件占用结束后回收字节，同图再次出现仍被拒绝 |
| RESTORE | 显式解除墓碑；回收中的文件暂不可恢复。有文件变为停用，无文件变为过期缓存，后续重新采集或显式启用 |
| PATCH | details 完整提供 category、visualDescription、usageDescription、tags；仅修正已有表情包，不把插画或低置信度结果提升为合格项 |
| REFRESH | 必须提供真实已登记 analysisScope(clientId,scopeId)，所在区域允许采集且客户端账号就绪；原文件进入后台 SYSTEM 分析，不下载旧 URL，不增加人类热度 |

刷新立即停用并登记文件占用，经原有有界队列、分析额度和视觉路由执行。原本有效项在通过复核后可重新激活；原本停用项分析完成仍停用，需显式 ENABLE。缺少视觉路由按原队列延期，失败仍保留停用文件。刷新期间发生人工修改会使迟到结果版本失效，不能覆盖人工修改。预览最多两项并发、每项有独立租约；取消观察不提前释放仍实际执行中的文件读取。

## 受限生命周期事件

使用 Core @EventListener、@EventHandler 和 @PluginOwned，插件必须在 stickers.yml 的 event-plugins 中明确选择并保持启用；默认空列表。至多 16 个插件，分发继续遵守原插件代次，不新增另一套事件 scanner。

| 事件 | 数据 | 可操作部分 |
| --- | --- | --- |
| StickerCollectingEvent | Candidate(proposalId,scope,manual,image,occurredAt)：稳定候选 ID、真实区域、主动请求标记、原图片序号、时间；不含 URL、作者和正文 | 同步 setCancelled(true) 拒绝，suggest 提供至多 256 字符低信任视觉提示；不允许替换来源、重开取消或异步监听，分发结束/失败/超时后冻结 |
| StickerCommittedEvent | Notice(catalogId,kind,operationId,entryId,catalogRevision,at,status)：图库、业务种类、作业/操作 ID、可能为空的素材 ID、提交版本、时间及终态/动作 | 只读，可异步观察；取消和替换均拒绝，回调失败不改变已提交结果 |

采集决策在入队前执行，随后宿主重新核验真实来源、开关、配额和容量；建议不能绕过插画判断。决策等待至多五秒，物理任务未结束仍占用并发名额；决策与通知合计最多 64 个在途事件。通知仅在真实事务成功后发出，幂等重放不再次通知；通知拥塞或失败可能丢失，管理订阅应据 operationId/目录重新查询，不能把内部通知当可靠审计或直接推送给浏览器。插件示例见[Agent 插件指南](../../../../../../../../../docs/development/plugins/agent.md#表情包生命周期事件)。

## 类别选图与原生表情

默认能力 agent.expression:media-replies 提供 reply_resources 资料及注解 sticker_list 工具，并声明依赖 agent.expression:expression。显式 features 只选择媒体能力时也会安装表达合同。仍要求真实原生命令或自动回复目标、已登记 enabled/表达开关，以及明确的客户端适配；普通 SERVICE 和自主发言不扩大为目录工具调用。

每轮 `reply_resources` 只提供非空可用图库类别的名称和数量，不注入全部素材。原生表情目录由 expression 的独立 `native_faces` 资料提供，不占图库事务或素材容量。扩展宿主请将旧 `StickerReplyService.face/sendFace` 成对迁移到 `NativeFaceService.face/sendFace`，使用同一服务签发的当轮许可。模型希望用图时查询选中类别；每图描述包含最多 48 个 Java 字符的画面摘要（有省略标记）和完整用途，不返回源群、作者、源消息或路径。完整类别结果最多 7800 字符，并检查已知输入预算余量；预算不足明确返回 complete=false、空 items 和原因码。默认最多展开两个类别，同请求同类别复用同一回执。

目录查询必须是请求 `tools` 中的结构化 `sticker_list` 调用，参数为本轮类别的 `categoryId`，不是正文中的 DSML 或 XML。空类别表示本轮没有可用素材（也可能处于冷却），不等于查询故障。资料签名或配置失效会明确报错；白名单、插件或客户端筛选后缺少必要工具，也会在模型请求前说明，不静默隐藏工具。正文泄漏时的有限纠正见[交互规则](../../../../teanekoagent/llm/framework/interaction/README.md#内部工具标记泄漏)。

本轮成功且未截断的真实工具回执才能授权 ID；另一群、历史记录、伪造描述和旧请求中的同 ID 都不能替代当前查询。一次失败/不完整类别不妨碍选择另一个完整类别。工具回填在普通历史中使用原临时结果投影，不长期重复注入整份目录与签名。

配置文件为 config/agent/media-replies.yml，见[模板](../../../../../../../resources/templates/config/agent/media-replies.yml)：

| 参数 | 默认及语义 |
| --- | --- |
| enabled | true，媒体表达总开关；expression.yml 的表达开关仍须开启 |
| max-per-reply | 2 张表情包，允许 1–4；同一 ID 不重复；原生表情最多四条且不重复，全部步骤仍受 expression 的总条数约束 |
| max-categories | 2 类，允许 1–2；完整与不完整查询都占一次类别展开位置 |
| cooldown-turns | 3；同区域已准入的媒体对话尝试中回避近期展示，失败尝试也计轮次，其他区域独立 |
| max-category-characters | 7800，允许 1024–7800，低于原工具回填 8000 字符上限；不能截断目录后仍标 complete=true |
| native-faces | 按 client 配置不透明 ID 到描述，单客户端最多 64 项；省略整个字段时使用客户端默认目录。显式 `{}` 保持禁用；显式目录中未列出的客户端或 `onebot: {}` 不会恢复默认值。网页 Unicode 固定目录沿用原行为，不由此字段配置 |

区域开关 stickerReplyEnabled 和 nativeExpressionsEnabled 默认 true，分别使用原 `/cfg set agent 字段 false` 关闭。采集开关独立：关闭 stickerCollectEnabled 或 collect-enabled 仍可使用已有图库；关闭 stickers.yml 的 enabled 停止图库选择，原生表情仍由媒体和区域开关控制。

最终模型答案沿用[表达信封](../expression/README.md)，资源必须使用独立控制行。例如把下例的当轮标识和素材 ID 替换为本轮实际值：

```text
⟦TNK:当轮标识|BEGIN|protocol=teaneko:expression|v=1⟧
⟦TNK:当轮标识|TEXT|wait=0⟧
好呀
⟦TNK:当轮标识|STICKER|id=本轮查询ID|mode=reply|wait=700⟧
⟦TNK:当轮标识|FACE|id=14|mode=plain|wait=500⟧
⟦TNK:当轮标识|END⟧
```

STICKER/FACE 不跟正文，只能 plain/reply，不能 at；每个资源单独创建消息，原生表情不进入图库数量或人类热度。最终答案只生成一次，后端不为选中图片或逐段发送追加模型调用。

## 发送许可、占用与真实统计

分析缓存最多 2048 项。人工删除且文件已回收、无读占用的决定分行保留，不占缓存名额，也不再随主目录整体编码。同一指纹在视觉分析前按键复核，普通重复采集不能解除人工删除。

管理容量中的 `cacheEntries` 表示缓存占用，`deletedDecisions` 表示独立删除决定；`catalogCharacters/catalogCharacterLimit` 表示主目录 JSON 字符数及上限，达到八成时 `catalogNearLimit=true`。替换存储未提供的数值为 -1，表示未知。主目录仍有 8,388,608 个 Java 字符上限，并非字节数。目录分页合并有界活动项与每次最多 128 个删除索引；筛选空页仍可能有 next，调用者须沿游标继续。

### 删除记录迁移与回退

默认 EasyData 在 `agent.sticker.v1` 域保留 `catalog:<id>` 根状态，新增 `deleted:<id>` 指纹行和 `deleted-ids:<id>` 公开标识索引。首次目录操作在原根锁内迁移旧删除记录，原 ID、描述、版本和拒绝语义均保留；迁移、计数、索引与本次操作同事务提交，失败一起回滚。显式恢复也在该事务内移除决定、检查缓存容量并保存回执。

升级前备份数据库及素材卷，停止旧实例后统一升级；无须改表，但会自动迁移数据。旧二进制不能读取独立删除索引，不可混跑或直接降级；回退需配套版本的数据备份，否则可能重新采集已删除素材。首次迁移耗时、历史增长及整行锁下的选图/冷却/读占用吞吐仍需真实数据库验收。

自定义 `IStickerCatalog` 可保留原内嵌 `change` 合同；分行实现须覆盖 `transact`，使根状态、删除索引和管理恢复参加同一事务，不能只提供一个脱离生产入口的删除存储。

资源资料、完整类别及单项计划由本进程宿主签名，绑定原请求、原身份/账号、配置摘要、目录版本与插件代次，有效期十分钟。签名不是可跨请求使用的权限，不持久保存签名密钥；重启不恢复旧未发送计划。新素材入库不使无关文字回答失效，选中项的 revision、指纹、当前开关和客户端目录在编译与发送前继续核验。

实例最多八项图片传输同时持有原图及 base64，容量等待在借用虚拟域响应取消，不持目录锁或文件占用。随后在目录事务取得原文件占用，在虚拟执行域读取、复核大小与摘要，再等待原守卫和条目状态检查。默认 OneBot 通过 base64 上传原始字节，原动画不变，不使用远端不可见的 file:// 路径，也不回退到旧下载 URL。文件缺失或版本变化拒绝发送，不暗中换图。

占用最长十分钟作为进程中断后的恢复边界，实际正常任务在原平台阶段结束后释放；取消观察不提前释放仍在途的读取/传输。平台已确认才幂等记录 robotShows、lastRobot 及当前区域回避。已开始发送后的停用不撤销外部动作，确认统计也不假装未发送；机器人展示永远不加入人类喜欢程度评分。

区域轮次目录最多 1024 项，保留七天，只有十分钟以上未更新的旧区域可在满载时让位；每区域保留最近 16 个请求和至多 16 轮内的已用 ID。类别缓存最多 1024 个请求、每请求最多两页，随原十分钟资料失效；真实展示幂等摘要最多 8192 项、保留十分钟，均不保存原对话。

## 扩展客户端编码

已有 Spring Bean 实现 IExpressionClientAdapter，添加 @TeaNekoExpressionClient(clientId)，由 ExpressionClientRegistry 使用原 scanner 注册；重复 client、错误接口或不支持版本明确拒绝，未知 client 不推测图片和表情能力。

- images 明确是否支持读取图库后的内联上传；faces 返回当前客户端允许的有界原生目录。ID 对模型是不透明值，只有该适配器解释其编码。
- image/face 每次建立独立消息，只可 plain/reply，并返回有真实消息 ID 的确认阶段；保留原平台状态、零重试和失败不自动补发，不能将任务“接受”当作成功。
- 声明 @PluginOwned 时沿用原插件目录及代次；目录或插件换代使旧计划失效。实现仍由原容器拥有，不在单例中保存当前用户，不关闭借用控制。

默认 [OnebotExpressionClient](../../../onebot/common/agent/OnebotExpressionClient.java) 提供图片和 face。客户端通用独立素材发送规则位于 `teanekoclient/general/agent/AgentMediaSender`，平台协议与默认目录保留在各客户端。新增其他客户端只需实现该端口及注解，不修改协议解析或中央分支；扩展新的资源指令继续使用 [表达处理器](../expression/README.md#扩展开发)。
