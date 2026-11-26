package org.zexnocs.teanekocore.file_config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.zexnocs.teanekocore.file_config.api.FileConfig;
import org.zexnocs.teanekocore.file_config.api.FileConfigType;
import org.zexnocs.teanekocore.file_config.parser.JsonFileTypeParser;
import org.zexnocs.teanekocore.logger.ILogger;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ConcurrentModificationException;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * file 写入测试
 * <br>2026/11/04：删除测试文件后重新加载缓存，避免旧缓存触发磁盘版本并发保护。
 * <br>2026/11/04：校正当前实现的版本归属为 v4.7.2-l。
 * <br>2026/11/07：根据原提交职责恢复编码损坏的历史注释。
 *
 * @author zExNocs
 * @date 2026/03/13
 * @since 4.2.0
 * @version 4.7.2-l
 */
class TestFileTest {
    @Test
    void writePersistsCurrentObjectAndRejectsPreviousGeneration(@TempDir Path root) throws Exception {
        var types = mock(FileConfigScanner.class);
        var parsers = mock(FileTypeScanner.class);
        var parser = new JsonFileTypeParser();
        when(types.declarations()).thenReturn(Map.of(DefaultTestFileConfig.class,
                DefaultTestFileConfig.class.getAnnotation(FileConfig.class)));
        when(parsers.get(FileConfigType.JSON)).thenReturn(parser);
        var service = new FileConfigService(parsers, types, mock(ILogger.class), root);
        service.reload();

        var old = service.requireCurrent(DefaultTestFileConfig.class);
        old.setData("第一次写入");
        service.write(old);
        Path file = root.resolve("test/default_config.json");
        assertEquals("第一次写入", parser.readDocument(Files.readAllBytes(file)).get("data").asString());

        Files.writeString(file, "{\"data\":\"外部修改\"}");
        service.reload();
        assertThrows(ConcurrentModificationException.class, () -> service.write(old));
        assertEquals("外部修改", service.requireCurrent(DefaultTestFileConfig.class).getData());
        assertEquals("外部修改", parser.readDocument(Files.readAllBytes(file)).get("data").asString());
    }
}
