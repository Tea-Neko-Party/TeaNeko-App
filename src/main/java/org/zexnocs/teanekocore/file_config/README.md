# 一. File Config 结构介绍

`file_config` 用于把配置数据类映射到本地配置文件，并支持 JSON/YAML 解析、模板复制、默认构造和热重载。

4.7.0-l 新增 `withDocument`：只接受扫描注册的配置类型，在原类型锁内借用 `FileConfigDocument`，读取未展开的有界原树；`prepare/commit` 原子保存磁盘，`publish` 单独发布缓存。能力不得保留到回调之外，回调不申请其他类型锁或等待网络。格式解析器须实现 `IFileDocumentParser`；不支持的格式明确拒绝文档编辑。

4.8.2-l 起，`FileConfigScanner` 在单例创建时发现配置类型，提供缓存查询与低频显式重扫；`FileConfigService` 和管理目录复用该结果。`reload()` 只重新加载配置值，不执行类路径扫描；统一重载服务先重扫类型及解析器，再加载配置。新增类型必须已能被当前类加载器发现，新增依赖仍需重启应用容器。

普通业务使用 `get()` 或 `requireCurrent()` 查询配置。模型参数与凭据需要固定同一发布版本时，使用 `withRuntime(type, stamp -> ...)`：只借用原类型锁并读取缓存版本，不创建文档、不读取磁盘或模板，也不要求解析器支持文档编辑。回调只能执行短同步查询，不持锁等待网络或其他线程。`withDocument()` 留给实际原文档管理。

原 `write` 与 `reload` 使用同一类型锁。磁盘已变化时，不允许旧缓存对象覆盖；`write` 仍表示显式保存对象值，可能写出已展开的环境值。文档编辑保留未改原节点与环境模板，但 YAML 注释和排版会规范化。网页的字段白名单、权限和持久回执属于管理应用层，见[文件配置说明](../../../../../../../docs/development/web-console-files.md)。

| 区域 | 作用 |
|:---:|---|
| `api` | 文件配置数据接口、配置注解和文件类型枚举。 |
| `interfaces` | 文件配置服务接口、文件类型解析器接口和解析器注解。 |
| `parser` | 内置 JSON 和 YAML 解析器。 |
| `exception` | 配置数据缺失异常。 |
| `FileConfigService` | 配置加载、写入、缓存和 reload。 |
| `FileConfigScanner` | 实现 `IScanner`，缓存配置类型声明并支持显式重扫。 |
| `FileTypeScanner` | 扫描 `@FileTypeParser` 并按 `FileConfigType` 注册解析器。 |

# 二. 配置加载规则

配置文件根目录是项目或 jar 同级的：

```java
FileConfigService.ROOT_PATH // config
```

模板目录是 classpath 下的：

```java
FileConfigService.TEMPLATE_PATH // templates/config
```

模板查找绑定已注册配置类型的类加载器；首次复制与文档预览遵守相同规则。异步请求线程继承的 Web 容器类加载器不决定模板归属，避免容器重启后仍访问已停止的资源入口。

加载顺序：

```markdown
1. 从 FileConfigScanner 的已发布缓存读取带 @FileConfig 且实现 IFileConfigData 的类型。
2. 根据 @FileConfig.path、value 和 FileTypeParser.getSuffix() 构造 config 文件路径。
3. 如果 config 文件存在，直接读取并反序列化。
4. 如果 config 文件不存在，尝试从 classpath:templates/config 下复制模板。
5. 如果模板也不存在，使用无参构造器创建默认配置，并写入 config 目录。
6. 成功加载后放入内存缓存。
```

# 三. 主要 API

| API | 说明 |
|---|---|
| `@FileConfig(value, path, type)` | 标记配置数据类。`value` 是文件名，`path` 是相对 `config/` 的目录，`type` 默认 `JSON`。 |
| `IFileConfigData` | 文件配置数据标记接口，继承 `Serializable`。实现类需要无参构造器。 |
| `FileConfigType.JSON` | `.json` 文件，内置解析器支持带 `#` 注释的 JSON。 |
| `FileConfigType.YAML` | `.yml` 文件。 |
| YAML 环境占位符 | Core 在解析节点后统一展开 `${NAME}` / `${NAME:默认值}`；支持字符串、嵌套列表/Map，字段名不展开，缺失必需变量拒绝本次加载。 |
| `@FileConfig(sensitive = true)` | 加载失败不记录原始异常；普通序列化受只写字段约束，显式本地 YAML 写回保留当前只写字段。 |
| `IFileConfigService.get(Class<T>)` | 获取最后一次成功加载的配置实例。 |
| `IFileConfigService.requireCurrent(Class<T>)` | 读取最近一次加载成功的数据，最新加载失败时明确拒绝。 |
| `IFileConfigService.withRuntime(type, action)` | 同一类型发布锁内查询缓存版本及配置，不进入文档与文件读取。 |
| `IFileConfigService.write(IFileConfigData)` | 写回配置文件并刷新缓存。 |
| `IFileConfigService.reload()` | 重新加载当前容器已注册类型的配置值，发布新的加载代次。 |
| `@FileTypeParser(FileConfigType.X)` | 标记自定义文件类型解析器。 |
| `IFileTypeParser.fromFileToData(...)` | 从输入流读取配置对象。 |
| `IFileTypeParser.fromDataToWrite(...)` | 将配置对象写入文件。 |
| `IFileTypeParser.getSuffix()` | 返回文件后缀，不包含 `.`。 |

# 四. 使用示例

```java
@FileConfig(value = "bot", path = "teaneko", type = FileConfigType.JSON)
public class BotConfig implements IFileConfigData {
    public String token = "";
    public boolean enabled = true;
}

BotConfig config = fileConfigService.get(BotConfig.class);
config.enabled = false;
fileConfigService.write(config);
```

写入须使用最近一次加载的当前对象。文件已被外部修改或对象已被重载替换时，写入会报告版本冲突；重新读取并核对修改后再提交。

对应文件路径：

```markdown
config/teaneko/bot.json
```

如果存在模板，模板路径为：

```markdown
classpath:templates/config/teaneko/bot.json
```

# 五. 注意事项

| 场景 | 说明 |
|---|---|
| 构造器中读取配置 | 如果在 Bean 构造器里读取配置，可能早于 reload 完成。建议依赖 `IReloadService` 或在 `ApplicationReadyEvent` 后读取。 |
| 自定义解析器 | 同一个 `FileConfigType` 只应有一个解析器；重复注册时保留先扫描到的解析器并记录 warn。 |
| 写入 | `write` 会创建父目录、写文件并更新缓存。 |
| 占位符与写回 | 加载不自动改写文件；显式 write 写入当前对象，可能已展开环境变量。需要保留占位符时直接编辑原 YAML，不保存已解析对象覆盖模板。 |
| 初始化顺序 | `FileConfigScanner` 与 `FileTypeScanner` 的优先级高于 `FileConfigService`，保证类型和解析器先注册。 |

# 六. 兼容读取与严格读取

`IFileConfigService.get(type)` 返回最后一次成功加载的数据。后续重载失败时保留原有效对象，兼容已有业务的缓存读法；从未加载成功则抛出 FileConfigDataNotFoundException。

`requireCurrent(type)` 仅接受最近一次已完成加载成功的数据。解析失败、解析器缺失、空解析结果或根目录不可用时明确失败，不沿用残留旧值冒充当前成功。数据与该类型的加载状态作为同一缓存记录原子发布；不提供跨多个配置类型的事务快照。

成功重载或写入会发布新的有效记录。失败记录保留最后有效值供 get 使用，只保存状态，不缓存原始异常或文件内容。严格读取的错误消息不包含配置值或原始解析异常链。根目录读取失败需要通过后续成功重载恢复；敏感文件的原始解析异常不写入日志，其他文件继续保留原诊断。

Spring 注入的 YAMLFileTypeParser 借用当前 Environment；直接调用无参构造时使用 StandardEnvironment。字符串替换发生在 YAML 结构解析之后，不把环境值解释为新属性、表达式或额外文档；声明为数字/布尔的字段由目标类型转换，未声明类型的 Map 值保持字符串。程序显式写回不重新解析占位符，也不会触发网络请求。

自定义 IFileConfigService 实现若未提供严格状态支持，requireCurrent 明确拒绝，不能静默退回 get。新 Agent 使用严格读取主配置及模型配置，避免重载失败后继续执行；其他现有调用的读取语义保持兼容。
