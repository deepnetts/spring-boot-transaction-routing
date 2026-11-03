package com.example.routing.domain;

import java.util.Set;

/**
 * Coarse grouping of ISO 18245 merchant category codes (MCC) into the segments
 * that matter for routing: acquirers price and approve these groups differently.
 */
public enum MerchantCategory {
    RETAIL, TRAVEL, DIGITAL_GOODS, HIGH_RISK, OTHER;

    private static final Set<Integer> HIGH_RISK_MCCS = Set.of(
            4829, // money transfer
            5967, // direct marketing - inbound telemarketing
            6051, // quasi-cash / crypto
            7273, // dating services
            7995  // gambling
    );
    private static final Set<Integer> DIGITAL_MCCS = Set.of(4816, 5815, 5816, 5817, 5818, 7372);
    private static final Set<Integer> TRAVEL_MCCS = Set.of(4111, 4121, 4411, 4511, 4722, 7011, 7512);

    public static MerchantCategory fromMcc(String mcc) {
        int code = Integer.parseInt(mcc);
        if (HIGH_RISK_MCCS.contains(code)) {
            return HIGH_RISK;
        }
        if (DIGITAL_MCCS.contains(code)) {
            return DIGITAL_GOODS;
        }
        // 3000-3999 are airline, car rental and hotel chain codes
        if (TRAVEL_MCCS.contains(code) || (code >= 3000 && code <= 3999)) {
            return TRAVEL;
        }
        if (code >= 5200 && code <= 5999) {
            return RETAIL;
        }
        return OTHER;
    }
}
