package com.firstgrab.global.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.core.script.RedisScript;

import java.util.List;

@Configuration
public class RedisScriptConfig {

    @Bean
    public RedisScript<Long> orderReserveScript() {
        return RedisScript.of(new ClassPathResource("scripts/order_reserve.lua"), Long.class);
    }

    @Bean
    public RedisScript<Long> orderReleaseScript() {
        return RedisScript.of(new ClassPathResource("scripts/order_release.lua"), Long.class);
    }

    @Bean
    public RedisScript<List> queueStatusScript() {
        return RedisScript.of(new ClassPathResource("scripts/queue_status.lua"), List.class);
    }

    @Bean
    public RedisScript<List> queueEnterScript() {
        return RedisScript.of(new ClassPathResource("scripts/queue_enter.lua"), List.class);
    }

    @Bean
    public RedisScript<Long> queueAdmitScript() {
        return RedisScript.of(new ClassPathResource("scripts/queue_admit.lua"), Long.class);
    }
}
