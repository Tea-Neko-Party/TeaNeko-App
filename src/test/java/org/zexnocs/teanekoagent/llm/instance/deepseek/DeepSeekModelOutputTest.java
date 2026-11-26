package org.zexnocs.teanekoagent.llm.instance.deepseek;

// 2026/11/07：模型能力迁入独立 LLM 子模块，保留业务协议和配置标识。

// 2026/11/04：按依赖方向整理类型引用，业务标识和序列化数据不变。

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.AutoConfigurationPackage;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import org.zexnocs.teanekoagent.llm.configuration.FileDefaultModelResolver;
import org.zexnocs.teanekoagent.llm.configuration.FileLLMCredentialResolver;
import org.zexnocs.teanekoagent.llm.file_config.FileLLMRouteSource;
import org.zexnocs.teanekoagent.llm.file_config.LLMFileConfigService;
import org.zexnocs.teanekoagent.llm.file_config.LLMFileConfigurationEpoch;
import org.zexnocs.teanekoagent.llm.file_config.LLMModelFileConfig;
import org.zexnocs.teanekoagent.llm.framework.input.LLMPrompt;
import org.zexnocs.teanekoagent.llm.framework.message.LLMSystemMessage;
import org.zexnocs.teanekoagent.llm.framework.message.LLMUserMessage;
import org.zexnocs.teanekoagent.llm.framework.message.content.LLMContentListBuilder;
import org.zexnocs.teanekoagent.llm.framework.message.content.TextLLMContentPart;
import org.zexnocs.teanekoagent.llm.framework.message.interfaces.ILLMMessage;
import org.zexnocs.teanekoagent.llm.framework.model.LLMModelId;
import org.zexnocs.teanekoagent.llm.framework.model.LLMModelService;
import org.zexnocs.teanekoagent.llm.framework.model.interfaces.ICredentialResolver;
import org.zexnocs.teanekoagent.llm.framework.route.LLMRouteDirectory;
import org.zexnocs.teanekocore.api_response.APIResponseService;
import org.zexnocs.teanekocore.cache.interfaces.ICacheService;
import org.zexnocs.teanekocore.file_config.FileConfigScanner;
import org.zexnocs.teanekocore.file_config.FileConfigService;
import org.zexnocs.teanekocore.file_config.FileTypeScanner;
import org.zexnocs.teanekocore.file_config.parser.YAMLFileTypeParser;
import org.zexnocs.teanekocore.logger.DefaultLogger;
import org.zexnocs.teanekocore.plugin.PluginAccess;
import org.zexnocs.teanekocore.plugin.PluginDeclarationScanner;
import org.zexnocs.teanekocore.plugin.PluginRegistry;
import org.zexnocs.teanekocore.reload.ReloadService;
import org.zexnocs.teanekocore.utils.scanner.BeanScanner;
import org.zexnocs.teanekocore.utils.scanner.ClassScanner;
import reactor.core.scheduler.Scheduler;
import reactor.core.scheduler.Schedulers;

import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * DeepSeek 模型输出测试。
 * <br>该测试直接使用 file_config 中 {@code deepseek} 的默认 options，并检验助手回复中有文本。
 * <br>只有显式设置 TEANEKO_LIVE_LLM_TESTS=true 才启动 Spring 并调用模型，密钥从 Spring 解析。
 *
 * <br>2026/11/04：按依赖方向与组件职责迁移包位置，保留原协议、持久标识和业务行为。
 * <br>2026/11/07：迁入独立 LLM 子模块，保留公开协议与原配置语义。
 * <br>2026/11/21：只启动本地模型配置和真实 DeepSeek 调用链。
 *
 * @author zExNocs
 * @date 2026/10/28
 * @since 4.4.1
 * @version 4.9.1-l
 */
@Tag("live-model")
@EnabledIfEnvironmentVariable(named = "TEANEKO_LIVE_LLM_TESTS", matches = "true")
@SpringJUnitConfig(classes = DeepSeekModelOutputTest.ModelContext.class,
        initializers = ConfigDataApplicationContextInitializer.class)
@MockitoBean(types = ICacheService.class)
public class DeepSeekModelOutputTest {
    /** 只发现模型文件，保留生产路由、凭据代次、HTTP 传输和回复映射。 */
    @TestConfiguration(proxyBeanMethods = false)
    @AutoConfigurationPackage(basePackageClasses = LLMModelFileConfig.class)
    @Import({LLMModelService.class, DeepSeekChatModel.class, LLMRouteDirectory.class, FileLLMRouteSource.class,
            FileDefaultModelResolver.class, FileLLMCredentialResolver.class, LLMFileConfigService.class,
            LLMFileConfigurationEpoch.class, FileConfigService.class, FileConfigScanner.class, FileTypeScanner.class,
            YAMLFileTypeParser.class, APIResponseService.class, PluginAccess.class, PluginRegistry.class,
            PluginDeclarationScanner.class, ClassScanner.class, BeanScanner.class, DefaultLogger.class, ReloadService.class})
    static class ModelContext {
        @Bean(destroyMethod = "dispose")
        Scheduler apiScheduler() {
            return Schedulers.newSingle("deepseek-live-test");
        }
    }

    /**
     * LLM 模型服务。
     */
    @Autowired
    private LLMModelService llmModelService;

    @Autowired
    private ICredentialResolver credentialResolver;

    /**
     * 使用 DeepSeek file_config 默认 options 调用模型并验证回复。
     */
    @Test
    public void generatesTextWithFileConfigDefaults() throws Exception {
        var modelId = LLMModelId.of(DeepSeekChatModel.PROVIDER);
        var defaultOptions = llmModelService.getDefaultOptions(modelId);
        Assertions.assertTrue(defaultOptions.findModel().isPresent());
        credentialResolver.require(DeepSeekChatModel.PROVIDER);

        var messages = List.<ILLMMessage>of(
                LLMSystemMessage.builder()
                        .contents(LLMContentListBuilder.builder()
                                .addText("你是 TeaNeko Agent 的 DeepSeek 集成测试助手。")
                                .build())
                        .build(),
                LLMUserMessage.builder()
                        .contents(LLMContentListBuilder.builder()
                                .addText("你好，请做一个简短的自我介绍。")
                                .build())
                        .build()
        );
        var result = llmModelService.call(modelId, new LLMPrompt(messages))
                .finish()
                .get(3, TimeUnit.MINUTES);
        var assistant = result.getFirstMessage().orElseThrow();
        Assertions.assertTrue(assistant.getContents().stream().anyMatch(content ->
                content.getContentPart() instanceof TextLLMContentPart text && !text.getText().isBlank()),
                "模型应返回可读文本。");
    }
}
