package org.zexnocs.teanekoclient.onebot.state.manager;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;
import org.zexnocs.teanekoclient.onebot.state.OnebotState;
import org.zexnocs.teanekoclient.onebot.state.manager.interfaces.IOnebotStateManager;
import org.zexnocs.teanekoclient.onebot.state.manager.interfaces.OnebotStateManager;
import org.zexnocs.teanekocore.reload.SnapshotScanner;
import org.zexnocs.teanekocore.utils.scanner.inerfaces.IBeanScanner;

import java.util.Map;
import java.util.EnumMap;

/**
 * onebot state manager 扫描器。
 * <br>扫描所有实现了接口 {@link IOnebotStateManager}
 * 并加上注解 {@link OnebotStateManager}
 * 的 bean
 * <br>2026/11/21：仅在重扫成功后发布完整目录。
 *
 * @author zExNocs
 * @date 2026/03/15
 * @since 4.3.3
 * @version 4.9.1-l
 */
@Component
@RequiredArgsConstructor
public class OnebotStateManagerScanner extends SnapshotScanner<Map<OnebotState, IOnebotStateManager>> {

    private final IBeanScanner iBeanScanner;

    @Override
    protected Map<OnebotState, IOnebotStateManager> scanSnapshot() {
        var result = new EnumMap<OnebotState, IOnebotStateManager>(OnebotState.class);
        var pairs = iBeanScanner.getBeansWithAnnotationAndInterface(OnebotStateManager.class, IOnebotStateManager.class);
        for (var pair : pairs.values()) {
            var bean = pair.second();
            for (var state : pair.first().value()) {
                var previous = result.putIfAbsent(state, bean);
                if (previous != null) {
                    throw new IllegalStateException("OneBot 状态 %s 的管理器冲突：%s 和 %s。".formatted(
                            state, previous.getClass().getName(), bean.getClass().getName()));
                }
            }
        }
        return Map.copyOf(result);
    }

    /**
     * 根据状态获取管理器
     *
     * @param state 状态
     */
    public @Nullable IOnebotStateManager get(OnebotState state) {
        return snapshot().get(state);
    }
}
