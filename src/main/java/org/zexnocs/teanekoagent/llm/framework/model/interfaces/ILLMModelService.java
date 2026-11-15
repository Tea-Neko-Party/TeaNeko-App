package org.zexnocs.teanekoagent.llm.framework.model.interfaces;

// 2026/11/07：模型能力迁入独立 LLM 子模块，保留业务协议和配置标识。

// 2026/11/04：按依赖方向整理类型引用，业务标识和序列化数据不变。

import org.zexnocs.teanekoagent.llm.framework.input.LLMPrompt;
import org.zexnocs.teanekoagent.llm.framework.input.interfaces.ILLMPrompt;
import org.zexnocs.teanekoagent.llm.framework.message.interfaces.ILLMMessage;
import org.zexnocs.teanekoagent.llm.framework.model.LLMModelId;
import org.zexnocs.teanekoagent.llm.framework.model.LLMModelOptions;
import org.zexnocs.teanekoagent.llm.framework.response.interfaces.ILLMResult;
import org.zexnocs.teanekocore.actuator.execution.ExecutionPolicy;
import org.zexnocs.teanekocore.actuator.task.TaskFuture;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 大语言模型服务接口。
 * <br>用于查询已注册模型适配器，并统一发起模型调用。
 *
 * <br>2026/11/04：按依赖方向与组件职责迁移包位置，保留原协议、持久标识和业务行为。
 *
 * <br>2026/11/06：显式模型身份覆盖不清除 JSON 选项。
 * <br>2026/11/06：按原生能力去除重复结构提示，保持输入预检、观察与实际发送一致。
 * <br>2026/11/07：迁入独立 LLM 子模块，保留公开协议与原配置语义。
 * <br>2026/11/10：允许阶段创建前读取所选路由的本地请求时限。
 *
 * @author zExNocs
 * @date 2026/10/28
 * @since 4.4.0
 * @version 4.9.1-l
 */
public interface ILLMModelService {
    /**
     * 解析本次路由的请求时限，不请求模型，不扩展宿主整体截止时间。
     * @param prompt 本次固定路由及代次
     * @return 显式路由时限，未配置时由调用方沿用自己的默认值
     */
    default Optional<Duration> requestTimeout(ILLMPrompt prompt) {
        return Optional.empty();
    }

    /**
     * 获取所有已注册的大语言模型适配器实例。
     *
     * @return 模型适配器 ID 到模型实例的映射
     */
    Map<LLMModelId, ILLMModel> getModels();

    /**
     * 获取文件配置中声明的默认模型适配器 ID。
     *
     * @return 默认模型适配器 ID
     * @throws IllegalStateException 当文件配置未声明默认模型适配器 ID 时抛出
     */
    LLMModelId getDefaultModelId();

    /**
     * 获取指定模型适配器的默认 options。
     * <br>返回值由模型 base options 与文件配置 default options 合并得到。
     *
     * @param modelId 模型适配器 ID
     * @return 合并后的默认 options
     */
    LLMModelOptions getDefaultOptions(LLMModelId modelId);

    /**
     * 解析并校验本次有效模型参数，不发起模型请求、不消耗调用次数。
     * token 预算通过此入口取得真实本地输出上限，不能猜测模型默认值。
     * 已解析策略只校验并复制，不重新读取文件默认值。
     *
     * @param prompt 本次固定消息及参数覆盖
     * @return 按输入解析策略得到的有效参数副本
     * @throws UnsupportedOperationException 当实现尚未提供预算预检能力时
     */
    default LLMModelOptions resolveOptions(ILLMPrompt prompt) {
        throw new UnsupportedOperationException("模型服务尚未提供有效参数预检能力。");
    }

    /**
     * 2026/11/06：在预算、观察和调用前统一准备协议输入；简单端口保持原输入。
     * @param prompt 宿主输入
     * @return 协议适配后的完整输入
     */
    default ILLMPrompt prepareRequest(ILLMPrompt prompt) {
        return prompt;
    }

    /**
     * 根据模型适配器 ID 获取已注册的大语言模型实例。
     *
     * @param modelId 模型适配器 ID
     * @return 对应的大语言模型实例
     * @throws IllegalArgumentException 当模型未注册时抛出
     */
    ILLMModel getModel(LLMModelId modelId);

    /**
     * 根据模型适配器 ID 获取已注册的大语言模型实例。
     *
     * @param modelId 模型类 {@link LLMModel#id()} 声明的注册 ID
     * @return 对应的大语言模型实例
     * @throws IllegalArgumentException 当模型未注册时抛出
     */
    default ILLMModel getModel(String modelId) {
        return getModel(LLMModelId.of(modelId));
    }

    /**
     * 根据注册 ID 和模型名称获取已注册的大语言模型适配器实例。
     * <br>该重载保留给旧调用代码迁移使用；{@code model} 不参与适配器路由。
     *
     * @param modelId 模型适配器注册 ID
     * @param model 模型名称
     * @return 对应的大语言模型适配器实例
     * @throws IllegalArgumentException 当模型适配器未注册时抛出
     * @deprecated 模型名称不再属于 {@link LLMModelId}，请使用 {@link #getModel(String)}。
     */
    @Deprecated
    default ILLMModel getModel(String modelId, String model) {
        return getModel(modelId);
    }

    /**
     * 使用指定模型适配器执行一次大语言模型调用。
     *
     * @param modelId 模型适配器 ID
     * @param prompt 本次调用的提示词、消息与调用选项
     * @return 模型调用结果 Future
     * @throws IllegalArgumentException 当模型未注册或调用选项不受支持时抛出
     */
    TaskFuture<ILLMResult> call(LLMModelId modelId, ILLMPrompt prompt);

    /**
     * 校验有效输入并提交一次模型请求，显式策略向实际 HTTP 资源传递；不在此入口执行工具循环或自动重试。
     *
     * @param modelId 模型适配器注册标识
     * @param prompt 经过宿主装配的消息与本次模型选项
     * @param execution 显式阶段策略，包含可选时限和借用执行控制
     * @return 承载实际任务完成信号及结果的 TaskFuture；本入口不阻塞等待
     * @throws UnsupportedOperationException 当该入口或适配器尚不支持请求的执行方式时
     */
    default TaskFuture<ILLMResult> call(LLMModelId modelId, ILLMPrompt prompt, ExecutionPolicy execution) {
        throw new UnsupportedOperationException("LLM model service does not support execution policies.");
    }

    /**
     * 校验有效输入并提交一次模型请求，显式策略向实际 HTTP 资源传递；不在此入口执行工具循环或自动重试。
     *
     * @param prompt 经过宿主装配的消息与本次模型选项
     * @param execution 显式阶段策略，包含可选时限和借用执行控制
     * @return 承载实际任务完成信号及结果的 TaskFuture；本入口不阻塞等待
     * @throws UnsupportedOperationException 当该入口或适配器尚不支持请求的执行方式时
     */
    default TaskFuture<ILLMResult> call(ILLMPrompt prompt, ExecutionPolicy execution) {
        throw new UnsupportedOperationException("LLM model service does not support execution policies.");
    }

    /**
     * 使用默认模型适配器执行一次大语言模型调用。
     * <br>如果 prompt options 中提供 provider，则将其作为模型注册 ID；model 只覆盖本次调用的模型名称。
     *
     * @param prompt 本次调用的提示词、消息与调用选项
     * @return 模型调用结果 Future
     * @throws IllegalStateException 当未配置默认模型适配器且 prompt 未提供 provider 时抛出
     */
    TaskFuture<ILLMResult> call(ILLMPrompt prompt);

    /**
     * 使用默认模型和消息列表执行一次大语言模型调用。
     *
     * @param messages 消息列表
     * @return 模型调用结果 Future
     */
    default TaskFuture<ILLMResult> call(List<ILLMMessage> messages) {
        return call(new LLMPrompt(messages));
    }

    /**
     * 使用指定模型适配器 ID 执行一次大语言模型调用。
     *
     * @param modelId 模型类 {@link LLMModel#id()} 声明的注册 ID
     * @param prompt 本次调用的提示词、消息与调用选项
     * @return 模型调用结果 Future
     * @throws IllegalArgumentException 当模型适配器未注册或调用选项不受支持时抛出
     */
    default TaskFuture<ILLMResult> call(String modelId, ILLMPrompt prompt) {
        return call(LLMModelId.of(modelId), prompt);
    }

    /**
     * 使用指定模型适配器 ID 和模型名称执行一次大语言模型调用。
     * <br>{@code modelId} 用于选择适配器并写入本次调用的 provider option，{@code model} 只覆盖模型名称。
     *
     * @param modelId 模型适配器注册 ID
     * @param model 模型名称
     * @param prompt 本次调用的提示词、消息与调用选项
     * @return 模型调用结果 Future
     * @throws IllegalArgumentException 当模型未注册或调用选项不受支持时抛出
     */
    default TaskFuture<ILLMResult> call(String modelId, String model, ILLMPrompt prompt) {
        // 2026/11/06：身份覆盖不能以 builder 默认 TEXT 覆盖调用方的 JSON 格式。
        var options = LLMModelOptions.copyOf(prompt.getOptions());
        options.setProvider(modelId);
        options.setModel(model);
        return call(LLMModelId.of(modelId), new LLMPrompt(prompt.getMessages(), options, prompt.getOptionsPolicy()));
    }
}
