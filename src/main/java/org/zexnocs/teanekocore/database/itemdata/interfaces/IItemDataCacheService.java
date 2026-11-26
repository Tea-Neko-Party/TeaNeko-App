package org.zexnocs.teanekocore.database.itemdata.interfaces;

import org.jspecify.annotations.Nullable;
import org.zexnocs.teanekocore.database.itemdata.data.ItemDataDTO;
import org.zexnocs.teanekocore.database.itemdata.metadata.IItemMetadata;

import java.util.Set;
import java.util.UUID;

/**
 * 物品数据缓存服务接口，提供了创建、获取和删除物品数据缓存的方法。
 * <br>2026/11/21：并发读首次发布同一物品时，调用方取得获胜的共享引用。
 *
 * @author zExNocs
 * @date 2026/02/16
 * @version 4.9.1-l
 */
public interface IItemDataCacheService {
    /**
     * 创建物品数据传输对象 DTO 的缓存
     *
     * @param dto 物品数据对象
     */
    void putCache(ItemDataDTO<? extends IItemMetadata> dto);

    /**
     * 发布已加载的物品，竞争者复用先发布的对象。数据库读取和元数据解码在进入此段前完成。
     * @param candidate 本次加载的物品
     * @return 所有读取入口共享的物品
     */
    default IItemDataDTO<?> publishIfAbsent(ItemDataDTO<?> candidate) {
        synchronized (this) {
            var current = getCache(candidate.getNamespace(), candidate.getOwnerId(), candidate.getType());
            if (current != null) {
                return current;
            }
            putCache(candidate);
            return candidate;
        }
    }

    /**
     * 创建 types 集合。一般是由数据库中查询出所有的 type 来创建该集合的缓存。
     *
     * @param namespace 物品命名空间
     * @param ownerId   物品拥有者 ID
     * @param types     物品类型集合
     */
    void putTypes(String namespace, UUID ownerId, Set<String> types);

    /**
     * 根据 namespace, ownerId, type 获取物品数据传输对象 DTO
     *
     * @param namespace 物品命名空间
     * @param ownerId   用户 ID
     * @param type      类型
     * @return 物品数据传输对象
     */
    @Nullable IItemDataDTO<? extends IItemMetadata> getCache(String namespace, UUID ownerId, String type);

    /**
     * 根据 (namespace, ownerId) 获取物品类型集合
     *
     * @param namespace 物品命名空间
     * @param ownerId   物品拥有者 ID
     * @return 物品 UUID 列表
     */
    @Nullable Set<String> getTypes(String namespace, UUID ownerId);
}
