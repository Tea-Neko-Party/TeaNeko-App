package org.zexnocs.teanekocore.database.itemdata.metadata;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.zexnocs.teanekocore.reload.SnapshotScanner;
import org.zexnocs.teanekocore.utils.scanner.inerfaces.IClassScanner;

import java.util.HashMap;
import java.util.Map;

/**
 * 扫描出带有 ItemMetadata 注解的类
 * 用于将 type → class 的映射关系存储在 itemDataMap 中
 * <br>2026/11/21：仅在重扫成功后发布完整目录。
 *
 * @see ItemMetadata
 * @author zExNocs
 * @date 2026/02/16
 * @since 4.0.0
 * @version 4.9.1-l
 */
@Service
public class ItemMetadataScanner extends SnapshotScanner<ItemMetadataScanner.Directory> {
    private final IClassScanner iClassScanner;

    public ItemMetadataScanner(IClassScanner iClassScanner) {
        this.iClassScanner = iClassScanner;
    }

    /**
     * 同一次物品元数据扫描生成的双向索引。
     *
     * @author zExNocs
     * @date 2026/11/21
     * @since 4.9.1-l
     * @version 4.9.1-l
     */
    record Directory(Map<String, Class<?>> byType, Map<Class<?>, String> byClass) {}

    @Override
    protected Directory scanSnapshot() {
        var byType = new HashMap<String, Class<?>>();
        var byClass = new HashMap<Class<?>, String>();
        for (var entry : iClassScanner.getClassesWithAnnotation(ItemMetadata.class).entrySet()) {
            var type = entry.getValue().value();
            var clazz = entry.getKey();
            var previous = byType.putIfAbsent(type, clazz);
            if (previous != null) {
                throw new IllegalStateException("物品元数据类型 %s 重复注册：%s 和 %s。".formatted(
                        type, previous.getName(), clazz.getName()));
            }
            byClass.put(clazz, type);
        }
        return new Directory(Map.copyOf(byType), Map.copyOf(byClass));
    }

    /**
     * 获取物品数据类型对应的 class
     *
     * @param type 物品数据类型
     * @return 物品数据类型对应的 class
     */
    public @Nullable Class<?> getClassFromType(@Nullable String type) {
        if (type == null || type.isEmpty()) {
            return null;
        }
        return snapshot().byType().get(type);
    }

    /**
     * 获取物品数据 class 对应的类型
     *
     * @param clazz 物品数据 class
     * @return 物品数据 class 对应的类型
     */
    public @Nullable String getTypeFromClass(@Nullable Class<?> clazz) {
        if (clazz == null) {
            return null;
        }
        return snapshot().byClass().get(clazz);
    }
}
