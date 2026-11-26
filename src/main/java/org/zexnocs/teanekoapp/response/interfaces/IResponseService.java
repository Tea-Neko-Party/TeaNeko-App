package org.zexnocs.teanekoapp.response.interfaces;

import org.zexnocs.teanekoapp.client.api.IClient;
import org.zexnocs.teanekoapp.response.RegisteredSend;
import org.zexnocs.teanekoapp.response.ResponseEvent;
import org.zexnocs.teanekoapp.response.exception.ResponseEchoDuplicateException;
import org.zexnocs.teanekoapp.sender.api.ISendData;
import org.zexnocs.teanekoapp.sender.interfaces.ISenderService;
import org.zexnocs.teanekocore.event.interfaces.IEventService;

import java.util.UUID;
import java.util.concurrent.CompletionStage;

/**
 * 用于接收从 client 的响应信息。
 * 业务通过 {@link ISenderService} 发送，客户端适配器在接收回执时提交事件。
 * <br>2026/11/21：按客户端及发送尝试认领已登记的回执。
 *
 * @see org.zexnocs.teanekoapp.sender.interfaces.ISenderService
 * @see org.zexnocs.teanekoapp.sender.SentEvent
 * @author zExNocs
 * @date 2026/02/22
 * @since 4.0.8
 * @version 4.9.1-l
 */
public interface IResponseService {
    /**
     * 注册一个 future 来处理客户端的响应信息。
     *
     * @param echo     用于标识发送信息的唯一键，通常是一个 UUID。
     * @param key      在 taskService 中注册的 key，通常与 echo 中的 key 保持一致。
     * @param sendData 要发送的数据
     * @throws ResponseEchoDuplicateException 当 echo 已被占用时
     */
    default void register(String echo, UUID key, ISendData<?> sendData) throws ResponseEchoDuplicateException {
        register(echo, key, sendData, false);
    }

    /**
     * @param echo 回执携带的协议标识
     * @param key 原任务编号
     * @param sendData 声明回执来源和返回值类型的发送数据
     * @param tracksDispatch 是否由发送服务在交付客户端时登记每次发送尝试
     * @return 物理收尾时须关闭的原登记
     * @throws ResponseEchoDuplicateException 当 echo 已被占用时
     */
    RegisteredSend register(String echo, UUID key, ISendData<?> sendData, boolean tracksDispatch);

    /**
     * @param source 收到平台回执的客户端
     * @param event 原始回执事件
     * @param events 客户端使用的事件服务
     * @return 监听器及其登记的业务收尾后的阶段
     */
    CompletionStage<Void> receive(IClient source, ResponseEvent event, IEventService events);

    /**
     * 删除一个 echo 的注册信息，通常在 future 完成后调用。
     * @param echo 要删除的 echo
     */
    void unregister(String echo);
}
