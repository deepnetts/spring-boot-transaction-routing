package com.example.routing.domain;

/** How the transaction was initiated. */
public enum Channel {
    /** Card-not-present online checkout. */
    ECOMMERCE,
    /** Card-present terminal transaction. */
    POS,
    /** Merchant-initiated subscription / stored-credential charge. */
    RECURRING,
    /** Mail order / telephone order. */
    MOTO
}
