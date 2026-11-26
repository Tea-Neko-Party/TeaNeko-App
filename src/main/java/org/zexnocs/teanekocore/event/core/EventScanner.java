package org.zexnocs.teanekocore.event.core;

import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.zexnocs.teanekocore.event.interfaces.IEvent;
import org.zexnocs.teanekocore.reload.SnapshotScanner;
import org.zexnocs.teanekocore.utils.scanner.inerfaces.IClassScanner;

import java.util.HashMap;
import java.util.Map;

/**
 * 扫描带有 Event 类型注解的 IEvent，且 key 不为空的类
 * <br>2026/11/21：仅在重扫成功后发布完整目录。
 *
 * @see Event
 * @see IEvent
 * @author zExNocs
 * @date 2026/02/17
 * @since 4.0.0
 * @version 4.9.1-l
 */
@SuppressWarnings("rawtypes")
@Service("eventScanner")
public class EventScanner extends SnapshotScanner<Map<String, Class<? extends IEvent>>> {
    private final IClassScanner iClassScanner;

    @Autowired
    public EventScanner(IClassScanner iClassScanner) {
        this.iClassScanner = iClassScanner;
    }

    /**
     * 扫描带有 Event 注解的 IEvent，且 key 不为空的类
     */
    @Override
    protected Map<String, Class<? extends IEvent>> scanSnapshot() {
        var events = new HashMap<String, Class<? extends IEvent>>();
        var map = iClassScanner.getClassesWithAnnotationAndInterface(Event.class, IEvent.class);
        for (var entry : map.entrySet()) {
            var clazz = entry.getKey();
            var eventAnnotation = entry.getValue();
            var key = eventAnnotation.value();
            if (key == null || key.isBlank()) {
                // 如果 key 为空，则跳过
                continue;
            }
            var previous = events.putIfAbsent(key, clazz);
            if (previous != null) {
                throw new IllegalStateException("事件标识 %s 同时声明于 %s 和 %s。".formatted(
                        key, previous.getName(), clazz.getName()));
            }
        }
        return Map.copyOf(events);
    }

    /**
     * 根据 key 获取事件类型和数据类型
     * @param key 事件类型的 key
     * @return IEvent<?> 事件类型
     */
    public @Nullable Class<? extends IEvent> getEventType(@Nullable String key) {
        if (key == null || key.isEmpty()) {
            return null;
        }
        return snapshot().get(key);
    }
}
