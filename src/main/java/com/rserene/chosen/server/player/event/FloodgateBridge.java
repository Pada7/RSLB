package com.rserene.chosen.server.player.event;

import com.rserene.chosen.server.auth.service.FloodgateAuthentication;
import com.rserene.chosen.server.auth.service.FloodgateAuthentication.Session;
import com.rserene.chosen.server.main.RSLBCore;
import io.netty.channel.Channel;
import static com.rserene.chosen.server.player.event.GlobalListener.PENDING;
import java.util.UUID;
import java.util.logging.Level;
import org.geysermc.floodgate.api.FloodgateApi;
import org.geysermc.floodgate.api.InstanceHolder;
import org.geysermc.floodgate.api.handshake.HandshakeData;
import org.geysermc.floodgate.api.player.FloodgatePlayer;
import org.geysermc.floodgate.util.BedrockData;
import org.geysermc.floodgate.util.LinkedPlayer;

/** 隔离可选 API。Floodgate 2.x 的握手回调发生在生成 Bukkit 档案之前。 */
@SuppressWarnings("deprecation")
final class FloodgateBridge {
    static Runnable register(RSLBCore core) {
        var handlers = InstanceHolder.getHandshakeHandlers();
        int id = handlers.addHandshakeHandler(data -> handle(core, data));
        if (id < 0) throw new IllegalStateException("Floodgate handshake registration failed");
        return () -> handlers.removeHandshakeHandler(id);
    }

    static void handle(RSLBCore core, HandshakeData data) {
        if (!data.isFloodgatePlayer() || data.shouldDisconnect()) return;
        try {
            var bedrock = data.getBedrockData();
            var linked = data.getLinkedPlayer();
            UUID id = data.getJavaUniqueId();
            if (bedrock == null || bedrock.getDataLength() != BedrockData.EXPECTED_LENGTH
                    || bedrock.isFromProxy() || bedrock.hasPlayerLink()
                    || !FloodgateApi.getInstance().createJavaPlayerId(Long.parseLong(bedrock.getXuid())).equals(id)
                    || (linked != null && (!id.equals(linked.getBedrockId()) || linked.getJavaUniqueId() == null))) {
                data.setDisconnectReason("无法核对本服 Floodgate 身份或绑定信息");
                return;
            }
            var session = FloodgateAuthentication.resolve(core, id, data.getJavaUsername(),
                linked == null ? null : linked.getJavaUniqueId(),
                linked == null ? null : linked.getJavaUsername());
            var profile = session.profile();
            if (!profile.getId().equals(data.getCorrectUniqueId()) || !profile.getName().equals(data.getCorrectUsername())) {
                // 只改本次连接的投递目标，不调用 PlayerLink 写入或解除真实绑定。
                data.setLinkedPlayer(LinkedPlayer.of(profile.getName(), profile.getId(), id));
            }
            data.getChannel().attr(PENDING).set(session);
        } catch (FloodgateAuthentication.Denied e) {
            data.setDisconnectReason(e.getMessage().replace('&', '§'));
        } catch (Exception | LinkageError e) {
            core.getLogger().log(Level.WARNING, "Floodgate authentication failed", e);
            data.setDisconnectReason("基岩版认证失败，请联系管理员");
        }
    }

    static Session consume(Channel channel, Object marker, UUID id, String name, RSLBCore core) {
        var session = channel.attr(PENDING).getAndSet(null);
        if (session == null || !(marker instanceof FloodgatePlayer player)) return null;
        var services = core.getPluginConfig().getServiceIdMap();
        var source = session.source();
        var account = session.account();
        UUID original = source.getResponse().getId();
        if (services.get(source.getServiceConfig().getId()) != source.getServiceConfig()
                || services.get(account.getServiceConfig().getId()) != account.getServiceConfig()
                || FloodgateApi.getInstance().getPlayer(original) != player
                || !original.equals(player.getJavaUniqueId())
                || !id.equals(player.getCorrectUniqueId()) || !name.equals(player.getCorrectUsername())
                || !id.equals(session.profile().getId()) || !name.equals(session.profile().getName())) {
            return null;
        }
        return session;
    }
}
