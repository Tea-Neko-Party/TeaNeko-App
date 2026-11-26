package org.zexnocs.teanekocore.command;

import lombok.Builder;
import lombok.Getter;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.zexnocs.teanekocore.command.api.Command;
import org.zexnocs.teanekocore.command.api.SubCommand;
import org.zexnocs.teanekocore.framework.description.Description;
import org.zexnocs.teanekocore.reload.SnapshotScanner;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * 指令描述扫描器。
 * <br>2026/11/21：仅在重扫成功后发布完整目录。
 *
 * @see Command
 * @see Description
 * @author zExNocs
 * @date 2026/02/18
 * @since 4.0.0
 * @version 4.9.1-l
 */
@Service("descriptionScanner")
public class CommandDescriptionScanner extends SnapshotScanner<Map<Command, CommandDescriptionScanner.DescriptionMapData>> {
    /// command scanner
    private final CommandScanner commandScanner;

    /// 修改优先级
    @Override
    public int getPriority() {
        return -1;
    }

    @Autowired
    public CommandDescriptionScanner(CommandScanner commandScanner) {
        this.commandScanner = commandScanner;
    }

    @Override
    protected Map<Command, DescriptionMapData> scanSnapshot() {
        var descriptions = new HashMap<Command, DescriptionMapData>();
        // 获取所有前缀指令集
        var commandMap = commandScanner.getPrefixCommandMap();
        for (var data : commandMap.values()) {
            var defaultCommandMethod = data.getDefaultCommandMethod();
            var defaultCommandDescription = defaultCommandMethod == null ? null : defaultCommandMethod.getAnnotation(Description.class);
            var subcommands = new HashMap<SubCommand, Description>();
            for (var sub : data.getSubCommandMap().values()) {
                var description = sub.getSecond().getAnnotation(Description.class);
                if (description != null) {
                    subcommands.put(sub.getFirst(), description);
                }
            }
            descriptions.put(data.getCommandAnnotation(), DescriptionMapData.builder()
                    .commandDescription(data.getDescription())
                    .subCommandDescriptionMap(Map.copyOf(subcommands))
                    .defaultCommandDescription(defaultCommandDescription)
                    .build());
        }
        return Map.copyOf(descriptions);
    }

    /**
     * 获取指令描述数据
     * @param command 指令
     * @return 指令描述数据
     */
    public @Nullable DescriptionMapData getDescriptionData(@Nullable Command command) {
        if (command == null) {
            return null;
        }
        return snapshot().get(command);
    }

    /**
     * 获取 keySet
     * @return keySet
     */
    public Set<Command> getDescriptionDataKeySet() {
        return snapshot().keySet();
    }

    @Builder
    @Getter
    public static class DescriptionMapData {
        // 主指令描述
        private Description commandDescription;

        // 子指令描述
        private Map<SubCommand, Description> subCommandDescriptionMap;

        // 默认子指令描述
        private Description defaultCommandDescription;
    }
}
