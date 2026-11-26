package org.zexnocs.teanekoclient.onebot.event.sent;

import lombok.Getter;
import org.jspecify.annotations.Nullable;
import org.zexnocs.teanekoapp.message.api.ITeaNekoMessageData;
import org.zexnocs.teanekoclient.onebot.data.response.params.OnebotMessageSendResponseData;
import org.zexnocs.teanekoclient.onebot.data.send.ISendParamsData;
import org.zexnocs.teanekoclient.onebot.data.send.OnebotSendData;
import org.zexnocs.teanekocore.actuator.task.interfaces.ITaskService;

/**
 * 发送 onebot message 事件
 * <br>2026/11/21：兼容旧取消入口，交付前取消不再产生成功回执。
 *
 * @author zExNocs
 * @date 2026/03/14
 * @since 4.3.2
 * @version 4.9.1-l
 */
@Getter
public class OnebotMessageSentEvent<S extends ISendParamsData<OnebotMessageSendResponseData>>
        extends OnebotSentEvent<S, OnebotMessageSendResponseData> {
    /// 发送区域的 token
    private final String token;

    /// 如果是回复的数据，则包含该数据
    @Nullable
    private final ITeaNekoMessageData messageData;

    /**
     * 事件的构造函数。
     *
     * @param data 事件数据
     */
    public OnebotMessageSentEvent(String token,
                                  @Nullable OnebotSendData<S, OnebotMessageSendResponseData> data,
                                  @Nullable ITeaNekoMessageData messageData) {
        super(data);
        this.token = token;
        this.messageData = messageData;
    }

    /**
     * 沿用旧的调用签名，发送阶段会按实际未交付结束任务。
     *
     * @param taskService 旧接口接收的任务服务
     * @deprecated 在发送监听器中直接调用 {@link #cancelBeforeSend()}。
     */
    @Deprecated
    public void safeSetCancelled(ITaskService taskService) {
        cancelBeforeSend();
    }
}
