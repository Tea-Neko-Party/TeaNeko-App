package org.zexnocs.teanekoapp.response;

// 2026/11/07：接口统一使用 I 前缀，调用合同与持久数据保持不变。

import org.zexnocs.teanekoapp.client.api.IClient;
import org.zexnocs.teanekoapp.response.exception.ResponseEchoDuplicateException;
import org.zexnocs.teanekoapp.response.interfaces.IResponseService;
import org.zexnocs.teanekoapp.sender.api.ISendData;
import org.zexnocs.teanekocore.actuator.task.TaskResult;
import org.zexnocs.teanekocore.actuator.task.exception.TaskNoRetryRuntimeException;
import org.zexnocs.teanekocore.actuator.task.interfaces.ITaskService;
import org.zexnocs.teanekocore.event.core.EventHandler;
import org.zexnocs.teanekocore.event.core.EventListener;
import org.zexnocs.teanekocore.event.interfaces.IEventService;
import org.zexnocs.teanekocore.logger.ILogger;
import org.zexnocs.teanekocore.utils.StableDigest;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 用于接收从 client 的响应信息。
 * 发送服务登记请求，接收适配器按原客户端及 echo 将响应交给事件监听器。
 *
 * <br>2026/11/06：诊断仅记录安全标识、帧长度与异常定位，不复制消息正文。
 * <br>2026/11/21：回执冲突时不序列化请求正文，已收到但无法解码的回执结束任务并禁止补发。
 * <br>2026/11/21：匹配原客户端和发送尝试，完整通知结束后归还回执名额。
 *
 * @author zExNocs
 * @date 2026/02/23
 * @since 4.0.8
 * @version 4.9.1-l
 */
@EventListener
public class ResponseService implements IResponseService {
    private final ConcurrentMap<String, RegisteredSend> pendingByEcho = new ConcurrentHashMap<>();

    /// objectMapper，允许将单个对象转化成 list
    private final ObjectMapper defaultObjectMapper;
    private final ILogger logger;
    private final ITaskService iTaskService;

    public ResponseService(ILogger logger, ITaskService iTaskService) {
        defaultObjectMapper = JsonMapper.builder()
                .enable(DeserializationFeature.ACCEPT_SINGLE_VALUE_AS_ARRAY)
                .build();
        this.logger = logger;
        this.iTaskService = iTaskService;
    }

    /**
     * 注册一个 future 来处理客户端的响应信息。
     *
     * @param echo     用于标识发送信息的唯一键，通常是一个 UUID。
     * @param key      在 taskService 中注册的 key，通常与 echo 中的 key 保持一致。
     * @param sendData 要发送的数据
     * @param tracksDispatch 是否由发送服务登记交付尝试
     * @return 原发送独占的回执登记
     * @throws ResponseEchoDuplicateException 当 echo 已被占用时
     */
    @Override
    public RegisteredSend register(String echo, UUID key, ISendData<?> sendData, boolean tracksDispatch) {
        var pending = new RegisteredSend(echo, key, sendData, tracksDispatch, pendingByEcho);
        var existing = pendingByEcho.putIfAbsent(echo, pending);
        if (existing != null) {
            throw new ResponseEchoDuplicateException("回执标识已被占用，原发送任务为 " + existing.key);
        }
        return pending;
    }

    /**
     * 删除一个 echo 的注册信息，通常在 future 完成后调用。
     *
     * @param echo 要删除的 echo
     */
    @Override
    public void unregister(String echo) {
        var pending = pendingByEcho.get(echo);
        if (pending != null) {
            pending.close();
        }
    }

    @Override
    public CompletionStage<Void> receive(IClient source, ResponseEvent event, IEventService events) {
        var echo = event.getData().getEcho();
        var pending = echo == null ? null : pendingByEcho.get(echo);
        if (pending == null) {
            logger.debug("ResponseService", "忽略无法关联到当前客户端的回执。");
            return CompletableFuture.completedStage(null);
        }
        if (!pending.tracksDispatch) {
            return pending.data.getClient().receiptSource() == source
                    ? events.pushEventWithCompletion(event) : CompletableFuture.completedStage(null);
        }
        var receipt = pending.claim(echo, source);
        if (receipt == null) {
            logger.debug("ResponseService", "回执与当前客户端已交付的发送尝试不匹配。");
            return CompletableFuture.completedStage(null);
        }
        return receipt.ready().thenCompose(ignored -> {
            event.claimed = pending;
            event.getData().setEcho(pending.echo);
            return events.pushReceiptEvent(event, receipt);
        }).whenComplete((ignored, failure) -> {
            try {
                if (event.claimed != null && !event.submitted) {
                    iTaskService.completeExceptionally(pending.key,
                            new TaskNoRetryRuntimeException("客户端回执未到达结算监听器。", failure));
                }
            } finally {
                receipt.close();
            }
        });
    }

    /**
     * 监听 ResponseEvent，并将响应信息传递给对应的 future。
     *
     * @see ResponseEvent
     * @see ResponseData
     * @param event 响应事件
     */
    @EventHandler(priority = Integer.MIN_VALUE)
    public void onResponseEvent(ResponseEvent event) {
        var responseData = event.getData();
        var echo = responseData.getEcho();
        var rawData = responseData.getRawData();
        var success = responseData.isSuccess();

        var pending = event.claimed;
        if (pending == null && echo != null) {
            pending = pendingByEcho.get(echo);
        }
        if (pending == null) {
            logger.errorWithReport(ResponseService.class.getSimpleName(), """
                    收到一个未注册的 echo 的响应信息，无法找到对应的 SendData:
                    success: %s
                    关联: %s""".formatted(success, StableDigest.sha256(String.valueOf(echo))));
            return;
        }
        var key = pending.key;
        var sendData = pending.data;
        var responseType = sendData.getResponseType();
        List<?> parsedData = List.of();
        if (responseType != null && responseType != Void.class && rawData != null && !rawData.isEmpty()) {
            try {
                var objectMapper = Optional.ofNullable(sendData.getObjectMapper())
                        .orElse(defaultObjectMapper);
                var collectionType = objectMapper.getTypeFactory().constructCollectionType(List.class, responseType);
                parsedData = objectMapper.convertValue(rawData, collectionType);
            } catch (JacksonException e) {
                iTaskService.completeExceptionally(key, new TaskNoRetryRuntimeException("客户端回执格式不匹配。", e));
                event.submitted = true;
                logger.errorWithReport(ResponseService.class.getSimpleName(), """
                    解析响应信息失败，无法将 rawData 解析成 %s 类型的对象。
                    success: %s
                    关联: %s""".formatted(responseType.getName(), success, StableDigest.sha256(String.valueOf(echo))), e);
                return;
            }
        }
        iTaskService.complete(key, new TaskResult<>(success, parsedData));
        event.submitted = true;
    }

}
