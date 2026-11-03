package com.example.routing.minimal;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Positive;

/**
 * A card payment that needs a processor. These five values are the only inputs of the neural network.
 *
 * @param amount      payment amount in EUR
 * @param crossBorder the card was issued in another country than the merchant's
 * @param online      online purchase (true) or in-store purchase (false)
 * @param debitCard   debit card (true) or credit card (false)
 * @param riskScore   fraud score from the merchant's risk system, 0 = safe, 1 = very risky
 */
public record PaymentRequest(
        @Positive double amount,
        boolean crossBorder,
        boolean online,
        boolean debitCard,
        @DecimalMin("0.0") @DecimalMax("1.0") double riskScore) {
}
