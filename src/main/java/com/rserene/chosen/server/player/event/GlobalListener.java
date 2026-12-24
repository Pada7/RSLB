package com.rserene.chosen.server.player.event;

import com.rserene.chosen.server.RSLB;
import com.rserene.chosen.server.auth.service.FloodgateAuthentication.Session;
import com.rserene.chosen.server.main.RSLBCore;
import com.rserene.chosen.server.player.HandleResult;
import io.netty.util.AttributeKey;
import java.util.logging.Level;
import org.bukkit.craftbukkit.entity.CraftPlayer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * 全局 Bukkit 事件监听器：负责玩家进出游戏时的核心流程推送。
 */
public final class GlobalListener implements Listener {
    private final RSLB plugin;
    private static final AttributeKey<Object> PLAYER = AttributeKey.valueOf("floodgate-player");
    static final AttributeKey<Session> PENDING = AttributeKey.valueOf("rslb-floodgate-session");
    private Runnable unregister;

    public GlobalListener(RSLB plugin) {
        this.plugin = plugin;
    }

    public void register() {
        this.plugin.getServer().getPluginManager().registerEvents(this, this.plugin);
        var core = (RSLBCore) plugin.getCoreAPI();
        if (plugin.getServer().getPluginManager().isPluginEnabled("floodgate")) {
            try {
                unregister = FloodgateBridge.register(core);
                plugin.getLogger().info("Floodgate 2.x 已连接，基岩服务启用状态: " + core.getPluginConfig().isFloodgateSupport());
            } catch (RuntimeException | LinkageError e) {
                plugin.getLogger().log(Level.SEVERE, "无法注册 Floodgate 2.x 握手，基岩登录将被拒绝", e);
            }
        } else if (core.getPluginConfig().isFloodgateSupport()) {
            plugin.getLogger().warning("本服未启用 Floodgate，基岩服务不可用。");
        }
    }

    public void close() {
        if (unregister != null) {
            try {
                unregister.run();
            } catch (RuntimeException | LinkageError e) {
                plugin.getLogger().log(Level.WARNING, "Floodgate hook cleanup failed", e);
            }
            unregister = null;
        }
    }

    @EventHandler
    public void onPlayerJoin(PlayerJoinEvent event) {
        var player = event.getPlayer();
        var channel = ((CraftPlayer) player).getHandle().connection.connection.channel;
        Object marker = channel.hasAttr(PLAYER) ? channel.attr(PLAYER).get() : null;
        if (marker != null || channel.hasAttr(PENDING)) {
            try {
                var core = (RSLBCore) plugin.getCoreAPI();
                var session = unregister != null && plugin.getServer().getPluginManager().isPluginEnabled("floodgate")
                    ? FloodgateBridge.consume(channel, marker, player.getUniqueId(), player.getName(), core) : null;
                if (session != null) {
                    core.getPlayerHandler().joinFloodgate(session);
                    core.getPlayerHandler().callPlayerJoinGame(player);
                    return;
                }
            } catch (RuntimeException | LinkageError e) {
                plugin.getLogger().log(Level.WARNING, "Floodgate session check failed", e);
            }
            player.kick(Component.text("Floodgate 登录记录无效，请重新连接"));
            return;
        }
        HandleResult result = this.plugin.getCoreAPI().getPlayerHandler()
                .pushPlayerJoinGame(event.getPlayer().getUniqueId(), event.getPlayer().getName());
        if (result.getType() != HandleResult.Type.KICK) {
            this.plugin.getCoreAPI().getPlayerHandler().callPlayerJoinGame(event.getPlayer());
        } else if (result.getKickMessage() != null && !result.getKickMessage().trim().isEmpty()) {
            event.getPlayer().kick(LegacyComponentSerializer.legacyAmpersand().deserialize(result.getKickMessage()));
        } else {
            event.getPlayer().kick(Component.empty());
        }
    }

    @EventHandler
    public void onPlayerQuit(PlayerQuitEvent event) {
        this.plugin.getCoreAPI().getPlayerHandler()
                .pushPlayerQuitGame(event.getPlayer().getUniqueId(), event.getPlayer().getName());
    }
}
