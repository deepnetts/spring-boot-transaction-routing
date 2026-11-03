package com.example.routing.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

import static com.example.routing.domain.CardBrand.AMEX;
import static com.example.routing.domain.CardBrand.DISCOVER;
import static com.example.routing.domain.CardBrand.MASTERCARD;
import static com.example.routing.domain.CardBrand.VISA;

/**
 * Processing routes (acquirers / networks) a transaction can be sent to, with the
 * static capabilities and pricing that decide whether a route is eligible.
 * The declaration order is the order of the neural network's output neurons.
 */
public enum Route {
    DOMESTIC_ACQUIRER("Domestic acquirer",
            EnumSet.of(VISA, MASTERCARD, DISCOVER), EnumSet.allOf(CardType.class),
            Set.of("USD", "EUR", "GBP"), true, 50_000, 150, "0.10"),
    GLOBAL_ACQUIRER("Global multi-currency acquirer",
            EnumSet.allOf(CardBrand.class), EnumSet.allOf(CardType.class),
            Set.of(), false, 100_000, 290, "0.30"),
    AMEX_DIRECT("American Express direct",
            EnumSet.of(AMEX), EnumSet.allOf(CardType.class),
            Set.of(), false, 100_000, 250, "0.15"),
    HIGH_RISK_ACQUIRER("High-risk specialist acquirer",
            EnumSet.of(VISA, MASTERCARD), EnumSet.allOf(CardType.class),
            Set.of(), false, 10_000, 450, "0.35"),
    DEBIT_NETWORK("Unregulated PIN-less debit network",
            EnumSet.of(VISA, MASTERCARD, DISCOVER), EnumSet.of(CardType.DEBIT),
            Set.of("USD"), true, 10_000, 50, "0.22");

    private final String description;
    private final Set<CardBrand> brands;
    private final Set<CardType> cardTypes;
    /** Empty means any currency. */
    private final Set<String> currencies;
    private final boolean domesticOnly;
    private final BigDecimal maxAmount;
    private final int feeBasisPoints;
    private final BigDecimal fixedFee;

    Route(String description, Set<CardBrand> brands, Set<CardType> cardTypes, Set<String> currencies,
          boolean domesticOnly, long maxAmount, int feeBasisPoints, String fixedFee) {
        this.description = description;
        this.brands = brands;
        this.cardTypes = cardTypes;
        this.currencies = currencies;
        this.domesticOnly = domesticOnly;
        this.maxAmount = BigDecimal.valueOf(maxAmount);
        this.feeBasisPoints = feeBasisPoints;
        this.fixedFee = new BigDecimal(fixedFee);
    }

    /** Returns why this route cannot process the transaction, or empty if it can. */
    public Optional<String> ineligibilityReason(Transaction tx) {
        if (!brands.contains(tx.cardBrand())) {
            return Optional.of("card brand " + tx.cardBrand() + " not supported");
        }
        if (!cardTypes.contains(tx.cardType())) {
            return Optional.of("card type " + tx.cardType() + " not supported");
        }
        if (!currencies.isEmpty() && !currencies.contains(tx.currency())) {
            return Optional.of("currency " + tx.currency() + " not supported");
        }
        if (domesticOnly && tx.crossBorder()) {
            return Optional.of("cross-border transactions not supported");
        }
        if (tx.amount().compareTo(maxAmount) > 0) {
            return Optional.of("amount exceeds route limit of " + maxAmount);
        }
        return Optional.empty();
    }

    public boolean supports(Transaction tx) {
        return ineligibilityReason(tx).isEmpty();
    }

    public BigDecimal estimatedFee(BigDecimal amount) {
        return amount.multiply(BigDecimal.valueOf(feeBasisPoints, 4))
                .add(fixedFee)
                .setScale(2, RoundingMode.HALF_UP);
    }

    /** Fee as a fraction of the amount, used when comparing route economics. */
    public double feeRate(double amount) {
        return feeBasisPoints / 10_000.0 + fixedFee.doubleValue() / amount;
    }

    public String description() {
        return description;
    }

    public Set<CardBrand> brands() {
        return brands;
    }

    public Set<CardType> cardTypes() {
        return cardTypes;
    }

    public Set<String> currencies() {
        return currencies;
    }

    public boolean domesticOnly() {
        return domesticOnly;
    }

    public BigDecimal maxAmount() {
        return maxAmount;
    }

    public int feeBasisPoints() {
        return feeBasisPoints;
    }

    public BigDecimal fixedFee() {
        return fixedFee;
    }
}
