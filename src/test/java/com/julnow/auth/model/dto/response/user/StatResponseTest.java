package com.julnow.auth.model.dto.response.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.math.BigDecimal;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class StatResponseTest {

    @ParameterizedTest
    @CsvSource({"110,100,10.0", "100,100,0.0", "4,3,33.3", "5,3,66.7", "3,1,200.0"})
    void changeIsThePercentWithOneDecimal(long value, long before, BigDecimal change) {
        assertEquals(change, StatResponse.of(value, before).change());
    }

    @Test
    void noChangeWhenThereWasNobody() {
        assertNull(StatResponse.of(5, 0).change());
        assertNull(StatResponse.of(0, 0).change());
    }
}
