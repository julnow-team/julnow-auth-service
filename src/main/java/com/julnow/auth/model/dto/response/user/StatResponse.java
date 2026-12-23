package com.julnow.auth.model.dto.response.user;

import java.math.BigDecimal;
import java.math.RoundingMode;

// change is the percent against 30 days ago, null when there was nobody then
public record StatResponse(
        long value,
        BigDecimal change) {

    public static StatResponse of(long value, long before) {
        if (before == 0) {
            return new StatResponse(value, null);
        }
        BigDecimal change = BigDecimal.valueOf((value - before) * 100)
                .divide(BigDecimal.valueOf(before), 1, RoundingMode.HALF_UP);
        return new StatResponse(value, change);
    }
}
