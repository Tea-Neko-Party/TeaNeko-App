package org.zexnocs.teanekoplugin.contract.core;

import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.zexnocs.teanekoagent.plugin.AgentPluginConfiguration;
import org.zexnocs.teanekocore.plugin.PluginConfiguration;
import org.zexnocs.teanekocore.plugin.PluginDeclarationScanner;
import org.zexnocs.teanekocore.plugin.PluginDescriptor;
import org.zexnocs.teanekocore.plugin.PluginRegistry;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

/**
 * 使用正式声明构造注册表。需要运行插件的用例显式选择已启用状态。
 * <br>2026/11/21：真实插件读取注解中的依赖、客户端和切换方式。
 *
 * @author zExNocs
 * @date 2026/11/21
 * @since 4.9.1-l
 * @version 4.9.1-l
 */
public final class PluginRegistries {
    private PluginRegistries() {}

    public static PluginDeclarationScanner scanner(Class<?>... types) {
        var beans = new DefaultListableBeanFactory();
        for (var type : types) {
            beans.registerBeanDefinition(type.getName(), new RootBeanDefinition(type));
        }
        return new PluginDeclarationScanner(beans);
    }

    /** 动态构造依赖图的用例仅替换发现结果，注册、代次和启停仍走同一入口。 */
    public static PluginRegistry installed(List<PluginDescriptor> synthetic, Class<?>... types) {
        var declarations = scanner(types);
        if (!synthetic.isEmpty()) {
            var combined = new ArrayList<>(declarations.declarations());
            for (var descriptor : synthetic) {
                combined.add(new PluginDeclarationScanner.Declaration(descriptor, Set.of()));
            }
            declarations = mock(PluginDeclarationScanner.class);
            doReturn(List.copyOf(combined)).when(declarations).declarations();
        }
        return new PluginRegistry(declarations, List.of(new PluginConfiguration().teaNekoCoreCapability(),
                new AgentPluginConfiguration().teaNekoAgentCapability()));
    }

    public static PluginRegistry enabled(Class<?>... types) {
        return enabled(List.of(), types);
    }

    public static PluginRegistry enabled(List<PluginDescriptor> synthetic, Class<?>... types) {
        var registry = installed(synthetic, types);
        for (var id : registry.activationOrder()) {
            registry.setEnabled(id, true);
        }
        return registry;
    }
}
