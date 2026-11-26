package org.zexnocs.teanekoclient.agent.sender;

// 2026/11/04：按依赖方向整理类型引用，业务标识和序列化数据不变。

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Getter;
import lombok.NonNull;
import org.jspecify.annotations.Nullable;
import org.zexnocs.teanekoapp.message.api.ITeaNekoMessageData;
import org.zexnocs.teanekoapp.sender.AbstractJsonSendData;
import org.zexnocs.teanekoclient.agent.TeaNekoAgentInternalClient;
import org.zexnocs.teanekoclient.agent.response.AgentConversationResponse;
import org.zexnocs.teanekoclient.agent.response.AgentMemoryWriteResponse;
import org.zexnocs.teanekoclient.agent.response.AgentPersonalityCorrectionResponse;
import org.zexnocs.teanekoclient.agent.service.AgentOperationProtocol;
import org.zexnocs.teanekocore.actuator.execution.ExecutionControl;
import tools.jackson.databind.ObjectMapper;

import java.util.Objects;

/**
 * 类型化内部操作的进程内结构化数据；原生来源与父控制不进入 JSON 或任务名称。
 * <br>2026/11/04：校正 @since 为首次引入版本。
 *
 * <br>2026/11/04：按依赖方向与组件职责迁移包位置，保留原协议、持久标识和业务行为。
 * <br>2026/11/21：按操作协议确定发送数据与响应语义。
 *
 * @param <R> 明确响应类型
 * @author zExNocs
 * @date 2026/11/02
 * @since 4.5.0-l
 * @version 4.9.1-l
 */
@Getter
public final class AgentSendData<R> extends AbstractJsonSendData<R> {
    @JsonIgnore private final AgentOperationProtocol<?> protocol;
    @JsonIgnore private final ITeaNekoMessageData source;
    @JsonIgnore private final String field;
    @JsonIgnore private final @Nullable ExecutionControl parent;
    /**
     * 保存宿主原生来源；不接受模型提供的用户、scope 或人格身份。
     * @param client 内部客户端
     * @param mapper 响应映射器
     * @param protocol 注册处理器声明的响应协议
     * @param source 真实原生消息
     * @param field 表达字段，其他操作为空
     * @param parent 可选借用父控制
     */
    public AgentSendData(TeaNekoAgentInternalClient client, ObjectMapper mapper, AgentOperationProtocol<R> protocol,
            ITeaNekoMessageData source, String field, @Nullable ExecutionControl parent) {
        this(client, mapper, protocol.responseType(), protocol, source, field, parent);
    }

    /**
     * 旧宿主构造固定三类操作时保留原来的响应类型和构造签名。
     * @deprecated 使用处理器声明的类型化协议构造操作。
     */
    @Deprecated(since = "4.9.1-l")
    public AgentSendData(TeaNekoAgentInternalClient client, ObjectMapper mapper, Class<R> responseType, Kind kind,
            ITeaNekoMessageData source, String field, @Nullable ExecutionControl parent) {
        this(client, mapper, responseType, kind.protocol, source, field, parent);
    }

    private AgentSendData(TeaNekoAgentInternalClient client, ObjectMapper mapper, Class<R> responseType,
            AgentOperationProtocol<?> protocol, ITeaNekoMessageData source, String field, @Nullable ExecutionControl parent) {
        super(client, mapper, responseType);
        if (!responseType.equals(protocol.responseType())) {
            throw new IllegalArgumentException("内部操作的响应类型与所选协议不符。");
        }
        this.protocol = protocol;
        this.source = Objects.requireNonNull(source);
        this.field = Objects.requireNonNull(field);
        this.parent = parent;
    }
    /**
     * 仅输出可关联元数据；禁止默认序列化把原生消息、正文或资源写入任务日志。
     * @return 脱敏发送说明
     */
    @Override @NonNull
    public String toSendString() {
        return "{\"operation\":\"" + protocol.wireName() + "\",\"echo\":\"" + getEcho() + "\"}";
    }

    /**
     * @return 旧宿主识别的内置操作，扩展协议没有旧枚举值
     * @deprecated 使用操作协议的稳定标识。
     */
    @Deprecated(since = "4.9.1-l")
    public @Nullable Kind getKind() {
        for (var kind : Kind.values()) {
            if (kind.protocol.equals(protocol)) {
                return kind;
            }
        }
        return null;
    }

    /**
     * 旧宿主构造器可识别的内置类型。
     * <br>2026/11/04：校正 @since 为首次引入版本。
     * <br>2026/11/04：按依赖方向与组件职责迁移包位置，保留原协议、持久标识和业务行为。
     * <br>2026/11/21：原枚举值关联现有传输协议。
     *
     * @author zExNocs
     * @date 2026/11/02
     * @since 4.5.0-l
     * @version 4.9.1-l
     * @deprecated 新增操作直接提供协议。
     */
    @Deprecated(since = "4.9.1-l")
    public enum Kind {
        CONVERSATION(AgentConversationResponse.PROTOCOL),
        MEMORY_WRITE(AgentMemoryWriteResponse.PROTOCOL),
        PERSONALITY_CORRECTION(AgentPersonalityCorrectionResponse.PROTOCOL);

        private final AgentOperationProtocol<?> protocol;

        Kind(AgentOperationProtocol<?> protocol) {
            this.protocol = protocol;
        }
    }
}
