package com.apirat.shop.order.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

class CouponTest {

    private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");
    private static final UUID SHOP_A = UUID.randomUUID();
    private static final UUID SHOP_B = UUID.randomUUID();

    @Test
    void computesFixedPercentAndCappedDiscounts() {
        List<ShopLines> cart = List.of(shop(SHOP_A, "199.99", "40", false));
        assertThat(platform("FIX", CouponType.PRODUCT, DiscountKind.FIXED, "50").discountFor(cart))
                .isEqualByComparingTo("50");
        assertThat(platform("PCT", CouponType.PRODUCT, DiscountKind.PERCENT, "15")
                        .discountFor(cart))
                .isEqualByComparingTo("30.00");
        assertThat(new Terms().percent("50").max("20").platform("CAP").discountFor(cart))
                .isEqualByComparingTo("20");
        // A coupon never gives money back
        assertThat(platform("BIG", CouponType.SHIPPING, DiscountKind.FIXED, "500")
                        .discountFor(cart))
                .isEqualByComparingTo("40");
    }

    @Test
    void nothingIsSplitWhenThereIsNothingToReduce() {
        Coupon shipping = platform("SHIP", CouponType.SHIPPING, DiscountKind.FIXED, "50");
        assertThat(shipping.allocate(List.of(shop(SHOP_A, "100", "0", false)))).isEmpty();
    }

    @Test
    void theQuotaOfAMonthNeverFallsBelowZero() {
        Membership silver = new Membership(MemberTier.SILVER, 5, NOW, NOW.plusSeconds(1));
        assertThat(MemberBenefits.of(silver, 2)).isEqualTo(new MemberBenefits(MemberTier.SILVER, 3));
        assertThat(MemberBenefits.of(silver, 6).memberCouponsLeft()).isZero();
    }

    @Test
    void explainsEveryReasonACouponCannotBeUsed() {
        List<ShopLines> oneShop = List.of(shop(SHOP_A, "100", "0", false));
        List<ShopLines> twoShops = List.of(oneShop.getFirst(), shop(SHOP_B, "50", "10", true));

        assertThat(reason(new Terms().inactive().platform("C"), oneShop, null)).isEqualTo(CouponRejection.INACTIVE);
        assertThat(reason(new Terms().starts(NOW.plusMillis(1)).platform("C"), oneShop, null))
                .isEqualTo(CouponRejection.NOT_STARTED);
        assertThat(reason(new Terms().starts(NOW).platform("C"), oneShop, null)).isNull();
        assertThat(reason(new Terms().expires(NOW).platform("C"), oneShop, null))
                .isEqualTo(CouponRejection.EXPIRED);
        assertThat(reason(new Terms().usedUp().platform("C"), oneShop, null)).isEqualTo(CouponRejection.USED_UP);
        assertThat(reason(new Terms().shop("C", SHOP_B), oneShop, null)).isEqualTo(CouponRejection.OTHER_SHOP);
        assertThat(reason(new Terms().shop("C", SHOP_A), twoShops, null)).isEqualTo(CouponRejection.OTHER_SHOP);
        assertThat(reason(new Terms().shop("C", SHOP_A), oneShop, null)).isNull();
        assertThat(reason(new Terms().mall("C"), oneShop, null)).isEqualTo(CouponRejection.MALL_ONLY);
        assertThat(reason(new Terms().minSpend("150.01").platform("C"), twoShops, null))
                .isEqualTo(CouponRejection.MIN_SPEND);
        assertThat(reason(new Terms().minSpend("150").platform("C"), twoShops, null))
                .isNull();
        assertThat(reason(platform("C", CouponType.SHIPPING, DiscountKind.FIXED, "10"), oneShop, null))
                .isEqualTo(CouponRejection.NOTHING_TO_DISCOUNT);

        Coupon silver = new Terms().tier(MemberTier.SILVER).platform("C");
        assertThat(reason(silver, oneShop, null)).isEqualTo(CouponRejection.TIER_REQUIRED);
        assertThat(reason(silver, oneShop, MemberTier.BRONZE)).isEqualTo(CouponRejection.TIER_REQUIRED);
        assertThat(reason(silver, oneShop, MemberTier.GOLD)).isNull();
    }

    @Test
    void mallCouponLooksOnlyAtTheMallPartOfTheCart() {
        List<ShopLines> cart = List.of(shop(SHOP_A, "1000", "40", false), shop(SHOP_B, "50", "10", true));
        Coupon coupon = new Terms().percent("10").minSpend("60").mall("MALL");
        assertThat(reason(coupon, cart, null)).isEqualTo(CouponRejection.MIN_SPEND);
        Coupon low = new Terms().percent("10").minSpend("50").mall("MALL");
        assertThat(low.discountFor(cart)).isEqualByComparingTo("5");
        assertThat(low.allocate(cart)).containsOnlyKeys(SHOP_B);
    }

    @Test
    void lastShopTakesTheRoundingRemainder() {
        List<ShopLines> cart = List.of(
                shop(SHOP_A, "10", "0", false),
                shop(SHOP_B, "10", "0", false),
                shop(UUID.randomUUID(), "10", "0", false));
        assertThat(platform("C", CouponType.PRODUCT, DiscountKind.FIXED, "10")
                        .allocate(cart)
                        .values())
                .containsExactly(new BigDecimal("3.33"), new BigDecimal("3.33"), new BigDecimal("3.34"));
    }

    @Test
    void sharesAlwaysAddUpAndNeverExceedWhatTheyReduce() {
        Random random = new Random(7);
        for (int round = 0; round < 2_000; round++) {
            List<ShopLines> cart = IntStream.range(0, 1 + random.nextInt(6))
                    .mapToObj(i -> shop(UUID.randomUUID(), satang(random.nextInt(1, 300)), "0", false))
                    .toList();
            Coupon coupon = platform("C", CouponType.PRODUCT, DiscountKind.FIXED, satang(random.nextInt(1, 900)));
            Quote quote = Quote.of(cart, List.of(new CouponSelection.Applied(coupon, coupon.discountFor(cart), false)));
            assertThat(quote.productDiscount()).isEqualByComparingTo(coupon.discountFor(cart));
            assertThat(quote.shops()).allSatisfy(shop -> {
                assertThat(shop.productDiscount()).isNotNegative();
                assertThat(shop.total()).isNotNegative();
            });
        }
    }

    @Test
    void pointsAreWholeAndPayAtMostHalfOfTheProducts() {
        Random random = new Random(7);
        for (int round = 0; round < 2_000; round++) {
            List<ShopLines> cart = IntStream.range(0, 1 + random.nextInt(6))
                    .mapToObj(i -> shop(UUID.randomUUID(), satang(random.nextInt(1, 30_000)), "40", false))
                    .toList();
            Coupon coupon = platform("C", CouponType.PRODUCT, DiscountKind.FIXED, satang(random.nextInt(1, 20_000)));
            int available = random.nextInt(300);
            Quote before =
                    Quote.of(cart, List.of(new CouponSelection.Applied(coupon, coupon.discountFor(cart), false)));
            Quote quote = before.withPoints(available);
            BigDecimal products = before.merchandiseTotal().subtract(before.productDiscount());
            assertThat(quote.pointsDiscount()).isBetween(BigDecimal.ZERO, products.divide(new BigDecimal("2")));
            assertThat(quote.pointsDiscount().intValueExact()).isLessThanOrEqualTo(available);
            assertThat(quote.grandTotal())
                    .isEqualByComparingTo(before.grandTotal().subtract(quote.pointsDiscount()));
            assertThat(quote.shops())
                    .allSatisfy(shop -> assertThat(shop.pointsDiscount())
                            .isBetween(BigDecimal.ZERO, shop.lines().subtotal().subtract(shop.productDiscount())));
        }
        Quote two = Quote.of(List.of(shop(SHOP_A, "100", "0", false), shop(SHOP_B, "50", "0", false)), List.of());
        assertThat(two.withPoints(1_000).shops())
                .extracting(Quote.ShopQuote::pointsDiscount)
                .containsExactly(new BigDecimal("50"), new BigDecimal("25"));
    }

    @Test
    void takesOneCouponPerTypeFromOneIssuer() {
        List<ShopLines> cart = List.of(shop(SHOP_A, "100", "40", false));
        Coupon product = platform("PROD", CouponType.PRODUCT, DiscountKind.FIXED, "10");
        Coupon second = platform("PROD2", CouponType.PRODUCT, DiscountKind.FIXED, "20");
        Coupon shipping = platform("SHIP", CouponType.SHIPPING, DiscountKind.FIXED, "10");
        Coupon shopShipping = new Terms().shipping().shop("SHOPSHIP", SHOP_A);

        CouponSelection selection =
                select(cart, List.of(product, second, shopShipping), List.of(), "PROD", "PROD2", "SHOPSHIP", "NOPE");
        assertThat(codes(selection)).containsExactly("PROD");
        assertThat(selection.removed())
                .containsExactly(
                        new CouponSelection.Removed("PROD2", CouponRejection.SAME_TYPE),
                        new CouponSelection.Removed("SHOPSHIP", CouponRejection.OTHER_ISSUER),
                        new CouponSelection.Removed("NOPE", CouponRejection.NOT_FOUND));
        assertThat(codes(select(cart, List.of(product, shipping), List.of(), "PROD", "SHIP")))
                .containsExactly("PROD", "SHIP");
    }

    @Test
    void removedShopCouponIsReplacedByTheBestPlatformCouponOfItsType() {
        List<ShopLines> twoShops = List.of(shop(SHOP_A, "100", "40", false), shop(SHOP_B, "100", "40", false));
        Coupon shopCoupon = new Terms().shop("SHOP", SHOP_A);
        List<Coupon> usable = List.of(
                platform("SMALL", CouponType.PRODUCT, DiscountKind.FIXED, "10"),
                platform("BEST", CouponType.PRODUCT, DiscountKind.PERCENT, "10"),
                new Terms().percent("90").tier(MemberTier.GOLD).platform("GOLD"),
                platform("SHIP", CouponType.SHIPPING, DiscountKind.FIXED, "80"));

        CouponSelection selection = select(twoShops, List.of(shopCoupon), usable, "SHOP");
        assertThat(selection.removed())
                .containsExactly(new CouponSelection.Removed("SHOP", CouponRejection.OTHER_SHOP));
        assertThat(selection.applied()).singleElement().satisfies(applied -> {
            assertThat(applied.coupon().code()).isEqualTo("BEST");
            assertThat(applied.replacement()).isTrue();
        });
    }

    @Test
    void doesNotReplaceWhileAnotherShopCouponIsStillUsed() {
        List<ShopLines> cart = List.of(shop(SHOP_A, "100", "40", false));
        Coupon tooExpensive = new Terms().minSpend("500").shop("SHOPPROD", SHOP_A);
        Coupon shipping = new Terms().shipping().shop("SHOPSHIP", SHOP_A);
        CouponSelection selection = select(
                cart,
                List.of(tooExpensive, shipping),
                List.of(platform("PLAT", CouponType.PRODUCT, DiscountKind.FIXED, "10")),
                "SHOPPROD",
                "SHOPSHIP");
        assertThat(codes(selection)).containsExactly("SHOPSHIP");
    }

    @Test
    void aCouponTheCustomerUsedUpIsNeitherAppliedNorAReplacement() {
        List<ShopLines> cart = List.of(shop(SHOP_A, "100", "40", false));
        Coupon used = platform("USED", CouponType.PRODUCT, DiscountKind.FIXED, "50");
        Coupon fresh = platform("FRESH", CouponType.PRODUCT, DiscountKind.FIXED, "5");
        Coupon shopCoupon = new Terms().minSpend("999").shop("SHOP", SHOP_A);
        Map<String, Coupon> known = Map.of("USED", used, "SHOP", shopCoupon);

        CouponSelection asked = CouponSelection.select(
                List.of("USED"), known, List.of(), cart, MemberBenefits.NONE, Set.of(used.id()), NOW);
        assertThat(asked.removed())
                .containsExactly(new CouponSelection.Removed("USED", CouponRejection.CUSTOMER_LIMIT));
        CouponSelection replaced = CouponSelection.select(
                List.of("SHOP"), known, List.of(used, fresh), cart, MemberBenefits.NONE, Set.of(used.id()), NOW);
        assertThat(codes(replaced)).containsExactly("FRESH");
    }

    @Test
    void memberCouponsStopAtTheMonthlyQuota() {
        List<ShopLines> cart = List.of(shop(SHOP_A, "100", "40", false));
        Coupon product = new Terms().tier(MemberTier.BRONZE).platform("PROD");
        Coupon shipping = new Terms().shipping().tier(MemberTier.SILVER).platform("SHIP");
        Map<String, Coupon> known = Map.of("PROD", product, "SHIP", shipping);
        List<String> both = List.of("PROD", "SHIP");

        CouponSelection oneLeft = CouponSelection.select(
                both, known, List.of(), cart, new MemberBenefits(MemberTier.GOLD, 1), Set.of(), NOW);
        assertThat(codes(oneLeft)).containsExactly("PROD");
        assertThat(oneLeft.removed())
                .containsExactly(new CouponSelection.Removed("SHIP", CouponRejection.QUOTA_USED_UP));
        CouponSelection twoLeft = CouponSelection.select(
                both, known, List.of(), cart, new MemberBenefits(MemberTier.GOLD, 2), Set.of(), NOW);
        assertThat(twoLeft.memberCoupons()).isEqualTo(2);
        CouponSelection bronze = CouponSelection.select(
                both, known, List.of(), cart, new MemberBenefits(MemberTier.BRONZE, 2), Set.of(), NOW);
        assertThat(bronze.removed())
                .containsExactly(new CouponSelection.Removed("SHIP", CouponRejection.TIER_REQUIRED));

        // A replacement uses the quota too
        Coupon shopCoupon = new Terms().minSpend("999").shop("SHOP", SHOP_A);
        CouponSelection replaced = CouponSelection.select(
                List.of("SHOP"),
                Map.of("SHOP", shopCoupon),
                List.of(product),
                cart,
                new MemberBenefits(MemberTier.GOLD, 0),
                Set.of(),
                NOW);
        assertThat(replaced.applied()).isEmpty();

        // Coupons for everybody do not
        CouponSelection mixed = CouponSelection.select(
                both,
                Map.of("PROD", new Terms().platform("PROD"), "SHIP", shipping),
                List.of(),
                cart,
                new MemberBenefits(MemberTier.GOLD, 1),
                Set.of(),
                NOW);
        assertThat(codes(mixed)).containsExactly("PROD", "SHIP");
        assertThat(mixed.memberCoupons()).isEqualTo(1);
    }

    @Test
    void customersPickOnlyFromCouponsTheyCanUse() {
        List<ShopLines> cart = List.of(shop(SHOP_A, "100", "40", false));
        Coupon used = platform("USED", CouponType.PRODUCT, DiscountKind.FIXED, "50");
        List<Coupon> candidates = List.of(
                platform("SMALL", CouponType.PRODUCT, DiscountKind.FIXED, "5"),
                used,
                platform("BIG", CouponType.SHIPPING, DiscountKind.FIXED, "30"),
                new Terms().shop("OWN", SHOP_A),
                new Terms().shop("OTHER", SHOP_B),
                new Terms().minSpend("101").platform("DEAR"),
                new Terms().mall("MALL"),
                new Terms().tier(MemberTier.BRONZE).platform("BRONZE"),
                new Terms().tier(MemberTier.GOLD).platform("GOLD"));

        assertThat(usable(candidates, cart, MemberBenefits.NONE, used)).containsExactly("BIG", "SMALL", "OWN");
        assertThat(usable(candidates, cart, new MemberBenefits(MemberTier.SILVER, 1), used))
                .containsExactly("BIG", "SMALL", "BRONZE", "OWN");
        assertThat(usable(candidates, cart, new MemberBenefits(MemberTier.GOLD, 1), used))
                .containsExactly("BIG", "SMALL", "BRONZE", "GOLD", "OWN");
        // The quota of this month is used up
        assertThat(usable(candidates, cart, new MemberBenefits(MemberTier.GOLD, 0), used))
                .containsExactly("BIG", "SMALL", "OWN");
    }

    private static List<String> usable(
            List<Coupon> candidates, List<ShopLines> cart, MemberBenefits benefits, Coupon used) {
        return CouponSelection.usable(candidates, cart, benefits, Set.of(used.id()), NOW).stream()
                .map(use -> use.coupon().code())
                .toList();
    }

    @Test
    void aCouponThatCannotBeUsedIsNoReplacement() {
        List<ShopLines> cart = List.of(shop(SHOP_A, "100", "40", false));
        Coupon shopCoupon = new Terms().minSpend("999").shop("SHOP", SHOP_A);
        Coupon tooExpensive = new Terms().minSpend("500").platform("LATER");
        assertThat(select(cart, List.of(shopCoupon), List.of(tooExpensive), "SHOP")
                        .applied())
                .isEmpty();
    }

    private static CouponSelection select(
            List<ShopLines> cart, List<Coupon> known, List<Coupon> usable, String... codes) {
        return CouponSelection.select(
                List.of(codes),
                known.stream().collect(Collectors.toMap(Coupon::code, Function.identity())),
                usable,
                cart,
                MemberBenefits.NONE,
                Set.of(),
                NOW);
    }

    private static List<String> codes(CouponSelection selection) {
        return selection.applied().stream()
                .map(applied -> applied.coupon().code())
                .toList();
    }

    private static CouponRejection reason(Coupon coupon, List<ShopLines> cart, MemberTier tier) {
        return coupon.rejectionFor(cart, tier, NOW).orElse(null);
    }

    private static String satang(int amount) {
        return BigDecimal.valueOf(amount, 2).toString();
    }

    private static ShopLines shop(UUID id, String subtotal, String shippingFee, boolean mall) {
        return ShopLines.group(List.of(new PricedLine(
                        new VariantSnapshot(
                                UUID.randomUUID(),
                                UUID.randomUUID(),
                                "slug",
                                "Product",
                                "",
                                "SKU",
                                new BigDecimal(subtotal),
                                null,
                                id,
                                "Shop",
                                100,
                                List.of(new ShippingOption(
                                        Carrier.OTHER,
                                        new BigDecimal(shippingFee),
                                        BigDecimal.ZERO,
                                        BigDecimal.ZERO,
                                        BigDecimal.ZERO)),
                                null,
                                "seller",
                                true,
                                mall,
                                null,
                                null,
                                null,
                                null),
                        1)))
                .getFirst();
    }

    private static Coupon platform(String code, CouponType type, DiscountKind kind, String value) {
        Terms terms = new Terms();
        terms.type = type;
        terms.kind = kind;
        terms.value = value;
        return terms.platform(code);
    }

    /** Defaults to an unlimited-looking platform coupon of 1 baht. */
    private static final class Terms {
        private CouponType type = CouponType.PRODUCT;
        private DiscountKind kind = DiscountKind.FIXED;
        private String value = "1";
        private String minSpend = "0";
        private String max;
        private MemberTier tier;
        private Instant starts;
        private Instant expires = NOW.plusSeconds(1);
        private int used;
        private boolean active = true;

        Terms shipping() {
            type = CouponType.SHIPPING;
            return this;
        }

        Terms percent(String percent) {
            kind = DiscountKind.PERCENT;
            value = percent;
            return this;
        }

        Terms max(String amount) {
            max = amount;
            return this;
        }

        Terms minSpend(String amount) {
            minSpend = amount;
            return this;
        }

        Terms tier(MemberTier minTier) {
            tier = minTier;
            return this;
        }

        Terms starts(Instant instant) {
            starts = instant;
            return this;
        }

        Terms expires(Instant instant) {
            expires = instant;
            return this;
        }

        Terms usedUp() {
            used = 10;
            return this;
        }

        Terms inactive() {
            active = false;
            return this;
        }

        Coupon platform(String code) {
            return build(code, CouponIssuer.PLATFORM, CouponScope.ALL, null);
        }

        Coupon mall(String code) {
            return build(code, CouponIssuer.PLATFORM, CouponScope.MALL, null);
        }

        Coupon shop(String code, UUID shopId) {
            return build(code, CouponIssuer.SHOP, CouponScope.SHOP, shopId);
        }

        private Coupon build(String code, CouponIssuer issuer, CouponScope scope, UUID shopId) {
            return new Coupon(
                    UUID.randomUUID(),
                    code,
                    issuer,
                    scope,
                    shopId,
                    shopId == null ? null : "seller",
                    type,
                    kind,
                    new BigDecimal(value),
                    new BigDecimal(minSpend),
                    max == null ? null : new BigDecimal(max),
                    tier,
                    starts,
                    expires,
                    10,
                    null,
                    used,
                    active,
                    NOW);
        }
    }
}
