package com.rserene.chosen.server.player.event;

import com.rserene.chosen.server.RSLB;
import com.mojang.brigadier.CommandDispatcher;
import com.rserene.chosen.server.command.commands.RootCommand;
import org.bukkit.command.CommandSender;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import com.rserene.chosen.server.util.MessageUtil;
import com.rserene.chosen.server.util.ValueUtil;
import com.rserene.chosen.server.player.PlayerHandler;
import com.rserene.chosen.server.profile.GameProfile;
import com.rserene.chosen.server.auth.service.FloodgateAuthentication;
import com.rserene.chosen.server.auth.service.FloodgateAuthentication.Denied;
import com.rserene.chosen.server.database.table.UserDataTableV3;
import com.rserene.chosen.server.main.RSLBCore;
import com.rserene.chosen.server.service.ServiceType;
import io.netty.channel.embedded.EmbeddedChannel;
import org.geysermc.floodgate.api.FloodgateApi;
import org.geysermc.floodgate.api.InstanceHolder;
import org.geysermc.floodgate.api.handshake.HandshakeData;
import org.geysermc.floodgate.api.player.FloodgatePlayer;
import org.geysermc.floodgate.util.BedrockData;
import org.geysermc.floodgate.util.LinkedPlayer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.logging.Logger;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FloodgateTest {
    private static final UUID BED = new UUID(0, 12345);
    private static final UUID JAVA = UUID.randomUUID();
    @TempDir Path folder;
    RSLBCore core;
    UserDataTableV3 users;

    @BeforeEach void setup() throws Exception {
        var plugin = mock(RSLB.class);
        when(plugin.getDataFolder()).thenReturn(folder.toFile());
        when(plugin.getLogger()).thenReturn(Logger.getAnonymousLogger());
        core = new RSLBCore(plugin);
        core.getPluginConfig().reload();
        assertFalse(core.getPluginConfig().isFloodgateSupport());
        change("config.yml", "floodgate-support: false", "floodgate-support: true");
        core.getLanguageHandler().reload();
        core.getSqlManager().init();
        users = core.getSqlManager().getUserDataTable();
    }

    void change(String file, String from, String to) throws Exception {
        var path = folder.resolve(file);
        Files.writeString(path, Files.readString(path).replace(from, to));
        core.getPluginConfig().reload();
    }

    @AfterEach void close() {
        if (core != null) core.getSqlManager().close();
    }

    FloodgateAuthentication.Session login(boolean linked) throws Exception {
        return FloodgateAuthentication.resolve(core, BED, ".Steve", linked ? JAVA : null, linked ? "Alex" : null);
    }

    @Test void separateServiceAndRenamedProfile() throws Exception {
        var original = login(false);
        assertEquals(BED, original.profile().getId());
        assertEquals(".Steve", original.profile().getName());
        assertEquals(ServiceType.FLOODGATE, original.account().getServiceConfig().getServiceType());
        assertFalse(ServiceType.FLOODGATE.isYggdrasilService());
        var second = UUID.randomUUID();
        var profiles = core.getSqlManager().getInGameProfileTable();
        profiles.insertNewData(second, "NewName");
        users.setInGameUUID(BED, 2, second);
        profiles.updateUsername(second, "NewAlias");
        var next = login(false);
        assertEquals(second, next.profile().getId());
        assertEquals("NewAlias", next.profile().getName());
        core.getPlayerHandler().joinFloodgate(next);
        assertEquals(2, core.getPlayerHandler().getPlayerOnlineProfile(second).getValue2());
        assertTrue(core.getPlayerHandler().getLoginCache().isEmpty());
        users.setInGameUUID(BED, 2, BED);
        assertEquals(BED, login(false).profile().getId());
    }

    @Test void followsOfficialMappingWithoutOverwritingBedrockProfile() throws Exception {
        login(false);
        var active = UUID.randomUUID();
        users.insertNewData(JAVA, 0, "CurrentName", active);
        core.getSqlManager().getInGameProfileTable().insertNewData(active, "Adventure");
        var linked = login(true);
        assertEquals("Adventure", linked.profile().getName());
        assertEquals(active, linked.profile().getId());
        assertEquals("CurrentName", users.getOnlineName(JAVA, 0));
        assertEquals(BED, users.getInGameUUID(BED, 2));
        core.getPlayerHandler().joinFloodgate(linked);
        assertEquals(active, core.getPlayerHandler().getInGameUUID(BED, 2));
        assertEquals(active, core.getPlayerHandler().getInGameUUID(JAVA, 0));
        assertEquals(0, core.getPlayerHandler().getPlayerOnlineProfile(active).getValue2());
        assertEquals(BED, login(false).profile().getId());
    }

    @Test void bothWhitelistsAreRequiredAndNamesCannotClaimAccess() throws Exception {
        change("services/floodgate.yml", "whitelist: false", "whitelist: true");
        change("services/official.yml", "whitelist: false", "whitelist: true");
        var pending = core.getCacheWhitelistHandler().getCachedWhitelist();
        pending.add(".steve");
        pending.add("alex");
        assertThrows(Denied.class, () -> login(false));
        assertThrows(Denied.class, () -> login(true));
        assertFalse(users.dataExists(JAVA, 0));
        assertNull(users.getInGameUUID(BED, 2));
        users.setWhitelist(BED, 2, true);
        assertThrows(Denied.class, () -> login(true));
        users.setWhitelist(JAVA, 0, true);
        assertEquals(JAVA, login(true).profile().getId());
        assertEquals(2, pending.size());
        users.setWhitelist(BED, 2, false);
        assertThrows(Denied.class, () -> login(true));
    }

    private HandshakeData handshake(EmbeddedChannel channel) {
        var data = mock(HandshakeData.class);
        when(data.isFloodgatePlayer()).thenReturn(true);
        when(data.getJavaUniqueId()).thenReturn(BED);
        when(data.getJavaUsername()).thenReturn(".Steve");
        when(data.getCorrectUniqueId()).thenReturn(BED);
        when(data.getCorrectUsername()).thenReturn(".Steve");
        when(data.getChannel()).thenReturn(channel);
        when(data.getBedrockData()).thenReturn(BedrockData.of("1", "Steve", "12345", 1, "zh", 0, 0, "127.0.0.1", 0, ""));
        return data;
    }

    @Test void sessionIsSingleUseAndBoundToConnectionAndProfile() throws Exception {
        var channel = new EmbeddedChannel();
        var other = new EmbeddedChannel();
        try (var holder = mockStatic(InstanceHolder.class)) {
            var api = mock(FloodgateApi.class);
            holder.when(InstanceHolder::getApi).thenReturn(api);
            when(api.createJavaPlayerId(12345L)).thenReturn(BED);
            var player = mock(FloodgatePlayer.class);
            when(api.getPlayer(BED)).thenReturn(player);
            when(player.getJavaUniqueId()).thenReturn(BED);
            when(player.getCorrectUniqueId()).thenReturn(BED);
            when(player.getCorrectUsername()).thenReturn("Alias");
            login(false);
            core.getSqlManager().getInGameProfileTable().updateUsername(BED, "Alias");
            var data = handshake(channel);
            FloodgateBridge.handle(core, data);
            verify(data).setLinkedPlayer(argThat(link -> link.getJavaUsername().equals("Alias")
                && link.getJavaUniqueId().equals(BED) && link.getBedrockId().equals(BED)));
            assertNull(FloodgateBridge.consume(other, player, BED, "Alias", core));
            assertNotNull(FloodgateBridge.consume(channel, player, BED, "Alias", core));
            assertNull(FloodgateBridge.consume(channel, player, BED, "Alias", core));
            FloodgateBridge.handle(core, data);
            assertNull(FloodgateBridge.consume(channel, player, JAVA, "Alias", core));
            FloodgateBridge.handle(core, data);
            assertNull(FloodgateBridge.consume(channel, mock(FloodgatePlayer.class), BED, "Alias", core));
        } finally {
            channel.finishAndReleaseAll();
            other.finishAndReleaseAll();
        }
    }

    @Test void handshakeRejectsInvalidLinkAndHonorsExistingDenial() throws Exception {
        var channel = new EmbeddedChannel();
        try (var holder = mockStatic(InstanceHolder.class)) {
            var api = mock(FloodgateApi.class);
            holder.when(InstanceHolder::getApi).thenReturn(api);
            when(api.createJavaPlayerId(12345L)).thenReturn(BED);
            var data = handshake(channel);
            when(data.getLinkedPlayer()).thenReturn(LinkedPlayer.of("Alex", JAVA, new UUID(0, 12346)));
            FloodgateBridge.handle(core, data);
            verify(data).setDisconnectReason(anyString());
            assertFalse(users.dataExists(BED, 2));
            var blocked = handshake(channel);
            when(blocked.shouldDisconnect()).thenReturn(true);
            FloodgateBridge.handle(core, blocked);
            verify(blocked, never()).setLinkedPlayer(any());
            assertFalse(users.dataExists(BED, 2));
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test void linkedHandshakeRedirectsToActiveProfileAndChecksWhitelistBeforeJoin() throws Exception {
        var channel = new EmbeddedChannel();
        try (var holder = mockStatic(InstanceHolder.class)) {
            var api = mock(FloodgateApi.class);
            holder.when(InstanceHolder::getApi).thenReturn(api);
            when(api.createJavaPlayerId(12345L)).thenReturn(BED);
            var active = UUID.randomUUID();
            users.insertNewData(JAVA, 0, "Alex", active);
            core.getSqlManager().getInGameProfileTable().insertNewData(active, "Shared");
            change("services/floodgate.yml", "whitelist: false", "whitelist: true");
            var data = handshake(channel);
            when(data.getLinkedPlayer()).thenReturn(LinkedPlayer.of("Alex", JAVA, BED));
            when(data.getCorrectUniqueId()).thenReturn(JAVA);
            when(data.getCorrectUsername()).thenReturn("Alex");
            FloodgateBridge.handle(core, data);
            verify(data).setDisconnectReason(anyString());
            assertFalse(channel.hasAttr(GlobalListener.PENDING));
            users.setWhitelist(BED, 2, true);
            FloodgateBridge.handle(core, data);
            verify(data).setLinkedPlayer(argThat(link -> link.getJavaUniqueId().equals(active)
                && link.getJavaUsername().equals("Shared") && link.getBedrockId().equals(BED)));
            assertEquals(JAVA, channel.attr(GlobalListener.PENDING).get().account().getResponse().getId());
            assertNull(users.getInGameUUID(BED, 2));
        } finally {
            channel.finishAndReleaseAll();
        }
    }

    @Test void linkCommandNeedsBothConfirmationsAndCorrectCode() throws Exception {
        var source = mock(Player.class);
        var target = mock(Player.class);
        when(source.hasPermission(anyString())).thenReturn(true);
        when(target.hasPermission(anyString())).thenReturn(true);
        when(source.getUniqueId()).thenReturn(BED);
        when(source.getName()).thenReturn(".Steve");
        when(target.getUniqueId()).thenReturn(JAVA);
        when(target.getName()).thenReturn("Alex");
        var players = core.getPlayerHandler();
        players.joinFloodgate(login(false));
        users.insertNewData(JAVA, 0, "Alex", JAVA);
        core.getSqlManager().getInGameProfileTable().insertNewData(JAVA, "Alex");
        players.getLoginCache().put(JAVA, new PlayerHandler.Entry(new GameProfile(JAVA, "Alex", java.util.Map.of()),
            core.getPluginConfig().getServiceIdMap().get(0), System.currentTimeMillis()));
        players.pushPlayerJoinGame(JAVA, "Alex");
        var commands = core.getCommandHandler();
        commands.init();
        var dispatcher = new CommandDispatcher<CommandSender>();
        dispatcher.register(new RootCommand(commands).register(commands.literal("rslb")));
        try (var bukkit = mockStatic(Bukkit.class);
             var utils = mockStatic(ValueUtil.class, CALLS_REAL_METHODS);
             var messages = mockStatic(MessageUtil.class)) {
            bukkit.when(() -> Bukkit.getPlayer(JAVA)).thenReturn(target);
            utils.when(ValueUtil::generateLinkCode).thenReturn("123456");
            dispatcher.execute("rslb link to " + JAVA, source);
            dispatcher.execute("rslb confirm", source);
            dispatcher.execute("rslb link accept .Steve", target);
            dispatcher.execute("rslb confirm", target);
            dispatcher.execute("rslb link code " + JAVA + " 000000", source);
            assertEquals(BED, users.getInGameUUID(BED, 2));
            dispatcher.execute("rslb link code " + JAVA + " 123456", source);
            assertEquals(JAVA, login(false).profile().getId());
        }
    }

    @Test void adminCommandsOperateOnFloodgateAccount() throws Exception {
        change("services/floodgate.yml", "whitelist: false", "whitelist: true");
        assertThrows(Denied.class, () -> login(false));
        var sender = mock(CommandSender.class);
        when(sender.hasPermission(anyString())).thenReturn(true);
        var commands = core.getCommandHandler();
        commands.init();
        var dispatcher = new CommandDispatcher<CommandSender>();
        dispatcher.register(new RootCommand(commands).register(commands.literal("rslb")));
        try (var bukkit = mockStatic(Bukkit.class)) {
            dispatcher.execute("rslb whitelist specific add 2 " + BED, sender);
            assertEquals(BED, login(false).profile().getId());
            dispatcher.execute("rslb profile create NewSlot", sender);
            dispatcher.execute("rslb profile set NewSlot 2 " + BED, sender);
            dispatcher.execute("rslb confirm", sender);
            assertEquals("NewSlot", login(false).profile().getName());
            dispatcher.execute("rslb rename SecondSlot NewSlot", sender);
            dispatcher.execute("rslb confirm", sender);
            assertEquals("SecondSlot", login(false).profile().getName());
            dispatcher.execute("rslb whitelist specific remove 2 " + BED, sender);
            assertThrows(Denied.class, () -> login(false));
        }
    }

    @Test void ambiguousAccountNamesRequireUuid() throws Exception {
        login(false);
        assertEquals(BED, users.getOnlineUUID(".steve", 2));
        users.insertNewData(new UUID(0, 54321), 2, ".STEVE", null);
        assertNull(users.getOnlineUUID(".steve", 2));
    }

    @Test void conflictingIdDisablesOnlyFloodgate() throws Exception {
        change("services/floodgate.yml", "id: 2", "id: 0");
        assertThrows(Denied.class, () -> login(false));
        assertEquals(ServiceType.OFFICIAL, core.getPluginConfig().getServiceIdMap().get(0).getServiceType());
    }

    @Test void disabledAndMissingServicesDeny() throws Exception {
        change("services/official.yml", "serviceType: OFFICIAL", "serviceType: INVALID");
        assertThrows(Denied.class, () -> login(true));
        assertEquals(BED, login(false).profile().getId());
        change("config.yml", "floodgate-support: true", "floodgate-support: false");
        assertThrows(Denied.class, () -> login(false));
    }
}
