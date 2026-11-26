package org.zexnocs.teanekocore.database.configdata;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.zexnocs.teanekocore.database.configdata.api.IConfigFieldChecker;
import org.zexnocs.teanekocore.reload.SnapshotScanner;
import org.zexnocs.teanekocore.utils.scanner.inerfaces.IBeanScanner;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Modifier;
import java.util.HashMap;
import java.util.Map;

/**
 * 用于扫描全部的 {@link IConfigFieldChecker}
 * <br>2026/11/21：仅在重扫成功后发布完整目录。
 *
 * @author zExNocs
 * @date 2026/03/18
 * @since 4.3.4
 * @version 4.9.1-l
 */
@RequiredArgsConstructor
@Component
public class IConfigFieldCheckerScanner extends SnapshotScanner<Map<Class<? extends IConfigFieldChecker>, IConfigFieldChecker>> {

    private final IBeanScanner iBeanScanner;

    /**
     * 扫描方法。
     *
     */
    @Override
    protected Map<Class<? extends IConfigFieldChecker>, IConfigFieldChecker> scanSnapshot() {
        var checkers = new HashMap<Class<? extends IConfigFieldChecker>, IConfigFieldChecker>();
        var beans = iBeanScanner.getBeansOfType(IConfigFieldChecker.class);
        for (var bean : beans.values()) {
            var type = iBeanScanner.getBeanClass(bean, IConfigFieldChecker.class);
            if (checkers.putIfAbsent(type, bean) != null) {
                throw new IllegalStateException("配置字段校验器类型重复：" + type.getName());
            }
        }
        return Map.copyOf(checkers);
    }

    /**
     * 获取 IConfigFieldChecker 实例的方法。
     *
     * @param clazz 类
     * @return IConfigFieldChecker 实例
     * @throws RuntimeException 如果构造失败
     */
    @Nullable
    public IConfigFieldChecker get(Class<? extends IConfigFieldChecker> clazz) throws RuntimeException {
        // 如果 clazz 是抽象或者接口，则返回 null
        if(clazz.isInterface() || Modifier.isAbstract(clazz.getModifiers())) {
            return null;
        }

        var checker = snapshot().get(clazz);
        if(checker == null) {
            // 尝试利用无参构造器构造一个
            try {
                checker = clazz.getDeclaredConstructor().newInstance();
            } catch (InstantiationException | IllegalAccessException
                     | InvocationTargetException | NoSuchMethodException e) {
                throw new RuntimeException(e);
            }
        }
        return checker;
    }

}
