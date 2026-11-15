package org.zexnocs.teanekoagent.llm.integration.web;

import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.zexnocs.teanekoagent.llm.file_config.LLMModelFileConfig;
import org.zexnocs.teanekoagent.llm.file_config.LLMModelFileConfigParameter;
import org.zexnocs.teanekoagent.llm.file_config.form.LLMConfigurationDirectory;
import org.zexnocs.teanekoagent.llm.framework.model.LLMConfigurationException;
import org.zexnocs.teanekoagent.llm.framework.model.LLMModelId;
import org.zexnocs.teanekoapp.web.files.FileSettingsService;
import org.zexnocs.teanekocore.actuator.execution.ExecutionPolicy;
import org.zexnocs.teanekocore.api_response.interfaces.IAPIResponseService;
import org.zexnocs.teanekocore.logger.FailureDiagnostic;

import java.net.URI;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.Semaphore;

/**
 * 对已保存模型的服务地址执行无生成的 HTTP 连通性检测。
 * <br>2026/11/10：复用文件授权、版本和 HTTP 生命周期，不读取或发送模型密钥。
 *
 * @author zExNocs
 * @date 2026/11/10
 * @since 4.9.1-l
 * @version 4.9.1-l
 */
@Service
public final class ModelPingService {
    private final FileSettingsService files;
    private final LLMConfigurationDirectory directory;
    private final IAPIResponseService api;
    private final Semaphore slots = new Semaphore(4);

    /**
     * @param files 文件授权与磁盘版本边界
     * @param directory 实际可用模型样板及默认地址
     * @param api 原有 HTTP 传输与资源生命周期
     */
    public ModelPingService(FileSettingsService files, LLMConfigurationDirectory directory, IAPIResponseService api) {
        this.files = files;
        this.directory = directory;
        this.api = api;
    }

    /**
     * 只向已保存配置发起一次十秒以内的 HEAD；接收任何 HTTP 状态都不等于模型可用。
     * @param id 模型配置路由
     * @param revision 固定磁盘版本
     * @param guard 当前管理员会话复核
     * @return 无秘密的连通性摘要；权限或版本变化仍拒绝发布结果
     */
    public CompletionStage<Result> ping(String id, String revision, Runnable guard) {
        guard.run();
        if (!slots.tryAcquire()) {
            return CompletableFuture.failedStage(new IllegalStateException("网关连通性检测正在进行，请稍后重试。"));
        }
        CompletionStage<Result> work;
        try {
            work = files.inspect("agent.models", revision, guard, (document, snapshot) -> {
                var config = (LLMModelFileConfig) document.parse(snapshot.content());
                return config.findModelConfig(LLMModelId.of(id)).orElseThrow(
                        () -> new LLMConfigurationException("所选模型配置不存在。"));
            }).thenCompose(configuration -> {
                guard.run();
                var uri = endpoint(configuration);
                return api.probeHead(uri, ExecutionPolicy.withTimeout(Duration.ofSeconds(10))).asStage()
                        .handle((head, failure) -> failure == null
                                ? new Result(revision, "REACHABLE", head.elapsedMillis(), head.statusCode(),
                                        "网关已响应；未携带密钥，HTTP 状态不代表模型鉴权或生成结果。")
                                : new Result(revision, "FAILED", null, null,
                                        FailureDiagnostic.from(failure).description()));
            }).thenCompose(result -> files.inspect("agent.models", revision, guard, (document, snapshot) -> result));
        } catch (RuntimeException failure) {
            slots.release();
            throw failure;
        }
        return work.whenComplete((result, failure) -> slots.release());
    }

    /**
     * 使用配置中的完整服务地址；省略时采用适配器公开样板，禁止按供应商名称硬编码分支。
     * @param configuration 已授权的保存快照
     * @return 不包含密钥的 HTTP 检测地址
     * @throws LLMConfigurationException 当适配器不可用或地址缺失、格式非法时
     */
    private URI endpoint(LLMModelFileConfigParameter configuration) {
        var template = directory.describe().routes().stream()
                .filter(route -> route.id().equals(configuration.adapterId().id())).findFirst()
                .orElseThrow(() -> new LLMConfigurationException("所选模型适配器尚未就绪或已经停用。"));
        var value = configuration.getBaseUrl();
        if (value == null || value.isBlank()) {
            if (!(template.defaults().get("base-url") instanceof String address) || address.isBlank()) {
                throw new LLMConfigurationException("模型未配置服务地址，适配器也未声明默认地址。");
            }
            value = address;
        }
        try {
            return URI.create(value);
        } catch (IllegalArgumentException invalid) {
            throw new LLMConfigurationException("模型服务地址格式无效，请检查 base-url。");
        }
    }

    /**
     * 无密钥、地址与响应正文的公开 Ping 结果。
     * <br>2026/11/10：只有收到实际 HTTP 响应才填写延迟与状态。
     *
     * @param revision 检测的磁盘版本
     * @param status REACHABLE 或 FAILED
     * @param elapsedMillis 收到响应头的耗时，失败时为空
     * @param httpStatus 实际 HTTP 状态，未收到响应时为空
     * @param reason 可公开的检测范围或失败原因
     * @author zExNocs
     * @date 2026/11/10
     * @since 4.9.1-l
     * @version 4.9.1-l
     */
    public record Result(String revision, String status, @Nullable Long elapsedMillis,
                         @Nullable Integer httpStatus, String reason) {}
}
