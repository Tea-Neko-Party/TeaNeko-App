package org.zexnocs.teanekoapp.teauser;

// 2026/11/07：接口统一使用 I 前缀，调用合同与持久数据保持不变。

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.zexnocs.teanekoapp.client.api.ITeaNekoClient;
import org.zexnocs.teanekoapp.teauser.interfaces.ITeaUserService;
import org.zexnocs.teanekocore.actuator.task.TaskFuture;
import org.zexnocs.teanekocore.cache.ConcurrentMapCacheContainer;
import org.zexnocs.teanekocore.cache.interfaces.ICacheService;
import org.zexnocs.teanekocore.database.easydata.core.EasyDataLock;
import org.zexnocs.teanekocore.database.easydata.core.interfaces.IEasyDataDto;
import org.zexnocs.teanekocore.database.easydata.general.GeneralEasyData;
import org.zexnocs.teanekocore.framework.pair.HashPair;
import org.zexnocs.teanekocore.framework.pair.IPair;
import org.zexnocs.teanekocore.logger.ILogger;

import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 用于根据客户端和平台 ID 获取 TeaUser 的服务类。
 * <br>2026/11/21：首次登记和损坏值修复沿用数据库的唯一键与版本仲裁，提交后发布反查。
 *
 * @author zExNocs
 * @date 2026/02/27
 * @since 4.0.11
 * @version 4.9.1-l
 */
@Service
public class TeaUserService implements ITeaUserService {
    /// 转化为 TeaUser 的数据命名空间
    public static final String TO_TEA_USER_NAMESPACE = "to_teaneko";

    private final ILogger logger;

    /// 构造一个根据 UUID 和 客户端获取 平台ID 的缓存
    private final ConcurrentMapCacheContainer<IPair<String, UUID>, String> cache;

    public TeaUserService(ILogger logger, ICacheService iCacheService) {
        this.logger = logger;
        cache = ConcurrentMapCacheContainer.of(iCacheService);
    }

    /**
     * 根据客户端和平台用户 ID 获取 TeaUser。
     * 如果不存在，则返回 {@code null}。
     *
     * @param client 客户端
     * @param userId 平台用户 ID
     * @return TeaUser 对象的 UUID; 如果没有找到则返回 null
     */
    @Override
    public @Nullable UUID get(ITeaNekoClient client, String userId) {
        var target = getToTeaUserTarget(client);
        var uuidStr = target.get(userId);
        if(uuidStr == null) {
            return null;
        }
        try {
            var uuid = UUID.fromString(uuidStr);
            // 添加到缓存中
            var cacheKey = HashPair.of(client.getClientId(), uuid);
            cache.put(cacheKey, userId);
            return uuid;
        } catch (IllegalArgumentException e) {
            // 交给 getOrCreate 在事务内修复，避免异步删除并发创建的新身份。
            return null;
        }
    }

    /**
     * 根据客户端和平台用户 ID  获取或者创建 TeaUser。
     *
     * @param client 客户端
     * @param userId 平台用户 ID
     * @return TeaUser 对象的 UUID 的 future; 如果没有则会异步创建一个新的 TeaUser，并返回其 UUID
     * @see TaskFuture
     */
    @Override
    @NonNull
    public TaskFuture<UUID> getOrCreate(ITeaNekoClient client, String userId) {
        var existing = get(client, userId);
        if (existing != null) {
            return new TaskFuture<>(logger, "读取已登记的平台用户", CompletableFuture.completedFuture(existing));
        }
        var target = getToTeaUserTarget(client);
        var result = new AtomicReference<UUID>();
        var task = target.getTaskConfig("登记平台用户身份");
        task.addTransactionTask(() -> {
            var transaction = target.atomic();
            var row = transaction.find(userId, EasyDataLock.NONE);
            if (row != null) {
                try {
                    result.set(UUID.fromString(row.getValue()));
                    return;
                } catch (IllegalArgumentException invalidUuid) {
                    // 损坏行保留原版本参与提交仲裁。
                }
            }
            var candidate = UUID.randomUUID();
            if (row == null) {
                row = transaction.create(userId, candidate.toString());
            } else {
                row.setValue(candidate.toString());
            }
            transaction.save(row);
            result.set(candidate);
        });
        return task.pushWithFuture().thenApply(receipt -> {
            if (!receipt.isSuccess()) {
                throw new IllegalStateException("登记平台用户身份失败。");
            }
            var committed = Objects.requireNonNull(result.get());
            cache.put(HashPair.of(client.getClientId(), committed), userId);
            return committed;
        });
    }

    /**
     * 根据 client 和 UUID 获取 平台用户 ID。
     *
     * @param client 客户端
     * @param uuid   TeaUser 的 UUID
     * @return 平台用户 ID; 如果没有找到则返回 null
     */
    @Override
    public @Nullable String getPlatformId(ITeaNekoClient client, UUID uuid) {
        // 先尝试从缓存中获取
        var cacheKey = HashPair.of(client.getClientId(), uuid);
        var cachedUserId = cache.get(cacheKey);
        if (cachedUserId != null) {
            return cachedUserId;
        }
        // 否则强行从数据库中获取
        var keyList = getToTeaUserTarget(client).getKeysByValue(uuid.toString());
        if (keyList.isEmpty()) {
            return null;
        } else {
            var userId = keyList.getFirst();
            // 将结果缓存起来
            cache.put(cacheKey, userId);
            return userId;
        }
    }

    /**
     * 获取客户端平台下所有的 UUID
     *
     * @param client 客户端
     */
    @Override
    public @NonNull List<UUID> getAll(ITeaNekoClient client) {
        var target = getToTeaUserTarget(client);
        return target.keySet()
                .stream()
                .map(key -> get(client, key))
                .toList();
    }

    /**
     * 从客户端中获取到 TeaUser 的 target。
     *
     * @param client 客户端
     * @return TeaUser 的 target
     */
    @NonNull
    private static IEasyDataDto getToTeaUserTarget(ITeaNekoClient client) {
        // 获取到 target
        return GeneralEasyData.of(TO_TEA_USER_NAMESPACE).get(client.getClientId());
    }
}
