package com.apirat.shop.support.port;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/** Where the records of this service differ from those of another one. Nobody corrects them automatically. */
public interface BookDifferences {

    /**
     * Replaces what was found about these checkouts before: a difference that is gone needs nobody any more. One that
     * an admin settled stays settled while it is the same. Call it in a transaction.
     */
    void replace(Collection<UUID> checkoutIds, List<Difference> found, Instant now);

    /**
     * {@code referenceId} is the order, or the checkout or the variant when it is not about one order. {@code expected}
     * and {@code found} are null for nothing.
     */
    record Difference(UUID checkoutId, String kind, UUID referenceId, String expected, String found) {

        public static Difference ofAmounts(
                UUID checkoutId, String kind, UUID referenceId, BigDecimal expected, BigDecimal found) {
            return new Difference(checkoutId, kind, referenceId, text(expected), text(found));
        }

        private static String text(BigDecimal amount) {
            return amount == null ? null : amount.toPlainString();
        }
    }
}
