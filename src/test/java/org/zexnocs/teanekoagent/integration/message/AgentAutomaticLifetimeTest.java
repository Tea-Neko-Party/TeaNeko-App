package org.zexnocs.teanekoagent.integration.message;

import org.junit.jupiter.api.Test;
import org.zexnocs.teanekoagent.llm.framework.interaction.InteractionRuntime;
import org.zexnocs.teanekoagent.runtime.AgentActorContext;
import org.zexnocs.teanekoagent.runtime.AgentScope;
import org.zexnocs.teanekoagent.runtime.IAgentFactory;
import org.zexnocs.teanekoagent.runtime.IAgentRegistry;
import org.zexnocs.teanekoagent.runtime.IAgentService;
import org.zexnocs.teanekoagent.runtime.access.AgentScopePolicy;
import org.zexnocs.teanekoagent.runtime.context.IAgentContextReferences;
import org.zexnocs.teanekoagent.runtime.delivery.AgentReplyQueueLimits;
import org.zexnocs.teanekoagent.runtime.delivery.IAgentReplyDelivery;
import org.zexnocs.teanekoagent.runtime.delivery.ReplyCoordinator;
import org.zexnocs.teanekoagent.runtime.operation.IAgentOperationStore;
import org.zexnocs.teanekoagent.runtime.trigger.AgentTriggerGate;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/**
 * 普通消息使用完整交付时限，同时保留实时资格与过期拒绝。
 * <br>2026/11/10：覆盖旧六十秒边界和交付时限自定义，不调用数据库或模型。
 *
 * @author zExNocs
 * @date 2026/11/10
 * @since 4.9.1-l
 * @version 4.9.1-l
 */
class AgentAutomaticLifetimeTest {
    /** 超过六十秒仍可继续；配置变化立即拒绝，达到所选交付时限也必须停止。 */
    @Test
    void messageTicketUsesActualDeliveryTimeoutAndKeepsGuards() {
        var runtime = new InteractionRuntime();
        var policy = new AgentTriggerGate.Settings(new AgentScopePolicy(true, true, AgentScopePolicy.Mode.ACTIVE),
                false, "UTC", 900, 0, 0);
        var current = new AtomicReference<>(policy);
        var gate = new AgentTriggerGate(scope -> current.get(), runtime.clock);
        var actor = new AgentActorContext(new AgentScope("test", "group"), AgentActorContext.Origin.USER,
                Optional.of(UUID.randomUUID()), "test", "message", "group");
        var signal = new AgentTriggerGate.Signal(actor, AgentTriggerGate.Kind.MESSAGE, true, false, false, false);
        try (var replies = new ReplyCoordinator(runtime, runtime.scheduler, runtime.clock,
                () -> new AgentReplyQueueLimits(150, 16));
             var gateway = new AgentAutomaticGateway(mock(IAgentFactory.class), mock(IAgentRegistry.class),
                     mock(IAgentService.class), mock(IAgentContextReferences.class), mock(IAgentOperationStore.class),
                     new AgentAutomaticAccess(gate), gate, mock(NativeMessageSources.class))) {
            gateway.setExpressions(mock(IAgentReplyDelivery.class), replies);
            var ticket = gateway.acquire(signal).orElseThrow();
            assertEquals(runtime.clock.instant().plusSeconds(150), ticket.expiresAt());
            runtime.advance(Duration.ofSeconds(70));
            gate.verify(ticket);
            assertTrue(gateway.acquire(signal).isEmpty());
            current.set(new AgentTriggerGate.Settings(AgentScopePolicy.unregistered(), false, "UTC", 900, 0, 0));
            assertThrows(IllegalStateException.class, () -> gate.verify(ticket));
            current.set(policy);
            runtime.advance(Duration.ofSeconds(80));
            assertThrows(IllegalStateException.class, () -> gate.verify(ticket));
            gate.finish(ticket, false);
        }
        assertEquals(0, runtime.pendingTimers());
    }
}
