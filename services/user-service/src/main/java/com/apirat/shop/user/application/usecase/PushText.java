package com.apirat.shop.user.application.usecase;

import com.apirat.shop.user.application.port.PushSender.PushMessage;
import com.apirat.shop.user.domain.model.Language;
import com.apirat.shop.user.domain.model.Notification;
import com.apirat.shop.user.domain.model.NotificationKind;
import java.util.Locale;

/** What a phone shows, with the same titles as the page with all notifications. That page says more. */
final class PushText {

    private PushText() {}

    static PushMessage of(Notification news, Language language) {
        Text text = textOf(news);
        boolean english = language == Language.EN;
        return new PushMessage(
                english ? text.english() : text.thai(),
                body(news, english),
                (english ? "/en" : "") + text.url(),
                isChat(news.kind())
                        ? news.kind() + ":" + news.shopName()
                        : news.id().toString(),
                language.name().toLowerCase(Locale.ROOT));
    }

    private static String body(Notification news, boolean english) {
        if (news.productName() == null) {
            return news.shopName();
        }
        String others = news.otherProducts() == 0
                ? ""
                : (english ? " and %d more" : " และอีก %d รายการ").formatted(news.otherProducts());
        String price = news.price() == null ? "" : String.format(Locale.ROOT, " ฿%,.2f", news.price());
        return news.productName() + others + price + " · " + news.shopName();
    }

    /** Ten messages in a chat are one thing to look at. */
    private static boolean isChat(NotificationKind kind) {
        return kind == NotificationKind.CHAT_FROM_SHOP || kind == NotificationKind.CHAT_FROM_CUSTOMER;
    }

    private static Text textOf(Notification news) {
        String product = "/products/" + news.productSlug();
        return switch (news.kind()) {
            case ORDER_SHIPPED -> new Text("ร้านส่งสินค้าแล้ว", "The shop sent your order", "/orders");
            case ORDER_DELIVERED -> new Text("พัสดุถึงแล้ว", "Your parcel has arrived", "/orders");
            case ORDER_NOT_SHIPPED, ORDER_SELLER_BLOCKED ->
                new Text(
                        "คำสั่งซื้อถูกยกเลิก ถ้าจ่ายเงินแล้ว ระบบกำลังคืนให้คุณ",
                        "Order cancelled, what you paid is on its way back",
                        "/orders");
            case ORDER_NOT_ACCEPTED ->
                new Text(
                        "พัสดุเก็บเงินปลายทางส่งไม่สำเร็จ คำสั่งซื้อถูกยกเลิก",
                        "Your parcel came back to the shop, order cancelled",
                        "/orders");
            case ORDER_AUTO_COMPLETED -> new Text("คำสั่งซื้อสำเร็จแล้ว", "Order completed", "/orders");
            case ORDER_REFUNDED -> new Text("คืนเงินแล้ว", "Your money was refunded", "/orders");
            case ORDER_RETURN_REFUSED -> new Text("ร้านไม่รับคืนสินค้า", "The shop refused your return", "/orders");
            case ORDER_RETURN_ACCEPTED -> new Text("คำขอคืนสินค้าผ่านแล้ว", "Your return was accepted", "/orders");
            case ORDER_RETURN_REJECTED -> new Text("คำขอคืนสินค้าไม่ผ่าน", "Your return was rejected", "/orders");
            case ORDER_EXCHANGE_ACCEPTED ->
                new Text("ร้านรับเปลี่ยนสินค้าแล้ว", "The shop accepted your exchange", "/orders");
            case ORDER_EXCHANGE_SHIPPED ->
                new Text("ร้านส่งสินค้าที่เปลี่ยนให้แล้ว", "The shop sent the replacement", "/orders");
            case ORDER_EXCHANGE_REFUSED ->
                new Text("ร้านไม่รับเปลี่ยนสินค้า", "The shop refused your exchange", "/orders");
            case ORDER_EXCHANGE_SOLD_OUT ->
                new Text("แบบที่ขอเปลี่ยนหมดแล้ว", "What you wanted instead is sold out", "/orders");
            case ORDER_EXCHANGE_EXPIRED ->
                new Text("ร้านไม่ได้เปลี่ยนสินค้าในเวลาที่กำหนด", "The shop did not exchange it in time", "/orders");
            case SALE_NEW -> new Text("มีคำสั่งซื้อใหม่", "New order", "/seller/orders");
            case SALE_CANCELLED -> new Text("คำสั่งซื้อถูกยกเลิก", "Order cancelled", "/seller/orders");
            case SALE_NOT_SHIPPED ->
                new Text(
                        "คำสั่งซื้อถูกยกเลิกเพราะเลยกำหนดส่ง",
                        "Order cancelled because it was not sent in time",
                        "/seller/orders");
            case SALE_COMPLETED -> new Text("คำสั่งซื้อสำเร็จ", "Order completed", "/seller/earnings");
            case SALE_RETURN_REQUESTED ->
                new Text("ลูกค้าขอคืนสินค้า", "A customer wants to return something", "/seller/orders");
            case SALE_RETURNED ->
                new Text("คำสั่งซื้อถูกคืนเงินให้ลูกค้า", "An order was refunded to the customer", "/seller/orders");
            case SALE_RETURN_DELIVERED -> new Text("สินค้าที่คืนถึงร้านแล้ว", "A return has arrived", "/seller/orders");
            case SALE_EXCHANGE_REQUESTED ->
                new Text("ลูกค้าขอเปลี่ยนสินค้า", "A customer wants to exchange something", "/seller/orders");
            case SALE_EXCHANGE_EXPIRED ->
                new Text("หมดเวลาเปลี่ยนสินค้าให้ลูกค้า", "The time for an exchange is over", "/seller/orders");
            case SHOP_APPROVED -> new Text("ร้านของคุณได้รับอนุมัติแล้ว", "Your shop was approved", "/sell");
            case SHOP_REJECTED -> new Text("ใบสมัครเปิดร้านไม่ผ่าน", "Your shop application was rejected", "/sell");
            case COUPON_EXPIRES -> new Text("คูปองใกล้หมดอายุ", "Your coupon expires soon", "/coupons");
            case STAFF_INVITED ->
                new Text("มีร้านชวนคุณเป็นพนักงาน", "A shop invites you to its staff", "/staff-invitations");
            case PRODUCT_REVIEWED -> new Text("มีรีวิวใหม่", "New review", "/seller/reviews");
            case REVIEW_REPLIED -> new Text("ร้านตอบรีวิวของคุณแล้ว", "The shop replied to your review", product);
            case REVIEW_REMINDER ->
                new Text("ของที่ได้รับเป็นอย่างไรบ้าง", "How do you like what you bought?", product);
            case PRODUCT_LOW_STOCK -> new Text("สต็อกใกล้หมด", "Almost sold out", "/seller");
            case PRODUCT_QUESTION ->
                new Text("มีคนถามเรื่องสินค้า", "New question about a product", "/seller/questions");
            case QUESTION_ANSWERED -> new Text("ร้านตอบคำถามของคุณแล้ว", "The shop answered your question", product);
            case WISH_BACK_IN_STOCK ->
                new Text("ของในรายการโปรดกลับมาแล้ว", "Back in stock from your wishlist", product);
            case WISH_PRICE_DROPPED -> new Text("ของในรายการโปรดลดราคา", "Price drop on your wishlist", product);
            case FOLLOWED_NEW_PRODUCT ->
                new Text("ร้านที่ติดตามมีสินค้าใหม่", "New product from a shop you follow", product);
            case FOLLOWED_SALE_STARTED ->
                new Text("Flash Sale จากร้านที่ติดตาม", "Flash sale from a shop you follow", product);
            case ADMIN_RETURN_DISPUTED ->
                new Text("คำขอคืนสินค้ารอคุณตัดสิน", "A return needs your decision", "/admin/returns");
            case CHAT_FROM_SHOP -> new Text("ร้านส่งข้อความถึงคุณ", "A shop sent you a message", "/messages");
            case CHAT_FROM_CUSTOMER ->
                new Text("ลูกค้าส่งข้อความถึงร้าน", "A customer sent your shop a message", "/seller/messages");
            case MEMBERSHIP_RENEWS_SOON ->
                new Text("ใกล้ถึงวันต่ออายุสมาชิก", "Your membership renews soon", "/membership");
            case MEMBERSHIP_RENEWED -> new Text("ต่ออายุสมาชิกแล้ว", "Your membership was renewed", "/membership");
            case MEMBERSHIP_NOT_PAID ->
                new Text("เงินในกระเป๋าไม่พอต่ออายุสมาชิก", "Not enough money to renew your membership", "/membership");
            case MEMBERSHIP_ENDED -> new Text("สมาชิกหมดอายุแล้ว", "Your membership has ended", "/membership");
        };
    }

    private record Text(String thai, String english, String url) {}
}
