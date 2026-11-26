package org.zexnocs.teanekoclient.onebot.sender;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentMatchers;
import org.zexnocs.teanekoapp.sender.api.ISendData;
import org.zexnocs.teanekoapp.sender.interfaces.ISenderService;
import org.zexnocs.teanekoclient.onebot.core.OnebotClient;
import org.zexnocs.teanekoclient.onebot.sender.group.GroupAddRequestSender;
import org.zexnocs.teanekoclient.onebot.sender.group.GroupBanSender;
import org.zexnocs.teanekoclient.onebot.sender.group.GroupKickSender;
import org.zexnocs.teanekoclient.onebot.sender.group.SetGroupSpecialTitleSender;
import org.zexnocs.teanekoclient.onebot.sender.message.DeleteMessageSender;
import org.zexnocs.teanekocore.actuator.task.TaskFuture;
import org.zexnocs.teanekocore.actuator.task.TaskResult;
import org.zexnocs.teanekocore.actuator.task.exception.TaskUnsuccessfulException;
import org.zexnocs.teanekocore.actuator.task.interfaces.ITaskResult;
import org.zexnocs.teanekocore.event.interfaces.IEvent;
import org.zexnocs.teanekocore.logger.ILogger;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.anyInt;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

/**
 * 验证 OneBot 管理请求的动作、目标和参数，并等待平台实际回执。
 * <br>2026/11/04：校正 @since 为首次引入版本。
 * <br>2026/11/21：逐项检查协议请求，共用失败回执只验证一次。
 *
 * @author zExNocs
 * @date 2026/10/28
 * @since 4.5.0-l
 * @version 4.9.1-l
 */
class PlatformActionAsyncTest {
    private final ISenderService sender = mock(ISenderService.class);
    private final OnebotClient client = mock(OnebotClient.class);
    private final ObjectMapper mapper = new ObjectMapper();
    private final AtomicReference<String> request = new AtomicReference<>();
    private final CompletableFuture<ITaskResult<List<Map<String, Object>>>> response = new CompletableFuture<>();

    @BeforeEach
    void captureRequest() {
        doAnswer(call -> {
            IEvent<? extends ISendData<?>> event = call.getArgument(0);
            request.set(event.getData().toSendString());
            return new TaskFuture<>(mock(ILogger.class), "平台动作", response);
        }).when(sender).send(ArgumentMatchers.<IEvent<ISendData<Map<String, Object>>>>any(),
                any(Duration.class), anyInt(), any(Duration.class));
    }

    private CompletionStage<Void> action(String action) {
        return switch (action) {
            case "ban" -> new GroupBanSender(sender, client, mapper).banAsync(1, 2, 60);
            case "kick" -> new GroupKickSender(sender, client, mapper).kickAsync("1", "2");
            case "delete" -> new DeleteMessageSender(sender, client, mapper).deleteAsync(3);
            case "title" -> new SetGroupSpecialTitleSender(sender, client, mapper).setGroupSpecialTitleAsync(1, 2, "猫");
            case "approve" -> new GroupAddRequestSender(sender, client, mapper).approveAsync("flag");
            case "reject" -> new GroupAddRequestSender(sender, client, mapper).rejectAsync("flag", "reason");
            default -> throw new IllegalArgumentException(action);
        };
    }

    static Stream<Arguments> requests() {
        return Stream.of(
                Arguments.of("ban", "set_group_ban", Map.of("group_id", 1, "user_id", 2, "duration", 60)),
                Arguments.of("kick", "set_group_kick", Map.of("group_id", 1, "user_id", 2, "reject_add_request", false)),
                Arguments.of("delete", "delete_msg", Map.of("message_id", 3)),
                Arguments.of("title", "set_group_special_title", Map.of("group_id", 1, "user_id", 2, "special_title", "猫")),
                Arguments.of("approve", "set_group_add_request", Map.of("flag", "flag", "approve", true)),
                Arguments.of("reject", "set_group_add_request", Map.of("flag", "flag", "approve", false, "reason", "reason")));
    }

    @ParameterizedTest
    @MethodSource("requests")
    void sendsExpectedParametersAndWaitsForReceipt(String action, String expectedName, Map<String, Object> params)
            throws Exception {
        var result = action(action).toCompletableFuture();
        var sent = mapper.readTree(request.get());
        assertEquals(expectedName, sent.path("action").asString());
        params.forEach((key, value) -> assertEquals(mapper.valueToTree(value), sent.path("params").path(key), key));
        assertFalse(result.isDone());
        response.complete(new TaskResult<>(true, List.of(Map.of())));
        assertNull(result.get(3, TimeUnit.SECONDS));
    }

    @Test
    void reportedFailureDoesNotBecomeSuccessfulVoid() {
        var result = action("ban").toCompletableFuture();
        response.complete(new TaskResult<>(false, List.of()));
        var failure = assertThrows(ExecutionException.class, () -> result.get(3, TimeUnit.SECONDS));
        assertInstanceOf(TaskUnsuccessfulException.class, failure.getCause());
    }

    @Test
    void missingReceiptDoesNotClaimSuccess() {
        var result = action("ban").toCompletableFuture();
        response.complete(new TaskResult<>(true, null));
        var failure = assertThrows(ExecutionException.class, () -> result.get(3, TimeUnit.SECONDS));
        assertInstanceOf(NullPointerException.class, failure.getCause());
    }
}
