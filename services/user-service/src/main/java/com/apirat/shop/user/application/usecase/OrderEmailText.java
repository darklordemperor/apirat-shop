package com.apirat.shop.user.application.usecase;

import com.apirat.shop.user.domain.model.Language;
import com.apirat.shop.user.domain.model.OrderEmail;
import java.util.Locale;

/** What the emails say, as plain text: names of shops and products can contain anything. */
public class OrderEmailText {

    private final String siteUrl;

    public OrderEmailText(String siteUrl) {
        this.siteUrl = siteUrl;
    }

    String subject(OrderEmail email, Language language) {
        String number = email.orderId().toString().substring(0, 8).toUpperCase(Locale.ROOT);
        return switch (language) {
            case TH ->
                switch (email.kind()) {
                    case PAID -> "ได้รับการชำระเงินแล้ว คำสั่งซื้อ #" + number;
                    case SHIPPED -> "ร้านส่งสินค้าแล้ว คำสั่งซื้อ #" + number;
                    case REFUNDED -> "คืนเงินให้คุณแล้ว คำสั่งซื้อ #" + number;
                };
            case EN ->
                switch (email.kind()) {
                    case PAID -> "We received your payment for order #" + number;
                    case SHIPPED -> "Your order #" + number + " is on its way";
                    case REFUNDED -> "Your money for order #" + number + " was refunded";
                };
        };
    }

    String body(OrderEmail email, Language language) {
        String amount = email.amount() == null ? null : String.format(Locale.ROOT, "฿%,.2f", email.amount());
        return switch (language) {
            case TH ->
                """
                    %s

                    ร้าน: %s
                    สินค้า: %s%s
                    %s
                    ดูคำสั่งซื้อ: %s/orders

                    ไม่อยากได้อีเมลแบบนี้ ปิดได้ที่ %s/notifications
                    """.formatted(
                                switch (email.kind()) {
                                    case PAID -> "ขอบคุณที่สั่งซื้อ ร้านกำลังเตรียมสินค้าให้คุณ";
                                    case SHIPPED -> "สินค้าของคุณออกจากร้านแล้ว ตรวจของก่อนกดได้รับสินค้า";
                                    case REFUNDED -> "เราคืนเงินของคำสั่งซื้อนี้ให้คุณแล้ว";
                                },
                                email.shopName(),
                                email.productName(),
                                email.otherProducts() > 0 ? " และอีก " + email.otherProducts() + " รายการ" : "",
                                amount == null ? "" : "ยอดเงิน: " + amount + "\n",
                                siteUrl,
                                siteUrl);
            case EN ->
                """
                    %s

                    Shop: %s
                    Products: %s%s
                    %s
                    See your orders: %s/en/orders

                    You can switch these emails off at %s/en/notifications
                    """.formatted(
                                switch (email.kind()) {
                                    case PAID -> "Thank you for your order. The shop is getting it ready.";
                                    case SHIPPED ->
                                        "Your order has left the shop. Please check it before you confirm that it arrived.";
                                    case REFUNDED -> "We refunded the money for this order.";
                                },
                                email.shopName(),
                                email.productName(),
                                email.otherProducts() > 0 ? " and " + email.otherProducts() + " more" : "",
                                amount == null ? "" : "Amount: " + amount + "\n",
                                siteUrl,
                                siteUrl);
        };
    }
}
