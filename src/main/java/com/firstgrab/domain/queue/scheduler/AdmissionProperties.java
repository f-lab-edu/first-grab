package com.firstgrab.domain.queue.scheduler;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "admission")
public record AdmissionProperties(int batchSize, Duration ttl) {

    public AdmissionProperties {
        if (batchSize <= 0) {
            throw new IllegalArgumentException("입장 인원은 0보다 커야 합니다. batchSize=" + batchSize);
        }
        if (ttl == null || !ttl.isPositive()) {
            throw new IllegalArgumentException("입장 유효 시간은 0보다 커야 합니다. ttl=" + ttl);
        }
    }
}
