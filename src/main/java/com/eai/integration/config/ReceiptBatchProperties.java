package com.eai.integration.config;

import java.time.Duration;
import java.time.LocalTime;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("eai.batch.receipt")
public record ReceiptBatchProperties(Duration interval, int size, List<Band> bands) {

    public ReceiptBatchProperties {
        validate(interval, size);
        bands = bands == null ? List.of() : List.copyOf(bands);
    }

    public Band at(LocalTime time) {
        return bands.stream()
                .filter(band -> band.contains(time))
                .findFirst()
                .orElse(new Band(null, null, interval, size));
    }

    public record Band(LocalTime from, LocalTime to, Duration interval, int size) {

        public Band {
            validate(interval, size);
        }

        boolean contains(LocalTime time) {
            if (from.isBefore(to)) {
                return !time.isBefore(from) && time.isBefore(to);
            }
            return !time.isBefore(from) || time.isBefore(to);
        }
    }

    private static void validate(Duration interval, int size) {
        if (interval == null || interval.isZero() || interval.isNegative()) {
            throw new IllegalArgumentException("배치 실행 간격은 0보다 커야 한다: " + interval);
        }
        if (size < 1) {
            throw new IllegalArgumentException("배치 처리 건수는 1 이상이어야 한다: " + size);
        }
    }
}
