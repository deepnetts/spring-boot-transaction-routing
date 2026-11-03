package com.example.routing.domain;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;

import java.math.BigDecimal;
import java.time.OffsetDateTime;

/**
 * A card authorization request to be routed. Fields mirror the attributes
 * commonly available at authorization time (ISO 8583 / gateway APIs).
 *
 * @param transactionId        caller reference, echoed back in the decision
 * @param amount               transaction amount in major units of {@code currency}
 * @param currency             ISO 4217 alphabetic code
 * @param cardBrand            card network
 * @param cardType             funding source
 * @param issuerCountry        ISO 3166 alpha-2 country of the issuing bank (from BIN lookup)
 * @param merchantCountry      ISO 3166 alpha-2 country of the merchant
 * @param mcc                  4-digit merchant category code
 * @param channel              how the payment was initiated
 * @param threeDsAuthenticated whether the cardholder passed 3-D Secure
 * @param networkToken         whether a network token is used instead of the PAN
 * @param customerRiskScore    fraud score from the upstream risk engine, 0 (safe) to 1 (risky)
 * @param recentDeclines       declines for this card in the last 24h
 * @param timestamp            transaction time; defaults to now
 */
public record Transaction(
        String transactionId,
        @NotNull @Positive BigDecimal amount,
        @NotNull @Pattern(regexp = "[A-Z]{3}") String currency,
        @NotNull CardBrand cardBrand,
        @NotNull CardType cardType,
        @NotNull @Pattern(regexp = "[A-Z]{2}") String issuerCountry,
        @NotNull @Pattern(regexp = "[A-Z]{2}") String merchantCountry,
        @NotNull @Pattern(regexp = "\\d{4}") String mcc,
        @NotNull Channel channel,
        Boolean threeDsAuthenticated,
        Boolean networkToken,
        @DecimalMin("0.0") @DecimalMax("1.0") Double customerRiskScore,
        @Min(0) Integer recentDeclines,
        OffsetDateTime timestamp) {

    /** Optional signals default to their neutral value when the caller does not send them. */
    public Transaction {
        threeDsAuthenticated = threeDsAuthenticated != null && threeDsAuthenticated;
        networkToken = networkToken != null && networkToken;
        customerRiskScore = customerRiskScore != null ? customerRiskScore : 0.0;
        recentDeclines = recentDeclines != null ? recentDeclines : 0;
    }

    public boolean crossBorder() {
        return !issuerCountry.equals(merchantCountry);
    }

    public MerchantCategory merchantCategory() {
        return MerchantCategory.fromMcc(mcc);
    }

    public OffsetDateTime timestampOrNow() {
        return timestamp != null ? timestamp : OffsetDateTime.now();
    }
}
