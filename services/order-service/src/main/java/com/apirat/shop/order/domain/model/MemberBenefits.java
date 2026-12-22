package com.apirat.shop.order.domain.model;

/**
 * What a customer may use right now. {@code tier} is null without a membership.
 */
public record MemberBenefits(MemberTier tier, int memberCouponsLeft) {

    public static final MemberBenefits NONE = new MemberBenefits(null, 0);

    public static MemberBenefits of(Membership membership, int used) {
        return new MemberBenefits(membership.tier(), Math.max(0, membership.monthlyQuota() - used));
    }
}
