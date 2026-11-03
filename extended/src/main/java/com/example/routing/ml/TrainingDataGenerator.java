package com.example.routing.ml;

import com.example.routing.domain.CardBrand;
import com.example.routing.domain.CardType;
import com.example.routing.domain.Channel;
import com.example.routing.domain.MerchantCategory;
import com.example.routing.domain.Route;
import com.example.routing.domain.Transaction;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Generates labelled routing examples in place of historical authorization data.
 *
 * <p>Each synthetic transaction is labelled with the route that maximises
 * {@code approvalRate - FEE_WEIGHT * feeRate} among the routes that can process it.
 * The approval model below stands in for what a real system would learn from its
 * authorization logs (approval rate per acquirer, segment and risk level). To train on
 * real data, replace this class with a reader that produces {@link LabeledTransaction}s
 * labelled with the best observed route.
 */
public class TrainingDataGenerator {

    /** How strongly processing cost is weighed against approval rate. */
    static final double FEE_WEIGHT = 2.0;
    /** Per-route noise on observed utility, so labels are not perfectly separable. */
    private static final double UTILITY_NOISE = 0.01;

    private static final Map<String, List<String>> COUNTRIES_BY_CURRENCY = Map.of(
            "USD", List.of("US"),
            "EUR", List.of("DE", "FR", "NL", "ES"),
            "GBP", List.of("GB"),
            "JPY", List.of("JP"),
            "CAD", List.of("CA"),
            "AUD", List.of("AU"));
    private static final List<String> ALL_COUNTRIES =
            List.of("US", "DE", "FR", "NL", "ES", "GB", "JP", "CA", "AU", "BR", "IN", "MX");
    private static final List<String> MCCS = List.of(
            "5411", "5311", "5732", "5812", "5999",   // retail & restaurants
            "4511", "7011", "3001", "4722",           // travel
            "5815", "5816", "5818", "7372",           // digital goods
            "7995", "6051", "4829",                   // high risk
            "8062", "4900", "8299");                  // other services
    private static final OffsetDateTime EPOCH = OffsetDateTime.of(2026, 1, 5, 0, 0, 0, 0, ZoneOffset.UTC);

    private final Random random;

    public TrainingDataGenerator(long seed) {
        this.random = new Random(seed);
    }

    public record LabeledTransaction(Transaction transaction, Route bestRoute) {
    }

    public List<LabeledTransaction> generate(int count) {
        List<LabeledTransaction> examples = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            Transaction tx = randomTransaction("synthetic-" + i);
            examples.add(new LabeledTransaction(tx, bestRoute(tx)));
        }
        return examples;
    }

    Transaction randomTransaction(String id) {
        CardBrand brand = pick(CardBrand.values(), 0.50, 0.30, 0.12, 0.08);
        CardType cardType = pick(CardType.values(), 0.55, 0.38, 0.07);
        Channel channel = pick(Channel.values(), 0.55, 0.25, 0.12, 0.08);
        String currency = pick(new String[]{"USD", "EUR", "GBP", "JPY", "CAD", "AUD"},
                0.55, 0.22, 0.12, 0.04, 0.04, 0.03);
        List<String> merchantCountries = COUNTRIES_BY_CURRENCY.get(currency);
        String merchantCountry = merchantCountries.get(random.nextInt(merchantCountries.size()));
        String issuerCountry = random.nextDouble() < 0.78
                ? merchantCountry
                : ALL_COUNTRIES.get(random.nextInt(ALL_COUNTRIES.size()));

        // log-normal amounts: median ~45, long tail up to the cap
        double rawAmount = Math.exp(3.8 + 1.3 * random.nextGaussian());
        BigDecimal amount = BigDecimal.valueOf(Math.max(1.0, Math.min(rawAmount, 50_000.0)))
        .setScale(2, RoundingMode.HALF_UP);

        return new Transaction(
                id,
                amount,
                currency,
                brand,
                cardType,
                issuerCountry,
                merchantCountry,
                MCCS.get(random.nextInt(MCCS.size())),
                channel,
                channel == Channel.ECOMMERCE && random.nextDouble() < 0.6,
                random.nextDouble() < 0.3,
                Math.pow(random.nextDouble(), 2.5),
                random.nextDouble() < 0.85 ? 0 : 1 + random.nextInt(4),
                EPOCH.plusMinutes(random.nextInt(7 * 24 * 60)));
    }

    Route bestRoute(Transaction tx) {
        double amount = tx.amount().doubleValue();
        Route best = null;
        double bestUtility = Double.NEGATIVE_INFINITY;
        for (Route route : Route.values()) {
            if (!route.supports(tx)) {
                continue;
            }
            double utility = approvalRate(route, tx)
                    - FEE_WEIGHT * route.feeRate(amount)
                    + UTILITY_NOISE * random.nextGaussian();
            if (utility > bestUtility) {
                bestUtility = utility;
                best = route;
            }
        }
        if (best == null) {
            throw new IllegalStateException("No eligible route for generated transaction " + tx);
        }
        return best;
    }

    /** Simulated authorization approval rate of a route for a transaction. */
    static double approvalRate(Route route, Transaction tx) {
        MerchantCategory category = tx.merchantCategory();
        double rate = switch (route) {
            case DOMESTIC_ACQUIRER -> 0.93;
            case GLOBAL_ACQUIRER -> tx.crossBorder() ? 0.90 : 0.88;
            case AMEX_DIRECT -> 0.95;
            case HIGH_RISK_ACQUIRER -> 0.84;
            case DEBIT_NETWORK -> 0.92;
        };

        // mainstream acquirers decline high-risk verticals and risky customers far more often
        boolean riskSpecialist = route == Route.HIGH_RISK_ACQUIRER;
        if (category == MerchantCategory.HIGH_RISK) {
            rate -= riskSpecialist ? 0.02 : 0.25;
        }
        rate -= tx.customerRiskScore() * (riskSpecialist ? 0.10 : 0.35);

        if (category == MerchantCategory.TRAVEL && route == Route.GLOBAL_ACQUIRER) {
            rate += 0.03;
        }
        if (category == MerchantCategory.DIGITAL_GOODS && route == Route.DOMESTIC_ACQUIRER) {
            rate -= 0.04;
        }
        if (tx.channel() == Channel.ECOMMERCE && !tx.threeDsAuthenticated()) {
            rate -= route == Route.DEBIT_NETWORK ? 0.10 : 0.04;
        }
        if (tx.channel() == Channel.RECURRING && route == Route.DEBIT_NETWORK) {
            rate -= 0.08;
        }
        if (tx.channel() == Channel.MOTO) {
            rate -= 0.03;
        }
        if (route == Route.DEBIT_NETWORK && tx.amount().doubleValue() > 5_000) {
            rate -= 0.06;
        }
        if (tx.networkToken()) {
            rate += 0.02;
        }
        if (tx.cardType() == CardType.PREPAID) {
            rate -= 0.05;
        }
        if (tx.timestampOrNow().getHour() < 6) {
            rate -= 0.02;
        }
        rate -= 0.04 * Math.min(tx.recentDeclines(), 5);
        return Math.max(0.01, Math.min(rate, 0.99));
    }

    private <T> T pick(T[] values, double... weights) {
        if (values.length != weights.length) {
            throw new IllegalArgumentException("values/weights mismatch: " + Arrays.toString(values));
        }
        double r = random.nextDouble() * Arrays.stream(weights).sum();
        for (int i = 0; i < values.length; i++) {
            r -= weights[i];
            if (r < 0) {
                return values[i];
            }
        }
        return values[values.length - 1];
    }
}
