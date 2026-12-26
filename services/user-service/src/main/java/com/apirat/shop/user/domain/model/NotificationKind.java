package com.apirat.shop.user.domain.model;

/**
 * ORDER_* is for the customer of an order, SALE_* for its seller, SHOP_* for whoever applied to open a shop, WISH_* for
 * customers with the product on their wishlist, and ADMIN_* for every admin.
 */
public enum NotificationKind {
    ORDER_SHIPPED,
    ORDER_DELIVERED,
    ORDER_NOT_SHIPPED,
    /** The parcel that they wanted to pay on delivery came back to the seller. */
    ORDER_NOT_ACCEPTED,
    ORDER_SELLER_BLOCKED,
    ORDER_AUTO_COMPLETED,
    ORDER_REFUNDED,
    ORDER_RETURN_REFUSED,
    ORDER_RETURN_ACCEPTED,
    ORDER_RETURN_REJECTED,
    ORDER_EXCHANGE_ACCEPTED,
    ORDER_EXCHANGE_SHIPPED,
    ORDER_EXCHANGE_REFUSED,
    ORDER_EXCHANGE_SOLD_OUT,
    ORDER_EXCHANGE_EXPIRED,
    SALE_NEW,
    SALE_CANCELLED,
    SALE_NOT_SHIPPED,
    SALE_COMPLETED,
    SALE_RETURN_REQUESTED,
    SALE_RETURNED,
    SALE_RETURN_DELIVERED,
    SALE_EXCHANGE_REQUESTED,
    SALE_EXCHANGE_EXPIRED,
    SHOP_APPROVED,
    SHOP_REJECTED,
    /** For a customer who collected the coupon. */
    COUPON_EXPIRES,
    /** For somebody a seller wants to work for the shop. */
    STAFF_INVITED,
    /** For the seller. */
    PRODUCT_REVIEWED,
    /** For the customer who wrote the review. */
    REVIEW_REPLIED,
    /** For a customer who has not reviewed a product yet. */
    REVIEW_REMINDER,
    /** For the seller, like the next one. */
    PRODUCT_LOW_STOCK,
    PRODUCT_QUESTION,
    /** For the customer who asked. */
    QUESTION_ANSWERED,
    WISH_BACK_IN_STOCK,
    WISH_PRICE_DROPPED,
    /** For customers who follow the shop, like the next one. */
    FOLLOWED_NEW_PRODUCT,
    FOLLOWED_SALE_STARTED,
    ADMIN_RETURN_DISPUTED,
    /** For the customer. */
    CHAT_FROM_SHOP,
    /** For the seller. */
    CHAT_FROM_CUSTOMER,
    /** For members who renew from the wallet, like the next three. */
    MEMBERSHIP_RENEWS_SOON,
    MEMBERSHIP_RENEWED,
    /** There is not enough money in the wallet. */
    MEMBERSHIP_NOT_PAID,
    MEMBERSHIP_ENDED
}
