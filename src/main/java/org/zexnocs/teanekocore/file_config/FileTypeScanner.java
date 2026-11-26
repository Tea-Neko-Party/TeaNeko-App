package org.zexnocs.teanekocore.file_config;

import lombok.RequiredArgsConstructor;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.zexnocs.teanekocore.file_config.api.FileConfigType;
import org.zexnocs.teanekocore.file_config.interfaces.FileTypeParser;
import org.zexnocs.teanekocore.file_config.interfaces.IFileTypeParser;
import org.zexnocs.teanekocore.reload.SnapshotScanner;
import org.zexnocs.teanekocore.utils.scanner.inerfaces.IBeanScanner;

import java.util.EnumMap;
import java.util.Map;

/**
 * 注册实现了 {@link FileTypeParser} 和 {@link IFileTypeParser} 的类。
 *
 * <br>2026/11/21：完整解析器目录在重扫成功后一次发布。
 *
 * @author zExNocs
 * @date 2026/03/13
 * @since 4.2.0
 * @version 4.9.1-l
 */
@Service
@RequiredArgsConstructor
public class FileTypeScanner extends SnapshotScanner<Map<FileConfigType, IFileTypeParser>> {
    private final IBeanScanner iBeanScanner;

    @Override
    protected Map<FileConfigType, IFileTypeParser> scanSnapshot() {
        var next = new EnumMap<FileConfigType, IFileTypeParser>(FileConfigType.class);
        var pairs = iBeanScanner.getBeansWithAnnotationAndInterface(FileTypeParser.class, IFileTypeParser.class);
        for (var pair : pairs.values()) {
            var type = pair.first().value();
            var previous = next.putIfAbsent(type, pair.second());
            if (previous != null) {
                throw new IllegalStateException("文件类型 %s 重复注册了解析器 %s 和 %s。".formatted(
                        type, previous.getClass().getName(), pair.second().getClass().getName()));
            }
        }
        return Map.copyOf(next);
    }

    /**
     * 优先级要比 {@link FileConfigService} 高
     *
     * @return int 优先级
     */
    @Override
    public int getPriority() {
        return 1000;
    }

    /**
     * 根据 type 获取相应的解析器。
     *
     * @see FileConfigType
     * @param fileConfigType type
     * @return {@link IFileTypeParser }
     */
    @Nullable
    public IFileTypeParser get(@NonNull FileConfigType fileConfigType) {
        return snapshot().get(fileConfigType);
    }
}
