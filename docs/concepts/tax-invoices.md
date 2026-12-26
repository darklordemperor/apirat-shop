# How can two simultaneous invoices get distinct numbers?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Order and payment

A completed order can receive a simulated invoice. The buyer needs the amount retained after returns and the shop needs a sequence for the year.

```mermaid
flowchart TD
    A["Completed retained purchase"] --> B["Compute included VAT"]
    B --> C["Allocate shop-year number"]
```

## How it works

[TaxInvoice.java · L31–42](../../services/order-service/src/main/java/com/apirat/shop/order/domain/model/TaxInvoice.java#L31-L42)

```java
    if (order.status() != OrderStatus.COMPLETED) {
        throw new BusinessConflictException("tax-invoice-too-early", "The customer has not received the order yet");
    }
    BigDecimal total = order.returnAccepted()
            ? order.total().subtract(order.returnRequest().refundAmount())
            : order.total();
    if (total.signum() <= 0) {
        throw new BusinessConflictException("tax-invoice-worth-nothing", "Nothing was paid for this order");
    }
    BigDecimal vat = total.multiply(VAT_PERCENT).divide(HUNDRED.add(VAT_PERCENT), 2, RoundingMode.HALF_UP);
    return new TaxInvoice(order.id(), order.shopId(), null, buyer, total.subtract(vat), vat, total, now);
}
```

The domain checks completion and a positive amount, then extracts included VAT at seven percent. Each shop and year has a counter locked in the issuing transaction.

[JdbcTaxInvoiceRepository.java · L58–69](../../services/order-service/src/main/java/com/apirat/shop/order/infrastructure/persistence/JdbcTaxInvoiceRepository.java#L58-L69)

```java
@Override
@Transactional(propagation = Propagation.MANDATORY)
public TaxInvoice issue(TaxInvoice draft, int year) {
    // Also makes the next invoice of the shop wait, so a number is only taken by an invoice that is stored
    int next = jdbcClient
            .sql("""
                    INSERT INTO tax_invoice_numbers AS n (shop_id, year, last_number) VALUES (:shopId, :year, 0)
                    ON CONFLICT (shop_id, year) DO UPDATE SET last_number = n.last_number
                    RETURNING last_number + 1
                    """)
            .param("shopId", draft.shopId())
            .param("year", year)
```

## Failure and limits

A rejected draft should consume no number. A monthly seller report uses Bangkok dates and has a size limit. This is a portfolio simulation.

## How to check

Read taxInvoicesOfAShopAreNumberedWithoutGaps in [CouponIntegrationTest](../../services/order-service/src/test/java/com/apirat/shop/order/CouponIntegrationTest.java). Check repeat issuance and concurrent numbering within the same shop.

Related · [Why does upgrading cost less than a full term?](membership.md)

---

Previous · [When does a seller receive earnings?](settlement.md) · Next · [Why does the sales dashboard differ from wallet deposits?](sales.md)
