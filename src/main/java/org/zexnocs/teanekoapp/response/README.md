# 一. Response 模块结构介绍

`response` 模块处理外部平台对发送请求的响应。它通过 `echo` 找到发送时注册的 `TaskFuture`，把平台原始响应解析为调用方声明的响应类型，并完成对应任务。

| 类或接口 | 作用 |
|:---:|---|
| `ResponseData` | 客户端响应 DTO，包含 `success`、`echo` 和 `rawData`。 |
| `ResponseEvent` | 客户端收到响应后推入事件系统的事件。 |
| `IResponseService` / `ResponseService` | 管理 `echo -> (task key, sendData)` 注册表，并监听 `ResponseEvent` 完成 task。 |
| `ResponseEchoDuplicateException` | 重复注册 echo 时抛出。 |
| `IMessageSendResponseData` | 消息发送响应接口，至少提供 `getMessageId()`。 |
| `IPlatformUserResponseData` | 平台用户信息响应接口。 |
| `IGroupMemberResponseData` | 群成员信息响应接口。 |

# 二. 响应流程

1. 发送前登记 `echo`、原任务和响应类型。标准 `SentEvent` 在交付客户端时开放本次尝试的回执认领。
2. OneBot 将回执交给 `IResponseService.receive`。来源和 `echo` 匹配后，只有首条回执能认领本次发送。回执事件及其直接异步监听借用原任务名额，监听器另行提交的任务仍须正常准入。
3. 结算监听器按声明类型解析结果，提交给原任务。回执解码失败、通知被取消或中途失败导致无法结算时，以不可重试异常结束原发送。
4. 原任务和监听器登记的业务均收尾后，归还名额并清除登记。调用方已超时时，迟到回执只完成清理。

手动登记和未使用标准发送事件的适配器沿用普通事件准入。OneBot 的消息、回执和写入各自仍有独立的传输容量限制。

OneBot 按原策略重试时给新报文分配新的协议 `echo`。前一次的重复回执不能结算下一次发送。事件监听器继续看到最初的逻辑 `echo`。

# 三. 数据结构

| 字段 | 类型 | 说明 |
|---|---|---|
| `success` | `boolean` | 平台响应是否成功。常见平台可从 `status == "ok"` 转换而来。 |
| `echo` | `String` | 匹配发送请求的唯一标识。 |
| `rawData` | `List<Map<String, Object>>` | 平台响应原始数据，由 `ResponseService` 转换成调用方声明的响应类型列表。 |

# 四. 核心 API

| API | 说明 |
|---|---|
| `IResponseService.register(String, UUID, ISendData<?>)` | 注册一个待响应的发送请求。 |
| `IResponseService.receive(source, event, events)` | 客户端适配器按来源递交已收到的回执，返回包含异步监听收尾的阶段。 |
| `IResponseService.unregister(String)` | 解除手动登记。标准发送在任务物理收尾时关闭自己的登记，同时清理当前协议 echo。 |
| `ResponseService.onResponseEvent(ResponseEvent)` | 事件监听入口，优先级为 `Integer.MIN_VALUE`。 |
| `IMessageSendResponseData.getMessageId()` | 获取发送成功后的平台消息 ID。 |
| `IPlatformUserResponseData.getPlatformUserId()` | 获取平台用户唯一 ID。 |
| `IPlatformUserResponseData.getLevel()` | 获取平台用户等级。 |
| `IPlatformUserResponseData.getNickname()` | 获取平台用户昵称。 |
| `IGroupMemberResponseData` getter | 获取群成员昵称、用户 ID、群名片、入群时间、最后发言时间、等级、头衔和角色。 |

# 五. 解析规则

| 条件 | 行为 |
|---|---|
| `responseType == null` | 完成空列表结果。 |
| `responseType == Void.class` | 完成空列表结果。 |
| `rawData == null` 或为空 | 完成空列表结果。 |
| `sendData.getObjectMapper() != null` | 优先使用发送数据自带 mapper。 |
| 未提供 mapper | 使用默认 `JsonMapper`，并启用 `ACCEPT_SINGLE_VALUE_AS_ARRAY`。 |
| 解析异常 | 强制异常完成 task，并写入 `ILogger#errorWithReport`。 |

# 六. 注意事项

| 项 | 说明 |
|---|---|
| 不建议外部直接调用 | 业务代码通常通过 `sender` 发送并等待 future，不直接操作 `ResponseService`。 |
| echo 必须可匹配 | 平台响应必须原样带回发送时的 echo，否则响应会被记录为未注册并忽略。 |
| rawData 形态 | 当前实现把 rawData 转为 `List<responseType>`，即使单对象响应也会按列表处理。 |
