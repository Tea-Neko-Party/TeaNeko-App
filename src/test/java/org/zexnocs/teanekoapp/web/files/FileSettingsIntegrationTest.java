package org.zexnocs.teanekoapp.web.files;

// 2026/11/07：模型能力迁入独立 LLM 子模块，保留业务协议和配置标识。

// 2026/11/04：按依赖方向整理类型引用，业务标识和序列化数据不变。

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.zexnocs.teanekoagent.component.llm.LLMComponent;
import org.zexnocs.teanekoagent.configuration.file_config.AgentObservationFileConfig;
import org.zexnocs.teanekoagent.integration.web.AgentFileSettings;
import org.zexnocs.teanekoagent.llm.configuration.FileLLMCredentialResolver;
import org.zexnocs.teanekoagent.llm.file_config.LLMFileConfigService;
import org.zexnocs.teanekoagent.llm.file_config.LLMFileConfigurationEpoch;
import org.zexnocs.teanekoagent.llm.file_config.LLMModelFileConfig;
import org.zexnocs.teanekoagent.llm.framework.model.LLMConfigurationException;
import org.zexnocs.teanekoagent.llm.framework.model.LLMModelId;
import org.zexnocs.teanekoagent.llm.framework.model.LLMModelOptions;
import org.zexnocs.teanekoagent.llm.integration.web.LLMFileSettings;
import org.zexnocs.teanekoapp.web.WebSecurityFileConfig;
import org.zexnocs.teanekocore.file_config.FileConfigScanner;
import org.zexnocs.teanekocore.file_config.FileConfigService;
import org.zexnocs.teanekocore.file_config.FileTypeScanner;
import org.zexnocs.teanekocore.file_config.api.FileConfig;
import org.zexnocs.teanekocore.file_config.api.FileConfigType;
import org.zexnocs.teanekocore.file_config.api.IFileConfigData;
import org.zexnocs.teanekocore.file_config.parser.YAMLFileTypeParser;
import org.zexnocs.teanekocore.framework.pair.IndependentPair;
import org.zexnocs.teanekocore.logger.ILogger;
import org.zexnocs.teanekocore.plugin.PluginDescriptor;
import org.zexnocs.teanekocore.plugin.PluginRegistry;
import org.zexnocs.teanekocore.utils.StableDigest;
import org.zexnocs.teanekocore.utils.scanner.inerfaces.IBeanScanner;
import org.zexnocs.teanekocore.utils.scanner.inerfaces.IClassScanner;
import org.zexnocs.teanekoplugin.agent.expression.sticker.model.StickerModelConfiguration;
import org.zexnocs.teanekoplugin.agent.expression.sticker.model.StickerModelFileConfig;
import org.zexnocs.teanekoplugin.agent.expression.sticker.model.StickerModelFileSettings;
import tools.jackson.databind.ObjectMapper;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ConcurrentModificationException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

// 2026/11/07：用真实插件注册表验证系统模型配置与插件目录权限解耦。

// 2026/11/05：跟随模型配置装配迁移更新凭据解析器引用。

/**
 * 使用真实 YAML、文件锁、原子移动和私有账本验证关键保存与恢复路径，不启动机器人。
 *
 * <br>2026/11/04：校正 @since 为首次引入版本。
 * <br>2026/11/04：自动类型投影与明确的热更新适配器共享真实文件事务。
 * <br>2026/11/04：模型文件与表单夹具提供必需的上下文及输出容量声明。
 * <br>2026/11/04：校正当前实现的版本归属为 v4.7.2-l。
 * <br>2026/11/04：验证原文件类型说明及字段注解通过秘密保护投影。
 * <br>2026/11/04：更新分层重构后的类型引用，保持原调用与生命周期行为。
 * <br>2026/11/05：适配模型专属 configuration 包，保留原凭据和文件边界验证。
 * <br>2026/11/05：验证保存版本检测、失败脱敏、凭据释放与运行配置隔离。
 * <br>2026/11/05：验证环境变量缺失的安全说明、原文件保留以及环境模板与小数的联合保存。
 * <br>2026/11/05：配置管理复用专用类型目录，模型换代校验只使用运行缓存查询。
 * <br>2026/11/06：验证观测模板、表单保存与实际热应用事务。
 * <br>2026/11/07：根据原提交职责恢复编码损坏的历史注释。
 * <br>2026/11/07：验证插件管理未授权及业务插件停用时系统模型配置仍可编辑，并保留文件白名单拒绝。
 * <br>2026/11/10：验证模型检测成功提示明确其短文本及无工具边界。
 * <br>2026/11/10：验证保存版本 Ping、模型独立时限和过期结果拒绝。
 *
 * @author zExNocs
 * @date 2026/11/03
 * @since 4.7.0-l
 * @version 4.9.1-l
 */
class FileSettingsIntegrationTest {
    /**
     * 2026/11/10：备用模型复用实际文件事务、秘密掩码、显式应用及插件停用授权。
     * @throws Exception 当临时文件准备失败时
     */
    @Test
    void savesAndAppliesPrivateStickerModelWithoutExposingCredentials() throws Exception {
        var fixture = new Fixture(root);
        var adapter = new StickerModelFileSettings(fixture.files,
                new StickerModelConfiguration(new LLMComponent(new YAMLFileTypeParser(fixture.environment))));
        var declarations = new LinkedHashMap<>(fixture.scanner
                .getBeansWithAnnotationAndInterface(TeaNekoFileSettings.class, IFileSettingsAdapter.class));
        declarations.put("sticker", new IndependentPair<>(StickerModelFileSettings.class.getAnnotation(TeaNekoFileSettings.class), adapter));
        when(fixture.scanner.getBeansWithAnnotationAndInterface(TeaNekoFileSettings.class, IFileSettingsAdapter.class))
                .thenReturn(declarations);
        doReturn(StickerModelFileSettings.class).when(fixture.scanner).getBeanClass(adapter);
        fixture.directory.reload();
        fixture.files.get(WebSecurityFileConfig.class).setLocalAllowlistEnabled(false);
        var plugins = new PluginRegistry(List.of(() -> new PluginDescriptor("agent.expression", "1", 1, Set.of(), false)));
        var service = new FileSettingsService(fixture.directory, fixture.files, plugins, fixture.journal, Runnable::run);
        var view = result(service.read("agent.sticker-model", () -> { }));
        var values = mapper.readTree("""
                {"source":"custom","configuration/adapter":"openai","configuration/model":"vision-test",
                 "configuration/api-key":"${TEST_SECRET}","configuration/max-tokens":256,
                 "configuration/context-window-tokens":4096,"configuration/image-input":true}
                """);
        var changes = values.properties().stream().map(entry -> new FileSettings.Edit("/fallback/" + entry.getKey(),
                entry.getKey().equals("configuration/api-key") ? "REPLACE_SECRET" : "SET", entry.getValue())).toList();
        var saved = result(service.save("agent.sticker-model", new FileSettings.Change(UUID.randomUUID(),
                view.revision(), changes), () -> { }));
        assertEquals("SAVED", saved.status());
        var masked = result(service.read("agent.sticker-model", () -> { }));
        assertFalse(mapper.writeValueAsString(masked).contains("测试环境秘密"));
        assertFalse(mapper.writeValueAsString(masked).contains("TEST_SECRET"));
        assertEquals("APPLIED", result(service.apply("agent.sticker-model",
                new FileSettings.Application(UUID.randomUUID(), saved.diskRevision()), () -> { })).status());
        assertTrue(fixture.files.requireCurrent(StickerModelFileConfig.class).getFallback()
                .path("configuration").path("image-input").asBoolean());
        plugins.setEnabled("agent.expression", false);
        assertThrows(RuntimeException.class, () -> result(service.read("agent.sticker-model", () -> { })));
    }

    /**
     * 自动表单使用真实 YAML 命名并保守要求重启；专用合同可以确认原模块的热更新。
     * @throws Exception 当临时文件操作失败时
     */
    @Test
    void discoversRawFileSchemaAndKeepsHotApplyExplicit() throws Exception {
        var fixture = new Fixture(root);
        var security = fixture.files.get(WebSecurityFileConfig.class);
        security.setFileSections(List.of("file.runtime.observability"));
        var view = result(fixture.service.read("file.runtime.observability", () -> {}));
        assertEquals("RESTART", view.application());
        assertTrue(view.fields().stream().anyMatch(field -> field.path().equals("/max-runs")));
        var saved = result(fixture.service.save("file.runtime.observability", new FileSettings.Change(UUID.randomUUID(),
                view.revision(), List.of(new FileSettings.Edit("/max-runs", "SET", mapper.valueToTree(1500)))), () -> {}));
        assertEquals("RESTART_REQUIRED", result(fixture.service.apply("file.runtime.observability",
                new FileSettings.Application(UUID.randomUUID(), saved.diskRevision()), () -> {})).status());
        assertEquals(1000, fixture.files.get(org.zexnocs.teanekocore.actuator.runtime.RuntimeSettings.class).getMaxRuns());
        var runtime = new RuntimeFileSettingsAdapter(fixture.parsers);
        var declarations = new LinkedHashMap<>(fixture.scanner.getBeansWithAnnotationAndInterface(TeaNekoFileSettings.class, IFileSettingsAdapter.class));
        declarations.put("runtime", new IndependentPair<>(RuntimeFileSettingsAdapter.class.getAnnotation(TeaNekoFileSettings.class), runtime));
        when(fixture.scanner.getBeansWithAnnotationAndInterface(TeaNekoFileSettings.class, IFileSettingsAdapter.class)).thenReturn(declarations);
        doReturn(RuntimeFileSettingsAdapter.class).when(fixture.scanner).getBeanClass(runtime);
        security.setFileSections(List.of("core.runtime"));
        // 2026/11/05：自动管理目录在初始化时发现声明，页面不触发底层扫描。
        var directory = new FileSettingsDirectory(fixture.scanner, fixture.types, fixture.parsers);
        directory.init();
        var service = new FileSettingsService(directory,
                fixture.files, mock(PluginRegistry.class), fixture.journal, Runnable::run);
        var current = result(service.read("core.runtime", () -> {}));
        assertEquals("APPLIED", result(service.apply("core.runtime",
                new FileSettings.Application(UUID.randomUUID(), current.revision()), () -> {})).status());
        assertEquals(1500, fixture.files.get(org.zexnocs.teanekocore.actuator.runtime.RuntimeSettings.class).getMaxRuns());
    }

    /** 观测设置使用实际模板、表单和文件发布事务，保存后只有明确应用才改变运行开关。 */
    @Test
    void observationSettingsApplyThroughTheRealFileContract() throws Exception {
        var fixture = new Fixture(root);
        var security = fixture.files.get(WebSecurityFileConfig.class);
        security.setFileSections(List.of("agent.observability"));
        var adapter = new AgentFileSettings.Observability(fixture.files);
        var declarations = new LinkedHashMap<>(fixture.scanner.getBeansWithAnnotationAndInterface(
                TeaNekoFileSettings.class, IFileSettingsAdapter.class));
        declarations.put("observation", new IndependentPair<>(
                AgentFileSettings.Observability.class.getAnnotation(TeaNekoFileSettings.class), adapter));
        when(fixture.scanner.getBeansWithAnnotationAndInterface(TeaNekoFileSettings.class, IFileSettingsAdapter.class))
                .thenReturn(declarations);
        doReturn(AgentFileSettings.Observability.class).when(fixture.scanner).getBeanClass(adapter);
        fixture.directory.reload();
        var view = result(fixture.service.read("agent.observability", () -> {}));
        assertEquals("NEXT_USE", view.application());
        var saved = result(fixture.service.save("agent.observability", new FileSettings.Change(UUID.randomUUID(),
                view.revision(), List.of(new FileSettings.Edit("/llm-info", "SET", mapper.valueToTree(false)))), () -> {}));
        assertTrue(fixture.files.requireCurrent(AgentObservationFileConfig.class).isLlmInfo());
        assertEquals("APPLIED", result(fixture.service.apply("agent.observability",
                new FileSettings.Application(UUID.randomUUID(), saved.diskRevision()), () -> {})).status());
        assertFalse(fixture.files.requireCurrent(AgentObservationFileConfig.class).isLlmInfo());
    }

    @TempDir Path root;
    private final ObjectMapper mapper = new ObjectMapper();

    /**
     * 2026/11/05：缺少环境变量时明确拒绝且不改磁盘；变量就绪后占位符与小数可同时保存。
     * @throws Exception 当隔离文件夹具创建失败时
     */
    @Test
    void modelEnvironmentReplacementReportsMissingVariableAndPreservesTemplate() throws Exception {
        var fixture = new Fixture(root);
        var view = result(fixture.service.read("agent.models", () -> {}));
        var change = new FileSettings.Change(UUID.randomUUID(), view.revision(), List.of(
                new FileSettings.Edit("/models/0/api-key", "REPLACE_SECRET",
                        mapper.valueToTree("${DEEPSEEK_API_KEY}")),
                new FileSettings.Edit("/models/0/context-input-ratio", "SET", mapper.valueToTree(0.75))));
        var rejected = assertThrows(java.util.concurrent.CompletionException.class,
                () -> result(fixture.service.save("agent.models", change, () -> {})));
        var reason = assertInstanceOf(org.zexnocs.teanekocore.file_config.FileConfigEnvironmentException.class,
                rejected.getCause());
        assertTrue(reason.failureReason().contains("DEEPSEEK_API_KEY"));
        assertTrue(reason.failureReason().contains("当前后端进程"));
        assertNull(reason.getCause());
        assertEquals(view.revision(), result(fixture.service.read("agent.models", () -> {})).revision());

        fixture.environment.withProperty("DEEPSEEK_API_KEY", "仅用于离线测试的值");
        var saved = result(fixture.service.save("agent.models", change, () -> {}));
        assertEquals("SAVED", saved.status());
        String disk = Files.readString(root.resolve("config/agent/model.yml"));
        assertTrue(disk.contains("${DEEPSEEK_API_KEY}"));
        assertFalse(disk.contains("仅用于离线测试的值"));
        result(fixture.service.apply("agent.models",
                new FileSettings.Application(UUID.randomUUID(), saved.diskRevision()), () -> {}));
        var applied = fixture.files.get(LLMModelFileConfig.class).getModels().getFirst();
        assertEquals("仅用于离线测试的值", applied.getApiKey());
        assertEquals(0.75, applied.getContextInputRatio());
    }

    /**
     * 2026/11/10：Ping 使用已保存地址而非运行缓存，旧文件版本与失效会话不返回迟到结果。
     * @throws Exception 当文件夹具创建失败时
     */
    @Test
    void pingsSavedGatewayWithVersionAndSessionGuards() throws Exception {
        var fixture = new Fixture(root);
        var view = result(fixture.service.read("agent.models", () -> {}));
        var saved = result(fixture.service.save("agent.models", new FileSettings.Change(UUID.randomUUID(), view.revision(),
                List.of(new FileSettings.Edit("/models/0/base-url", "SET", mapper.valueToTree("https://saved.test/base")))), () -> {}));
        var directory = mock(org.zexnocs.teanekoagent.llm.file_config.form.LLMConfigurationDirectory.class);
        when(directory.describe()).thenReturn(new org.zexnocs.teanekoagent.llm.file_config.form.LLMConfigurationDirectory.Catalog(
                List.of(new org.zexnocs.teanekoagent.llm.file_config.form.LLMConfigurationDirectory.Route("deepseek", "测试", "测试",
                        Map.of("base-url", "https://default.test"), List.of(), Map.of(), "")), List.of()));
        var api = mock(org.zexnocs.teanekocore.api_response.interfaces.IAPIResponseService.class);
        var response = new java.util.concurrent.CompletableFuture<org.zexnocs.teanekocore.api_response.api.APIHeadResult>();
        when(api.probeHead(any(), any())).thenAnswer(call -> {
            assertEquals(java.net.URI.create("https://saved.test/base"), call.getArgument(0));
            assertEquals(java.time.Duration.ofSeconds(10), call.getArgument(1,
                    org.zexnocs.teanekocore.actuator.execution.ExecutionPolicy.class).timeout());
            return org.zexnocs.teanekocore.actuator.task.TaskFuture.fromStage(mock(ILogger.class), "离线 Ping", response);
        });
        var pings = new org.zexnocs.teanekoagent.llm.integration.web.ModelPingService(fixture.service, directory, api);
        var pending = pings.ping("deepseek", saved.diskRevision(), () -> {});
        response.complete(new org.zexnocs.teanekocore.api_response.api.APIHeadResult(401, 25));
        var ping = result(pending);
        assertEquals("REACHABLE", ping.status());
        assertEquals(25L, ping.elapsedMillis());
        assertEquals(401, ping.httpStatus());
        assertFalse(mapper.writeValueAsString(ping).contains("first-key"));
        assertFalse(mapper.writeValueAsString(ping).contains("saved.test"));
        assertThrows(RuntimeException.class, () -> result(pings.ping("deepseek", view.revision(), () -> {})));
        verify(api, times(1)).probeHead(any(), any());

        // 2026/11/10：已发起的网络响应不能跨越配置换代发布。
        var delayed = new java.util.concurrent.CompletableFuture<org.zexnocs.teanekocore.api_response.api.APIHeadResult>();
        org.mockito.Mockito.doReturn(org.zexnocs.teanekocore.actuator.task.TaskFuture.fromStage(
                mock(ILogger.class), "迟到 Ping", delayed)).when(api).probeHead(any(), any());
        var stale = pings.ping("deepseek", saved.diskRevision(), () -> {});
        result(fixture.service.save("agent.models", new FileSettings.Change(UUID.randomUUID(), saved.diskRevision(),
                List.of(new FileSettings.Edit("/models/0/base-url", "SET", mapper.valueToTree("https://changed.test")))), () -> {}));
        delayed.complete(new org.zexnocs.teanekocore.api_response.api.APIHeadResult(200, 30));
        assertThrows(RuntimeException.class, () -> result(stale));
        assertThrows(SecurityException.class, () -> pings.ping("deepseek", saved.diskRevision(), () -> {
            throw new SecurityException("会话已失效。");
        }));
    }

    /**
     * 2026/11/05：检测读取保存版本而非旧运行缓存，失败不泄露正文，结束后释放临时凭据路由。
     * <br>2026/11/10：成功结果须说明短文本检测范围，不能被误解为工具与完整聊天验收。
     * @throws Exception 当文件夹具创建失败时
     */
    @Test
    void probesSavedModelWithoutApplyingItOrLeakingCredentials() throws Exception {
        var fixture = new Fixture(root);
        var view = result(fixture.service.read("agent.models", () -> {}));
        var saved = result(fixture.service.save("agent.models", new FileSettings.Change(UUID.randomUUID(), view.revision(),
                List.of(new FileSettings.Edit("/models/0/api-key", "REPLACE_SECRET", mapper.valueToTree("new-key")),
                        new FileSettings.Edit("/models/0/base-url", "SET", mapper.valueToTree("https://example.test")),
                        new FileSettings.Edit("/models/0/timeout-seconds", "SET", mapper.valueToTree(120)),
                        new FileSettings.Edit("/models/0/api-path", "SET", mapper.valueToTree("/chat/completions")))), () -> {}));
        var visible = result(fixture.service.read("agent.models", () -> {}));
        assertTrue(mapper.writeValueAsString(visible).contains("https://example.test"));
        assertFalse(mapper.writeValueAsString(visible).contains("new-key"));
        var routes = new org.zexnocs.teanekoagent.llm.file_config.ProbeLLMRouteSource();
        var models = mock(org.zexnocs.teanekoagent.llm.framework.model.interfaces.ILLMModelService.class);
        var recorded = new java.util.concurrent.atomic.AtomicReference<String>();
        var response = new java.util.concurrent.CompletableFuture<org.zexnocs.teanekoagent.llm.framework.response.interfaces.ILLMResult>();
        when(models.call(any(org.zexnocs.teanekoagent.llm.framework.input.interfaces.ILLMPrompt.class),
                any(org.zexnocs.teanekocore.actuator.execution.ExecutionPolicy.class))).thenAnswer(call -> {
            var prompt = call.getArgument(0, org.zexnocs.teanekoagent.llm.framework.input.interfaces.ILLMPrompt.class);
            String route = java.util.Objects.requireNonNull(prompt.getOptions()).findProvider().orElseThrow();
            recorded.set(route);
            assertEquals("new-key", routes.credentials(route).apiKey());
            // 2026/11/10：检测使用保存版本的独立时限，不继续被原六十秒控制截断。
            assertEquals(java.time.Duration.ofSeconds(120), call.getArgument(1,
                    org.zexnocs.teanekocore.actuator.execution.ExecutionPolicy.class).timeout());
            return org.zexnocs.teanekocore.actuator.task.TaskFuture.fromStage(mock(ILogger.class), "离线检测", response);
        });
        try (var scheduler = java.util.concurrent.Executors.newSingleThreadScheduledExecutor()) {
            var probes = new org.zexnocs.teanekoagent.llm.integration.web.ModelProbeService(fixture.service, models, routes, scheduler);
            var pending = probes.probe("deepseek", saved.diskRevision(), () -> {});
            response.completeExceptionally(org.springframework.web.reactive.function.client.WebClientResponseException.create(
                    403, "不应公开的消息", new org.springframework.http.HttpHeaders(), "敏感响应".getBytes(java.nio.charset.StandardCharsets.UTF_8),
                    java.nio.charset.StandardCharsets.UTF_8));
            var failure = result(pending);
            assertEquals("FAILED", failure.status());
            assertTrue(failure.reason().contains("HTTP 403"));
            assertFalse(failure.reason().contains("敏感响应"));
            assertThrows(LLMConfigurationException.class, () -> routes.credentials(recorded.get()));
            assertEquals("first-key", fixture.files.get(LLMModelFileConfig.class).getModels().getFirst().getApiKey());
            assertThrows(RuntimeException.class, () -> result(probes.probe("deepseek", view.revision(), () -> {})));
            verify(models, times(1)).call(any(org.zexnocs.teanekoagent.llm.framework.input.interfaces.ILLMPrompt.class),
                    any(org.zexnocs.teanekocore.actuator.execution.ExecutionPolicy.class));
            // 2026/11/05：同一保存快照的完整响应可以成功，空响应仍明确失败。
            var success = org.zexnocs.teanekoagent.llm.framework.response.LLMResult.builder().choices(List.of(
                    org.zexnocs.teanekoagent.llm.framework.response.LLMChoice.builder().finishReason("stop")
                            .message(org.zexnocs.teanekoagent.llm.framework.message.LLMAssistantMessage.builder()
                                    .contents(new org.zexnocs.teanekoagent.llm.framework.message.content.LLMContentListBuilder()
                                            .addText("OK").build()).build()).build())).build();
            when(models.call(any(org.zexnocs.teanekoagent.llm.framework.input.interfaces.ILLMPrompt.class),
                    any(org.zexnocs.teanekocore.actuator.execution.ExecutionPolicy.class)))
                    .thenReturn(org.zexnocs.teanekocore.actuator.task.TaskFuture.fromStage(mock(ILogger.class), "离线成功检测",
                            java.util.concurrent.CompletableFuture.completedStage(success)));
            var tested = result(probes.probe("deepseek", saved.diskRevision(), () -> {}));
            assertEquals("SUCCESS", tested.status());
            assertTrue(tested.elapsedMillis() >= 0);
            assertTrue(tested.reason().contains("无工具短文本"));
            assertTrue(tested.reason().contains("尚未验证"));
            success.setChoices(List.of());
            assertEquals("FAILED", result(probes.probe("deepseek", saved.diskRevision(), () -> {})).status());
        }
    }

    /**
     * 保留原始模板、秘密和未知节点；预检、保存、应用有不同的真实效果。
     * @throws Exception 当临时文件操作失败时
     */
    @Test
    void saveRetainsRawSecretsAndUnknownNodesAndApplyIsSeparate() throws Exception {
        var fixture = new Fixture(root);
        var before = result(fixture.service.read("test.value", () -> {}));
        // 2026/11/04：注解说明独立于原文件和秘密投影。
        assertEquals("测试文件用途说明", before.description());
        assertTrue(before.fields().stream().anyMatch(field -> field.path().equals("/name")
                && field.description().contains("测试名称的填写解释")));
        assertFalse(mapper.writeValueAsString(before).contains("不应回显的值"));
        var change = new FileSettings.Change(UUID.randomUUID(), before.revision(),
                List.of(new FileSettings.Edit("/name", "SET", mapper.valueToTree("新名称"))));
        byte[] original = Files.readAllBytes(fixture.path);
        result(fixture.service.validate("test.value", change, () -> {}));
        assertArrayEquals(original, Files.readAllBytes(fixture.path));
        var saved = result(fixture.service.save("test.value", change, () -> {}));
        assertEquals("SAVED", saved.status());
        assertEquals("原名称", fixture.files.requireCurrent(Value.class).name);
        String disk = Files.readString(fixture.path);
        assertTrue(disk.contains("${TEST_SECRET}"));
        assertTrue(disk.contains("不应回显的值"));
        assertTrue(disk.contains("未知字段"));
        assertThrows(ConcurrentModificationException.class, () -> fixture.files.write(fixture.files.get(Value.class)));
        assertEquals(saved.diskRevision(), result(fixture.service.read("test.value", () -> {})).revision());
        var applied = result(fixture.service.apply("test.value", new FileSettings.Application(UUID.randomUUID(), saved.diskRevision()), () -> {}));
        assertEquals("APPLIED", applied.status());
        assertEquals("新名称", fixture.files.requireCurrent(Value.class).name);
        assertEquals("测试环境秘密", fixture.files.requireCurrent(Value.class).secret);
        assertTrue(result(fixture.service.save("test.value", change, () -> {})).replayed());
        assertFalse(Files.readString(root.resolve("journal/operations.json")).contains("新名称"));
    }

    /**
     * 原子移动前撤权不替换原文件，同编号不同请求和过期版本均被拒绝。
     * @throws Exception 当临时文件操作失败时
     */
    @Test
    void conflictsAndRevocationCannotOverwriteExistingFile() throws Exception {
        var fixture = new Fixture(root);
        var view = result(fixture.service.read("test.value", () -> {}));
        byte[] original = Files.readAllBytes(fixture.path);
        fixture.files.withDocument(Value.class, document -> {
            try (var staged = document.prepare("name: 被撤权修改\n".getBytes(java.nio.charset.StandardCharsets.UTF_8))) {
                assertThrows(SecurityException.class, () -> staged.commit(view.revision(), () -> { throw new SecurityException("撤权"); }));
            }
            return true;
        });
        assertArrayEquals(original, Files.readAllBytes(fixture.path));
        var id = UUID.randomUUID();
        var first = new FileSettings.Change(id, view.revision(), List.of(new FileSettings.Edit("/name", "SET", mapper.valueToTree("第一次"))));
        result(fixture.service.save("test.value", first, () -> {}));
        assertThrows(RuntimeException.class, () -> result(fixture.service.save("test.value",
                new FileSettings.Change(id, view.revision(), List.of(new FileSettings.Edit("/name", "SET", mapper.valueToTree("另一请求")))), () -> {})));
        assertThrows(RuntimeException.class, () -> result(fixture.service.save("test.value",
                new FileSettings.Change(UUID.randomUUID(), view.revision(), first.edits()), () -> {})));
        assertThrows(IllegalArgumentException.class, () -> fixture.files.withDocument(Unregistered.class, ignored -> true));
        var invalid = new FileSettings.Change(UUID.randomUUID(), result(fixture.service.read("test.value", () -> {})).revision(),
                List.of(new FileSettings.Edit("/unknown", "SET", mapper.valueToTree("不可开放"))));
        assertThrows(RuntimeException.class, () -> result(fixture.service.save("test.value", invalid, () -> {})));
    }

    /**
     * 真实文件替换之后进程丢失末次回执，重建账本服务仍可准确恢复且不再次改写文件。
     * @throws Exception 当临时文件操作失败时
     */
    @Test
    void preparedJournalRecoversAfterRealAtomicReplacement() throws Exception {
        var fixture = new Fixture(root);
        var id = UUID.randomUUID();
        fixture.files.withDocument(Value.class, document -> fixture.journal.locked(journal -> {
            var old = document.read();
            try (var staged = document.prepare("name: 中断前已保存\n".getBytes(java.nio.charset.StandardCharsets.UTF_8))) {
                var receipt = new FileSettings.Receipt(id, "PREPARED", staged.revision(), document.runtime(), "测试中断", List.of("/name"), Instant.now(), false);
                journal.put(id, new FileConfigOperations.Entry(StableDigest.sha256("web.local-admin"), "test.value", "测试摘要", old.revision(), staged.revision(), receipt));
                staged.commit(old.revision(), () -> {});
            }
            return true;
        }));
        var recoveredService = fixture.service(new FileConfigOperations(mapper, root.resolve("journal")));
        var receipt = result(recoveredService.operation("test.value", id, () -> {}));
        assertEquals("SAVED", receipt.status());
        assertTrue(receipt.replayed());
        assertEquals("原名称", fixture.files.get(Value.class).name);
        assertEquals(receipt.diskRevision(), result(recoveredService.read("test.value", () -> {})).revision());
    }

    /**
     * 模块确认失败可能已发布缓存，不伪造回滚；重启型配置不发布缓存。
     * @throws Exception 当临时文件操作失败时
     */
    @Test
    void failedConfirmationAndRestartReturnTruthfulRuntimeStates() throws Exception {
        var fixture = new Fixture(root);
        var version = result(fixture.service.read("test.value", () -> {})).revision();
        fixture.adapter.confirm.set(false);
        assertEquals("APPLY_FAILED", result(fixture.service.apply("test.value", new FileSettings.Application(UUID.randomUUID(), version), () -> {})).status());
        long generation = result(fixture.service.read("test.value", () -> {})).runtime().generation();
        fixture.adapter.restart.set(true);
        assertEquals("RESTART_REQUIRED", result(fixture.service.apply("test.value", new FileSettings.Application(UUID.randomUUID(), version), () -> {})).status());
        assertEquals(generation, result(fixture.service.read("test.value", () -> {})).runtime().generation());
    }

    /**
     * 使用同一真实文件缓存换代后，旧解析参数拒绝新凭据，新解析参数得到新凭据。
     * 2026/11/05：模型参数与凭据校验不得通过文档编辑入口读取版本。
     * @throws Exception 当临时文件操作失败时
     */
    @Test
    void modelEpochPreventsOldParametersUsingNewCredential() throws Exception {
        var fixture = new Fixture(root);
        var queries = spy(fixture.files);
        var epoch = new LLMFileConfigurationEpoch(queries);
        var options = new LLMFileConfigService(fixture.files);
        options.installEpoch(epoch);
        var credentials = new FileLLMCredentialResolver(fixture.files);
        credentials.installEpoch(epoch);
        var old = options.getDefaultOptions(LLMModelId.of("deepseek"), LLMModelOptions.builder().build());
        assertEquals("first-key", credentials.require("deepseek", old).apiKey());
        fixture.files.withDocument(LLMModelFileConfig.class, document -> {
            var snapshot = document.read();
            var bytes = new String(snapshot.content(), java.nio.charset.StandardCharsets.UTF_8).replace("first-key", "second-key").getBytes(java.nio.charset.StandardCharsets.UTF_8);
            try (var staged = document.prepare(bytes)) {
                staged.commit(snapshot.revision(), () -> {});
                document.publish(staged.revision(), document.parse(bytes), () -> {});
            }
            return true;
        });
        assertThrows(LLMConfigurationException.class, () -> credentials.require("deepseek", old));
        var current = options.getDefaultOptions(LLMModelId.of("deepseek"), LLMModelOptions.builder().build());
        assertEquals("second-key", credentials.require("deepseek", current).apiKey());
        verify(queries, never()).withDocument(any(), any());
    }

    /**
     * 2026/11/07：未开放插件目录且所有 Agent 业务插件停用时，系统模型仍按文件白名单读写。
     * @throws Exception 当真实临时文件操作失败时
     */
    @Test
    void systemModelsRemainEditableWithoutPluginManagementAndRetainFileAuthorization() throws Exception {
        var fixture = new Fixture(root);
        var security = fixture.files.get(WebSecurityFileConfig.class);
        security.setManagementResources(List.of());
        // 2026/11/07：旧配置没有模型区授权也默认开放，收紧模式在保存完成后单独验证。
        security.setLocalAllowlistEnabled(false);
        security.setFileSections(List.of());
        var plugins = new PluginRegistry(List.of(
                () -> new PluginDescriptor("teaneko.agent", "4.9.0-l", 1, Set.of(), true),
                () -> new PluginDescriptor("agent.cognition", "4.9.0-l", 1, Set.of("teaneko.agent")),
                () -> new PluginDescriptor("agent.expression", "4.9.0-l", 1, Set.of("teaneko.agent")),
                () -> new PluginDescriptor("agent.social", "4.9.0-l", 1, Set.of("teaneko.agent")),
                () -> new PluginDescriptor("agent.automation", "4.9.0-l", 1, Set.of("teaneko.agent"))));
        for (var id : List.of("agent.cognition", "agent.expression", "agent.social", "agent.automation")) {
            plugins.setEnabled(id, false);
        }
        var service = new FileSettingsService(fixture.directory, fixture.files, plugins, fixture.journal, Runnable::run);

        var section = service.list(() -> {}).stream().filter(value -> value.id().equals("agent.models"))
                .findFirst().orElseThrow();
        assertNull(section.pluginId());
        var view = result(service.read("agent.models", () -> {}));
        assertNull(view.pluginId());
        assertFalse(mapper.writeValueAsString(view).contains("first-key"));
        var change = new FileSettings.Change(UUID.randomUUID(), view.revision(), List.of(
                new FileSettings.Edit("/models/0/model", "SET", mapper.valueToTree("updated-model"))));
        var saved = result(service.save("agent.models", change, () -> {}));
        var applied = result(service.apply("agent.models",
                new FileSettings.Application(UUID.randomUUID(), saved.diskRevision()), () -> {}));
        assertEquals("APPLIED", applied.status());
        assertEquals("updated-model", fixture.files.get(LLMModelFileConfig.class).getModels().getFirst().getModel());
        assertEquals("first-key", fixture.files.get(LLMModelFileConfig.class).getModels().getFirst().getApiKey());

        security.setFileSections(List.of("test.value"));
        security.setLocalAllowlistEnabled(true);
        assertTrue(service.list(() -> {}).stream().noneMatch(value -> value.id().equals("agent.models")));
        assertThrows(SecurityException.class, () -> service.read("agent.models", () -> {}));
        assertThrows(SecurityException.class, () -> service.save("agent.models", change, () -> {}));
        assertThrows(SecurityException.class, () -> service.inspect("agent.models", saved.diskRevision(),
                () -> {}, (document, snapshot) -> snapshot.revision()));
    }

    /**
     * 真实模型表单允许增删已声明条目，秘密不回显且不能通过普通设置动作覆盖。
     * @throws Exception 当临时文件操作失败时
     */
    @Test
    void modelCollectionUsesRealSchemaAndExplicitSecretActions() throws Exception {
        var fixture = new Fixture(root);
        var view = result(fixture.service.read("agent.models", () -> {}));
        assertFalse(mapper.writeValueAsString(view).contains("first-key"));
        // 2026/11/04：新增模型条目同时提供必需的输出额度及真实容量声明。
        var inserted = mapper.readTree("{\"id\":\"second\",\"provider\":\"deepseek\",\"model\":\"other-model\",\"max-tokens\":2048,\"context-window-tokens\":131072,\"api-key\":\"second-key\"}");
        var change = new FileSettings.Change(UUID.randomUUID(), view.revision(), List.of(
                new FileSettings.Edit("/models", "APPEND", inserted)));
        var receipt = result(fixture.service.save("agent.models", change, () -> {}));
        var after = result(fixture.service.read("agent.models", () -> {}));
        assertEquals(2, after.collectionSizes().get("/models"));
        assertFalse(mapper.writeValueAsString(after).contains("second-key"));
        var invalid = new FileSettings.Change(UUID.randomUUID(), receipt.diskRevision(), List.of(
                new FileSettings.Edit("/models/0/api-key", "SET", mapper.valueToTree("覆盖秘密"))));
        assertThrows(RuntimeException.class, () -> result(fixture.service.save("agent.models", invalid, () -> {})));
        var deletion = new FileSettings.Change(UUID.randomUUID(), receipt.diskRevision(), List.of(
                new FileSettings.Edit("/models/1", "REMOVE", null)));
        result(fixture.service.save("agent.models", deletion, () -> {}));
        assertEquals(1, result(fixture.service.read("agent.models", () -> {})).collectionSizes().get("/models"));
    }

    /**
     * @param stage 实际阶段
     * @param <T> 结果类型
     * @return 原结果，失败保留完成异常
     */
    private static <T> T result(CompletionStage<T> stage) {
        return stage.toCompletableFuture().join();
    }

    /**
     * 所有写入均限制到 JUnit 临时目录，使用原扫描契约和真实配置服务。
     *
     * 修改记录：<br>
     * <br>2026/11/04：校正 @since 为首次引入版本。
     * <br>2026/11/04：共用实际文件解析器，支持自动目录与专用热应用适配器。
     * <br>2026/11/04：测试模型文件显式声明上下文容量和输出额度。
     * <br>2026/11/04：本次夹具调整归入 v4.7.2-l。
     * <br>2026/11/05：独立维护模拟环境属性，避免开发机密钥影响变量缺失与就绪分支。
     * <br>2026/11/05：类型目录与配置服务共享同一发现缓存。
     *
     * @author zExNocs
     * @date 2026/11/03
     * @since 4.7.0-l
     * @version 4.8.2-l
     */
    private final class Fixture {
        // 2026/11/05：测试变量不继承开发机环境，避免本机密钥影响缺失与成功分支。
        final org.springframework.mock.env.MockEnvironment environment =
                new org.springframework.mock.env.MockEnvironment().withProperty("TEST_SECRET", "测试环境秘密");
        // 2026/11/04：自动元数据与文件服务共用扫描器，避免测试另一套命名策略。
        final FileTypeScanner parsers;
        final IClassScanner classes;
        // 2026/11/05：管理目录和配置服务共享一份可显式重扫的类型缓存。
        final FileConfigScanner types;
        final Path path;
        final FileConfigService files;
        final FileConfigOperations journal;
        // 2026/11/04：专用与自动投影使用同一实际解析器目录。
        final FileSettingsDirectory directory;
        final Adapter adapter = new Adapter();
        final IBeanScanner scanner = mock(IBeanScanner.class);
        final FileSettingsService service;

        /**
         * @param directory 测试拥有的根目录
         * @throws Exception 当临时文件创建失败时
         */
        Fixture(Path directory) throws Exception {
            // 2026/11/05：使用夹具拥有的属性来源，可显式模拟后端进程未继承变量。
            var parser = new YAMLFileTypeParser(environment);
            parsers = mock(FileTypeScanner.class);
            when(parsers.get(FileConfigType.YAML)).thenReturn(parser);
            classes = mock(IClassScanner.class);
            when(classes.getClassesWithAnnotationAndInterface(FileConfig.class, IFileConfigData.class)).thenReturn(Map.of(
                    Value.class, Value.class.getAnnotation(FileConfig.class), WebSecurityFileConfig.class, WebSecurityFileConfig.class.getAnnotation(FileConfig.class),
                    LLMModelFileConfig.class, LLMModelFileConfig.class.getAnnotation(FileConfig.class),
                    StickerModelFileConfig.class, StickerModelFileConfig.class.getAnnotation(FileConfig.class),
                    AgentObservationFileConfig.class, AgentObservationFileConfig.class.getAnnotation(FileConfig.class),
                    org.zexnocs.teanekocore.actuator.runtime.RuntimeSettings.class,
                    org.zexnocs.teanekocore.actuator.runtime.RuntimeSettings.class.getAnnotation(FileConfig.class)));
            var config = directory.resolve("config");
            Files.createDirectories(config.resolve("agent"));
            path = config.resolve("value.yml");
            Files.writeString(path, "name: 原名称\nsecret: '${TEST_SECRET}'\nunknown: {保留: 未知字段}\nmetadata: 不应回显的值\n");
            // 2026/11/04：文件换代夹具声明容量，继续验证旧参数不可获取新凭据。
            Files.writeString(config.resolve("agent/model.yml"), "default-model-id: deepseek\nmodels:\n  - id: deepseek\n    model: test-model\n    max-tokens: 2048\n    context-window-tokens: 131072\n    api-key: first-key\n");
            types = new FileConfigScanner(classes);
            files = new FileConfigService(parsers, types, mock(ILogger.class), config);
            files.reload();
            // 2026/11/07：既有精确授权用例显式选择限制模式，默认开放在模型回归单独验证。
            files.get(WebSecurityFileConfig.class).setLocalAllowlistEnabled(true);
            files.get(WebSecurityFileConfig.class).setFileSections(List.of("test.value", "agent.models"));
            IFileSettingsAdapter modelAdapter = new LLMFileSettings(files, new LLMFileConfigService(files));
            when(scanner.getBeansWithAnnotationAndInterface(TeaNekoFileSettings.class, IFileSettingsAdapter.class))
                    .thenReturn(Map.of("test", new IndependentPair<>(Adapter.class.getAnnotation(TeaNekoFileSettings.class), adapter),
                            "models", new IndependentPair<>(LLMFileSettings.class.getAnnotation(TeaNekoFileSettings.class), modelAdapter)));
            doReturn(Adapter.class).when(scanner).getBeanClass(adapter);
            doReturn(LLMFileSettings.class).when(scanner).getBeanClass(modelAdapter);
            journal = new FileConfigOperations(mapper, directory.resolve("journal"));
            this.directory = new FileSettingsDirectory(scanner, types, parsers);
            // 2026/11/05：显式模拟生产重载服务的目录初始化阶段。
            this.directory.init();
            service = service(journal);
        }

        /**
         * @param operations 真实私有账本
         * @return 使用同步执行域的真实管理服务
         */
        FileSettingsService service(FileConfigOperations operations) {
            var plugins = mock(PluginRegistry.class);
            when(plugins.isEnabled("teaneko.agent")).thenReturn(true);
            return new FileSettingsService(directory, files, plugins, operations, Runnable::run);
        }
    }

    /**
     * 仅开放名称和一个秘密，消费端确认可以模拟实际故障。
     * <br>2026/11/04：校正 @since 为首次引入版本。
     *
     * @author zExNocs
     * @date 2026/11/03
     * @since 4.7.0-l
     * @version 4.7.0-l
     */
    @TeaNekoFileSettings("test.value")
    private static final class Adapter implements IFileSettingsAdapter {
        final AtomicBoolean confirm = new AtomicBoolean(true);
        final AtomicBoolean restart = new AtomicBoolean();
        /** @return 测试中文区名 */
        @Override
        public String name() {
            return "测试配置";
        }
        /** @return 已注册配置类型 */
        @Override
        public Class<? extends IFileConfigData> type() {
            return Value.class;
        }
        /** @return 测试字段白名单 */
        @Override
        public List<FileSettings.Rule> fields() {
            return List.of(new FileSettings.Rule("/name", "名称", "测试名称", "TEXT", false), new FileSettings.Rule("/secret", "秘密", "测试秘密", "TEXT", true));
        }
        /** @return 默认按需应用 */
        @Override
        public String application() {
            return "NEXT_USE";
        }
        /**
         * @param candidate 原候选
         * @return 本用例指定的应用方式
         */
        @Override
        public String applicationFor(IFileConfigData candidate) {
            return restart.get() ? "RESTART" : "NEXT_USE";
        }
        /** @param candidate 原候选 */
        @Override
        public void validate(IFileConfigData candidate) {
            if (Value.class.cast(candidate).name.isBlank()) {
                throw new IllegalArgumentException("名称不能为空。");
            }
        }
        /**
         * @param published 已发布候选
         * @return 模块真实确认
         */
        @Override
        public String verifyApplied(IFileConfigData published) {
            if (!confirm.get()) {
                throw new IllegalStateException("测试模块确认失败。");
            }
            return "模块已确认";
        }
    }

/**
     * 简单文件类型，未知字段由原解析器保留在原树而不绑定。
     * <br>2026/11/04：校正 @since 为首次引入版本。
     *
     * 修改记录：<br>
     * 2026/11/04：提供文件及字段说明用于真实投影验证。
     *
     * @author zExNocs
     * @date 2026/11/03
     * @since 4.7.0-l
     * @version 4.7.6-l
     */
    @FileConfig(value = "value", type = FileConfigType.YAML, sensitive = true)
    // 2026/11/04：通过实际文件类型读取公开说明。
    @org.zexnocs.teanekocore.framework.description.Description("测试文件用途说明")
    public static class Value implements IFileConfigData {
        @org.zexnocs.teanekocore.framework.description.Description("测试名称的填写解释")
        public String name = "默认";
        public String secret = "";
        /** 创建文件默认值。 */
        public Value() {}
    }

    /**
     * 未登记类型不得获得文档能力。
     * <br>2026/11/04：校正 @since 为首次引入版本。
     *
     * @author zExNocs
     * @date 2026/11/03
     * @since 4.7.0-l
     * @version 4.7.0-l
     */
    private static class Unregistered implements IFileConfigData {}
}
