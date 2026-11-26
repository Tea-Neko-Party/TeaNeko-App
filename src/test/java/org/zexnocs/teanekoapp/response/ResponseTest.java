package org.zexnocs.teanekoapp.response;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.zexnocs.teanekoapp.client.api.IClient;
import org.zexnocs.teanekoapp.response.exception.ResponseEchoDuplicateException;
import org.zexnocs.teanekoapp.sender.AbstractJsonSendData;
import org.zexnocs.teanekoapp.sender.SenderService;
import org.zexnocs.teanekoapp.sender.SentEvent;
import org.zexnocs.teanekoclient.onebot.data.send.OnebotSendData;
import org.zexnocs.teanekoclient.onebot.data.send.params.message.GroupForwardMessageSendParamsData;
import org.zexnocs.teanekoclient.onebot.event.sent.OnebotMessageSentEvent;
import org.zexnocs.teanekoclient.onebot.state.manager.instance.StopOnebotStateManager;
import org.zexnocs.teanekocore.actuator.task.EmptyTaskResult;
import org.zexnocs.teanekocore.actuator.task.TaskConfig;
import org.zexnocs.teanekocore.actuator.task.TaskTestHost;
import org.zexnocs.teanekocore.actuator.task.exception.TaskDuplicateKeyException;
import org.zexnocs.teanekocore.actuator.task.exception.TaskExpirationException;
import org.zexnocs.teanekocore.actuator.task.exception.TaskNoRetryRuntimeException;
import org.zexnocs.teanekocore.event.EventService;
import org.zexnocs.teanekocore.event.core.EventHandlerScanner;
import org.zexnocs.teanekocore.event.core.EventListener;
import org.zexnocs.teanekocore.event.interfaces.IEvent;
import org.zexnocs.teanekocore.framework.pair.IndependentPair;
import org.zexnocs.teanekocore.logger.ILogger;
import org.zexnocs.teanekocore.utils.scanner.inerfaces.IBeanScanner;
import org.zexnocs.teanekocore.utils.scanner.inerfaces.IClassScanner;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 在隔离任务宿主中验证发送、回执解码和 echo 的生命周期。
 * <br>2026/11/21：使用真实事件和任务服务，客户端仅记录发出的报文。
 *
 * @author zExNocs
 * @date 2026/02/23
 * @version 4.9.1-l
 */
class ResponseTest {
    private final TaskTestHost host = new TaskTestHost(8);
    private final ObjectMapper mapper = new ObjectMapper();
    private final LinkedBlockingQueue<String> sent = new LinkedBlockingQueue<>();
    private final AbstractJsonSendData<Payload> request;
    private final ResponseService responses;
    private final SenderService sender;
    private final EventService events;

    ResponseTest() {
        var client = mock(IClient.class, CALLS_REAL_METHODS);
        doAnswer(call -> sent.add(call.getArgument(0, String.class))).when(client).send(anyString());
        request = new AbstractJsonSendData<>(client, mapper, Payload.class) {};
        var logger = mock(ILogger.class);
        responses = new ResponseService(logger, host.tasks);
        var beans = mock(IBeanScanner.class);
        when(beans.getBeansWithAnnotation(EventListener.class)).thenReturn(Map.of("responses",
                new IndependentPair<>(ResponseService.class.getAnnotation(EventListener.class), responses)));
        var types = mock(IClassScanner.class);
        when(types.getClassesWithInterface(IEvent.class)).thenReturn(Set.of(SentEvent.class, ResponseEvent.class));
        var scanner = new EventHandlerScanner(beans, logger, types);
        scanner.init();
        events = new EventService(logger, scanner, host.tasks);
        sender = new SenderService(responses, events, host.tasks);
    }

    @AfterEach
    void closeHost() {
        host.close();
    }

    @Test
    void synchronousRejectionReleasesEchoAndAConcurrentDuplicatePreservesOriginal() throws Exception {
        var key = UUID.fromString(request.getEcho());
        var occupied = host.tasks.subscribeWithFuture(key, TaskConfig.<Void>builder().name("占用任务编号")
                .delayDuration(Duration.ofMinutes(1)).callable(() -> EmptyTaskResult.INSTANCE).build(), Void.class);
        assertThrows(TaskDuplicateKeyException.class, () -> sender.send(request, Duration.ZERO, 0, Duration.ZERO));
        host.tasks.forceCompleteExceptionally(key, new TaskExpirationException("测试释放排队编号"));
        occupied.physicalCompletion().toCompletableFuture().get(3, TimeUnit.SECONDS);

        var pending = sender.send(request, Duration.ZERO, 0, Duration.ZERO).asStage().toCompletableFuture();
        assertThrows(ResponseEchoDuplicateException.class, () -> sender.send(request, Duration.ZERO, 0, Duration.ZERO));
        String echo = dispatchedEcho();
        assertFalse(pending.isDone());
        deliver(new ResponseData(true, echo, List.of(Map.of("value", 37, "extra", "允许未知字段"))));
        var result = pending.get(3, TimeUnit.SECONDS);
        assertTrue(result.isSuccess());
        assertEquals(List.of(new Payload(37)), result.getResult());
    }

    @Test
    void unsuccessfulReceiptPreservesFailure() throws Exception {
        var pending = sender.send(request, Duration.ZERO, 0, Duration.ZERO).asStage().toCompletableFuture();
        deliver(new ResponseData(false, dispatchedEcho(), null));
        var result = pending.get(3, TimeUnit.SECONDS);
        assertFalse(result.isSuccess());
        assertEquals(List.of(), result.getResult());
    }

    @Test
    void duplicateFailureFromFirstOnebotAttemptCannotSettleRetry() throws Exception {
        var data = new OnebotSendData<>(GroupForwardMessageSendParamsData.builder().groupId(123).build(),
                request.getClient(), mapper);
        var pending = sender.send(data, Duration.ZERO, 1, Duration.ZERO);
        String firstEcho = dispatchedEcho();
        assertEquals(data.getEcho(), firstEcho);
        deliver(new ResponseData(false, firstEcho, null));

        String retryEcho = dispatchedEcho();
        assertNotEquals(firstEcho, retryEcho);
        deliver(new ResponseData(false, firstEcho, null));
        assertFalse(pending.isDone());
        deliver(new ResponseData(true, retryEcho, List.of(Map.of("message_id", 42))));
        var result = pending.asStage().toCompletableFuture().get(3, TimeUnit.SECONDS);
        assertTrue(result.isSuccess());
        assertEquals("42", result.getResult().getFirst().getMessageId());
    }

    @Test
    void malformedReceiptReleasesTaskWithoutResending() throws Exception {
        var pending = sender.send(request, Duration.ZERO, 2, Duration.ZERO);
        deliver(new ResponseData(true, dispatchedEcho(), List.of(Map.of("value", List.of(2, 3)))));
        var failure = assertThrows(ExecutionException.class,
                () -> pending.asStage().toCompletableFuture().get(3, TimeUnit.SECONDS));
        var invalid = assertInstanceOf(TaskNoRetryRuntimeException.class, failure.getCause());
        assertInstanceOf(JacksonException.class, invalid.getCause());
        pending.physicalCompletion().toCompletableFuture().get(3, TimeUnit.SECONDS);
        assertTrue(sent.isEmpty());
    }

    @Test
    void cancelledReceiptFailsAndReleasesTheOriginalSendWithoutRetrying() throws Exception {
        var pending = sender.send(request, Duration.ZERO, 2, Duration.ZERO);
        var event = new ResponseEvent(new ResponseData(true, dispatchedEcho(), null), ResponseData.class);
        event.setCancelled(true);
        responses.receive(request.getClient(), event, events).toCompletableFuture().get(3, TimeUnit.SECONDS);

        var failure = assertThrows(ExecutionException.class,
                () -> pending.asStage().toCompletableFuture().get(3, TimeUnit.SECONDS));
        assertInstanceOf(TaskNoRetryRuntimeException.class, failure.getCause());
        pending.physicalCompletion().toCompletableFuture().get(3, TimeUnit.SECONDS);
        assertEquals(0, host.tasks.inFlightCount());
        assertTrue(sent.isEmpty());
    }

    @Test
    void stoppedOnebotSendFinishesWithoutAClientReceipt() throws Exception {
        var data = new OnebotSendData<>(GroupForwardMessageSendParamsData.builder().build(), request.getClient(), mapper);
        var event = new OnebotMessageSentEvent<>("群聊", data, null);
        new StopOnebotStateManager().processMessageSentEvent(event);
        var pending = sender.send(event, Duration.ZERO, 2, Duration.ZERO);
        var failure = assertThrows(ExecutionException.class,
                () -> pending.asStage().toCompletableFuture().get(3, TimeUnit.SECONDS));
        assertInstanceOf(TaskNoRetryRuntimeException.class, failure.getCause());
        pending.physicalCompletion().toCompletableFuture().get(3, TimeUnit.SECONDS);
        assertTrue(sent.isEmpty());
    }

    @Test
    void fullHostOnlyDispatchesTheFirstReceiptFromTheSendingClient() throws Exception {
        var pending = sender.send(request, Duration.ZERO, 0, Duration.ZERO);
        String echo = dispatchedEcho();
        await().atMost(Duration.ofSeconds(3)).until(() -> host.tasks.inFlightCount() == 1);
        host.tasks.setMaxInFlight(1);
        var client = request.getClient();
        var wrongSource = spy(new ResponseEvent(new ResponseData(false, echo, null), ResponseData.class));
        responses.receive(mock(IClient.class), wrongSource, events).toCompletableFuture().get(3, TimeUnit.SECONDS);
        verify(wrongSource, never())._beforeNotify();
        var unknownEcho = UUID.randomUUID().toString();
        var unknown = spy(new ResponseEvent(new ResponseData(false, unknownEcho, null), ResponseData.class));
        responses.receive(client, unknown, events).toCompletableFuture().get(3, TimeUnit.SECONDS);
        verify(unknown, never())._beforeNotify();

        var first = new ResponseEvent(new ResponseData(true, echo, List.of(Map.of("value", 11))), ResponseData.class);
        var work = new CompletableFuture<Void>();
        first.trackProcessing(work);
        try {
            var delivered = responses.receive(client, first, events);
            var duplicate = spy(new ResponseEvent(new ResponseData(false, echo, null), ResponseData.class));
            responses.receive(client, duplicate, events).toCompletableFuture().get(3, TimeUnit.SECONDS);
            verify(duplicate, never())._beforeNotify();
            work.complete(null);
            delivered.toCompletableFuture().get(3, TimeUnit.SECONDS);
            var result = pending.asStage().toCompletableFuture().get(3, TimeUnit.SECONDS);
            assertEquals(List.of(new Payload(11)), result.getResult());
        } finally {
            work.complete(null);
        }
    }

    @Test
    void lateReceiptReleasesCapacityAfterCallerStopsWaiting() throws Exception {
        var pending = sender.send(request, Duration.ZERO, 1, Duration.ZERO);
        String echo = dispatchedEcho();
        await().atMost(Duration.ofSeconds(3)).until(() -> host.tasks.inFlightCount() == 1);
        host.tasks.setMaxInFlight(1);
        host.tasks.forceCompleteExceptionally(UUID.fromString(echo), new TaskExpirationException("测试截止"));
        assertThrows(ExecutionException.class,
                () -> pending.asStage().toCompletableFuture().get(3, TimeUnit.SECONDS));
        assertThrows(ResponseEchoDuplicateException.class, () -> sender.send(request, Duration.ZERO, 0, Duration.ZERO));
        deliver(new ResponseData(true, echo, null));
        pending.physicalCompletion().toCompletableFuture().get(3, TimeUnit.SECONDS);
        assertEquals(0, host.tasks.inFlightCount());
    }

    private String dispatchedEcho() throws InterruptedException {
        String message = sent.poll(3, TimeUnit.SECONDS);
        assertNotNull(message, "客户端应当收到发送报文");
        return mapper.readTree(message).path("echo").asString();
    }

    private void deliver(ResponseData data) throws Exception {
        responses.receive(request.getClient(), new ResponseEvent(data, ResponseData.class), events)
                .toCompletableFuture().get(3, TimeUnit.SECONDS);
    }

    private record Payload(int value) {}
}
