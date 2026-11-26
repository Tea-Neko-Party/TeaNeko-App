package org.zexnocs.teanekoplugin.onebot;

import org.junit.jupiter.api.Test;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.zexnocs.teanekoapp.command.TeaNekoCommandConverter;
import org.zexnocs.teanekoapp.config.TeaNekoConfigKey;
import org.zexnocs.teanekoapp.response.ResponseEvent;
import org.zexnocs.teanekoapp.response.ResponseService;
import org.zexnocs.teanekoapp.sender.SenderService;
import org.zexnocs.teanekoapp.sender.SentEvent;
import org.zexnocs.teanekoapp.teauser.interfaces.ITeaUserService;
import org.zexnocs.teanekoclient.onebot.core.OnebotClient;
import org.zexnocs.teanekoclient.onebot.core.OnebotDebuggerService;
import org.zexnocs.teanekoclient.onebot.core.OnebotTeaNekoClient;
import org.zexnocs.teanekoclient.onebot.data.response.params.GroupListResponseData;
import org.zexnocs.teanekoclient.onebot.data.response.params.GroupMemberResponseData;
import org.zexnocs.teanekoclient.onebot.data.response.params.StrangerInfoGetResponseData;
import org.zexnocs.teanekoclient.onebot.data.send.OnebotSendData;
import org.zexnocs.teanekoclient.onebot.data.send.params.group.GetGroupListParamsData;
import org.zexnocs.teanekoclient.onebot.event.OnebotEventShareComponent;
import org.zexnocs.teanekoclient.onebot.event.request.GroupRequestEvent;
import org.zexnocs.teanekoclient.onebot.event.request.PrivateRequestEvent;
import org.zexnocs.teanekoclient.onebot.event.teaneko.OnebotConnectEvent;
import org.zexnocs.teanekoclient.onebot.sender.group.GetGroupListSender;
import org.zexnocs.teanekoclient.onebot.sender.group.GetGroupMemberInfoSender;
import org.zexnocs.teanekoclient.onebot.sender.group.GroupAddRequestSender;
import org.zexnocs.teanekoclient.onebot.sender.message.GroupMessageSender;
import org.zexnocs.teanekoclient.onebot.sender.private_.StrangerInfoGetSender;
import org.zexnocs.teanekoclient.onebot.utils.OnebotScopeIdUtils;
import org.zexnocs.teanekocore.actuator.execution.ExecutionBusyException;
import org.zexnocs.teanekocore.actuator.task.EmptyTaskResult;
import org.zexnocs.teanekocore.actuator.task.TaskConfig;
import org.zexnocs.teanekocore.actuator.task.TaskFuture;
import org.zexnocs.teanekocore.actuator.task.TaskResult;
import org.zexnocs.teanekocore.actuator.task.TaskTestHost;
import org.zexnocs.teanekocore.actuator.task.interfaces.ITaskResult;
import org.zexnocs.teanekocore.database.configdata.interfaces.IConfigDataService;
import org.zexnocs.teanekocore.event.EventService;
import org.zexnocs.teanekocore.event.core.Event;
import org.zexnocs.teanekocore.event.core.EventHandler;
import org.zexnocs.teanekocore.event.core.EventHandlerScanner;
import org.zexnocs.teanekocore.event.core.EventListener;
import org.zexnocs.teanekocore.event.core.EventScanner;
import org.zexnocs.teanekocore.event.interfaces.IEvent;
import org.zexnocs.teanekocore.event.interfaces.IEventService;
import org.zexnocs.teanekocore.file_config.interfaces.IFileConfigService;
import org.zexnocs.teanekocore.framework.pair.IndependentPair;
import org.zexnocs.teanekocore.logger.ILogger;
import org.zexnocs.teanekocore.plugin.PluginAccess;
import org.zexnocs.teanekocore.plugin.PluginOwned;
import org.zexnocs.teanekocore.utils.scanner.inerfaces.IBeanScanner;
import org.zexnocs.teanekocore.utils.scanner.inerfaces.IClassScanner;
import org.zexnocs.teanekoplugin.contract.core.PluginRegistries;
import org.zexnocs.teanekoplugin.general.group_management.GeneralGroupManagementPlugin;
import org.zexnocs.teanekoplugin.onebot.common.BotLoginService;
import org.zexnocs.teanekoplugin.onebot.common.OnebotCommonPlugin;
import org.zexnocs.teanekoplugin.onebot.requests.OnebotRequestsPlugin;
import org.zexnocs.teanekoplugin.onebot.requests.auto_approve.SubsidiaryGroupAutoApproveByLevelRule;
import org.zexnocs.teanekoplugin.onebot.requests.auto_approve.SubsidiaryGroupAutoApproveByLevelRuleConfig;
import org.zexnocs.teanekoplugin.onebot.requests.auto_reject.LowQQLevelAutoRejectRule;
import org.zexnocs.teanekoplugin.onebot.requests.auto_reject.LowQQLevelAutoRejectRuleConfig;
import org.zexnocs.teanekoplugin.onebot.requests.review.GroupRequestReviewRule;
import org.zexnocs.teanekoplugin.onebot.requests.review.GroupRequestReviewService;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 验证平台查询之后的插件代次撤销，以及事件完成阶段覆盖真实平台回执。
 * <br>2026/11/07：停用后重新启用不能恢复原审核、拒绝、批准或上线通知。
 * <br>2026/11/21：验证全局任务满载时的真实回执分发和异步插件收尾。
 *
 * @author zExNocs
 * @date 2026/11/07
 * @since 4.9.0-l
 * @version 4.9.1-l
 */
class OnebotEventCompletionTest {
    @Test
    void eventLookupKeepsTheLastCompleteDirectoryUntilReloadSucceeds() {
        var classes = mock(IClassScanner.class);
        var events = new EventScanner(classes);
        when(classes.getClassesWithAnnotationAndInterface(Event.class, IEvent.class))
                .thenReturn(Map.of(GroupRequestEvent.class, GroupRequestEvent.class.getAnnotation(Event.class)))
                .thenAnswer(call -> {
                    assertEquals(GroupRequestEvent.class, events.getEventType(GroupRequestEvent.KEY));
                    throw new IllegalStateException("本次扫描失败");
                })
                .thenReturn(Map.of(PrivateRequestEvent.class, PrivateRequestEvent.class.getAnnotation(Event.class)));

        assertThrows(IllegalStateException.class, () -> events.getEventType(GroupRequestEvent.KEY));
        events.init();
        assertThrows(IllegalStateException.class, events::reload);
        assertEquals(GroupRequestEvent.class, events.getEventType(GroupRequestEvent.KEY));
        events.reload();
        assertNull(events.getEventType(GroupRequestEvent.KEY));
        assertEquals(PrivateRequestEvent.class, events.getEventType(PrivateRequestEvent.KEY));
    }

    /** 审核和低等级查询返回时已换代，不产生任何后续变更或发送。 */
    @Test
    void requestQueriesCannotResumeAfterDisableAndReenable() {
        var plugins = PluginRegistries.enabled(GeneralGroupManagementPlugin.class, OnebotRequestsPlugin.class);
        var access = new PluginAccess(plugins);
        var query = new CompletableFuture<StrangerInfoGetResponseData>();
        var strangers = mock(StrangerInfoGetSender.class);
        when(strangers.getPlatformUserInfo(anyString())).thenReturn(new TaskFuture<>(mock(ILogger.class), "查询", query));
        var configs = mock(IConfigDataService.class);
        var groups = mock(GroupMessageSender.class);
        var actions = mock(GroupAddRequestSender.class);
        var reviews = mock(GroupRequestReviewService.class);
        var scope = mock(OnebotScopeIdUtils.class);
        var review = new GroupRequestReviewRule(reviews, configs, strangers, scope, groups, access);
        var low = new LowQQLevelAutoRejectRule(actions, configs, strangers, groups, scope, access);
        var reviewEvent = request();
        var lowEvent = request();
        review.onNewRequest(reviewEvent);
        low.onNewRequest(lowEvent);
        var reviewDone = reviewEvent.processingCompletion().toCompletableFuture();
        var lowDone = lowEvent.processingCompletion().toCompletableFuture();
        assertFalse(reviewDone.isDone());
        assertFalse(lowDone.isDone());
        plugins.setEnabled("onebot.requests", false);
        plugins.setEnabled("onebot.requests", true);
        query.complete(mock(StrangerInfoGetResponseData.class));
        assertThrows(ExecutionException.class, () -> reviewDone.get(1, TimeUnit.SECONDS));
        assertThrows(ExecutionException.class, () -> lowDone.get(1, TimeUnit.SECONDS));
        verifyNoInteractions(configs, groups, actions, reviews);
    }

    /** 主群成员查询跨过停用和重新启用后，不能继续批准或删除审核记录。 */
    @Test
    void memberQueryCannotApproveWithAnOldGeneration() {
        var plugins = PluginRegistries.enabled(GeneralGroupManagementPlugin.class, OnebotRequestsPlugin.class);
        var members = mock(GetGroupMemberInfoSender.class);
        var query = new CompletableFuture<GroupMemberResponseData>();
        when(members.get(anyString(), anyString())).thenReturn(new TaskFuture<>(mock(ILogger.class), "成员查询", query));
        var configs = mock(IConfigDataService.class);
        when(configs.getConfigData(any(), eq(SubsidiaryGroupAutoApproveByLevelRuleConfig.class), any(TeaNekoConfigKey.class)))
                .thenReturn(Optional.of(new SubsidiaryGroupAutoApproveByLevelRuleConfig()));
        var scope = mock(OnebotScopeIdUtils.class);
        when(scope.getGroupConfigKey(anyLong())).thenReturn(new TeaNekoConfigKey("测试群"));
        var reviews = mock(GroupRequestReviewService.class);
        var actions = mock(GroupAddRequestSender.class);
        var rule = new SubsidiaryGroupAutoApproveByLevelRule(members, reviews, actions, configs, scope,
                new PluginAccess(plugins));
        var event = request();
        rule.onNewGroupRequest(event);
        var done = event.processingCompletion().toCompletableFuture();
        assertFalse(done.isDone());
        plugins.setEnabled("onebot.requests", false);
        plugins.setEnabled("onebot.requests", true);
        query.complete(mock(GroupMemberResponseData.class));
        assertThrows(ExecutionException.class, () -> done.get(1, TimeUnit.SECONDS));
        verifyNoInteractions(actions, reviews);
    }

    /**
     * 没有报告群时也必须等待实际拒绝完成，不能只等待陌生人查询。
     * @throws Exception 当测试回执未按期限完成时
     */
    @Test
    void eventCompletionIncludesThePlatformRejection() throws Exception {
        var plugins = PluginRegistries.enabled(GeneralGroupManagementPlugin.class, OnebotRequestsPlugin.class);
        var strangers = mock(StrangerInfoGetSender.class);
        var stranger = mock(StrangerInfoGetResponseData.class);
        when(stranger.getLevel()).thenReturn(1);
        when(strangers.getPlatformUserInfo(anyString())).thenReturn(new TaskFuture<>(mock(ILogger.class), "查询",
                CompletableFuture.completedFuture(stranger)));
        var configs = mock(IConfigDataService.class);
        var config = new LowQQLevelAutoRejectRuleConfig((short) 10, "测试等级不足", List.of());
        when(configs.getConfigData(any(), eq(LowQQLevelAutoRejectRuleConfig.class), any(TeaNekoConfigKey.class)))
                .thenReturn(Optional.of(config));
        var scope = mock(OnebotScopeIdUtils.class);
        when(scope.getGroupConfigKey(anyLong())).thenReturn(new TeaNekoConfigKey("测试群"));
        var actions = mock(GroupAddRequestSender.class);
        var acknowledgement = new CompletableFuture<Void>();
        when(actions.rejectAsync(anyString(), anyString())).thenReturn(acknowledgement);
        var groups = mock(GroupMessageSender.class);
        var rule = new LowQQLevelAutoRejectRule(actions, configs, strangers, groups, scope, new PluginAccess(plugins));
        var event = request();
        rule.onNewRequest(event);
        var done = event.processingCompletion().toCompletableFuture();
        assertFalse(done.isDone());
        acknowledgement.complete(null);
        done.get(1, TimeUnit.SECONDS);
        verifyNoInteractions(groups);
    }

    /** 上线查询尚未完成时停用，迟到群列表不能发送上线消息。 */
    @Test
    void loginQueryCannotSendAfterRevocation() {
        var plugins = PluginRegistries.enabled(OnebotCommonPlugin.class);
        var lists = mock(GetGroupListSender.class);
        var query = new CompletableFuture<ITaskResult<List<GroupListResponseData>>>();
        when(lists.get()).thenReturn(new TaskFuture<>(mock(ILogger.class), "群列表", query));
        var groups = mock(GroupMessageSender.class);
        var configs = mock(IConfigDataService.class);
        var rule = new BotLoginService(groups, configs, lists, mock(OnebotScopeIdUtils.class), new PluginAccess(plugins));
        var event = new OnebotConnectEvent("测试连接");
        rule.onBotLogin(event);
        var done = event.processingCompletion().toCompletableFuture();
        assertFalse(done.isDone());
        plugins.setEnabled("onebot.common", false);
        plugins.setEnabled("onebot.common", true);
        query.complete(new TaskResult<>(true, List.of()));
        assertThrows(ExecutionException.class, () -> done.get(1, TimeUnit.SECONDS));
        verifyNoInteractions(groups, configs);
    }

    @Test
    void fullTaskHostAcceptsReceiptAndKeepsCapacityUntilAsyncListenerFinishes() throws Exception {
        var logger = mock(ILogger.class);
        var observer = new ReceiptObserver();
        doAnswer(call -> observer.received.completeExceptionally(call.getArgument(2, Throwable.class)))
            .when(logger).error(anyString(), anyString(), any(Throwable.class));
        try (var host = new TaskTestHost(2)) {
            var responses = new ResponseService(logger, host.tasks);
            var beans = mock(IBeanScanner.class);
            var annotation = mock(EventListener.class);
            when(beans.getBeansWithAnnotation(EventListener.class)).thenReturn(Map.of(
                "responses", new IndependentPair<>(annotation, responses),
                "observer", new IndependentPair<>(annotation, observer)));
            var types = mock(IClassScanner.class);
            when(types.getClassesWithInterface(IEvent.class)).thenReturn(Set.of(SentEvent.class, ResponseEvent.class));
            var scanner = new EventHandlerScanner(beans, logger, types);
            var plugins = PluginRegistries.enabled(OnebotCommonPlugin.class);
            var access = new PluginAccess(plugins);
            scanner.installPlugins(access);
            scanner.init();
            var events = new EventService(logger, scanner, host.tasks);
            events.installPluginAccess(access);
            var component = component(logger, events);
            var client = new OnebotClient(logger, events, component, responses);
            var socket = mock(WebSocketSession.class);
            when(socket.getId()).thenReturn("满载回执连接");
            when(socket.isOpen()).thenReturn(true);
            var outbound = new CompletableFuture<String>();
            doAnswer(call -> outbound.complete(call.getArgument(0, TextMessage.class).getPayload()))
                .when(socket).sendMessage(any());
            try {
                client.afterConnectionEstablished(socket);
                await().atMost(Duration.ofSeconds(3)).until(() -> host.tasks.inFlightCount() == 0);
                var sender = new SenderService(responses, events, host.tasks);
                var request = new OnebotSendData<>(GetGroupListParamsData.builder().build(), client, component.objectMapper);
                var pending = sender.send(request, Duration.ZERO, 0, Duration.ZERO);
                var echo = component.objectMapper.readTree(outbound.get(3, TimeUnit.SECONDS)).path("echo").asString();
                await().atMost(Duration.ofSeconds(3)).until(() -> host.tasks.inFlightCount() == 1);

                var ordinary = TaskConfig.<Void>builder().name("普通任务").callable(() -> EmptyTaskResult.INSTANCE).build();
                host.tasks.subscribeWithFuture(TaskConfig.<Void>builder().name("占用第二个名额")
                    .delayDuration(Duration.ofMinutes(1)).callable(() -> EmptyTaskResult.INSTANCE).build(), Void.class);
                assertThrows(ExecutionBusyException.class, () -> host.tasks.subscribeWithFuture(ordinary, Void.class));
                var group = Map.of("group_id", 37, "group_name", "验收群", "member_count", 4, "max_member_count", 100);
                var frame = Map.of("status", "ok", "echo", echo, "data", List.of(group));
                client.handleMessage(socket, new TextMessage(component.objectMapper.writeValueAsString(frame)));

                assertEquals(echo, observer.received.get(3, TimeUnit.SECONDS));
                assertThrows(ExecutionBusyException.class, () -> host.tasks.subscribeWithFuture(ordinary, Void.class));
                var receipt = pending.asStage().toCompletableFuture().get(3, TimeUnit.SECONDS);
                assertEquals(37L, receipt.getResult().getFirst().getGroupId());
                plugins.setEnabled("onebot.common", false);
                var drain = plugins.drain("onebot.common").toCompletableFuture();
                assertFalse(drain.isDone());
                observer.work.complete(null);
                drain.get(3, TimeUnit.SECONDS);
                pending.physicalCompletion().toCompletableFuture().get(3, TimeUnit.SECONDS);
                host.tasks.subscribeWithFuture(ordinary, Void.class).physicalCompletion().toCompletableFuture()
                    .get(3, TimeUnit.SECONDS);
                assertEquals(1, host.tasks.inFlightCount());
            } finally {
                observer.work.complete(null);
                client.destroy();
            }
        }
    }

    /**
     * 异步回执监听器登记可显式结束的插件业务。
     *
     * @author zExNocs
     * @date 2026/11/21
     * @since 4.9.1-l
     * @version 4.9.1-l
     */
    @PluginOwned("onebot.common")
    public static final class ReceiptObserver {
        private final CompletableFuture<String> received = new CompletableFuture<>();
        private final CompletableFuture<Void> work = new CompletableFuture<>();

        @EventHandler(async = true)
        public void receive(ResponseEvent event) {
            event.trackProcessing(work);
            received.complete(event.getData().getEcho());
        }
    }

    /** @return 使用实际事件解析与通用完成登记的固定请求 */
    private static GroupRequestEvent request() {
        var shared = component(mock(ILogger.class), mock(IEventService.class));
        return new GroupRequestEvent("{\"user_id\":1,\"group_id\":2,\"flag\":\"测试请求\"}", shared);
    }

    private static OnebotEventShareComponent component(ILogger logger, IEventService events) {
        return new OnebotEventShareComponent(logger, mock(EventScanner.class), new ObjectMapper(),
            mock(OnebotTeaNekoClient.class), mock(ITeaUserService.class), events, mock(TeaNekoCommandConverter.class),
            mock(IFileConfigService.class), mock(OnebotDebuggerService.class));
    }
}
