package org.zexnocs.teanekoplugin.agent.cognition.memory.namespace;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.zexnocs.teanekoagent.database.easydata.TeaNekoAgentEasyDataObject;
import org.zexnocs.teanekoapp.client.api.ITeaNekoClient;
import org.zexnocs.teanekoapp.teauser.TeaUserService;
import org.zexnocs.teanekocore.cache.interfaces.ICacheService;
import org.zexnocs.teanekocore.database.easydata.general.GeneralEasyData;
import org.zexnocs.teanekocore.logger.ILogger;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 借用隔离数据库的唯一键、版本仲裁和提交回调，验证平台身份的正向与反向映射。
 *
 * @author zExNocs
 * @date 2026/11/21
 * @since 4.9.1-l
 * @version 4.9.1-l
 */
class TeaUserTransactionTest {
    private final ITeaNekoClient client = mock(ITeaNekoClient.class);
    private final TeaUserService users = new TeaUserService(mock(ILogger.class), mock(ICacheService.class));

    @Test
    void conflictingFirstRegistrationsPublishOnlyTheCommittedIdentity() throws Exception {
        try (var db = new NamespaceDatabaseFixture(); var general = mockStatic(GeneralEasyData.class)) {
            var domain = mock(GeneralEasyData.class);
            general.when(() -> GeneralEasyData.of(TeaUserService.TO_TEA_USER_NAMESPACE)).thenReturn(domain);
            when(client.getClientId()).thenReturn("web");
            var target = db.data.inNamespace(TeaUserService.TO_TEA_USER_NAMESPACE).get("web");
            when(domain.get("web")).thenReturn(target);
            var candidatesReady = new CountDownLatch(2);
            var release = new CompletableFuture<Void>();
            db.beforeCommit.set(() -> {
                candidatesReady.countDown();
                release.orTimeout(5, TimeUnit.SECONDS).join();
            });
            var first = users.getOrCreate(client, "42").asStage().toCompletableFuture();
            var second = users.getOrCreate(client, "42").asStage().toCompletableFuture();
            var candidates = ArgumentCaptor.forClass(TeaNekoAgentEasyDataObject.class);
            try {
                assertTrue(candidatesReady.await(3, TimeUnit.SECONDS));
                verify(db.repository, times(2)).saveAndFlush(candidates.capture());
                for (var candidate : candidates.getAllValues()) {
                    assertNull(users.getPlatformId(client, UUID.fromString(candidate.getValue())));
                }
            } finally {
                release.complete(null);
            }
            var winner = first.get(3, TimeUnit.SECONDS);
            assertEquals(winner, second.get(3, TimeUnit.SECONDS));
            assertEquals(1, db.retries.get());
            assertEquals(winner.toString(), target.get("42"));
            assertEquals("42", users.getPlatformId(client, winner));
            var restarted = new TeaUserService(mock(ILogger.class), mock(ICacheService.class));
            assertEquals("42", restarted.getPlatformId(client, winner));
            var loser = candidates.getAllValues().stream().map(row -> UUID.fromString(row.getValue()))
                    .filter(id -> !id.equals(winner)).findFirst().orElseThrow();
            assertNull(users.getPlatformId(client, loser));
        }
    }

    @Test
    void readsExistingIdentityAndRepairsCorruptRowOnlyAfterCommit() throws Exception {
        try (var db = new NamespaceDatabaseFixture(); var general = mockStatic(GeneralEasyData.class)) {
            String namespace = TeaUserService.TO_TEA_USER_NAMESPACE;
            var stable = UUID.randomUUID();
            db.seedFactRow(namespace, "web", "valid", stable.toString());
            db.seedFactRow(namespace, "web", "invalid", "损坏");
            var target = db.data.inNamespace(namespace).get("web");
            var domain = mock(GeneralEasyData.class);
            general.when(() -> GeneralEasyData.of(namespace)).thenReturn(domain);
            when(domain.get("web")).thenReturn(target);
            when(client.getClientId()).thenReturn("web");
            assertEquals(stable, users.getOrCreate(client, "valid").asStage().toCompletableFuture().get(3, TimeUnit.SECONDS));
            assertNull(users.get(client, "invalid"));
            db.beforeCommit.set(() -> {
                throw new IllegalStateException("测试回滚");
            });
            var failed = users.getOrCreate(client, "invalid").asStage().toCompletableFuture();
            assertThrows(ExecutionException.class, () -> failed.get(3, TimeUnit.SECONDS));
            assertEquals("损坏", target.get("invalid"));
            var rolledBack = ArgumentCaptor.forClass(TeaNekoAgentEasyDataObject.class);
            verify(db.repository).saveAndFlush(rolledBack.capture());
            assertNull(users.getPlatformId(client, UUID.fromString(rolledBack.getValue().getValue())));

            db.beforeCommit.set(() -> {});
            var repaired = users.getOrCreate(client, "invalid").asStage().toCompletableFuture().get(3, TimeUnit.SECONDS);
            assertEquals(repaired.toString(), target.get("invalid"));
            assertEquals("invalid", users.getPlatformId(client, repaired));
        }
    }
}
