package com.rserene.chosen.server.login;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FloodgateOrderTest {
    @Test void eitherInjectionOrderKeepsJavaInterception() {
        for (boolean floodgateFirst : List.of(true, false)) {
            for (boolean bedrock : List.of(true, false)) {
                var channel = new EmbeddedChannel();
                var calls = new ArrayList<String>();
                class Interceptor extends ChannelInboundHandlerAdapter {
                    boolean first = true;

                    @Override public void channelRead(ChannelHandlerContext ctx, Object msg) {
                        if (first) {
                            first = false;
                            if (FloodgateOrder.moveBehindFloodgate(ctx, Interceptor::new)) {
                                ctx.fireChannelRead(msg);
                                return;
                            }
                        }
                        calls.add("rslb-" + msg);
                        if (!"hello".equals(msg)) ctx.fireChannelRead(msg);
                    }
                }
                var floodgate = new ChannelInboundHandlerAdapter() {
                    @Override public void channelRead(ChannelHandlerContext ctx, Object msg) {
                        calls.add("fg-" + msg);
                        if (!bedrock) ctx.pipeline().remove(this);
                        if (!"hello".equals(msg)) ctx.fireChannelRead(msg);
                    }
                };
                try {
                    var pipe = channel.pipeline();
                    pipe.addLast("rslb", new Interceptor());
                    if (floodgateFirst) pipe.addFirst("floodgate_data_handler", floodgate);
                    else pipe.addLast("floodgate_data_handler", floodgate);
                    channel.writeInbound("handshake", "hello");
                    assertEquals("handshake", channel.readInbound());
                    assertNull(channel.readInbound());
                    assertEquals(List.of("fg-handshake", "rslb-handshake", bedrock ? "fg-hello" : "rslb-hello"), calls);
                } finally {
                    channel.finishAndReleaseAll();
                }
            }
        }
    }
}
