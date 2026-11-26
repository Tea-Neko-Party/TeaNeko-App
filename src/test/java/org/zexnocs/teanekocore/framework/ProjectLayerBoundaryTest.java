package org.zexnocs.teanekocore.framework;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 固定项目单向依赖及单工具提供者约定，覆盖 import、全限定类型与反射类名。
 * 不加载业务 Bean，不连接数据库或平台。
 *
 * <br>2026/11/08：检查实际类型和包导入引用，纯包名的归属约束不作为反向类型依赖。
 *
 * @author zExNocs
 * @date 2026/11/04
 * @since 4.8.0-l
 * @version 4.8.0-l
 */
class ProjectLayerBoundaryTest {
    private static final Path ROOT = Path.of("src/main/java/org/zexnocs");
    private static final List<String> LAYERS = List.of(
            "teanekocore", "teanekoapp", "teanekoagent", "teanekoclient", "teanekoplugin");
    private static final Pattern REFERENCE = Pattern.compile(
            "org\\.zexnocs\\.(teanekocore|teanekoapp|teanekoagent|teanekoclient|teanekoplugin)\\b(?=\\.[\\w@*])");
    private static final Pattern TOOL = Pattern.compile("@TeaNekoAgentTool\\s*\\(");

    /**
     * 任一较低层不能通过导入、内联全限定名或反射类名绑定较高层。
     * @throws Exception 当生产源码无法读取时
     */
    @Test
    void productionDependenciesAndToolProvidersRespectLayerBoundaries() throws Exception {
        var violations = new ArrayList<String>();
        try (var paths = Files.walk(ROOT)) {
            for (var file : paths.filter(path -> path.toString().endsWith(".java")).toList()) {
                var relative = ROOT.relativize(file);
                String layer = relative.getName(0).toString();
                String source = Files.readString(file).replaceAll("(?s)/\\*.*?\\*/", "")
                        .replaceAll("(?m)^\\s*//.*$", "");
                if (TOOL.matcher(source).results().count() > 1) {
                    violations.add(relative + " 聚合了多个工具方法");
                }
                int rank = LAYERS.indexOf(layer);
                if (rank < 0) {
                    continue;
                }
                var matcher = REFERENCE.matcher(source);
                while (matcher.find()) {
                    if (LAYERS.indexOf(matcher.group(1)) > rank) {
                        violations.add(relative + " → " + matcher.group(1));
                    }
                }
            }
        }
        assertTrue(violations.isEmpty(), () -> "项目分层或工具声明违规：" + violations);
    }
}
