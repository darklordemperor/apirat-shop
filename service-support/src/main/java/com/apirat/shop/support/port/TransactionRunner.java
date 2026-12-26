package com.apirat.shop.support.port;

import java.util.function.Supplier;

/**
 * Lets use cases define transaction boundaries without depending on Spring.
 */
public interface TransactionRunner {

    <T> T inTransaction(Supplier<T> work);
}
