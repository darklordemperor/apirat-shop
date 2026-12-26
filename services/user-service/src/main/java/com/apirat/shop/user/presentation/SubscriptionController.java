package com.apirat.shop.user.presentation;

import com.apirat.shop.user.application.usecase.RenewSubscriptionUseCase;
import com.apirat.shop.user.application.usecase.RenewSubscriptionUseCase.NextCharge;
import com.apirat.shop.user.application.usecase.SubscriptionUseCase;
import com.apirat.shop.user.application.usecase.SubscriptionUseCase.Membership;
import com.apirat.shop.user.application.usecase.SubscriptionUseCase.Overview;
import com.apirat.shop.user.domain.model.BillingPeriod;
import com.apirat.shop.user.domain.model.MembershipTier;
import com.apirat.shop.user.domain.model.PurchaseKind;
import com.apirat.shop.user.domain.model.Subscription;
import com.apirat.shop.user.domain.model.SubscriptionPlan;
import com.apirat.shop.user.domain.model.SubscriptionPurchase;
import com.apirat.shop.user.domain.model.SubscriptionTerm;
import com.apirat.shop.user.domain.model.UserAccount;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class SubscriptionController {

    private final SubscriptionUseCase subscriptions;
    private final RenewSubscriptionUseCase renewals;
    private final CurrentUserResolver currentUserResolver;

    public SubscriptionController(
            SubscriptionUseCase subscriptions,
            RenewSubscriptionUseCase renewals,
            CurrentUserResolver currentUserResolver) {
        this.subscriptions = subscriptions;
        this.renewals = renewals;
        this.currentUserResolver = currentUserResolver;
    }

    @GetMapping("/api/v1/subscriptions/me")
    @PreAuthorize("hasRole('CUSTOMER')")
    public OverviewResponse getMine(@AuthenticationPrincipal Jwt jwt) {
        UUID userId = currentUserResolver.requireActive(jwt).id();
        return OverviewResponse.from(
                subscriptions.getOverview(userId),
                renewals.getNextCharge(userId).orElse(null));
    }

    /** While it is active, the plan of the last term is bought again from the wallet, a few days before the end. */
    @PutMapping("/api/v1/subscriptions/renewal")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('CUSTOMER')")
    public void setRenewal(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody RenewalRequest request) {
        UserAccount user = currentUserResolver.requireActive(jwt);
        if (request.active()) {
            renewals.switchOn(user);
        } else {
            renewals.switchOff(user);
        }
    }

    /** Pay it with {@code POST /api/v1/payments/{id}/charge}. Replaces an earlier purchase that is still unpaid. */
    @PostMapping("/api/v1/subscriptions/purchases")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('CUSTOMER')")
    public PurchaseResponse startPurchase(
            @AuthenticationPrincipal Jwt jwt, @Valid @RequestBody PurchaseRequest request) {
        return PurchaseResponse.from(
                subscriptions.startPurchase(currentUserResolver.requireActive(jwt), request.tier(), request.period()));
    }

    /** For order-service, which relays the customer's token; the gateway denies /internal/**. 204 without one. */
    @GetMapping("/internal/v1/memberships/me")
    public ResponseEntity<MembershipResponse> getMembership(@AuthenticationPrincipal Jwt jwt) {
        return subscriptions
                .findMembership(jwt.getSubject())
                .map(MembershipResponse::from)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    public record RenewalRequest(@NotNull Boolean active) {}

    public record PurchaseRequest(
            @NotNull MembershipTier tier, @NotNull BillingPeriod period) {}

    /**
     * {@code offers} are the plans that can be bought now; all other fields but {@code plans} may be null.
     * {@code renewal} also says what it would cost while it is not active.
     */
    public record OverviewResponse(
            TermResponse current,
            TermResponse next,
            PurchaseResponse pendingPurchase,
            NextCharge renewal,
            List<SubscriptionPlan> plans,
            List<Subscription.Offer> offers) {
        static OverviewResponse from(Overview overview, NextCharge renewal) {
            return new OverviewResponse(
                    overview.current().map(TermResponse::from).orElse(null),
                    overview.next().map(TermResponse::from).orElse(null),
                    overview.payable().map(PurchaseResponse::from).orElse(null),
                    renewal,
                    overview.plans(),
                    overview.offers());
        }
    }

    public record TermResponse(MembershipTier tier, BillingPeriod period, Instant startsAt, Instant endsAt) {
        static TermResponse from(SubscriptionTerm term) {
            return new TermResponse(term.tier(), term.period(), term.startsAt(), term.endsAt());
        }
    }

    public record PurchaseResponse(
            UUID id,
            PurchaseKind kind,
            MembershipTier tier,
            BillingPeriod period,
            BigDecimal amount,
            Instant expiresAt) {
        static PurchaseResponse from(SubscriptionPurchase purchase) {
            return new PurchaseResponse(
                    purchase.id(),
                    purchase.kind(),
                    purchase.tier(),
                    purchase.period(),
                    purchase.amount(),
                    purchase.expiresAt());
        }
    }

    public record MembershipResponse(MembershipTier tier, int monthlyQuota, Instant periodStart, Instant periodEnd) {
        static MembershipResponse from(Membership membership) {
            return new MembershipResponse(
                    membership.tier(),
                    membership.monthlyCouponQuota(),
                    membership.month().startsAt(),
                    membership.month().endsAt());
        }
    }
}
