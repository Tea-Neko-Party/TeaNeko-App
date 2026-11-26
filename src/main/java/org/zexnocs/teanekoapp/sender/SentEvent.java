package org.zexnocs.teanekoapp.sender;

import lombok.Getter;
import lombok.Setter;
import org.jspecify.annotations.Nullable;
import org.zexnocs.teanekoapp.sender.api.ISendData;
import org.zexnocs.teanekocore.event.AbstractEvent;

import java.util.UUID;
import java.util.function.Consumer;

/**
 * 用于发送消息的事件类。
 * <br>2026/11/21：发送前拦截由发送服务统一结算。
 * <br>2026/11/21：交付客户端时开放本次发送的回执认领。
 *
 * @author zExNocs
 * @date 2026/02/23
 * @since 4.0.8
 * @version 4.9.1-l
 */
public class SentEvent<T extends ISendData<?>> extends AbstractEvent<T> {

    /// 注册到 task 的 key
    @Setter
    @Getter
    private UUID taskKey;

    private volatile boolean cancelledBeforeSend;
    @Nullable Consumer<ISendData<?>> dispatch;

    /** 同步发送监听器阻止交付时调用，此时客户端尚未接手请求。 */
    public void cancelBeforeSend() {
        cancelledBeforeSend = true;
        setCancelled(true);
    }

    boolean wasCancelledBeforeSend() {
        return cancelledBeforeSend && isCancelled();
    }

    /**
     * 事件的构造函数。
     *
     * @param data        事件数据
     */
    public SentEvent(@Nullable T data) {
        super(data);
    }

    /**
     * 向客户端发送信息。
     */
    @Override
    public void _afterNotify() {
        cancelledBeforeSend = false;
        var sendData = getData();
        if (dispatch == null) {
            sendData.getClient().send(sendData);
        } else {
            dispatch.accept(sendData);
        }
    }
}
