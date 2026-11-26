package org.zexnocs.teanekocore.reload;

import org.jspecify.annotations.Nullable;

import java.util.Objects;

/**
 * 完整构建后发布目录，查询只读取最近成功的快照。
 * <br>2026/11/21：多个运行期目录共用失败保留旧值的重扫边界。
 *
 * @param <S> 不再修改的已发布目录
 * @author zExNocs
 * @date 2026/11/21
 * @since 4.9.1-l
 * @version 4.9.1-l
 */
public abstract class SnapshotScanner<S> extends AbstractScanner {
    private volatile @Nullable S current;

    protected abstract S scanSnapshot();

    @Override
    protected final synchronized void _scan() {
        current = Objects.requireNonNull(scanSnapshot(), "扫描结果不能为空。");
    }

    @Override
    protected final void _clear() {
        // 扫描期间仍提供上一份成功发布的目录。
    }

    protected final S snapshot() {
        var value = current;
        if (value == null) {
            throw new IllegalStateException(getClass().getSimpleName() + " 的扫描目录尚未就绪。");
        }
        return value;
    }
}
