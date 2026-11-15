package org.zexnocs.teanekoclient.web;

import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.zexnocs.teanekocore.framework.extension.AnnotatedBeanRegistry;
import org.zexnocs.teanekocore.plugin.PluginAccess;
import org.zexnocs.teanekocore.reload.api.IScanner;
import org.zexnocs.teanekocore.utils.scanner.inerfaces.IBeanScanner;

import java.lang.reflect.Method;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;

/**
 * 按声明顺序调用房间准备扩展，发现与插件启用分开，异步完成后再次检查原授权。
 * <br>2026/11/04：扩展以业务 id 注册，不依赖 Spring Bean 名。
 * <br>2026/11/05：准备扩展由扫描生命周期初始化或重扫，房间请求只读缓存。
 * <br>2026/11/14：目录发布前登记准备方法归属，固定接口方法以免请求时重复发现。
 *
 * @author zExNocs
 * @date 2026/11/04
 * @since 4.7.5-l
 * @version 4.9.1-l
 */
@Service
public final class WebRoomPreparations implements IScanner {
    // 2026/11/14：登记与调用使用同一接口方法，方法发现仅在类初始化时执行。
    private static final Method PREPARE = preparationMethod();
    private final IBeanScanner scanner;
    private volatile @Nullable AnnotatedBeanRegistry<String, IWebRoomPreparation> registry;
    private final ObjectProvider<PluginAccess> plugins;

    /**
     * 固定房间准备契约的方法身份，供初始化登记与运行资格检查共用。
     * @return 准备接口声明的方法
     * @throws ExceptionInInitializerError 当准备接口缺少约定方法时
     */
    private static Method preparationMethod() {
        try {
            return IWebRoomPreparation.class.getMethod("prepare", WebChat.Room.class, Runnable.class);
        } catch (NoSuchMethodException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    /**
     * @param scanner 原 Bean 发现入口
     * @param plugins 只有装配了实际扩展时才取得插件边界
     */
    public WebRoomPreparations(IBeanScanner scanner, ObjectProvider<PluginAccess> plugins) {
        this.plugins = plugins;
        this.scanner = scanner;
    }

    /**
     * 2026/11/05：在原重载服务初始化阶段发现一次，避免模块构造环。
     */
    @Override
    public synchronized void init() {
        if (registry == null) {
            reload();
        }
    }

    /**
     * 2026/11/05：准备扩展全部校验成功后一次替换，失败保留上一目录。
     * <br>2026/11/14：发现扩展后补齐插件归属登记，全部成功才发布新目录。
     * @throws IllegalArgumentException 当扩展标识无效、重复或插件归属非法时
     */
    @Override
    public synchronized void reload() {
        var discovered = new AnnotatedBeanRegistry<>(scanner, WebRoomPreparation.class, IWebRoomPreparation.class,
                declaration -> {
                    if (!declaration.id().matches("[a-z][a-z0-9_.-]{0,63}")) {
                        throw new IllegalArgumentException("房间准备扩展标识无效。");
                    }
                    return declaration.id();
                });
        if (!discovered.entries().isEmpty()) {
            var access = plugins.getObject();
            discovered.entries().values().forEach(entry -> access.register(entry.bean(), PREPARE));
        }
        registry = discovered;
    }

    /**
     * 2026/11/05：房间请求只查询缓存，不在初始化失败后重新发现 Bean。
     * @return 已发布的完整准备扩展目录
     * @throws IllegalStateException 当目录尚未成功初始化时
     */
    private AnnotatedBeanRegistry<String, IWebRoomPreparation> registry() {
        var current = registry;
        if (current == null) {
            throw new IllegalStateException("网页房间准备目录尚未成功初始化，请检查初始化日志并显式重扫。");
        }
        return current;
    }

    /**
     * <br>2026/11/14：只查询已登记的固定方法，继续按当前插件状态和调用代次复核。
     * @param room 已保存的真实房间
     * @param guard 当前会话与房间生命周期
     * @return 所有已启用扩展实际完成后的阶段
     */
    public CompletionStage<Void> prepare(WebChat.Room room, Runnable guard) {
        CompletionStage<Void> work = CompletableFuture.completedStage(null);
        for (var entry : registry().entries().entrySet().stream().sorted(java.util.Map.Entry.comparingByKey()).toList()) {
            work = work.thenCompose(ignored -> {
                guard.run();
                var bean = entry.getValue().bean();
                var access = plugins.getObject();
                if (!access.enabled(bean, PREPARE)) {
                    return CompletableFuture.completedStage(null);
                }
                var token = access.capture(bean, PREPARE);
                Runnable checked = () -> {
                    guard.run();
                    access.check(token);
                };
                return bean.prepare(room, checked).thenRun(checked);
            });
        }
        return work;
    }
}
