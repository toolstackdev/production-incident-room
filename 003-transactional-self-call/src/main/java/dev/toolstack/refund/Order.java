package dev.toolstack.refund;

import java.math.BigDecimal;

public record Order(long id, BigDecimal amount) {
}
