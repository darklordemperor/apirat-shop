package com.apirat.shop.order.presentation;

import com.apirat.shop.order.application.usecase.ManageCartUseCase;
import com.apirat.shop.order.application.usecase.ManageCartUseCase.CartView;
import com.apirat.shop.order.domain.model.CartLine;
import com.apirat.shop.order.domain.model.PricedLine;
import com.apirat.shop.order.domain.model.ShopLines;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/cart")
@PreAuthorize("hasRole('CUSTOMER')")
public class CartController {

    private final ManageCartUseCase cart;

    public CartController(ManageCartUseCase cart) {
        this.cart = cart;
    }

    @GetMapping
    public CartResponse getCart(@AuthenticationPrincipal Jwt jwt) {
        return CartResponse.from(cart.getCart(jwt.getSubject()));
    }

    @PostMapping("/items")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void addItem(@AuthenticationPrincipal Jwt jwt, @Valid @RequestBody AddItemRequest request) {
        cart.addItem(jwt.getSubject(), new CartLine(request.variantId(), request.quantity()));
    }

    @PutMapping("/items/{variantId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void setQuantity(
            @AuthenticationPrincipal Jwt jwt,
            @PathVariable UUID variantId,
            @Valid @RequestBody SetQuantityRequest request
    ) {
        cart.setQuantity(jwt.getSubject(), new CartLine(variantId, request.quantity()));
    }

    @DeleteMapping("/items/{variantId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void removeItem(@AuthenticationPrincipal Jwt jwt, @PathVariable UUID variantId) {
        cart.removeItem(jwt.getSubject(), variantId);
    }

    public record AddItemRequest(
            @NotNull UUID variantId,
            @NotNull @Min(1) @Max(CartLine.MAX_QUANTITY) Integer quantity
    ) {
    }

    public record SetQuantityRequest(@NotNull @Min(1) @Max(CartLine.MAX_QUANTITY) Integer quantity) {
    }

    public record CartResponse(List<CartShopResponse> shops) {

        static CartResponse from(CartView view) {
            return new CartResponse(view.shops().stream()
                    .map(shop -> CartShopResponse.from(shop, view))
                    .toList());
        }
    }

    /**
     * {@code shippingFee} is the regular one. Customers can buy a part of the cart, so whether that part reaches
     * {@code freeShippingFrom} (null when the shop never sends for free) is only known at checkout.
     */
    public record CartShopResponse(
            UUID shopId,
            String shopName,
            boolean mall,
            BigDecimal shippingFee,
            BigDecimal freeShippingFrom,
            List<CartItemResponse> items
    ) {
        static CartShopResponse from(ShopLines shop, CartView view) {
            return new CartShopResponse(
                    shop.shopId(), shop.shopName(), shop.mall(), shop.regularShippingFee(), shop.freeShippingFrom(),
                    shop.lines().stream()
                            .map(line -> CartItemResponse.from(
                                    line, view.availability().getOrDefault(line.variant().variantId(), 0)))
                            .toList());
        }
    }

    /** {@code sellable} is false when the product was removed, hidden or blocked; {@code available} is current stock. */
    public record CartItemResponse(
            UUID variantId,
            String productSlug,
            String productName,
            String optionLabel,
            BigDecimal unitPrice,
            BigDecimal regularPrice,
            int quantity,
            BigDecimal lineTotal,
            boolean sellable,
            int available,
            String imageUrl
    ) {
        static CartItemResponse from(PricedLine line, int available) {
            return new CartItemResponse(
                    line.variant().variantId(),
                    line.variant().productSlug(),
                    line.variant().productName(),
                    line.variant().optionLabel(),
                    line.variant().price(),
                    line.variant().regularPrice(),
                    line.quantity(),
                    line.total(),
                    line.variant().sellable(),
                    available,
                    line.variant().imageUrl());
        }
    }
}
