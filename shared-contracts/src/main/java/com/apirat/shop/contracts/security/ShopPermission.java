package com.apirat.shop.contracts.security;

/**
 * What a shop can let its staff do. Money, the shop itself, its shipping fees and its staff stay with the owner, who
 * has all of these permissions too.
 */
public enum ShopPermission {
    /** Products with their prices, pictures and stock. */
    PRODUCTS,
    /** Shipping orders and answering returns. */
    ORDERS,
    /** Chats with customers and replies to reviews. */
    CHAT,
    COUPONS,
    /** What the shop sold and earns. */
    REPORTS;

    public String asAuthority() {
        return "SHOP_" + name();
    }
}
