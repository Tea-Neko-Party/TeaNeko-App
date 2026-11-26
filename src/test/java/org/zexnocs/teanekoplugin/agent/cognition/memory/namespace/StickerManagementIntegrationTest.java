package org.zexnocs.teanekoplugin.agent.cognition.memory.namespace;

// 2026/11/07：接口统一使用 I 前缀，调用合同与持久数据保持不变。

// 2026/11/07：认知业务契约归入插件，纯会话数据沿用运行底座。

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.zexnocs.teanekoagent.runtime.AgentScope;
import org.zexnocs.teanekoapp.client.TeaNekoClientScanner;
import org.zexnocs.teanekoapp.fake_client.FakeClient;
import org.zexnocs.teanekocore.actuator.execution.ExecutionControl;
import org.zexnocs.teanekocore.actuator.task.TaskFuture;
import org.zexnocs.teanekocore.actuator.task.interfaces.ITaskResult;
import org.zexnocs.teanekocore.actuator.task.interfaces.ITaskService;
import org.zexnocs.teanekocore.command.api.CommandPermission;
import org.zexnocs.teanekocore.event.EventService;
import org.zexnocs.teanekocore.event.core.EventHandlerScanner;
import org.zexnocs.teanekocore.event.interfaces.IEvent;
import org.zexnocs.teanekocore.file_config.interfaces.IFileConfigService;
import org.zexnocs.teanekocore.framework.function.IMethodCallable;
import org.zexnocs.teanekocore.logger.ILogger;
import org.zexnocs.teanekocore.plugin.PluginAccess;
import org.zexnocs.teanekocore.plugin.PluginDescriptor;
import org.zexnocs.teanekocore.plugin.management.IManagementAuthority;
import org.zexnocs.teanekocore.plugin.management.IManagementResource;
import org.zexnocs.teanekocore.plugin.management.ManagementContext;
import org.zexnocs.teanekocore.plugin.management.ManagementGateway;
import org.zexnocs.teanekocore.utils.scanner.BeanScanner;
import org.zexnocs.teanekocore.utils.scanner.inerfaces.IClassScanner;
import org.zexnocs.teanekoplugin.agent.expression.ExpressionPlugin;
import org.zexnocs.teanekoplugin.agent.expression.sticker.IStickerLifecycle;
import org.zexnocs.teanekoplugin.agent.expression.sticker.StickerCollectingEvent;
import org.zexnocs.teanekoplugin.agent.expression.sticker.StickerCommittedEvent;
import org.zexnocs.teanekoplugin.agent.expression.sticker.StickerEvents;
import org.zexnocs.teanekoplugin.agent.expression.sticker.StickerManagement;
import org.zexnocs.teanekoplugin.agent.expression.sticker.StickerManagementResources;
import org.zexnocs.teanekoplugin.agent.expression.sticker.StickerManagementService;
import org.zexnocs.teanekoplugin.agent.expression.sticker.StickerSettings;
import org.zexnocs.teanekoplugin.agent.expression.sticker.Stickers;
import org.zexnocs.teanekoplugin.agent.expression.sticker.file_config.AgentStickerFileConfig;
import org.zexnocs.teanekoplugin.contract.core.PluginRegistries;
import org.zexnocs.teanekoplugin.contract.sticker.StickerObserver;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.zexnocs.teanekoplugin.agent.cognition.memory.namespace.StickerCollectionIntegrationTest.Harness;
import static org.zexnocs.teanekoplugin.agent.cognition.memory.namespace.StickerCollectionIntegrationTest.png;
import static org.zexnocs.teanekoplugin.agent.cognition.memory.namespace.StickerCollectionIntegrationTest.source;

// 2026/11/04：按依赖方向整理类型引用，业务标识和序列化数据不变。

/**
 * 复用真实 DTO 与文件夹具，仅检查全局管理、删除保护及刷新与人工写入的仲裁。
 *
 * <br>2026/11/03：将本实现版本归属调整为 4.6.2-l。
 * <br>2026/11/04：校正 @since 为首次引入版本。
 * <br>2026/11/04：按依赖方向与组件职责迁移包位置，保留原协议、持久标识和业务行为。
 * <br>2026/11/05：客户端目录按实际初始化流程建立，管理请求只查缓存。
 * <br>2026/11/06：验证旧管理回执迁移和清理后素材版本仍阻止重复修改。
 * <br>2026/11/07：认知业务与宿主生命周期解耦，保留原身份、事务及异步完成边界。
 *
 *
 * @author zExNocs
 * @date 2026/11/03
 * @since 4.6.2-l
 * @version 4.9.0-l
 */
@Timeout(30)
class StickerManagementIntegrationTest {
    @TempDir Path directory;
    /**
     * 2026/11/06：旧管理回执迁入临时表；清理后仍由素材版本阻止重复修改。
     * @throws Exception 当测试图片生成失败时
     */
    @Test
    void migratedManagementReceiptsCanBeClearedWithoutReapplyingChanges() throws Exception {
        try (var f = new Fixture(directory)) {
            f.authorize();
            var id = f.h.collect(source("群甲", png(33))).getStickerId();
            var pin = f.request(id, StickerManagement.Action.PIN);
            var result = f.change(pin);
            var namespace = "agent.sticker.v1";
            var target = "catalog:" + f.h.file.snapshot().catalogId();
            // 将已提交的统一视图放回旧主行，验证真实旧版本格式，而非只验证新写入。
            var legacy = f.h.db.mapper.writeValueAsString(f.h.state());
            f.h.db.clearTemporary();
            f.h.db.seedFactRow(namespace, target, "state", legacy);
            assertTrue(f.change(pin).replayed());
            assertFalse(f.h.db.mapper.readTree(f.h.db.storedValue(namespace, target, "state")).has("operations"));
            assertTrue(f.h.db.temporaryValue(namespace, target, "observations").contains(pin.operationId().toString()));
            int notices = f.observer.notices.size();
            f.h.db.clearTemporary();
            assertThrows(CompletionException.class, () -> f.change(pin));
            assertEquals(result.revision(), f.entry(id).getRevision());
            assertTrue(f.entry(id).isPinned());
            assertEquals(notices, f.observer.notices.size());
        }
    }
    /**
     * 待容器装配完成后绑定真实事件适配器，不替换业务行为。
     * <br>2026/11/03：将本实现版本归属调整为 4.6.2-l。
     *
     * <br>2026/11/04：校正 @since 为首次引入版本。
     *
     * <br>2026/11/04：按依赖方向与组件职责迁移包位置，保留原协议、持久标识和业务行为。
     * <br>2026/11/07：认知业务与宿主生命周期解耦，保留原身份、事务及异步完成边界。
     *
     *
     * @author zExNocs
     * @date 2026/11/03
     * @since 4.6.2-l
     * @version 4.9.0-l
     */
    private static final class Hook implements IStickerLifecycle {
        IStickerLifecycle target;
        /**
         * @param source 原候选
         * @param settings 当前配置
         * @return 实际事件决策
         */
        @Override public CompletionStage<Decision> before(Stickers.Source source, StickerSettings settings){return target.before(source,settings);}
        /** @param notice 已提交结果 */
        @Override public void committed(Notice notice){target.committed(notice);}
    }
    /**
     * 共用既有存储，新增真实资源注册与显式授权；不启动 HTTP 或真实模型。
     * <br>2026/11/05：初始化客户端缓存供重新分析定位来源。
     * <br>2026/11/03：将本实现版本归属调整为 4.6.2-l。
     *
     * <br>2026/11/04：校正 @since 为首次引入版本。
     *
     * <br>2026/11/04：按依赖方向与组件职责迁移包位置，保留原协议、持久标识和业务行为。
     * <br>2026/11/07：认知业务与宿主生命周期解耦，保留原身份、事务及异步完成边界。
     *
     *
     * @author zExNocs
     * @date 2026/11/03
     * @since 4.6.2-l
     * @version 4.9.0-l
     */
    private static final class Fixture implements AutoCloseable {
        final Hook hook=new Hook();
        final Harness h;
        final ExecutionControl control=ExecutionControl.create();
        final AtomicBoolean authorized=new AtomicBoolean(true);
        final StickerObserver observer=new StickerObserver();
        final ManagementGateway gateway;
        final AgentScope refreshScope;
        /**
         * 2026/11/05：模拟原重载服务初始化客户端目录，不让业务调用触发扫描。
         * @param path 测试目录
         */
        @SuppressWarnings("unchecked")
        Fixture(Path path){
            h=new Harness(path,hook);var logger=mock(ILogger.class);var beans=h.context.getBeanFactory();
            var files=mock(IFileConfigService.class);when(files.requireCurrent(AgentStickerFileConfig.class)).thenReturn(h.file);
            // 2026/11/07：管理网关继续验证业务资源的实际插件归属。
            var plugins = PluginRegistries.enabled(List.of(new PluginDescriptor("test.stickers", "1", 1, Set.of())),
                    ExpressionPlugin.class);
            var client=new FakeClient(logger).handleGroupMessage("管理分析群","用户","昵称",CommandPermission.MEMBER,"你好").getData().getClient();refreshScope=new AgentScope(client.getClientId(),"管理分析群");
            beans.registerSingleton("client",client);beans.registerSingleton("observer",observer);beans.registerSingleton("plugins",plugins);
            beans.registerSingleton("files",files);beans.registerSingleton("library",h.library);beans.registerSingleton("registry",h.registry);
            beans.registerSingleton("logger",logger);beans.registerSingleton("virtualExecutor",h.executor);
            var scanner=new BeanScanner(h.context,logger);beans.registerSingleton("scanner",scanner);var classes=mock(IClassScanner.class);
            doReturn(Set.of(StickerCollectingEvent.class,StickerCommittedEvent.class)).when(classes).getClassesWithInterface(IEvent.class);
            var access = new PluginAccess(plugins);
            var handlers = new EventHandlerScanner(scanner, logger, classes);
            handlers.installPlugins(access);
            handlers.init();
            var tasks = mock(ITaskService.class);
            when(tasks.subscribeWithFuture(anyString(),anyString(),any(IMethodCallable.class),eq(Void.class))).thenAnswer(call->{
                try{
                    return TaskFuture.fromStage(logger,"素材事件",CompletableFuture.completedStage(call.<IMethodCallable<ITaskResult<Void>>>getArgument(2).call()));
                }
                catch(Exception failure){return TaskFuture.fromStage(logger,"素材事件",CompletableFuture.failedStage(failure));}
            });
            var events = new EventService(logger, handlers, tasks);
            events.installPluginAccess(access);
            beans.registerSingleton("events", events);
            // 2026/11/05：管理入口复用客户端缓存目录，不再在操作时发现客户端 Bean。
            h.context.register(TeaNekoClientScanner.class, StickerEvents.class,
                    StickerManagementService.class, StickerManagementResources.Catalog.class,
                    StickerManagementResources.Preview.class, StickerManagementResources.Change.class,
                    StickerManagementResources.Operation.class);
            h.context.getBean(TeaNekoClientScanner.class).init();
            hook.target=h.context.getBean(StickerEvents.class);h.file.setEventPlugins(List.of("test.stickers"));
            gateway=new ManagementGateway(plugins,List.of(h.context.getBean(StickerManagementResources.Catalog.class),h.context.getBean(StickerManagementResources.Preview.class),h.context.getBean(StickerManagementResources.Change.class),h.context.getBean(StickerManagementResources.Operation.class)),beans.getBeanProvider(IManagementAuthority.class));
        }
        /** 显式安装授权，不存在任何默认开放逻辑。 */
        void authorize(){
            h.context.getBeanFactory().registerSingleton("authority",(IManagementAuthority)(context,descriptor)->authorized.get()?CompletableFuture.completedStage(null):CompletableFuture.failedStage(new SecurityException("测试授权已撤销。")));
        }
        /** @return 当前可信全局上下文 */
        ManagementContext context(){return new ManagementContext("测试管理员","global",UUID.randomUUID(),control);}
        /**
         * @param descriptor 明确资源
         * @param request 固定请求
         * @return 真实网关结果
         */
        Object call(IManagementResource.Descriptor descriptor,Object request){
            return gateway.execute(descriptor.key(),context(),request).toCompletableFuture().join();
        }
        /**
         * @param id 原 ID
         * @return 当前目录条目
         */
        Stickers.Entry entry(String id) {
            // 2026/11/05：断言公开管理对象时同时查独立删除目录，不要求墓碑常驻活动主行。
            return h.catalog.transact(h.file.snapshot(), transaction -> transaction.state().getEntries().values().stream()
                    .filter(entry -> entry.getId().equals(id)).findFirst()
                    .or(() -> transaction.deletedById(id)).orElseThrow()).toCompletableFuture().join();
        }
        /**
         * @param id 原 ID
         * @param action 明确动作
         * @return 带当前版本的请求
         */
        StickerManagement.Change request(String id,StickerManagement.Action action){return new StickerManagement.Change(UUID.randomUUID(),id,entry(id).getRevision(),action,null,action==StickerManagement.Action.REFRESH?refreshScope:null);}
        /**
         * @param request 完整请求
         * @return 已提交结果
         */
        StickerManagement.ChangeResult change(StickerManagement.Change request){return (StickerManagement.ChangeResult)call(StickerManagementResources.CHANGE,request);}
        /**
         * @param id 后台作业
         * @return 清理完成的实际终态
         */
        Stickers.Job settled(UUID id){await().atMost(Duration.ofSeconds(8)).pollInterval(Duration.ofMillis(25)).until(()->{h.service.tick();var j=h.state().getJobs().get(id);return j!=null&&j.getStatus()!=Stickers.JobStatus.QUEUED&&j.getStatus()!=Stickers.JobStatus.RUNNING&&j.isCleanup();});return h.state().getJobs().get(id);}
        /** 关闭本测试拥有的控制与原夹具。 */
        @Override public void close(){control.close();h.close();}
    }
    /**
     * 默认拒绝、全局范围、真实预览、CAS、持久幂等与事务回滚走同一管理入口。
     * @throws Exception 当图像编码失败时
     */
    @Test void authorizesAndCommitsVersionedIdempotentChanges()throws Exception{
        try(var f=new Fixture(directory)){
            var query=new StickerManagement.Query(StickerManagement.QueryKind.CATALOG,"",10,"",null);
            assertThrows(CompletionException.class,()->f.call(StickerManagementResources.QUERY,query));f.authorize();
            var seed=f.h.collect(source("群甲",png(31)));var id=seed.getStickerId();var e=f.entry(id);
            var page=(StickerManagement.Page)f.call(StickerManagementResources.QUERY,query);assertEquals(1,page.capacity().active());assertEquals(id,page.items().getFirst().id());
            var preview=(StickerManagement.PreviewView)f.call(StickerManagementResources.PREVIEW,new StickerManagement.Preview(id,e.getRevision()));assertTrue(preview.image().startsWith("data:image/png;base64,"));assertTrue(f.entry(id).getReaders().isEmpty());
            var pin=f.request(id,StickerManagement.Action.PIN);var result=f.change(pin);assertTrue(f.entry(id).isPinned());int notices=f.observer.notices.size();
            assertTrue(f.change(pin).replayed());assertEquals(notices,f.observer.notices.size());
            assertEquals(result.revision(),((StickerManagement.ChangeResult)f.call(StickerManagementResources.OPERATION,new StickerManagement.OperationQuery(pin.operationId()))).revision());
            assertThrows(CompletionException.class,()->f.change(new StickerManagement.Change(pin.operationId(),id,result.revision(),StickerManagement.Action.DISABLE,null,null)));
            assertThrows(CompletionException.class,()->f.change(new StickerManagement.Change(UUID.randomUUID(),id,pin.expectedRevision(),StickerManagement.Action.DISABLE,null,null)));
            var disable=f.request(id,StickerManagement.Action.DISABLE);f.h.db.failingWritePrefix.set("catalog:");
            assertThrows(CompletionException.class,()->f.change(disable));f.h.db.failingWritePrefix.set(null);
            assertEquals(Stickers.EntryStatus.ACTIVE,f.entry(id).getState());assertFalse(f.h.state().getOperations().containsKey(disable.operationId()));assertEquals(notices,f.observer.notices.size());
            f.authorized.set(false);assertThrows(CompletionException.class,()->f.change(disable));f.authorized.set(true);
            var wrongScope=new ManagementContext("测试管理员","某个群",UUID.randomUUID(),f.control);
            assertThrows(CompletionException.class,()->f.gateway.execute(StickerManagementResources.CHANGE.key(),wrongScope,disable).toCompletableFuture().join());
        }
    }
    /**
     * 删除墓碑阻止同图自动复活，已有发送占用阻止回收，显式恢复后才允许重新采集。
     * @throws Exception 当本地图像处理失败时
     */
    @Test void deletionRespectsReadersAndRequiresExplicitRestore()throws Exception{
        try(var f=new Fixture(directory)){
            f.authorize();var image=png(32);var id=f.h.collect(source("群甲",image)).getStickerId();var lease=UUID.randomUUID();
            f.h.catalog.change(f.h.file.snapshot(),s->{s.getEntries().values().stream().filter(e->e.getId().equals(id)).findFirst().orElseThrow().getReaders().put(lease,Instant.now().plusSeconds(600));return true;}).toCompletableFuture().join();
            f.change(f.request(id,StickerManagement.Action.DELETE));var settings=f.h.file.snapshot();var ports=f.h.registry.select(settings);
            assertTrue(f.h.library.garbage(settings,ports).toCompletableFuture().join().isEmpty());
            assertThrows(CompletionException.class,()->f.call(StickerManagementResources.PREVIEW,new StickerManagement.Preview(id,f.entry(id).getRevision())));
            var blocked=f.h.collect(source("群乙",image));assertEquals("MANAGED_BLOCKED",blocked.getReason());assertEquals(1,f.h.analyzer.calls.get());
            f.h.catalog.change(settings,s->{s.getEntries().values().stream().filter(e->e.getId().equals(id)).findFirst().orElseThrow().getReaders().remove(lease);return true;}).toCompletableFuture().join();
            var staleRestore=f.request(id,StickerManagement.Action.RESTORE);var blobs=f.h.library.garbage(settings,ports).toCompletableFuture().join();assertEquals(1,blobs.size());assertThrows(CompletionException.class,()->f.change(f.request(id,StickerManagement.Action.RESTORE)));
            ports.assets().delete(blobs.getFirst(),settings);f.h.library.deleted(settings,ports,blobs.getFirst()).toCompletableFuture().join();assertEquals(Stickers.EntryStatus.DELETED,f.entry(id).getState());assertNull(f.entry(id).getBlob());
            assertThrows(CompletionException.class,()->f.change(staleRestore));f.change(f.request(id,StickerManagement.Action.RESTORE));assertEquals(Stickers.EntryStatus.CACHED,f.entry(id).getState());
            var recollected=f.h.collect(source("群丙",image));assertEquals(Stickers.JobStatus.SAVED,recollected.getStatus());assertEquals(id,recollected.getStickerId());
        }
    }
    /**
     * Core 事件可拒绝与建议但不可改来源；人工修正赢过迟到模型，停用项刷新仍需显式启用。
     * @throws Exception 当本地图像处理失败时
     */
    @Test void eventsFreezeAndRefreshCannotOverwriteManualCorrections()throws Exception{
        try(var f=new Fixture(directory)){
            f.authorize();var id=f.h.collect(source("群甲",png(33))).getStickerId();assertFalse(f.observer.notices.isEmpty());
            var candidate=Objects.requireNonNull(f.observer.candidate);assertThrows(IllegalStateException.class,()->candidate.suggest("迟到建议"));assertThrows(UnsupportedOperationException.class,()->candidate.setData(candidate.getData()));
            f.h.analyzer.pending=new CompletableFuture<>();var refresh=f.change(f.request(id,StickerManagement.Action.REFRESH));
            await().atMost(Duration.ofSeconds(8)).until(()->{f.h.service.tick();return f.h.analyzer.calls.get()==2;});
            var patch=new StickerManagement.Change(UUID.randomUUID(),id,f.entry(id).getRevision(),StickerManagement.Action.PATCH,new StickerManagement.Details("happy","管理员确认的画面","管理员确认的用途",List.of("开心")),null);f.change(patch);
            f.h.analyzer.pending.complete(new Stickers.Analysis(Stickers.Kind.STICKER,.99,true,"迟到画面","迟到用途","happy",List.of(),.95,"测试"));
            assertEquals(Stickers.JobStatus.FAILED,f.settled(Objects.requireNonNull(refresh.jobId())).getStatus());assertEquals("管理员确认的用途",Objects.requireNonNull(f.entry(id).getAnalysis()).usageDescription());assertEquals(Stickers.EntryStatus.DISABLED,f.entry(id).getState());assertTrue(f.entry(id).getReaders().isEmpty());
            f.h.analyzer.pending=null;var humanBefore=f.entry(id).getHumanDays();var second=f.change(f.request(id,StickerManagement.Action.REFRESH));var completed=f.settled(Objects.requireNonNull(second.jobId()));
            assertEquals(Stickers.JobStatus.SAVED,completed.getStatus());assertEquals("REFRESHED_DISABLED",completed.getReason());assertEquals(Stickers.EntryStatus.DISABLED,f.entry(id).getState());assertEquals(humanBefore,f.entry(id).getHumanDays());assertTrue(f.h.state().getRevision()>second.catalogRevision());
            f.change(f.request(id,StickerManagement.Action.ENABLE));assertEquals(Stickers.EntryStatus.ACTIVE,f.entry(id).getState());
            f.observer.veto=true;int jobs=f.h.state().getJobs().size();var rejected=f.h.library.offer(source("群丁",png(34))).toCompletableFuture().join();assertEquals("EVENT_REJECTED",rejected.reason());assertEquals(jobs,f.h.state().getJobs().size());assertTrue(Objects.requireNonNull(f.observer.candidate).isCancelled());
            f.h.file.setEventPlugins(List.of());var ignored=f.h.library.offer(source("群戊",png(35))).toCompletableFuture().join();assertNotNull(ignored.jobId());
        }
    }
}
