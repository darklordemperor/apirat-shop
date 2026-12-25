# Can someone pack parcels without seeing sales?

[README](../../README.md#learning-guides) · [Walkthrough](../concepts.md#guide-index) · Boundaries and access

A shop owner delegates a permission to an invited account. On seller paths a service can act on the owner’s data while retaining the identity of the staff member.

```mermaid
flowchart TD
    A["Accepted invitation"] --> B["Replicated permissions"]
    B --> C["Scoped seller request"]
```

## How it works

[ShopStaffFilter.java · L76–85](../../service-support/src/main/java/com/apirat/shop/support/staff/ShopStaffFilter.java#L76-L85)

```java
        .claims(claims -> {
            claims.putAll(jwt.getClaims());
            claims.put(ACTOR, jwt.getSubject());
            claims.put("sub", membership.ownerKeycloakSub());
        })
        .build();
// Nothing else the person may do comes along
return new JwtAuthenticationToken(
        ofOwner,
        with(List.of(new SimpleGrantedAuthority(STAFF)), membership.permissions()),
```

The filter builds a scoped identity from membership. The test switches permissions and checks orders, reports and coupons independently. Staff do not inherit the full SELLER role.

[ShopStaffAccessTest.java · L47–57](../../services/order-service/src/test/java/com/apirat/shop/order/ShopStaffAccessTest.java#L47-L57)

```java
void staffDoOnlyWhatTheOwnerAllows() throws Exception {
    expect(ORDERS, "CUSTOMER", 403);
    change(1, ShopPermission.ORDERS);
    awaitStatus(ORDERS, 200);
    expect(SALES, "CUSTOMER", 403);
    expect(COUPONS, "CUSTOMER", 403);

    change(2, ShopPermission.REPORTS, ShopPermission.COUPONS);
    awaitStatus(COUPONS, 200);
    expect(SALES, "CUSTOMER", 200);
    expect(ORDERS, "CUSTOMER", 403);
```

## Failure and limits

Membership reaches other services by event. A change may take time to arrive. Owner-only settings should still require the owner.

## How to check

Read the awaitStatus calls and the following 403 assertions. They show which actions stop working after a permission change.

Related · [Why must a customer settle open business before leaving?](account-deletion.md)

---

Previous · [When does an approved seller get a shop?](seller-approval.md) · Next · [What happens to orders when a seller is blocked?](moderation.md)
