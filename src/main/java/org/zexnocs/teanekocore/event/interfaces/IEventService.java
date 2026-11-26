package org.zexnocs.teanekocore.event.interfaces;

import org.jspecify.annotations.NonNull;
import org.zexnocs.teanekocore.actuator.task.TaskExecution.Receipt;
import org.zexnocs.teanekocore.actuator.task.TaskFuture;
import org.zexnocs.teanekocore.actuator.task.interfaces.ITaskResult;

import java.util.concurrent.CompletionStage;

/**
 * 事件服务接口。
 *
 * <br>2026/11/07：新增覆盖完整事件链的实际完成入口。
 * <br>2026/11/21：支持借用原任务名额处理已认领的回执事件。
 *
 * @author zExNocs
 * @date 2026/02/17
 * @version 4.9.1-l
 */
public interface IEventService {
    /**
     * 推送事件
     * @param event 事件
     */
    default void pushEvent(@NonNull IEvent<?> event) {
        pushEventWithFuture(event).finish();
    }

    /**
     * 推送事件并获取一个 TaskFuture 对象，可以通过该对象获取事件异常或者等待事件处理完成。
     * @param event 事件
     * @return TaskFuture 对象，可以通过该对象获取事件异常或者等待事件处理完成。务必在事件处理完使用 .finish() 方法报告未处理的异常。
     */
    TaskFuture<ITaskResult<Void>> pushEventWithFuture(@NonNull IEvent<?> event);

    /**
     * @param event 原始事件
     * @return 2026/11/06：事件链与已登记异步业务均实际完成的阶段，用于入口容量回收
     */
    CompletionStage<Void> pushEventWithCompletion(@NonNull IEvent<?> event);

    /**
     * 每个回执名额只用于一次事件分发及其直接异步监听。调用方在完整通知收尾后归还名额。
     * @param event 已匹配到原任务的回执事件
     * @param receipt 原任务授予的回执名额
     * @return 事件链、异步监听及已登记业务全部收尾后的阶段
     * @throws IllegalStateException 名额尚未就绪、已使用、已关闭或不属于当前宿主时
     */
    CompletionStage<Void> pushReceiptEvent(@NonNull IEvent<?> event, Receipt receipt);
}
