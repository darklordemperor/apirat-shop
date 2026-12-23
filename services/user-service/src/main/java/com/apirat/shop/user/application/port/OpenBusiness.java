package com.apirat.shop.user.application.port;

import java.math.BigDecimal;

/** What other services still have to do with the user of the current request. */
public interface OpenBusiness {

    /** Orders that are not delivered yet, or for which money has to go back. */
    int countOpenOrders();

    /** Money that the user can still spend. */
    BigDecimal walletBalance();

    class OpenBusinessUnknownException extends RuntimeException {

        public OpenBusinessUnknownException(Throwable cause) {
            super("Another service is temporarily unavailable", cause);
        }
    }
}
