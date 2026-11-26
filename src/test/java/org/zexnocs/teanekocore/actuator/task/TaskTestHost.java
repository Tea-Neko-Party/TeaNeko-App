package org.zexnocs.teanekocore.actuator.task;

import org.zexnocs.teanekocore.actuator.task.interfaces.ITask;
import org.zexnocs.teanekocore.actuator.task.interfaces.ITaskExecuteService;
import org.zexnocs.teanekocore.cache.interfaces.ICacheContainer;
import org.zexnocs.teanekocore.cache.interfaces.ICacheService;
import org.zexnocs.teanekocore.logger.ILogger;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicReference;

import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;

/**
 * 复用正式执行与重试服务，只替换缓存定时触发以避免等待墙钟。
 *
 * @author zExNocs
 * @date 2026/11/21
 * @since 4.9.1-l
 * @version 4.9.1-l
 */
public final class TaskTestHost implements AutoCloseable {
    final ExecutorService workers = Executors.newSingleThreadExecutor();
    final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    final AtomicReference<ICacheContainer> cache = new AtomicReference<>();
    final AtomicReference<ITask<?>> submitted = new AtomicReference<>();
    public final TaskService tasks;

    /**
     * 构造使用真实调度、重试与准入逻辑的任务宿主。
     * @param maxInFlight 运行中及等待外部回执的任务上限
     */
    public TaskTestHost(int maxInFlight) {
        var caches = mock(ICacheService.class);
        doAnswer(call -> {
            cache.set(call.getArgument(0));
            return null;
        }).when(caches).addCache(any());
        var executor = mock(ITaskExecuteService.class);
        var logger = mock(ILogger.class);
        tasks = new TaskService(caches, logger, executor, new TaskRetryService(executor));
        tasks.setMaxInFlight(maxInFlight);
        var actual = new TaskExecuteService(workers, logger, mock(TaskStageScanner.class), tasks, scheduler);
        doAnswer(call -> {
            submitted.set(call.getArgument(0));
            actual.__executeTask(call.getArgument(0));
            return null;
        }).when(executor).__executeTask(any());
        doAnswer(call -> {
            actual.__executeTaskRetry(call.getArgument(0));
            return null;
        })
            .when(executor).__executeTaskRetry(any());
    }

    /**
     * 停止宿主后释放测试拥有的线程。
     */
    @Override
    public void close() {
        tasks.close();
        scheduler.shutdownNow();
        workers.close();
    }
}
