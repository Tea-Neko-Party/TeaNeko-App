package org.zexnocs.teanekocore.database.easydata.core;

// 2026/11/07：接口统一使用 I 前缀，调用合同与持久数据保持不变。

import jakarta.persistence.Table;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.ResolvableType;
import org.springframework.stereotype.Service;
import org.zexnocs.teanekocore.database.easydata.BaseEasyDataObject;
import org.zexnocs.teanekocore.database.easydata.IBaseEasyDataRepository;
import org.zexnocs.teanekocore.reload.SnapshotScanner;
import org.zexnocs.teanekocore.utils.scanner.inerfaces.IBeanScanner;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;

/**
 * 用于扫描和注册所有 {@link IBaseEasyDataRepository} 的子类，
 * 并根据它们的泛型参数（即实体类）进行映射，以便在运行时能够根据实体类获取对应的仓库实例。
 *
 * <br>2026/11/21：仓库目录按完整快照发布，失败保留上次成功结果。
 *
 * @author zExNocs
 * @date 2026/02/15
 * @since 4.0.0
 * @version 4.9.1-l
 * @see BaseEasyDataObject
 * @see IBaseEasyDataRepository
 */
@Service("easyDataRepositoryScanner")
public class EasyDataRepositoryScanner
        extends SnapshotScanner<Map<Class<? extends BaseEasyDataObject>, IBaseEasyDataRepository<?>>> {
    private final IBeanScanner beanScanner;

    @Lazy
    @Autowired
    public EasyDataRepositoryScanner(IBeanScanner beanScanner) {
        this.beanScanner = beanScanner;
    }

    @Override
    protected Map<Class<? extends BaseEasyDataObject>, IBaseEasyDataRepository<?>> scanSnapshot() {
        var next = new HashMap<Class<? extends BaseEasyDataObject>, IBaseEasyDataRepository<?>>();
        var beans = beanScanner.getBeansOfType(IBaseEasyDataRepository.class);
        for (var repository : beans.values()) {
            var repositoryType = repository.getClass();
            var type = ResolvableType.forClass(IBaseEasyDataRepository.class, repositoryType).getGeneric(0).resolve();
            if (type == null || !BaseEasyDataObject.class.isAssignableFrom(type)
                    || !type.isAnnotationPresent(Table.class)) {
                throw new IllegalStateException("无法确定 EasyData 仓库的实体表：" + repositoryType.getName());
            }
            var entity = type.asSubclass(BaseEasyDataObject.class);
            if (next.putIfAbsent(entity, repository) != null) {
                throw new IllegalStateException("EasyData 实体重复注册仓库：" + entity.getName());
            }
        }
        return Map.copyOf(next);
    }

    public @Nullable IBaseEasyDataRepository<?> getRepository(@Nullable Class<? extends BaseEasyDataObject> tableName) {
        return tableName == null ? null : snapshot().get(tableName);
    }

    public Collection<Class<? extends BaseEasyDataObject>> getTableNames() {
        return snapshot().keySet();
    }
}
