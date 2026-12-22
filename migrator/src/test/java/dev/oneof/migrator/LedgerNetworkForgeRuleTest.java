package dev.oneof.migrator;

import dev.oneof.core.model.EnvironmentDescriptor;
import dev.oneof.core.model.MigrationProfile;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LedgerNetworkForgeRuleTest {
    @Test
    void mapsAllLedgerNetworkSendCallsToLocalForgeChannel() {
        String source = """
                package net.hecco.subterrous.definition.client.gui.screen.ledger;
                import net.hecco.nexuslib.platform.NLServices;
                import net.hecco.subterrous.definition.networking.c2s.PingInventoryNodesPayload;
                import net.hecco.subterrous.definition.networking.c2s.RequestLedgerRefreshPayload;
                import java.util.List;

                final class LedgerScreen {
                    void refresh(Object ledger, Object pos, Object stack) {
                        NLServices.NETWORK.sendToServer(new PingInventoryNodesPayload(ledger, List.of(), pos, false));
                        NLServices.NETWORK.sendToServer(new RequestLedgerRefreshPayload(ledger, pos));
                        NLServices.NETWORK.sendToServer(new PingInventoryNodesPayload(ledger, stack, pos, true));
                        NLServices.NETWORK.sendToServer(new PingInventoryNodesPayload(ledger, stack, pos, false));
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertFalse(result.source().contains("NLServices"));
        assertTrue(result.source().contains("import net.hecco.subterrous.network.STNetwork;"));
        assertTrue(result.source().contains("STNetwork.sendToServer(new PingInventoryNodesPayload(ledger, List.of(), pos, false))"));
        assertTrue(result.source().contains("STNetwork.sendToServer(new RequestLedgerRefreshPayload(ledger, pos))"));
        assertTrue(result.source().contains("STNetwork.sendToServer(new PingInventoryNodesPayload(ledger, stack, pos, true))"));
        assertTrue(result.source().contains("STNetwork.sendToServer(new PingInventoryNodesPayload(ledger, stack, pos, false))"));
        assertTrue(result.appliedMappings().stream()
                .anyMatch(value -> value.startsWith("MC1211_FORGE1201_LEDGER_NETWORK")
                        && value.contains("4")));
        assertTrue(result.unresolvedApis().isEmpty());
        assertTrue(result.unresolvedImports().isEmpty());
        assertTrue(result.parseErrors().isEmpty());
    }

    @Test
    void blocksAdditionalNexusPlatformCallsInLedgerScreen() {
        String source = """
                package net.hecco.subterrous.definition.client.gui.screen.ledger;
                import net.hecco.nexuslib.platform.NLServices;

                final class LedgerScreen {
                    void refresh(Object payload) {
                        NLServices.NETWORK.sendToServer(payload);
                        NLServices.CONFIG.reload();
                    }
                }
                """;

        var result = new JavaAstTransformer().transform(source, profile());

        assertTrue(result.source().contains("NLServices.NETWORK.sendToServer(payload)"));
        assertTrue(result.source().contains("NLServices.CONFIG.reload()"));
        assertTrue(result.unresolvedApis().stream()
                .anyMatch(value -> value.contains("NLServices is used outside")));
        assertTrue(result.appliedMappings().stream()
                .noneMatch(value -> value.startsWith("MC1211_FORGE1201_LEDGER_NETWORK")));
    }

    private static MigrationProfile profile() {
        return new MigrationProfile(
                "mc-1.21.1-neoforge-to-1.20.1-forge",
                "Minecraft 1.21.1 NeoForge to Minecraft 1.20.1 Forge",
                new EnvironmentDescriptor("1.21.1", "NeoForge 21.1.x"),
                new EnvironmentDescriptor("1.20.1", "Forge 47.x"),
                21,
                17,
                List.of(),
                List.of()
        );
    }
}
