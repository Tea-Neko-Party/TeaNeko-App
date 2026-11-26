package org.zexnocs.teanekoapp.response;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.zexnocs.teanekocore.event.AbstractEvent;

/**
 * 用于接收从 client 的响应信息。
 * <br>2026/11/21：认领后的事件固定关联原发送，跟踪其是否到达结算监听器。
 *
 * @author zExNocs
 * @date 2026/02/23
 * @version 4.9.1-l
 */
public class ResponseEvent extends AbstractEvent<ResponseData> {
    @Nullable RegisteredSend claimed;
    boolean submitted;

    /**
     * 事件的构造函数。
     *
     * @param data        事件数据
     * @param genericType 事件数据的泛型类型
     */
    public ResponseEvent(@Nullable ResponseData data,
                         @NonNull Class<? extends ResponseData> genericType) {
        super(data);
    }
}
