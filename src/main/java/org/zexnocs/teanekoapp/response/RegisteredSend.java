package org.zexnocs.teanekoapp.response;

import org.jspecify.annotations.Nullable;
import org.zexnocs.teanekoapp.client.api.IClient;
import org.zexnocs.teanekoapp.sender.api.ISendData;
import org.zexnocs.teanekocore.actuator.task.TaskExecution.ExternalAttempt;
import org.zexnocs.teanekocore.actuator.task.TaskExecution.Receipt;
import org.zexnocs.teanekocore.actuator.task.exception.TaskNoRetryRuntimeException;

import java.util.UUID;
import java.util.concurrent.ConcurrentMap;

/**
 * 一个发送任务的回执登记。逻辑 echo 保留到物理收尾，平台回执只认领当前交付尝试。
 *
 * @author zExNocs
 * @date 2026/11/21
 * @since 4.9.1-l
 * @version 4.9.1-l
 */
public final class RegisteredSend implements AutoCloseable {
    final String echo;
    final UUID key;
    final ISendData<?> data;
    final boolean tracksDispatch;
    private final ConcurrentMap<String, RegisteredSend> registry;
    private String wireEcho;
    private @Nullable IClient source;
    private @Nullable ExternalAttempt dispatched;

    RegisteredSend(String echo, UUID key, ISendData<?> data, boolean tracksDispatch,
            ConcurrentMap<String, RegisteredSend> registry) {
        this.echo = echo;
        this.key = key;
        this.data = data;
        this.tracksDispatch = tracksDispatch;
        this.registry = registry;
        wireEcho = echo;
    }

    /**
     * @param outbound 发送监听器处理后的数据
     * @param attempt 原任务本轮交付的凭据
     */
    public void dispatch(ISendData<?> outbound, ExternalAttempt attempt) {
        ISendData<?> packet;
        synchronized (this) {
            if (registry.get(echo) != this) {
                throw new TaskNoRetryRuntimeException("发送登记已结束。");
            }
            packet = dispatched == null ? outbound : outbound.forRetry();
            String next = packet.getEcho();
            if (!next.equals(wireEcho)) {
                if (!next.equals(echo) && registry.putIfAbsent(next, this) != null) {
                    throw new TaskNoRetryRuntimeException("本次发送的协议回执标识已被占用。");
                }
                if (!wireEcho.equals(echo)) {
                    registry.remove(wireEcho, this);
                }
                wireEcho = next;
            }
            source = packet.getClient().receiptSource();
            dispatched = attempt;
        }
        packet.getClient().send(packet);
    }

    synchronized @Nullable Receipt claim(String receivedEcho, IClient receivedFrom) {
        return dispatched != null && wireEcho.equals(receivedEcho) && receivedFrom == source
                ? dispatched.tryClaim() : null;
    }

    @Override
    public synchronized void close() {
        if (!wireEcho.equals(echo)) {
            registry.remove(wireEcho, this);
        }
        registry.remove(echo, this);
    }
}
