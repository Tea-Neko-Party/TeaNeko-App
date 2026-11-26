package org.zexnocs.teanekoclient.onebot.sender.message;

import org.jspecify.annotations.Nullable;
import org.zexnocs.teanekoapp.message.api.ITeaNekoContent;
import org.zexnocs.teanekoapp.message.content.NodeTeaNekoContentPart;
import org.zexnocs.teanekoapp.message.content.TextTeaNekoContentPart;
import org.zexnocs.teanekoapp.response.api.IMessageSendResponseData;
import org.zexnocs.teanekoapp.sender.MessageSendFailedException;
import org.zexnocs.teanekoapp.sender.MessageSendStages;
import org.zexnocs.teanekoapp.sender.api.sender_box.IForwardMessageSenderBuilder;
import org.zexnocs.teanekoclient.onebot.data.receive.message.OnebotContent;
import org.zexnocs.teanekoclient.onebot.data.response.params.OnebotMessageSendResponseData;
import org.zexnocs.teanekocore.actuator.task.TaskFuture;
import org.zexnocs.teanekocore.actuator.task.TaskStages;
import org.zexnocs.teanekocore.actuator.task.interfaces.ITaskResult;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletionStage;

/**
 * 按原始顺序构造 OneBot 转发节点，按一次发送的配置快照提交群聊或私聊分段。
 * <br>2026/11/21：合并群聊、私聊的节点构造及分段回执处理。
 *
 * @author zExNocs
 * @date 2026/11/21
 * @since 4.9.1-l
 * @version 4.9.1-l
 */
abstract class OnebotForwardMessageBuilder implements IForwardMessageSenderBuilder {
    private final List<OnebotContent> messages = new ArrayList<>();

    /**
     * 一次转发冻结的展示字段、延时与任务失败策略。
     *
     * @author zExNocs
     * @date 2026/11/21
     * @since 4.9.1-l
     * @version 4.9.1-l
     */
    record SendOptions(@Nullable String prompt, @Nullable String source, @Nullable String summary,
                       Duration delay, int retryCount, Duration retryInterval, boolean recordFailed) {}

    abstract SendOptions sendOptions();

    abstract TaskFuture<ITaskResult<List<OnebotMessageSendResponseData>>> submit(
            List<OnebotContent> part, SendOptions options);

    @Override
    public IForwardMessageSenderBuilder addText(String userId, String nickname, String message) {
        var text = OnebotContent.builder().type(TextTeaNekoContentPart.TYPE)
                .contentPart(TextTeaNekoContentPart.builder().text(message).build()).build();
        return addList(userId, nickname, List.of(text));
    }

    @Override
    public IForwardMessageSenderBuilder addList(String userId, String nickname, List<ITeaNekoContent> content) {
        var node = NodeTeaNekoContentPart.builder().userId(userId).nickname(nickname)
                .contents(List.copyOf(content)).build();
        messages.add(OnebotContent.builder().type(NodeTeaNekoContentPart.TYPE).contentPart(node).build());
        return this;
    }

    @Override
    public TaskFuture<IMessageSendResponseData> sendWithFuture() {
        return sendPart(List.copyOf(messages), sendOptions());
    }

    @Override
    public void sendByPart(int partSize) {
        if (partSize <= 0) {
            throw new IllegalArgumentException("转发分段大小必须为正数。");
        }
        var snapshot = List.copyOf(messages);
        var options = sendOptions();
        for (int start = 0; start < snapshot.size();) {
            int end = start + Math.min(partSize, snapshot.size() - start);
            sendPart(List.copyOf(snapshot.subList(start, end)), options).finish();
            start = end;
        }
    }

    @Override
    public CompletionStage<Void> sendByPartAsync(int partSize) {
        var options = sendOptions();
        return MessageSendStages.sendByPart(messages, partSize,
                part -> MessageSendStages.awaitResponse(sendPart(part, options)));
    }

    private TaskFuture<IMessageSendResponseData> sendPart(List<OnebotContent> part, SendOptions options) {
        return submit(part, options).thenApply(result -> {
            var responses = TaskStages.requireSuccess(result, "OneBot 转发消息");
            if (responses == null || responses.isEmpty() || responses.getFirst() == null) {
                throw new MessageSendFailedException();
            }
            return responses.getFirst();
        });
    }
}
