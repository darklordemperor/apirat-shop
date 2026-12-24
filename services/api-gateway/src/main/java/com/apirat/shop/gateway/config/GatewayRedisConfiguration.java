package com.apirat.shop.gateway.config;

import io.lettuce.core.ClientOptions;
import io.lettuce.core.SocketOptions;
import io.lettuce.core.resource.Delay;
import io.lettuce.core.resource.EpollProvider;
import java.time.Duration;
import org.springframework.boot.data.redis.autoconfigure.ClientResourcesBuilderCustomizer;
import org.springframework.boot.data.redis.autoconfigure.LettuceClientOptionsBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * What happens while Redis is gone. With a standby (compose.ha.yaml) that takes some seconds: connecting again asks the
 * sentinels for the new address.
 */
@Configuration
public class GatewayRedisConfiguration {

    @Bean
    public LettuceClientOptionsBuilderCustomizer giveUpOnRedisSoon() {
        SocketOptions.Builder socket = SocketOptions.builder().connectTimeout(Duration.ofSeconds(1));
        if (EpollProvider.isAvailable()) { // Not on Windows
            // A computer that is gone does not close its connections
            socket.tcpUserTimeout(SocketOptions.TcpUserTimeoutOptions.builder()
                    .enable()
                    .tcpUserTimeout(Duration.ofSeconds(3))
                    .build());
        }
        return options -> options
                // Requests do not wait until it is back: visitors need no session
                .disconnectedBehavior(ClientOptions.DisconnectedBehavior.REJECT_COMMANDS)
                .socketOptions(socket.build());
    }

    /** Otherwise it waits longer after every attempt, up to half a minute. */
    @Bean
    public ClientResourcesBuilderCustomizer lookForRedisOften() {
        return resources -> resources.reconnectDelay(Delay.constant(Duration.ofMillis(500)));
    }
}
