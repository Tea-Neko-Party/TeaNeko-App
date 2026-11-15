package org.zexnocs.teanekoplugin.web.common;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.zexnocs.teanekoclient.web.WebChat;
import org.zexnocs.teanekoclient.web.WebRoomPreparations;
import org.zexnocs.teanekocore.database.configdata.ConfigEditService;
import org.zexnocs.teanekocore.logger.ILogger;
import org.zexnocs.teanekocore.plugin.PluginAccess;
import org.zexnocs.teanekocore.plugin.PluginDescriptor;
import org.zexnocs.teanekocore.plugin.PluginRegistry;
import org.zexnocs.teanekocore.reload.ReloadService;
import org.zexnocs.teanekocore.utils.scanner.BeanScanner;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 用真实插件归属检查和网页私聊扩展复现房间准备入口，隔离数据库写入。
 * <br>2026/11/14：覆盖启动登记、启停后再次准备及迟到完成的代次检查。
 *
 * @author zExNocs
 * @date 2026/11/14
 * @since 4.9.1-l
 * @version 4.9.1-l
 */
class WebRoomPreparationsTest {
    private final AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
    private final PluginRegistry plugins = new PluginRegistry(List.of(
            () -> new PluginDescriptor("web.common", "1", 1, Set.of())));
    private final ConfigEditService configs = mock(ConfigEditService.class);
    private final ILogger logger = mock(ILogger.class);
    private final BeanScanner scanner = spy(new BeanScanner(context, logger));
    private final WebChat.Room room = new WebChat.Room("private", "PRIVATE", "测试私聊",
            "private@test", 1, List.of(), Instant.now());

    /** 由原重载服务初始化实际准备目录，不在测试中手动补登记方法。 */
    @BeforeEach
    void initialize() {
        context.registerBean(PluginRegistry.class, () -> plugins);
        context.registerBean(ConfigEditService.class, () -> configs);
        context.registerBean(ILogger.class, () -> logger);
        context.registerBean(BeanScanner.class, () -> scanner);
        context.register(PluginAccess.class, WebPrivateAgentPreparation.class,
                WebRoomPreparations.class, ReloadService.class);
        context.refresh();
        clearInvocations(scanner);
    }

    /** 释放本用例创建的容器，不保留跨用例扩展或配置状态。 */
    @AfterEach
    void close() {
        context.close();
    }

    /**
     * 首次准备能进入真实业务扩展，停用时跳过，恢复后重新执行且不重新发现 Bean。
     * @throws Exception 当准备未在期限内完成时
     */
    @Test
    void preparesPrivateRoomAcrossPluginSwitchesWithoutDiscovery() throws Exception {
        when(configs.initializeIfAbsent(any(), anyString(), any(), any()))
                .thenReturn(CompletableFuture.completedStage(true));
        var preparations = context.getBean(WebRoomPreparations.class);
        preparations.prepare(room, () -> {}).toCompletableFuture().get(5, TimeUnit.SECONDS);
        plugins.setEnabled("web.common", false);
        preparations.prepare(room, () -> {}).toCompletableFuture().get(5, TimeUnit.SECONDS);
        verify(configs).initializeIfAbsent(any(), anyString(), any(), any());
        plugins.setEnabled("web.common", true);
        preparations.prepare(room, () -> {}).toCompletableFuture().get(5, TimeUnit.SECONDS);
        verify(configs, times(2)).initializeIfAbsent(any(), anyString(), any(), any());
        verifyNoInteractions(scanner);
    }

    /**
     * 准备实际完成前不报告成功，停启后的旧授权和迟到完成均不可恢复有效。
     * @throws Exception 当等待真实完成结果失败时
     */
    @Test
    void rejectsLatePreparationAfterPluginRestart() throws Exception {
        var pending = new CompletableFuture<Boolean>();
        var checked = new CompletableFuture<Runnable>();
        when(configs.initializeIfAbsent(any(), anyString(), any(), any())).thenAnswer(invocation -> {
            checked.complete(invocation.getArgument(3));
            return pending;
        });
        try {
            var work = context.getBean(WebRoomPreparations.class).prepare(room, () -> {})
                    .toCompletableFuture();
            var guard = checked.get(5, TimeUnit.SECONDS);
            assertFalse(work.isDone());
            plugins.setEnabled("web.common", false);
            plugins.setEnabled("web.common", true);
            assertThrows(IllegalStateException.class, guard::run);
            pending.complete(true);
            var failure = assertThrows(ExecutionException.class, () -> work.get(5, TimeUnit.SECONDS));
            assertInstanceOf(IllegalStateException.class, failure.getCause());
            verifyNoInteractions(scanner);
        } finally {
            pending.cancel(false);
        }
    }
}
