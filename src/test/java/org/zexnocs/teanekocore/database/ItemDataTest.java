package org.zexnocs.teanekocore.database;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.hibernate.autoconfigure.HibernateJpaAutoConfiguration;
import org.springframework.boot.jdbc.autoconfigure.DataSourceAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.transaction.autoconfigure.TransactionAutoConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.zexnocs.teanekocore.actuator.runtime.RuntimeMonitor;
import org.zexnocs.teanekocore.actuator.task.TaskExecuteService;
import org.zexnocs.teanekocore.actuator.task.TaskFuture;
import org.zexnocs.teanekocore.actuator.task.TaskPluginBindings;
import org.zexnocs.teanekocore.actuator.task.TaskRetryService;
import org.zexnocs.teanekocore.actuator.task.TaskService;
import org.zexnocs.teanekocore.actuator.task.TaskStageScanner;
import org.zexnocs.teanekocore.cache.interfaces.ICacheService;
import org.zexnocs.teanekocore.database.base.DatabaseService;
import org.zexnocs.teanekocore.database.base.stage.DatabaseRetryHandlingTaskStage;
import org.zexnocs.teanekocore.database.itemdata.IItemDataRepository;
import org.zexnocs.teanekocore.database.itemdata.ItemDataCacheService;
import org.zexnocs.teanekocore.database.itemdata.ItemDataConfigService;
import org.zexnocs.teanekocore.database.itemdata.ItemDataCreateService;
import org.zexnocs.teanekocore.database.itemdata.ItemDataDtoService;
import org.zexnocs.teanekocore.database.itemdata.ItemDataService;
import org.zexnocs.teanekocore.database.itemdata.data.ItemDataObject;
import org.zexnocs.teanekocore.database.itemdata.exception.InsufficientItemCountException;
import org.zexnocs.teanekocore.database.itemdata.interfaces.IItemDataService;
import org.zexnocs.teanekocore.database.itemdata.metadata.ItemMetadataScanner;
import org.zexnocs.teanekocore.logger.DefaultLogger;
import org.zexnocs.teanekocore.plugin.PluginAccess;
import org.zexnocs.teanekocore.plugin.PluginDeclarationScanner;
import org.zexnocs.teanekocore.plugin.PluginRegistry;
import org.zexnocs.teanekocore.reload.ReloadService;
import org.zexnocs.teanekocore.utils.scanner.BeanScanner;
import org.zexnocs.teanekocore.utils.scanner.ClassScanner;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * ItemData 测试类，用于测试 ItemData 相关的功能。
 * 每个用例只操作独立验收库内随机分配的 owner。
 * <br>2026/11/21：缩小真实数据库验收的装配范围。
 *
 * @author zExNocs
 * @date 2026/02/16
 */
@Tag("mysql")
@SpringJUnitConfig(ItemDataTest.DatabaseContext.class)
@MockitoBean(types = {ICacheService.class, RuntimeMonitor.class})
@TestPropertySource(properties = {
        "spring.datasource.url=${TEANEKO_TEST_DB_URL}",
        "spring.datasource.username=${TEANEKO_TEST_DB_USER}",
        "spring.datasource.password=${TEANEKO_TEST_DB_PASSWORD}",
        "spring.jpa.hibernate.ddl-auto=validate"
})
public class ItemDataTest {
    /** 单表实体与仓库使用真实 MySQL；任务、事务和重试依托同一组生产服务。 */
    @TestConfiguration(proxyBeanMethods = false)
    @AutoConfigurationPackage(basePackageClasses = ItemMetadataScanner.class)
    @EntityScan(basePackageClasses = ItemDataObject.class)
    @EnableJpaRepositories(basePackageClasses = IItemDataRepository.class)
    @ImportAutoConfiguration({DataSourceAutoConfiguration.class, HibernateJpaAutoConfiguration.class,
            TransactionAutoConfiguration.class})
    @Import({ItemDataService.class, ItemDataDtoService.class, ItemDataConfigService.class, ItemDataCreateService.class,
            ItemDataCacheService.class, ItemMetadataScanner.class, DatabaseService.class, DatabaseRetryHandlingTaskStage.class,
            TaskService.class, TaskExecuteService.class, TaskRetryService.class, TaskStageScanner.class, TaskPluginBindings.class,
            PluginAccess.class, PluginRegistry.class, PluginDeclarationScanner.class, BeanScanner.class, ClassScanner.class,
            DefaultLogger.class, ReloadService.class})
    static class DatabaseContext {
        @Bean(destroyMethod = "close")
        @Primary
        ExecutorService virtualExecutor() {
            return Executors.newVirtualThreadPerTaskExecutor();
        }

        @Bean(destroyMethod = "shutdownNow")
        ScheduledExecutorService taskExecutor() {
            return Executors.newSingleThreadScheduledExecutor();
        }
    }

    private final UUID owner = UUID.randomUUID();

    @Autowired
    private IItemDataRepository rows;

    @AfterEach
    void cleanOwner() {
        rows.deleteAll(rows.findAllByOwnerIdAndNamespace(owner, "test"));
    }

    @Autowired
    private IItemDataService iItemDataService;

    /**
     * 测试减少数量不足的情况，应该抛出 InsufficientItemCountException 异常。
     */
    @Test
    public void testInsufficiency() throws Exception {
        int initialCount = 4;
        AtomicBoolean flag = new AtomicBoolean(false);
        iItemDataService.get("test", owner, "test")
                .getDatabaseTaskConfig("设置数量")
                .setCount(initialCount)
                .pushWithFuture()
                .finish().get(10, TimeUnit.SECONDS);

        iItemDataService.get("test", owner, "test")
                .getDatabaseTaskConfig("测试减少数量")
                .addCount(1)
                .reduceCount(20)
                .addCount(1)
                .pushWithFuture()
                .exceptionally(t -> {
                    var unwrapped = TaskFuture.unwrapException(t);
                    Assertions.assertInstanceOf(InsufficientItemCountException.class, unwrapped);
                    flag.set(true);
                    return null;
                })
                .finish()
                .get(20, TimeUnit.SECONDS);
        // assert 数量没有被修改
        Assertions.assertTrue(flag.get());
        var currentItem = rows.findByOwnerIdAndNamespaceAndType(owner, "test", "test");
        Assertions.assertEquals(initialCount, currentItem.getCount());
    }

    /**
     * 测试多任务并发修改同一条数据时，应该正确处理并发冲突，最终结果应该是正确的。
     */
    @Test
    public void testConcurrentModification() throws Exception {
        int taskCount = 50;
        int itemCount = 12;
        // 初始化数据
        AtomicInteger counter = new AtomicInteger(0);
        iItemDataService.get("test", owner, "test")
                .getDatabaseTaskConfig("设置数量")
                .setCount(itemCount)
                .pushWithFuture()
                .finish().get(10, TimeUnit.SECONDS);

        // 创建多个任务并发修改同一条数据，每个任务都尝试减少 1 个数量
        List<CompletableFuture<?>> futures = new ArrayList<>();
        for (int i = 0; i < taskCount; i++) {
            var future = iItemDataService.get("test", owner, "test")
                    .getDatabaseTaskConfig("测试并发修改")
                    .reduceCount(1)
                    .pushWithFuture()
                    .exceptionally(t -> {
                        var unwrapped = TaskFuture.unwrapException(t);
                        Assertions.assertInstanceOf(InsufficientItemCountException.class, unwrapped);
                        counter.incrementAndGet();
                        return null;
                    })
                    .finish();
            futures.add(future);
        }
        // 等待所有任务完成
        CompletableFuture.allOf(futures.toArray(CompletableFuture<?>[]::new)).get(20, TimeUnit.SECONDS);
        // 最终应该有 taskCount - itemCount 个任务失败，itemCount 个任务成功
        Assertions.assertEquals(taskCount - itemCount, counter.get());
        Assertions.assertEquals(0, rows.findByOwnerIdAndNamespaceAndType(owner, "test", "test").getCount());
    }

    /**
     * 测试多任务并发创建同一条数据时，应该正确处理并发冲突，最终结果应该是正确的。
     */
    @Test
    public void testConcurrentCreate() throws Exception {
        var number = 100;

        List<CompletableFuture<?>> futures = new ArrayList<>();
        for (int i = 0; i < number; i++) {
            var future = iItemDataService.get("test", owner, "test")
                    .getDatabaseTaskConfig("test")
                    .addCount(1)
                    .pushWithFuture()
                    .finish();
            futures.add(future);
        }
        CompletableFuture.allOf(futures.toArray(CompletableFuture<?>[]::new)).get(20, TimeUnit.SECONDS);
        var dto = rows.findByOwnerIdAndNamespaceAndType(owner, "test", "test");
        Assertions.assertEquals(number, dto.getCount());
    }
}
