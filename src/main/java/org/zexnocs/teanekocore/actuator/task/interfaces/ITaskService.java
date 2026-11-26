package org.zexnocs.teanekocore.actuator.task.interfaces;

// 2026/11/07：接口统一使用 I 前缀，调用合同与持久数据保持不变。

import lombok.NonNull;
import org.zexnocs.teanekocore.actuator.task.TaskConfig;
import org.zexnocs.teanekocore.actuator.task.TaskExecution;
import org.zexnocs.teanekocore.actuator.task.TaskFuture;
import org.zexnocs.teanekocore.actuator.task.exception.TaskDuplicateKeyException;
import org.zexnocs.teanekocore.actuator.task.exception.TaskIllegalStateException;
import org.zexnocs.teanekocore.actuator.task.exception.TaskNotFoundException;
import org.zexnocs.teanekocore.event.EventService.ReceiptNotification;
import org.zexnocs.teanekocore.framework.function.IMethodCallable;

import java.util.UUID;

/**
 * 任务服务接口。
 * 用于注册任务、提交任务结果。
 *
 * <p>间接完成一个任务：
 * 1. 手动指定 {@code key} 并自行记录
 * 2. 使用 {@code complete()} 或 {@code completeExceptionally()} 方法完成任务
 *
 * <p>主动完成一个任务：
 * 1. 在 {@code callable} 中直接返回结果
 * 2. 可以使用随机 key
 * <br>2026/11/21：支持已登记发送的回执沿用原任务名额。
 *
 * @author zExNocs
 * @date 2026/02/13
 * @since 4.0.0
 * @version 4.9.1-l
 */
public interface ITaskService {
    /**
     * @param key 正在当前任务调用栈执行的原任务编号
     * @return 供协议适配器在本次实际发送时登记的认领凭据
     * @throws IllegalStateException 原任务不在当前调用栈或已停止时
     */
    TaskExecution.ExternalAttempt currentExternalAttempt(UUID key);

    /**
     * 在已认领的回执名额内调度本次事件分发或其直接异步监听。
     * @param receipt 已就绪的回执名额
     * @param notification 事件服务为本次分发或直属监听登记的通知
     * @return 保留任务阶段、插件守卫与实际完成信号的通知任务
     */
    TaskFuture<ITaskResult<Void>> subscribeNotification(TaskExecution.Receipt receipt, ReceiptNotification notification);

    // -------------- 注册任务 --------------
    /**
     * 使用一个完整的 ITaskConfig 来注册一个任务。
     *
     * @param key 任务的唯一标识符
     * @param config 任务的配置
     * @param clazz 任务结果的类型
     * @param <T> 任务结果的类型
     * @return TaskFuture，用于获取任务结果；TaskFuture 务必调用 .finish() 函数来保证处理异常。
     * @throws TaskDuplicateKeyException 如果指定的 key 已经被使用
     */
    <T> TaskFuture<ITaskResult<T>> subscribeWithFuture(UUID key, @NonNull ITaskConfig<T> config, Class<T> clazz)
            throws TaskDuplicateKeyException;

    /**
     * 随机一个 key 来注册一个任务。
     *
     * @param config 任务的配置
     * @param clazz 任务结果的类型
     * @param <T> 任务结果的类型
     * @return TaskFuture，用于获取任务结果；TaskFuture 务必调用 .finish() 函数来保证处理异常。
     */
    default <T> TaskFuture<ITaskResult<T>> subscribeWithFuture(@NonNull ITaskConfig<T> config, Class<T> clazz) {
        return subscribeWithFuture(UUID.randomUUID(), config, clazz);
    }

    /**
     * 手动指定一个 key 和默认配置来注册一个任务。
     * 默认：
     * 1. 不延迟
     * 2. 不重试
     * 3. 过期时间 10 分钟
     *
     * @param key       任务的唯一标识符
     * @param name      任务名称
     * @param taskStage 任务阶段命名空间
     * @param callable  任务
     * @param clazz     任务结果的类型
     * @param <T>       任务结果的类型
     * @return TaskFuture，用于获取任务结果；TaskFuture 务必调用 .finish() 函数来保证处理异常。
     * @throws TaskDuplicateKeyException 任务重复键异常。当尝试注册一个已经存在的任务键时抛出。
     */
    default <T> TaskFuture<ITaskResult<T>> subscribeWithFuture(
            UUID key,
            String name,
            String taskStage,
            IMethodCallable<ITaskResult<T>> callable,
            Class<T> clazz) throws TaskDuplicateKeyException {
        var config = TaskConfig.<T>builder()
                .name(name)
                .taskStageNamespace(taskStage)
                .callable(callable)
                .build();
        return subscribeWithFuture(key, config, clazz);
    }

    /**
     * 使用随机 key 和默认配置来注册一个任务。
     * 默认：
     * 1. 不延迟
     * 2. 不重试
     * 3. 过期时间 10 分钟
     *
     * @param name      任务名称
     * @param taskStage 任务阶段命名空间
     * @param callable  任务
     * @param clazz     任务结果的类型
     * @return TaskFuture，用于获取任务结果；TaskFuture 务必调用 .finish() 函数来保证处理异常。
     * @throws TaskDuplicateKeyException 任务重复键异常。当尝试注册一个已经存在的任务键时抛出。
     */
    default <T> TaskFuture<ITaskResult<T>> subscribeWithFuture(
            String name,
            String taskStage,
            IMethodCallable<ITaskResult<T>> callable,
            Class<T> clazz) throws TaskDuplicateKeyException {
        return subscribeWithFuture(UUID.randomUUID(), name, taskStage, callable, clazz);
    }

    /**
     * 使用随机 key 和默认配置来注册一个任务。
     * 默认：
     * 1. 不延迟
     * 2. 不重试
     * 3. 过期时间 10 分钟
     *
     * @param name 任务名称
     * @param callable 任务
     * @param clazz 任务结果的类型
     * @param <T> 任务结果的类型
     * @return TaskFuture，用于获取任务结果；TaskFuture 务必调用 .finish() 函数来保证处理异常。
     * @throws TaskDuplicateKeyException 如果指定的 key 已经被使用
     */
    default <T> TaskFuture<ITaskResult<T>> subscribeWithFuture(
            String name,
            IMethodCallable<ITaskResult<T>> callable,
            Class<T> clazz) throws TaskDuplicateKeyException {
        return subscribeWithFuture(UUID.randomUUID(), name, "default", callable, clazz);
    }

    /**
     * 使用指定 key 和默认配置来注册一个任务。
     * 默认：
     * 1. 不延迟
     * 2. 不重试
     * 3. 过期时间 10 分钟
     *
     * @param key 任务的唯一标识符
     * @param name 任务名称
     * @param callable 任务
     * @param clazz 任务结果的类型
     * @param <T> 任务结果的类型
     * @return TaskFuture，用于获取任务结果；TaskFuture 务必调用 .finish() 函数来保证处理异常。
     * @throws TaskDuplicateKeyException 如果指定的 key 已经被使用
     */
    default <T> TaskFuture<ITaskResult<T>> subscribeWithFuture(
            UUID key,
            String name,
            IMethodCallable<ITaskResult<T>> callable,
            Class<T> clazz) throws TaskDuplicateKeyException {
        return subscribeWithFuture(key, name, "default", callable, clazz);
    }

    /**
     * 使用一个完整的 ITaskConfig 来注册一个任务。
     *
     * @param key 任务的唯一标识符
     * @param config 任务的配置
     * @param clazz 任务结果的类型
     * @param <T> 任务结果的类型
     * @throws TaskDuplicateKeyException 如果指定的 key 已经被使用
     */
    default  <T> void subscribe(UUID key, @NonNull ITaskConfig<T> config, Class<T> clazz) throws TaskDuplicateKeyException {
        subscribeWithFuture(key, config, clazz)
                .finish();
    }

    /**
     * 随机一个 key 来注册一个任务。
     *
     * @param config 任务的配置
     * @param clazz 任务结果的类型
     * @param <T> 任务结果的类型
     */
    default <T> void subscribe(@NonNull ITaskConfig<T> config, Class<T> clazz) {
        subscribe(UUID.randomUUID(), config, clazz);
    }

    /**
     * 手动指定一个 key 和默认配置来注册一个任务。
     * 默认：
     * 1. 不重试
     * 2. 过期时间 10 分钟
     *
     * @param key       任务的唯一标识符
     * @param name      任务名称
     * @param taskStage 任务阶段命名空间
     * @param callable  任务
     * @param clazz     任务结果的类型
     * @param <T>       任务结果的类型
     * @throws TaskDuplicateKeyException 任务重复键异常。当尝试注册一个已经存在的任务键时抛出。
     */
    default <T> void subscribe(
            UUID key,
            String name,
            String taskStage,
            IMethodCallable<ITaskResult<T>> callable,
            Class<T> clazz) throws TaskDuplicateKeyException {
        var config = TaskConfig.<T>builder()
                .name(name)
                .taskStageNamespace(taskStage)
                .callable(callable)
                .build();
        subscribe(key, config, clazz);
    }

    /**
     * 使用随机 key 和默认配置来注册一个任务。
     * 默认：
     * 1. 不延迟
     * 2. 不重试
     * 3. 过期时间 10 分钟
     *
     * @param name      任务名称
     * @param taskStage 任务阶段命名空间
     * @param callable  任务
     * @param clazz     任务结果的类型
     * @throws TaskDuplicateKeyException 任务重复键异常。当尝试注册一个已经存在的任务键时抛出。
     */
    default <T> void subscribe(
            String name,
            String taskStage,
            IMethodCallable<ITaskResult<T>> callable,
            Class<T> clazz) throws TaskDuplicateKeyException {
        subscribe(UUID.randomUUID(), name, taskStage, callable, clazz);
    }

    /**
     * 使用随机 key 和默认配置来注册一个任务。
     * 默认：
     * 1. 不延迟
     * 2. 不重试
     * 3. 过期时间 10 分钟
     *
     * @param name 任务名称
     * @param callable 任务
     * @param clazz 任务结果的类型
     * @param <T> 任务结果的类型
     * @throws TaskDuplicateKeyException 如果指定的 key 已经被使用
     */
    default <T> void subscribe(
            String name,
            IMethodCallable<ITaskResult<T>> callable,
            Class<T> clazz) throws TaskDuplicateKeyException {
        subscribe(UUID.randomUUID(), name, "default", callable, clazz);
    }

    /**
     * 使用指定 key 和默认配置来注册一个任务。
     * 默认：
     * 1. 不延迟
     * 2. 不重试
     * 3. 过期时间 10 分钟
     *
     * @param key 任务的唯一标识符
     * @param name 任务名称
     * @param callable 任务
     * @param clazz 任务结果的类型
     * @param <T> 任务结果的类型
     * @throws TaskDuplicateKeyException 如果指定的 key 已经被使用
     */
    default <T> void subscribe(
            UUID key,
            String name,
            IMethodCallable<ITaskResult<T>> callable,
            Class<T> clazz) throws TaskDuplicateKeyException {
        subscribe(key, name, "default", callable, clazz);
    }

    // -------------- 提交任务结果 --------------
    /**
     * 使用一个 result 来完成一个订阅任务。
     * 如果 result 的 isSuccess() 返回 false，则会重试该任务直到达到最大重试次数。
     *
     * @param key 订阅任务的唯一标识符
     * @param result 订阅任务的结果
     * @throws TaskNotFoundException 如果没有找到对应的订阅任务
     * @throws ClassCastException 如果 result 的类型与订阅任务的类型不匹配
     * @throws TaskIllegalStateException 如果该任务没有 executed 则抛出此异常
     * @return 此次是否成功完成任务。如果返回 false，则表示任务已被重新加入队列等待重试
     */
    boolean complete(UUID key, @NonNull ITaskResult<?> result)
            throws TaskNotFoundException, ClassCastException, TaskIllegalStateException;

    /**
     * 使用一个异常来完成一个订阅任务。
     * 会重试该任务直到达到最大重试次数。
     *
     * @param key 订阅任务的唯一标识符
     * @param exception 订阅任务的异常
     * @throws TaskNotFoundException 如果没有找到对应的订阅任务
     * @throws TaskIllegalStateException 如果该任务没有 executed 则抛出此异常
     * @return 此次是否成功完成任务。如果返回 false，则表示任务已被重新加入队列等待重试
     */
    boolean completeExceptionally(UUID key, Throwable exception)
            throws TaskNotFoundException, TaskIllegalStateException;

    /**
     * 强制使用一个异常来完成一个订阅任务。
     * 不会再重试该任务。
     *
     * @param key 订阅任务的唯一标识符
     * @param exception 订阅任务的异常
     * @throws TaskNotFoundException 如果没有找到对应的订阅任务
     * @throws TaskIllegalStateException 如果该任务没有 executed 则抛出此
     * @since 4.0.8
     */
    void forceCompleteExceptionally(UUID key, Throwable exception)
            throws TaskNotFoundException, TaskIllegalStateException;
}
