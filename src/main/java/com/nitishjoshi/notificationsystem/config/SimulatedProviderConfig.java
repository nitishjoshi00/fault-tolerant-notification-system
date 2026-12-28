package com.nitishjoshi.notificationsystem.config;

import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import com.nitishjoshi.notificationsystem.provider.ChannelProvider;
import com.nitishjoshi.notificationsystem.provider.SimulatedProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SimulatedProviderConfig {

    @Bean
    @ConditionalOnProperty(name = "app.provider.email", havingValue = "simulated")
    public ChannelProvider simulatedEmail() {
        return new SimulatedProvider(NotificationChannel.EMAIL);
    }

    @Bean
    @ConditionalOnProperty(name = "app.provider.sms", havingValue = "simulated")
    public ChannelProvider simulatedSms() {
        return new SimulatedProvider(NotificationChannel.SMS);
    }

    @Bean
    @ConditionalOnProperty(name = "app.provider.push", havingValue = "simulated")
    public ChannelProvider simulatedPush() {
        return new SimulatedProvider(NotificationChannel.PUSH);
    }
}
