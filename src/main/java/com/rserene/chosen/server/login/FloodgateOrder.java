package com.rserene.chosen.server.login;

import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import java.util.function.Supplier;

/** 26.3 的 RSLB 会消费 Hello。两种插件都可能最后插入 packet_handler 之前。 */
final class FloodgateOrder {
    private static final String FLOODGATE = "floodgate_data_handler";

    private FloodgateOrder() {}

    static boolean moveBehindFloodgate(ChannelHandlerContext ctx, Supplier<ChannelHandler> replacement) {
        var pipeline = ctx.pipeline();
        var names = pipeline.names();
        if (names.indexOf(FLOODGATE) <= names.indexOf(ctx.name())) return false;
        // 在首个握手包到达时一次性调整。Floodgate 消费基岩 Hello，Java Hello 继续交给 RSLB。
        pipeline.remove(ctx.handler());
        pipeline.addAfter(FLOODGATE, ctx.name(), replacement.get());
        return true;
    }
}
