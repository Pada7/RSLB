package com.rserene.chosen.server.auth.service;

import com.rserene.chosen.server.auth.validate.ValidateAuthenticationResult;
import com.rserene.chosen.server.config.service.BaseServiceConfig;
import com.rserene.chosen.server.main.RSLBCore;
import com.rserene.chosen.server.profile.GameProfile;
import com.rserene.chosen.server.service.ServiceType;
import java.sql.SQLException;
import java.util.Map;
import java.util.UUID;

/** 仅由 Floodgate 验证过的握手创建。绑定时，命令操作的是实际使用的正版账号。 */
public final class FloodgateAuthentication extends BaseServiceAuthenticationResult {
    private FloodgateAuthentication(UUID id, String name, BaseServiceConfig service) {
        super(new GameProfile(id, name, Map.of()), service);
    }

    @Override
    public boolean isAllowed() {
        return true;
    }

    public record Session(FloodgateAuthentication source, FloodgateAuthentication account, GameProfile profile) {}

    public static final class Denied extends Exception {
        Denied(String reason) {
            super(reason);
        }
    }

    private static BaseServiceConfig require(Map<Integer, BaseServiceConfig> services, ServiceType type) throws Denied {
        return services.values().stream().filter(service -> service.getServiceType() == type).findFirst()
            .orElseThrow(() -> new Denied("服务器未启用认证服务 " + type));
    }

    private GameProfile validate(RSLBCore core, boolean assign) throws Denied {
        var result = core.getAuthHandler().getValidateAuthenticationService().checkIn(this, assign);
        if (result.getReason() != ValidateAuthenticationResult.Reason.ALLOWED) {
            throw new Denied("[" + getServiceConfig().getName() + "] " + result.getDisallowedMessage());
        }
        return result.getInGameProfile();
    }

    public static Session resolve(RSLBCore core, UUID bedrockId, String bedrockName, UUID linkedId, String linkedName)
            throws SQLException, Denied {
        var services = core.getPluginConfig().getServiceIdMap();
        var service = require(services, ServiceType.FLOODGATE);
        if (!validName(bedrockName)) {
            throw new Denied("请检查 Floodgate 的名称前缀及 replace-spaces 设置");
        }
        var source = new FloodgateAuthentication(bedrockId, bedrockName, service);
        core.getLogger().info("Floodgate " + bedrockName + " (sid=" + service.getId() + ", UUID=" + bedrockId + ")");
        GameProfile profile = source.validate(core, linkedId == null);
        var account = source;
        if (linkedId != null) {
            var official = require(services, ServiceType.OFFICIAL);
            core.getLogger().info("Floodgate linked Java (sid=" + official.getId() + ", UUID=" + linkedId + ")");
            // 绑定服务可能缓存旧名。优先使用最近一次正版登录记录，不因旧名而触发档案回收。
            String name = core.getSqlManager().getUserDataTable().getOnlineName(linkedId, official.getId());
            if (name == null) name = linkedName;
            if (!validName(name) || linkedId.version() != 4) {
                throw new Denied("无效的 Floodgate 正版绑定");
            }
            account = new FloodgateAuthentication(linkedId, name, official);
            profile = account.validate(core, true);
        }
        if (!validName(profile.getName())) {
            throw new Denied("游戏档案名称无效，请联系管理员");
        }
        return new Session(source, account, profile);
    }

    private static boolean validName(String name) {
        return name != null && !name.isEmpty() && name.length() <= 16
            && name.chars().noneMatch(c -> Character.isWhitespace(c) || Character.isISOControl(c) || c == '§');
    }
}
