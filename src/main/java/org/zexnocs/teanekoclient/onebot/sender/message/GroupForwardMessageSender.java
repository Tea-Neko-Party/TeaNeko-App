package org.zexnocs.teanekoclient.onebot.sender.message;

import lombok.Setter;
import lombok.experimental.Accessors;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.zexnocs.teanekoapp.message.api.ITeaNekoMessageData;
import org.zexnocs.teanekoapp.sender.interfaces.ISenderService;
import org.zexnocs.teanekoclient.onebot.core.OnebotClient;
import org.zexnocs.teanekoclient.onebot.core.OnebotIdService;
import org.zexnocs.teanekoclient.onebot.data.receive.message.OnebotContent;
import org.zexnocs.teanekoclient.onebot.data.response.params.OnebotMessageSendResponseData;
import org.zexnocs.teanekoclient.onebot.data.send.params.message.GroupForwardMessageSendParamsData;
import org.zexnocs.teanekoclient.onebot.event.sent.OnebotMessageSentEvent;
import org.zexnocs.teanekoclient.onebot.sender.AbstractOnebotSender;
import org.zexnocs.teanekoclient.onebot.utils.OnebotMessageFailSendHandler;
import org.zexnocs.teanekocore.actuator.task.TaskFuture;
import org.zexnocs.teanekocore.actuator.task.interfaces.ITaskResult;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.List;
import java.util.Objects;

/**
 * 群转发消息发送器
 *
 * <br>2026/11/21：转发节点和分段完成由群聊与私聊共用。
 *
 * @author zExNocs
 * @date 2026/10/28
 * @since 4.0.0
 * @version 4.9.1-l
 */
@Component("Onebot-GroupForwardMessageSender")
public class GroupForwardMessageSender extends AbstractOnebotSender<GroupForwardMessageSendParamsData, OnebotMessageSendResponseData> {
    /// bot name
    private final String BOT_NAME;

    /// onebot 消息发送失败处理器，用于处理发送失败的情况，例如记录日志、重试等
    private final OnebotMessageFailSendHandler onebotMessageFailSendHandler;

    /// onebot ID 服务，用于获取 bot ID 等相关信息
    private final OnebotIdService onebotIdService;

    /**
     * 构造函数，初始化发送器。
     *
     * @param senderService 发送服务实例，用于将发送数据推送给客户端，并处理响应数据
     * @param client        要推送数据的客户端
     * @param mapper        mapper，建议使用 {@code @Qualifier("onebotObjectMapper") } 的 mapper
     * @param botName 发送显示名称
     * @param onebotMessageFailSendHandler 由装配方提供的 {@code OnebotMessageFailSendHandler} 协作依赖
     * @param onebotIdService 由装配方提供的 {@code OnebotIdService} 协作依赖
     */
    public GroupForwardMessageSender(ISenderService senderService,
                                     OnebotClient client,
                                     @Qualifier("onebotObjectMapper") ObjectMapper mapper,
                                     @Value("${tea-neko.bot.default-name}") String botName,
                                     OnebotMessageFailSendHandler onebotMessageFailSendHandler,
                                     OnebotIdService onebotIdService) {
        super(senderService, client, mapper);
        this.BOT_NAME = botName;
        this.onebotMessageFailSendHandler = onebotMessageFailSendHandler;
        this.onebotIdService = onebotIdService;
    }

    /**
     * 获取一个新的构造器，用于快速添加新的消息。
     * 不应该在多线程中使用同一个实例。
     *
     * @param data 要回复的消息数据
     * @param token 原发送链路使用的状态令牌
     * @return 保持当前目标和原消息来源的发送构建器
     */
    public GroupForwardMessageBuilder getBuilder(String token, @NonNull ITeaNekoMessageData data) {
        return new GroupForwardMessageBuilder(token, data);
    }

    /**
     * 获取一个新的构造器，用于快速添加新的消息。
     * 不应该在多线程中使用同一个实例。
     *
     * @param groupId 群组 ID，表示要发送消息的目标群组
     * @param token 原发送链路使用的状态令牌
     * @return 保持当前目标和原消息来源的发送构建器
     */
    public GroupForwardMessageBuilder getBuilder(String token, long groupId) {
        return new GroupForwardMessageBuilder(token, groupId);
    }

    /**
     * 一个简易构造器，用于快速添加新的消息。
     * 不应该在多线程中使用同一个实例。
     *
     * @author zExNocs
     * @date 2026/10/28
     * @since 4.0.12
     * @version 4.9.1-l
     */
    @Accessors(chain = true)
    public class GroupForwardMessageBuilder extends OnebotForwardMessageBuilder {
        /// 发送区域
        private final String token;

        /// tea neko data
        @Nullable
        private final ITeaNekoMessageData messageData;

        /// 用户 id
        private final long groupId;

        /// 外显
        @Setter
        private String prompt = null;

        /// 底下文本
        @Setter
        private String summary = null;

        /// 内容
        @Setter
        private String source = null;

        /// 发送延迟
        @Setter
        private Duration delay = Duration.ZERO;

        /// retry 次数
        @Setter
        private int retryCount = 8;

        /// retry 间隔
        @Setter
        private Duration retryInterval = Duration.ofMillis(200);

        /// 记录发送失败的情况
        @Setter
        private boolean recordFailed = true;

        /**
         * 固定群聊转发的目标与发送令牌；从原消息创建时继续保留其来源信息。
         *
         * @param token 原发送链路使用的状态令牌
         * @param groupId 目标群组标识
         */
        public GroupForwardMessageBuilder(String token, long groupId) {
            this.token = token;
            this.groupId = groupId;
            this.messageData = null;
        }

        /**
         * 固定群聊转发的目标与发送令牌；从原消息创建时继续保留其来源信息。
         *
         * @param token 原发送链路使用的状态令牌
         * @param messageData 用于本次处理的 {@code messageData} 数据
         * @throws NullPointerException 当必需的输入或依赖为空时
         */
        public GroupForwardMessageBuilder(String token, @NonNull ITeaNekoMessageData messageData) {
            this.token = token;
            this.groupId = Long.parseLong(Objects.requireNonNull(messageData.getUserData().getGroupId()));
            this.messageData = messageData;
        }

        /**
         * 获取 bot name
         *
         * @return 当前发送器提供的机器人显示名称
         */
        @Override
        public String getBotName() {
            return GroupForwardMessageSender.this.BOT_NAME;
        }

        /**
         * 获取 bot ID
         *
         * @return 当前发送器提供的机器人平台标识
         */
        @Override
        public String getBotId() {
            return String.valueOf(onebotIdService.getBotId());
        }

        @Override
        SendOptions sendOptions() {
            return new SendOptions(prompt, source, summary, delay, retryCount, retryInterval, recordFailed);
        }

        /**
         * 用固定内容与配置创建目标平台的发送任务。
         *
         * @param messages 保持原始顺序的统一消息列表
         * @param options 本次冻结的转发配置
         * @return 承载实际任务完成信号及结果的 TaskFuture；本入口不阻塞等待
         */
        @Override
        TaskFuture<ITaskResult<List<OnebotMessageSendResponseData>>> submit(List<OnebotContent> messages, SendOptions options) {
            var data = GroupForwardMessageSendParamsData.builder()
                    .groupId(groupId)
                    .messages(messages)
                    .prompt(options.prompt())
                    .source(options.source())
                    .summary(options.summary())
                    .build();
            var sendData = GroupForwardMessageSender.this.buildSendData(data);
            var future = GroupForwardMessageSender.this.sendWithFuture(
                    new OnebotMessageSentEvent<>(token, sendData, messageData),
                    options.delay(), options.retryCount(), options.retryInterval());
            if (options.recordFailed()) {
                future = onebotMessageFailSendHandler.recordFailed(GroupForwardMessageSender.class.getSimpleName(),
                        messages, future);
            }
            return future;
        }
    }
}
