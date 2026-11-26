package org.zexnocs.teanekocore.file_config;

import lombok.Getter;
import lombok.Setter;
import org.zexnocs.teanekocore.file_config.api.FileConfig;
import org.zexnocs.teanekocore.file_config.api.IFileConfigData;

/**
 * 测试用的 file config
 * <br>应该存放在 "config/test" 中
 *
 * @author zExNocs
 * @date 2026/03/13
 * @since 4.2.0
 */
@FileConfig(
        value = "default_config",
        path = "test"
)
@Getter
@Setter
public class DefaultTestFileConfig implements IFileConfigData {
    /**
     * 数据值
     */
    private String data;

    public DefaultTestFileConfig() {
        this.data = "default";
    }
}
