package org.zexnocs.teanekocore.database;

import org.junit.jupiter.api.Test;
import org.zexnocs.teanekocore.cache.interfaces.ICacheService;
import org.zexnocs.teanekocore.database.base.interfaces.IDatabaseService;
import org.zexnocs.teanekocore.database.itemdata.IItemDataRepository;
import org.zexnocs.teanekocore.database.itemdata.ItemDataCacheService;
import org.zexnocs.teanekocore.database.itemdata.ItemDataConfigService;
import org.zexnocs.teanekocore.database.itemdata.ItemDataDtoService;
import org.zexnocs.teanekocore.database.itemdata.ItemDataService;
import org.zexnocs.teanekocore.database.itemdata.data.ItemDataObject;
import org.zexnocs.teanekocore.database.itemdata.exception.InvalidMetadataTypeException;
import org.zexnocs.teanekocore.database.itemdata.interfaces.IItemDataCreateService;
import org.zexnocs.teanekocore.database.itemdata.metadata.IItemMetadata;
import org.zexnocs.teanekocore.database.itemdata.metadata.ItemMetadataScanner;
import org.zexnocs.teanekocore.logger.ILogger;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.same;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 验证物品批读直接解码查询行，竞争的单项与批量读取共享可更新的物品引用。
 *
 * @author zExNocs
 * @date 2026/11/21
 * @since 4.9.1-l
 * @version 4.9.1-l
 */
class ItemDataBatchReadTest {
    private final IItemDataRepository rows = mock(IItemDataRepository.class);
    private final ItemMetadataScanner metadata = mock(ItemMetadataScanner.class);
    private final ItemDataDtoService dtos = spy(new ItemDataDtoService(metadata, mock(ILogger.class),
            new ItemDataConfigService(mock(IDatabaseService.class), rows, mock(IItemDataCreateService.class))));
    private final ItemDataService items = new ItemDataService(rows, new ItemDataCacheService(mock(ICacheService.class)), dtos);

    @Test
    void batchesDecodeMetadataWithoutPerItemQueriesAndKeepCommittedUpdates() throws Exception {
        var owner = UUID.randomUUID();
        var other = UUID.randomUUID();
        var first = row(owner, "物品", 3);
        var second = row(owner, "备用", 2);
        second.setMetadata(null);
        var third = row(other, "物品", 8);
        when(rows.findAllByOwnerIdAndNamespace(owner, "背包")).thenReturn(List.of(first, second));
        when(rows.findAllByNamespaceAndType("背包", "物品")).thenReturn(List.of(first, third));
        doReturn(Label.class).when(metadata).getClassFromType("标签");

        var owned = items.getByOwner("背包", owner);
        var typed = items.getByType("背包", "物品");
        assertSame(owned.get("物品"), typed.get(owner));
        assertEquals(8, typed.get(other).getCount());
        assertEquals(Label.class, owned.get("备用").getMetadataClass());
        assertThrows(InvalidMetadataTypeException.class, () -> items.get("背包", owner, "备用", Other.class));
        var single = items.get("背包", owner, "物品", Label.class);
        assertEquals(new Label("旧标签"), single.getMetadata());
        for (var update : single.getDatabaseTaskConfig("提交后更新物品").setCount(7).__getTasksWithCache()) {
            update.call();
        }
        assertEquals(7, typed.get(owner).getCount());
        assertEquals(7, items.getByOwner("背包", owner).get("物品").getCount());
        verify(rows, never()).findByOwnerIdAndNamespaceAndType(any(), anyString(), anyString());
        verify(rows).findAllByOwnerIdAndNamespace(owner, "背包");
    }

    @Test
    void lateBatchPublicationKeepsTheWinnerOfAConcurrentPointRead() throws Exception {
        var owner = UUID.randomUUID();
        var old = row(owner, "物品", 3);
        var updated = row(owner, "物品", 8);
        when(rows.findAllByNamespaceAndType("背包", "物品")).thenReturn(List.of(old));
        when(rows.findByOwnerIdAndNamespaceAndType(owner, "背包", "物品")).thenReturn(updated);
        doReturn(Label.class).when(metadata).getClassFromType("标签");
        var decoded = new CompletableFuture<Void>();
        var release = new CompletableFuture<Void>();
        doAnswer(call -> {
            var candidate = call.callRealMethod();
            decoded.complete(null);
            release.get(3, TimeUnit.SECONDS);
            return candidate;
        }).when(dtos).createItemDataDto(same(old), eq(IItemMetadata.class));
        try (var thread = Executors.newSingleThreadExecutor()) {
            var batch = thread.submit(() -> items.getByType("背包", "物品"));
            try {
                decoded.get(3, TimeUnit.SECONDS);
                var winner = items.get("背包", owner, "物品", Label.class);
                release.complete(null);
                var fromBatch = batch.get(3, TimeUnit.SECONDS).get(owner);
                assertSame(winner, fromBatch);
                assertEquals(8, fromBatch.getCount());
            } finally {
                release.complete(null);
            }
        }
    }

    private static ItemDataObject row(UUID owner, String type, int count) {
        return ItemDataObject.builder().uuid(UUID.randomUUID()).ownerId(owner).namespace("背包").type(type)
                .count(count).metadataType("标签").metadata("{\"name\":\"旧标签\"}").build();
    }

    private record Label(String name) implements IItemMetadata {}
    private record Other() implements IItemMetadata {}
}
