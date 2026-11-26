package org.zexnocs.teanekoapp.web;

import com.fasterxml.jackson.annotation.JsonIgnoreType;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NonNull;
import lombok.Setter;
import org.zexnocs.teanekocore.file_config.api.FileConfig;
import org.zexnocs.teanekocore.file_config.api.FileConfigType;
import org.zexnocs.teanekocore.file_config.api.IFileConfigData;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 本地 Web 认证根配置，控制台启停与机器令牌独立。
 * <br>2026/11/03：聊天配置区须在本地显式允许，扫描到第三方实现不会自动开放编辑。
 * <br>2026/11/03：管理资源增加独立白名单，变更同步撤销旧会话代次。
 * <br>2026/11/03：文件编辑区使用独立本地白名单，并参与认证快照换代。
 * <br>2026/11/03：显式开放实例运行、日志与聊天计划管理资源。
 * <br>2026/11/03：指令台前缀须在本机显式允许，变更撤销旧会话能力。
 * <br>2026/11/03：网页聊天容量作为独立非秘密文件区，认证根配置保持本地管理。
 * <br>2026/11/04：校正 @since 为首次引入版本。
 * <br>2026/11/04：机器令牌允许短值及空白放行，管理员凭据继续独立校验。
 * <br>2026/11/04：统一空白机器令牌快照，并提供仅替换机器策略的比较入口。
 * <br>2026/11/04：配置分组须由本地显式授权，并参与会话代次及受限应用比较。
 * <br>2026/11/04：聊天配置改为管理员直接访问，旧配置区与分组字段只保留读取兼容。
 *
 * <br>2026/11/06：声明独立空间管理与观测文件白名单，保留显式禁用。
 *
 * <br>2026/11/07：登记插件总管理资源及精确白名单迁移版本，保留显式拒绝策略。
 * <br>2026/11/07：管理员登录后默认开放注册能力，本地白名单改为显式启用的限制策略。
 * <br>2026/11/21：按实际授权值复用已校验的快照，集合原地变更后重新校验。
 * @author zExNocs
 * @date 2026/11/03
 * @since 4.7.0-l
 * @version 4.9.1-l
 */
@Getter
@Setter
@FileConfig(value = "security", path = "web", type = FileConfigType.YAML, sensitive = true)
public class WebSecurityFileConfig implements IFileConfigData {
    private volatile boolean enabled;
    @NonNull
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private volatile String adminToken = "";
    @NonNull
    private volatile String publicOrigin = "";
    @NonNull
    private volatile List<String> trustedProxies = List.of();
    @NonNull
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private volatile Map<String, String> machineTokens = Map.of();
    // 2026/11/07：新旧配置缺省都开放已注册能力；需要收紧时显式启用以下白名单。
    private volatile boolean localAllowlistEnabled;
    // 2026/11/04：保留旧字段读取兼容；管理员聊天配置已不再使用该白名单。
    @NonNull
    private List<String> settingsSections = List.of("agent");
    // 2026/11/04：保留旧分组字段读取兼容，不再限制管理员可见的聊天配置。
    @NonNull
    private List<String> settingsGroups = List.of();
    // 2026/11/03：认证根配置不进入文件编辑白名单，文件类型仍由本地适配器固定。
    @NonNull
    private volatile List<String> fileSections = List.of("agent.main", "agent.models", "agent.personality", "agent.expression",
            "agent.stickers", "agent.media", "agent.observability", "onebot.main", "web.chat");
    // 2026/11/07：仅显式启用本地限制时使用此列表，登录鉴权始终生效。
    @NonNull
    private volatile List<String> managementResources = List.of("teaneko.agent:activity", "agent.cognition:memory",
            "agent.cognition:profiles", "agent.cognition:personality", "agent.cognition:layers",
            "agent.automation:schedules", "teaneko.agent:library", "agent.cognition:memory-space",
            "agent.cognition:personality-space", "agent.cognition:profile-space", "agent.cognition:layers-space",
            "teaneko.core:runtime", "teaneko.core:logs", "teaneko.core:plugins.catalog", "teaneko.core:plugins.preview",
            "teaneko.core:plugins.change", "teaneko.core:plugins.operation", "teaneko.core:plugins.pages");
    // 2026/11/07：记录宿主管理功能首次配置迁移，空列表在限制模式下保持拒绝。
    private int pluginManagementVersion;
    private volatile int idleMinutes = 30;
    @NonNull
    // 2026/11/07：限制模式仅允许所列前缀；默认模式仍要求方法声明管理来源。
    private volatile List<String> consolePrefixes = List.of("/console");
    private volatile int absoluteHours = 8;

    @Getter(AccessLevel.NONE)
    @Setter(AccessLevel.NONE)
    private transient volatile Validated validated;

    /**
     * 固定配置及凭据，不把坏配置当作未配置令牌。
     * 2026/11/03：管理资源、文件区与指令台白名单均参与快照校验和认证代次。
     * @return 经校验的运行快照
     * @throws IllegalArgumentException 当已启用配置不安全或边界无效时
     */
    public Snapshot snapshot() {
        var previous = validated;
        if (previous != null && previous.source().matches(this)) {
            return previous.policy();
        }
        // 校验和发布同一份不可变内容，调用方仍可能持有 setter 传入的集合。
        var source = new Snapshot(enabled, adminToken, publicOrigin, List.copyOf(trustedProxies), Map.copyOf(machineTokens),
                List.copyOf(fileSections), List.copyOf(managementResources), List.copyOf(consolePrefixes),
                idleMinutes, absoluteHours, localAllowlistEnabled);
        var policy = source.validate();
        validated = new Validated(source, policy);
        return policy;
    }

    /** 同时保留已校验的原值与生效策略，以便识别归一化前的空白令牌。 */
    private record Validated(Snapshot source, Snapshot policy) {}

    /**
     * @param secret 本地配置的随机秘密
     * @throws IllegalArgumentException 当长度或格式不足时
     */
    private static void validateSecret(String secret) {
        if (secret.length() < 32 || secret.length() > 256 || secret.chars().anyMatch(Character::isWhitespace)) {
            throw new IllegalArgumentException("Web 凭据应为三十二至二百五十六字符的随机值，不能包含空白。");
        }
    }

    /**
     * 只在宿主认证边界保留的配置，不供普通序列化和诊断。
     * <br>2026/11/03：固定本地管理资源白名单。
     * <br>2026/11/03：固定本地文件区白名单，参与会话撤销判定。
     * <br>2026/11/03：固定指令台前缀，修改后撤销旧会话。
     *
     * <br>2026/11/04：校正 @since 为首次引入版本。
     * <br>2026/11/04：比较机器策略以外的认证根设置，阻止网页顺带应用本机其他改动。
     * <br>2026/11/04：配置分组参与认证代次与受限应用比较，不默认开放新分组。
     *
     * 2026/11/04：旧聊天配置白名单只保留兼容值，不参与配置访问判断。
     * @param enabled 是否启用控制面
     * @param adminToken 根令牌，空值触发本次启动生成
     * @param publicOrigin 唯一外部 HTTPS 来源
     * @param trustedProxies 显式可信代理地址
     * @param machineTokens 独立机器接入凭据
     * @param fileSections 本地明确允许的文件区
     * @param managementResources 本地明确允许的管理资源
     * @param consolePrefixes 本地明确允许的指令台前缀
     * @param idleMinutes 空闲期限
     * @param absoluteHours 绝对期限
     * @param localAllowlistEnabled 是否显式限制文件区、管理资源和指令台
     * @author zExNocs
     * @date 2026/11/03
     * @since 4.7.0-l
     * @version 4.9.0-l
     */
    @JsonIgnoreType
    public record Snapshot(boolean enabled, @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) String adminToken,
                           String publicOrigin, List<String> trustedProxies,
                           @JsonProperty(access = JsonProperty.Access.WRITE_ONLY) Map<String, String> machineTokens,
                           List<String> fileSections, List<String> managementResources,
                           List<String> consolePrefixes,
                           int idleMinutes, int absoluteHours, boolean localAllowlistEnabled) {
        private boolean matches(WebSecurityFileConfig file) {
            return enabled == file.enabled && localAllowlistEnabled == file.localAllowlistEnabled
                    && idleMinutes == file.idleMinutes && absoluteHours == file.absoluteHours
                    && adminToken.equals(file.adminToken) && publicOrigin.equals(file.publicOrigin)
                    && trustedProxies.equals(file.trustedProxies) && machineTokens.equals(file.machineTokens)
                    && fileSections.equals(file.fileSections) && managementResources.equals(file.managementResources)
                    && consolePrefixes.equals(file.consolePrefixes);
        }

        private Snapshot validate() {
            if (idleMinutes < 5 || idleMinutes > 120 || absoluteHours < 1 || absoluteHours > 24
                    || trustedProxies.size() > 16 || machineTokens.size() > 16
                    || fileSections.size() > 32 || fileSections.stream().anyMatch(value ->
                    !value.matches("[a-z][a-z0-9_.-]{0,63}"))
                    || fileSections.stream().distinct().count() != fileSections.size()
                    || managementResources.size() > 256 || managementResources.stream().anyMatch(value ->
                    !value.matches("[a-z][a-z0-9_.-]{0,63}:[a-z][a-z0-9.-]{0,63}"))
                    || managementResources.stream().distinct().count() != managementResources.size()
                    || consolePrefixes.size() > 32 || consolePrefixes.stream().anyMatch(value ->
                            !value.matches("/[a-zA-Z][a-zA-Z0-9_-]{0,63}"))
                    || consolePrefixes.stream().distinct().count() != consolePrefixes.size()) {
                throw new IllegalArgumentException("Web 会话期限或接入配置数量无效。");
            }
            if (enabled) {
                URI origin = URI.create(publicOrigin);
                if (!"https".equals(origin.getScheme()) || origin.getHost() == null
                        || origin.getRawUserInfo() != null || origin.getRawQuery() != null
                        || origin.getRawFragment() != null || !origin.getRawPath().isEmpty()) {
                    throw new IllegalArgumentException("Web 外部来源必须是没有路径的完整 HTTPS 来源。");
                }
                if (!adminToken.isEmpty()) {
                    validateSecret(adminToken);
                }
            }
            var normalizedTokens = new LinkedHashMap<String, String>();
            for (var entry : machineTokens.entrySet()) {
                var id = entry.getKey();
                var secret = entry.getValue();
                if (!id.matches("[a-z][a-z0-9_-]{0,63}")) {
                    throw new IllegalArgumentException("机器客户端标识无效。");
                }
                // 2026/11/04：空白机器令牌显式放行；非空值允许 1～256 字符，不包含内部空白。
                if (secret.length() > 256 || !secret.isBlank() && secret.chars().anyMatch(Character::isWhitespace)) {
                    throw new IllegalArgumentException("机器令牌最多二百五十六字符，非空令牌不能包含空白。");
                }
                if (!secret.isBlank() && secret.equals(adminToken)) {
                    throw new IllegalArgumentException("机器凭据必须与管理员令牌分开配置。");
                }
                normalizedTokens.put(id, secret.isBlank() ? "" : secret);
            }
            return normalizedTokens.equals(machineTokens) ? this : withMachineTokens(normalizedTokens);
        }

        /**
         * 2026/11/07：默认开放注册文件表单，显式限制时仍按精确键匹配。
         * @param id 文件表单标识
         * @return 本地策略是否允许
         */
        public boolean allowsFileSection(String id) {
            return !localAllowlistEnabled || fileSections.contains(id);
        }

        /**
         * 2026/11/07：登录管理员默认可访问注册管理资源，业务资格仍由调用边界复核。
         * @param key 管理资源键
         * @return 本地策略是否允许
         */
        public boolean allowsManagementResource(String key) {
            return !localAllowlistEnabled || managementResources.contains(key);
        }

        /**
         * 2026/11/07：默认允许已声明管理来源的方法，显式限制时按前缀收窄。
         * @param prefix 命令前缀
         * @return 本地策略是否允许
         */
        public boolean allowsConsolePrefix(String prefix) {
            return !localAllowlistEnabled || consolePrefixes.contains(prefix);
        }

        /**
         * 2026/11/04：只替换机器策略，其余认证根字段保持原值。
         * @param tokens 已校验且归一化的机器令牌
         * @return 用于确认受限应用范围的快照
         */
        public Snapshot withMachineTokens(Map<String, String> tokens) {
            return new Snapshot(enabled, adminToken, publicOrigin, trustedProxies, Map.copyOf(tokens),
                    fileSections, managementResources, consolePrefixes, idleMinutes, absoluteHours,
                    localAllowlistEnabled);
        }

        /** @return 不含配置和令牌的说明 */
        @Override
        @NonNull
        public String toString() {
            return "Web 安全配置快照（敏感值已隐藏）";
        }
    }
}
