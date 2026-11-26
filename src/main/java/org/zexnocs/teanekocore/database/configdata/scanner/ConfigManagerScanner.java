package org.zexnocs.teanekocore.database.configdata.scanner;

import org.jspecify.annotations.NonNull;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.zexnocs.teanekocore.database.configdata.exception.ConfigManagerNotFoundException;
import org.zexnocs.teanekocore.logger.ILogger;
import org.zexnocs.teanekocore.reload.SnapshotScanner;
import org.zexnocs.teanekocore.utils.scanner.inerfaces.IBeanScanner;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * 配置管理器扫描器。
 * <br>2026/11/21：仅在重扫成功后发布完整目录。
 *
 * @see ConfigManager
 * @author zExNocs
 * @date 2026/02/16
 * @since 4.0.0
 * @version 4.9.1-l
 */
@Service
public class ConfigManagerScanner extends SnapshotScanner<ConfigManagerScanner.Directory> {
    /// logger
    private final ILogger logger;

    /**
     * 同一次扫描生成的名称索引及命名空间分组。
     *
     * @author zExNocs
     * @date 2026/11/21
     * @since 4.9.1-l
     * @version 4.9.1-l
     */
    record Directory(Map<String, ConfigManager> names, Map<String, Set<ConfigManager>> namespaces) {}

    /// 包扫描服务
    private final IBeanScanner iBeanScanner;

    @Autowired
    public ConfigManagerScanner(ILogger logger, IBeanScanner iBeanScanner) {
        this.logger = logger;
        this.iBeanScanner = iBeanScanner;
    }

    /**
     * 扫描所有带有 ConfigManager 注解的类。
     */
    @Override
    protected Directory scanSnapshot() {
        var names = new HashMap<String, ConfigManager>();
        var namespaces = new HashMap<String, Set<ConfigManager>>();
        var beanPairs = iBeanScanner.getBeansWithAnnotation(ConfigManager.class);
        for (var beanPair : beanPairs.values()) {
            var managerAnnotation = beanPair.first();
            var bean = beanPair.second();
            var clazz = iBeanScanner.getBeanClass(bean);
            // 如果未开启，则跳过
            if (!managerAnnotation.enabled()) {
                continue;
            }
            var name = managerAnnotation.value();
            if (name == null || name.isBlank()) {
                // 如果 name 为空，则跳过
                logger.errorWithReport("ConfigManagerScanner",
                        "扫描配置管理器失败，类 " + clazz.getName() + " 的 ConfigManager 注解的 value 为空。");
                continue;
            }
            if (names.putIfAbsent(name, managerAnnotation) != null) {
                throw new IllegalStateException("配置管理器规则名称重复：" + name);
            }
            for (var namespace : managerAnnotation.namespaces()) {
                if(namespace == null || namespace.isBlank()) {
                    logger.errorWithReport("ConfigManagerScanner",
                            "扫描配置管理器失败，类 " + clazz.getName() + " 的 ConfigManager 注解的 namespaces 为空。");
                    continue;
                }
                namespaces.computeIfAbsent(namespace, k -> new HashSet<>())
                        .add(managerAnnotation);
            }
        }
        namespaces.replaceAll((key, values) -> Set.copyOf(values));
        return new Directory(Map.copyOf(names), Map.copyOf(namespaces));
    }

    /**
     * 根据规则名称获取配置管理器注解。
     * @param name 规则名称
     * @return 配置管理器注解，如果不存在则返回 null
     */
    @NonNull
    public ConfigManager getConfigManager(String name) throws ConfigManagerNotFoundException {
        if(name == null || name.isBlank()) {
            throw new ConfigManagerNotFoundException("配置管理器名称不能为空或空字符串。");
        }
        var value = snapshot().names().get(name);
        if (value == null) {
            throw new ConfigManagerNotFoundException("未找到配置管理器：" + name);
        }
        return value;
    }

    /**
     * 根据命名空间获取配置管理器注解列表。
     */
    @NonNull
    public Set<ConfigManager> getConfigManagersByNamespace(String namespace) {
        if (namespace == null || namespace.isBlank()) {
            throw new IllegalArgumentException("命名空间不能为空或空字符串。");
        }
        return snapshot().namespaces().getOrDefault(namespace, Set.of());
    }

    /**
     * 获取所有配置管理器注解名称
     * @return 所有配置管理器注解名称的集合
     */
    @NonNull
    public Collection<String> getKeySet() {
        return snapshot().names().keySet();
    }
}
