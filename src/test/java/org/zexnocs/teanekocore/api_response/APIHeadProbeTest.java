package org.zexnocs.teanekocore.api_response;

import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;
import org.zexnocs.teanekocore.actuator.execution.ExecutionControl;
import org.zexnocs.teanekocore.actuator.execution.ExecutionPolicy;
import org.zexnocs.teanekocore.api_response.exception.APIRequestTimeoutException;
import org.zexnocs.teanekocore.cache.interfaces.ICacheService;
import org.zexnocs.teanekocore.logger.ILogger;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import reactor.netty.http.server.HttpServer;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * HEAD 探测的本地 HTTP、错误状态、禁止重定向及停止释放验证。
 * <br>2026/11/10：全部请求限定环回服务器或受控传输，不访问真实模型。
 *
 * @author zExNocs
 * @date 2026/11/10
 * @since 4.9.1-l
 * @version 4.9.1-l
 */
class APIHeadProbeTest {
    /**
     * 任意 HTTP 状态都保留真实值，重定向不跟随，实际线上请求没有模型正文或认证头。
     * @throws Exception 当本地服务器或限时等待失败时
     */
    @Test
    void reportsHttpStatusWithoutFollowingRedirectsOrSendingCredentials() throws Exception {
        var paths = new CopyOnWriteArrayList<String>();
        var methods = new CopyOnWriteArrayList<String>();
        var authorization = new AtomicInteger();
        var server = HttpServer.create().host("127.0.0.1").port(0).handle((request, response) -> {
            paths.add(request.uri());
            methods.add(request.method().name());
            if (request.requestHeaders().contains("Authorization") || request.requestHeaders().contains("x-goog-api-key")) {
                authorization.incrementAndGet();
            }
            int status = Integer.parseInt(request.uri().substring(1));
            return response.status(status).header("Location", "/200").send();
        }).bindNow(Duration.ofSeconds(3));
        try {
            var service = new APIResponseService(Schedulers.immediate(), Schedulers.parallel(),
                    mock(ICacheService.class), mock(ILogger.class), APIResponseService::createClient);
            for (int status : List.of(200, 302, 401, 404, 405, 503)) {
                var response = service.probeHead(URI.create("http://127.0.0.1:" + server.port() + "/" + status),
                        ExecutionPolicy.withTimeout(Duration.ofSeconds(3))).asStage().toCompletableFuture()
                        .get(4, TimeUnit.SECONDS);
                assertEquals(status, response.statusCode());
                assertTrue(response.elapsedMillis() >= 0);
            }
            assertEquals(List.of("/200", "/302", "/401", "/404", "/405", "/503"), paths);
            assertTrue(methods.stream().allMatch("HEAD"::equals));
            assertEquals(0, authorization.get());
        } finally {
            server.disposeNow(Duration.ofSeconds(3));
        }
    }

    /** 超时与取消均释放实际订阅，不重试、不遗留计时器。 */
    @Test
    void timeoutAndCancellationReleaseActualTransport() {
        var timer = new ManualScheduler();
        var attempts = new AtomicInteger();
        var cancelled = new AtomicInteger();
        var service = new APIResponseService(Schedulers.immediate(), timer, mock(ICacheService.class),
                mock(ILogger.class), ignored -> WebClient.builder().exchangeFunction(request -> {
                    attempts.incrementAndGet();
                    return Mono.<org.springframework.web.reactive.function.client.ClientResponse>never()
                            .doOnCancel(cancelled::incrementAndGet);
                }).build());
        var uri = URI.create("https://offline.test/base");
        var first = service.probeHead(uri, ExecutionPolicy.withTimeout(Duration.ofSeconds(2)))
                .asStage().toCompletableFuture();
        timer.advance(Duration.ofSeconds(2));
        assertTrue(first.isDone());
        assertInstanceOf(APIRequestTimeoutException.class,
                assertThrows(CompletionException.class, first::join).getCause());
        try (var control = ExecutionControl.create()) {
            var second = service.probeHead(uri, ExecutionPolicy.controlled(Duration.ofSeconds(3), control));
            control.cancel();
            assertTrue(second.asStage().toCompletableFuture().isCompletedExceptionally());
        }
        assertEquals(2, attempts.get());
        assertEquals(2, cancelled.get());
        assertEquals(0, timer.pendingTasks());
    }

    /** 地址含秘密或不是 HTTP(S) 时，在传输创建前拒绝。 */
    @Test
    void rejectsUnsafeAddressBeforeTransport() {
        var service = new APIResponseService(Schedulers.immediate(), new ManualScheduler(),
                mock(ICacheService.class), mock(ILogger.class), ignored -> {
                    throw new AssertionError("非法地址不应创建传输。");
                });
        for (String address : List.of("file:///tmp/model", "https://user:secret@offline.test",
                "https://offline.test?key=secret", "https://offline.test#secret")) {
            var failure = assertThrows(IllegalArgumentException.class,
                    () -> service.probeHead(URI.create(address), ExecutionPolicy.defaults()));
            assertFalse(failure.getMessage().contains("secret"));
        }
    }
}
