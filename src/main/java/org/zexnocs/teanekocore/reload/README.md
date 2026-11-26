# 一. Reload 结构介绍

`reload` 提供统一的热重载入口。所有需要扫描或重新加载运行期数据的模块都可以实现 `IReloadable`，由 `ReloadService` 在启动和手动 reload 时统一管理。

| 区域 | 作用 |
|:---:|---|
| `api` | `IReloadable` 和 `IScanner` 基础接口。 |
| `interfaces` | `IReloadService` 服务接口。 |
| `AbstractScanner` | 扫描器抽象基类，封装初始化、清理和重扫流程。 |
| `ReloadService` | 扫描所有 `IReloadable` Bean，并按优先级初始化和重载。 |

# 二. 核心流程

```markdown
1. Spring 创建 ReloadService。
2. ReloadService 在 @PostConstruct 中扫描所有 IReloadable Bean。
3. 按 getPriority() 从大到小排序。
4. 对每个 reloadable 先加入管理列表，再调用 init()。失败时记录错误并继续处理其余对象。
5. 调用 reloadAll() 时，按管理列表顺序调用 reload()。
6. 单个 reloadable 失败会被 ILogger#errorWithReport 记录，不会阻断后续对象 reload。
```

# 三. 主要 API

| API | 说明 |
|---|---|
| `IReloadable.reload()` | 热重载逻辑。 |
| `IReloadable.init()` | 初始化逻辑。通常用于防止启动阶段重复加载。 |
| `IReloadable.getPriority()` | 重载优先级，数值越大越先 init。默认 `0`。 |
| `IScanner` | 扫描器标记接口，继承 `IReloadable`。 |
| `IReloadService.addReloadable(IReloadable)` | 手动加入可重载对象，并立即调用一次 `init()`。 |
| `IReloadService.reloadAll()` | 同步调用所有已管理对象的 `reload()`。 |
| `AbstractScanner._scan()` | 子类实现的扫描逻辑。 |
| `AbstractScanner._clear()` | 兼容扫描器的清理钩子。 |
| `SnapshotScanner.scanSnapshot()` | 构建本次候选目录，正常返回后供查询使用。 |

## 发布扫描结果

查询使用最近一次成功发布的完整目录。初始化和显式重扫先在局部变量中构建并校验全部映射，再替换快照。初始化失败时查询报告尚未就绪，重扫失败时仍可读取旧目录。单个目录和多索引目录可参考[事件类型](../event/core/EventScanner.java)与[配置管理器](../database/configdata/scanner/ConfigManagerScanner.java)。

`AbstractScanner.reload()` 依次调用 `_clear()` 和 `_scan()`。维护对外可读的目录时，不能在第一步清空正在提供查询的映射。依赖其他目录的服务使用较低的 `getPriority()`，确保依赖先初始化。
