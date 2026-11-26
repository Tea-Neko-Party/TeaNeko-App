package org.zexnocs.teanekoagent.llm.framework.model;

// 2026/11/07：模型能力迁入独立 LLM 子模块，保留业务协议和配置标识。

// 2026/11/04：按依赖方向整理类型引用，业务标识和序列化数据不变。

import org.zexnocs.teanekoplugin.contract.core.PluginRegistries;
import org.junit.jupiter.api.Test;
import org.zexnocs.teanekoagent.llm.file_config.interfaces.ILLMFileConfigService;
import org.zexnocs.teanekoagent.llm.framework.input.LLMPrompt;
import org.zexnocs.teanekoagent.llm.framework.input.interfaces.ILLMPrompt;
import org.zexnocs.teanekoagent.llm.framework.model.interfaces.IDefaultModelResolver;
import org.zexnocs.teanekoagent.llm.framework.model.interfaces.ILLMModel;
import org.zexnocs.teanekoagent.llm.framework.model.interfaces.LLMModel;
import org.zexnocs.teanekoagent.llm.framework.response.interfaces.ILLMResult;
import org.zexnocs.teanekocore.actuator.task.TaskFuture;
import org.zexnocs.teanekocore.framework.pair.IndependentPair;
import org.zexnocs.teanekocore.logger.ILogger;
import org.zexnocs.teanekocore.plugin.PluginAccess;
import org.zexnocs.teanekocore.utils.scanner.inerfaces.IBeanScanner;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 验证模型服务的路由、选项优先级与单次调用契约，不启动应用容器。
 *
 * <br>2026/11/04：校正 @since 为首次引入版本。
 * <br>2026/11/04：验证直接模型调用的上下文边界与完整输出额度。
 * <br>2026/11/04：校正当前实现的版本归属为 v4.7.2-l。
 * <br>2026/11/04：明确未配置别名，验证原模型调用及未知路由边界。
 * <br>2026/11/04：按依赖方向与组件职责迁移包位置，保留原协议、持久标识和业务行为。
 * <br>2026/11/05：显式确认必需结果的非空契约，避免直接解引用可空值。
 * <br>2026/11/07：根据原提交职责恢复编码损坏的历史注释。
 * <br>2026/11/07：测试替身沿用模型接口的默认 JSON 能力，覆盖真实协议准备入口。
 * <br>2026/11/07：迁入独立 LLM 子模块，保留公开协议与原配置语义。
 * <br>2026/11/10：验证视觉模型选择、配置隔离与资源结束边界。
 * <br>2026/11/10：验证按路由解析时限及直接调用的较短边界。
 * <br>2026/11/14：复现模型目录先初始化、归属守卫后注入时的调用失败。
 *
 * @author zExNocs
 * @date 2026/10/28
 * @since 4.5.0-l
 * @version 4.9.1-l
 */
class LLMModelServiceBoundaryTest {
    /**
     * 晚注入复用已发现模型完成归属登记，后续原生模型调用不再扫描。
     * @throws Exception 当模型结果未在期限内完成时
     */
    @Test
    void latePluginAccessInjectionKeepsDiscoveredModelsCallable() throws Exception {
        clearInvocations(scanner);
        service.installPluginAccess(new PluginAccess(PluginRegistries.enabled()));
        try {
            var result = service.call(route, new LLMPrompt(List.of())).asStage().toCompletableFuture();
            var response = mock(ILLMResult.class);
            pending.complete(response);
            assertSame(response, result.get(5, TimeUnit.SECONDS));
            verify(model).call(any(ILLMPrompt.class));
            verifyNoInteractions(scanner);
        } finally {
            pending.cancel(false);
        }
    }

    /** 2026/11/10：同一协议的不同路由可独立限时，显式较短的调用策略仍优先。 */
    @Test
    void requestTimeoutIsPerRouteAndBoundsDirectCalls() {
        var first = new org.zexnocs.teanekoagent.llm.file_config.LLMModelFileConfigParameter();
        first.setId(route.id());
        first.setTimeoutSeconds(90);
        var second = new org.zexnocs.teanekoagent.llm.file_config.LLMModelFileConfigParameter();
        second.setId("other-route");
        second.setAdapter(route.id());
        second.setTimeoutSeconds(12);
        var config = new org.zexnocs.teanekoagent.llm.file_config.LLMModelFileConfig();
        config.setModels(List.of(first, second));
        when(files.getConfig()).thenReturn(config);
        var prompt = new LLMPrompt(List.of(), LLMModelOptions.builder().provider(route.id()).build());
        assertEquals(java.time.Duration.ofSeconds(90), service.requestTimeout(prompt).orElseThrow());
        assertEquals(java.time.Duration.ofSeconds(12), service.requestTimeout(new LLMPrompt(List.of(),
                LLMModelOptions.builder().provider("other-route").build())).orElseThrow());
        when(model.call(any(ILLMPrompt.class), any(org.zexnocs.teanekocore.actuator.execution.ExecutionPolicy.class)))
                .thenReturn(new TaskFuture<>(mock(ILogger.class), "离线限时模型", pending));
        service.call(prompt);
        service.call(prompt, org.zexnocs.teanekocore.actuator.execution.ExecutionPolicy.withTimeout(java.time.Duration.ofSeconds(7)));
        var policies = org.mockito.ArgumentCaptor.forClass(org.zexnocs.teanekocore.actuator.execution.ExecutionPolicy.class);
        verify(model, org.mockito.Mockito.times(2)).call(any(ILLMPrompt.class), policies.capture());
        assertEquals(List.of(java.time.Duration.ofSeconds(90), java.time.Duration.ofSeconds(7)),
                policies.getAllValues().stream().map(org.zexnocs.teanekocore.actuator.execution.ExecutionPolicy::timeout).toList());
        first.setTimeoutSeconds(null);
        assertTrue(service.requestTimeout(prompt).isEmpty());
        first.setTimeoutSeconds(0);
        assertThrows(LLMConfigurationException.class, () -> service.requestTimeout(prompt));
    }

    /**
     * 2026/11/04：直接调用也按模型上下文拒绝超限输入，且不会修改配置输出上限。
     * 2026/11/05：显式确认必需结果的非空契约，避免直接解引用可空值。
     */
    @Test
    void rejectsContextBeforeDirectProviderCall() {
        var options = LLMModelOptions.builder().provider(route.id()).model("file-model").maxTokens(2000)
                .contextWindow(new LLMContextWindow(10000, 0.8)).build();
        when(files.getDefaultOptions(eq(route), any())).thenReturn(options);
        var estimator = mock(org.zexnocs.teanekoagent.llm.framework.interaction.ILLMTokenEstimator.class);
        when(estimator.estimate(any())).thenReturn(new org.zexnocs.teanekoagent.llm.framework.interaction.LLMTokenEstimate(8001, "fixed-v1"));
        service.installContextEstimator(estimator);
        assertThrows(org.zexnocs.teanekocore.actuator.execution.BudgetExceededException.class,
                () -> service.call(new LLMPrompt(List.of())));
        verify(model, never()).call(any(ILLMPrompt.class));
        assertEquals(2000, options.getMaxTokens());
        when(estimator.estimate(any())).thenReturn(new org.zexnocs.teanekoagent.llm.framework.interaction.LLMTokenEstimate(8000, "fixed-v1"));
        service.call(new LLMPrompt(List.of()));
        var capture = org.mockito.ArgumentCaptor.forClass(ILLMPrompt.class);
        verify(model).call(capture.capture());
        assertEquals(2000, Objects.requireNonNull(capture.getValue().getOptions()).getMaxTokens());
    }

    private final IBeanScanner scanner = mock(IBeanScanner.class);
    private final ILLMFileConfigService files = mock(ILLMFileConfigService.class);
    private final IDefaultModelResolver defaults = mock(IDefaultModelResolver.class);
    private final ILLMModel model = mock(ILLMModel.class);
    private final LLMModelId route = LLMModelId.of("test-provider");
    private final LLMModelService service = new LLMModelService(scanner, files, defaults);
    private final CompletableFuture<ILLMResult> pending = new CompletableFuture<>();

    /**
     * 通过构造参数固定当前实例的依赖与初始状态，避免执行时再从全局环境查找协作者。
     */
    LLMModelServiceBoundaryTest() {
        // 2026/11/04：未知协议仍可按配置别名解析，本夹具不提供额外路由。
        when(files.getConfig()).thenReturn(new org.zexnocs.teanekoagent.llm.file_config.LLMModelFileConfig());
        var annotation = mock(LLMModel.class);
        when(annotation.id()).thenReturn(route.id());
        when(scanner.getBeansWithAnnotationAndInterface(LLMModel.class, ILLMModel.class))
                .thenReturn(Map.of("model", IndependentPair.of(annotation, model)));
        when(defaults.findDefaultModelId()).thenReturn(Optional.of(route));
        var base = LLMModelOptions.builder().provider(route.id()).model("code-model").temperature(0.4).build();
        when(model.getBaseOptions()).thenReturn(base);
        when(files.getDefaultOptions(eq(route), any())).thenAnswer(invocation -> LLMModelOptions.merge(
                invocation.getArgument(1), LLMModelOptions.builder().model("file-model").maxTokens(2048)
                        .metadata(Map.of("vendor.extension", "from-file")).build()));
        when(model.supports(any())).thenReturn(true);
        when(model.inputCapabilities(any())).thenReturn(ModelCapabilities.textOnly());
        // 2026/11/07：默认方法必须执行，不能让 Mockito 的 null 代替合法能力声明。
        when(model.getJsonOutputSupport(anyString())).thenCallRealMethod();
        when(model.call(any(ILLMPrompt.class))).thenReturn(new TaskFuture<>(mock(ILogger.class), "fake-model", pending));
        service.init();
    }

    /**
     * 验证默认路由端口可脱离 Agent 和 Spring 容器注入使用。
     */
    @Test
    void defaultRouteIsInjectedWithoutAgentOrSpringContext() {
        var result = service.call(new LLMPrompt(List.of()));
        assertFalse(result.asStage().toCompletableFuture().isDone());
        verify(defaults).findDefaultModelId();
        var capture = org.mockito.ArgumentCaptor.forClass(ILLMPrompt.class);
        verify(model).call(capture.capture());
        assertEquals("file-model", Objects.requireNonNull(capture.getValue().getOptions()).getModel());
    }

    /**
     * 验证显式路由无需读取默认 Agent 配置。
     */
    @Test
    void explicitRouteDoesNotRequireDefaultConfiguration() {
        when(defaults.findDefaultModelId()).thenThrow(new LLMConfigurationException("Default unavailable."));
        service.call(new LLMPrompt(List.of(), LLMModelOptions.builder().provider(route.id()).build()));
        verifyNoInteractions(defaults);
        verify(model).call(any(ILLMPrompt.class));
    }

    /**
     * 验证文件与请求覆盖保持注册路由和基础参数约定。
     */
    @Test
    void fileAndRequestOverridesPreserveRouteAndBaseOptions() {
        var promptOptions = LLMModelOptions.builder().provider("different-route").model("request-model")
                .maxTokens(512).metadata(Map.of("vendor.request", true)).build();
        service.call(route, new LLMPrompt(List.of(), promptOptions));
        var capture = org.mockito.ArgumentCaptor.forClass(ILLMPrompt.class);
        verify(model).call(capture.capture());
        var effective = capture.getValue().getOptions();
        assertEquals(route.id(), Objects.requireNonNull(effective).getProvider());
        assertEquals("request-model", effective.getModel());
        assertEquals(512, effective.getMaxTokens());
        assertEquals(0.4, effective.getTemperature());
        assertEquals("from-file", effective.getMetadata().get("vendor.extension"));
        assertEquals(true, effective.getMetadata().get("vendor.request"));
        assertEquals("different-route", promptOptions.getProvider());
        assertEquals("code-model", model.getBaseOptions().getModel());
    }

    /**
     * 验证默认路由缺失或未知时不会调用底层模型。
     */
    @Test
    void missingOrUnknownDefaultNeverCallsModel() {
        when(defaults.findDefaultModelId()).thenReturn(Optional.empty());
        assertThrows(LLMConfigurationException.class, () -> service.call(new LLMPrompt(List.of())));
        when(defaults.findDefaultModelId()).thenReturn(Optional.of(LLMModelId.of("unregistered")));
        assertThrows(IllegalArgumentException.class, () -> service.call(new LLMPrompt(List.of())));
        verify(model, never()).call(any(ILLMPrompt.class));
    }

    /**
     * 验证敏感字段或不支持的选项在模型执行前被拒绝。
     */
    @Test
    void secretAndUnsupportedOptionsNeverCallModel() {
        assertThrows(LLMConfigurationException.class, () -> service.call(route,
                new LLMPrompt(List.of(), LLMModelOptions.builder().metadata(Map.of("apiKey", "test-secret")).build())));
        verifyNoInteractions(files);
        when(model.supports(any())).thenReturn(false);
        assertThrows(IllegalArgumentException.class, () -> service.call(route, new LLMPrompt(List.of())));
        verify(model, never()).call(any(ILLMPrompt.class));
    }

    /**
     * 验证单次调用只有一次尝试，异步失败直接传播且不重试。
     */
    @Test
    void callMakesOneAttemptAndPropagatesAsynchronousFailureWithoutRetry() {
        var result = service.call(route, new LLMPrompt(List.of())).asStage().toCompletableFuture();
        assertFalse(result.isDone());
        var failure = new IllegalStateException("fake-provider-failure");
        pending.completeExceptionally(failure);
        assertSame(failure, assertThrows(CompletionException.class, result::join).getCause());
        verify(model).call(any(ILLMPrompt.class));
    }

    /** 验证预算预检取得真实合并参数且不调用模型，进一步收紧的输出上限能传到实际调用。 */
    @Test void optionPreflightDoesNotCallModelAndPreservesClampedOutput() {
        var prompt = new LLMPrompt(List.of(), LLMModelOptions.builder().maxTokens(512).build());
        var resolved = service.resolveOptions(prompt);
        assertEquals("file-model", resolved.getModel());
        assertEquals(route.id(), resolved.getProvider());
        assertEquals(512, resolved.getMaxTokens());
        verify(model, never()).call(any(ILLMPrompt.class));
        resolved.setMaxTokens(17);
        service.call(new LLMPrompt(List.of(), resolved));
        var capture = org.mockito.ArgumentCaptor.forClass(ILLMPrompt.class);
        verify(model).call(capture.capture());
        assertEquals(17, Objects.requireNonNull(capture.getValue().getOptions()).getMaxTokens());
        assertEquals(512, Objects.requireNonNull(prompt.getOptions()).getMaxTokens());
    }
}
