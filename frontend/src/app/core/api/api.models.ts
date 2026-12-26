import { ShopPermission } from '../auth/auth.models';

export interface Page<T> {
  readonly items: readonly T[];
  readonly page: number;
  readonly size: number;
  readonly totalItems: number;
  readonly totalPages: number;
}

/** `approximate` means that nothing fits the text, and these only look like it. */
export interface ProductPage extends Page<ProductCard> {
  readonly approximate?: boolean;
}

export interface SearchSuggestions {
  readonly products: readonly {
    readonly id: string;
    readonly slug: string;
    readonly name: string;
    readonly imageUrl: string | null;
  }[];
  readonly categories: readonly Category[];
  readonly shops: readonly { readonly id: string; readonly name: string }[];
}

export interface Category {
  readonly id: string;
  readonly slug: string;
  readonly name: string;
  /** Null for a main category. One below it has none below itself. */
  readonly parentId: string | null;
}

/** `baseFee` is for the first kilogram in and around Bangkok. */
export interface ShippingOption {
  readonly carrier: Carrier;
  readonly baseFee: number;
  readonly upcountryExtra: number;
  readonly remoteExtra: number;
  readonly extraKgFee: number;
}

/** Days without a time, like "2026-12-31". The shop takes orders again on `opensOn`. */
export interface ShopHoliday {
  readonly closedFrom: string;
  readonly opensOn: string;
  /** Whether it has begun. */
  readonly closed: boolean;
}

export interface Shop {
  readonly id: string;
  readonly name: string;
  readonly description: string;
  /** The usual one first. */
  readonly shippingOptions: readonly ShippingOption[];
  /** An order of this amount or more is sent the usual way for free. Null when the shop never does that. */
  readonly freeShippingFrom: number | null;
  readonly mall: boolean;
  readonly followers: number;
  readonly holiday: ShopHoliday | null;
}

export interface FollowedShop {
  readonly id: string;
  readonly name: string;
  readonly mall: boolean;
}

export type MallApplicationStatus = 'PENDING' | 'APPROVED' | 'REJECTED' | 'REVOKED';

export interface MallApplication {
  readonly id: string;
  readonly statement: string;
  readonly status: MallApplicationStatus;
  /** Set when it was rejected or revoked. */
  readonly decisionReason: string | null;
}

export interface AdminMallApplication {
  readonly shopName: string;
  readonly shopDescription: string;
  readonly application: MallApplication;
}

/** Null instead of a number means that there is no such limit. */
export interface RunningSale {
  readonly endsAt: string;
  readonly quantity: number | null;
  readonly left: number | null;
  readonly perCustomer: number | null;
}

export interface ProductCard {
  readonly id: string;
  readonly slug: string;
  readonly name: string;
  /** Null when the product has no picture. */
  readonly imageUrl: string | null;
  readonly shopId: string;
  readonly shopName: string;
  readonly mall: boolean;
  /** What a customer pays now. */
  readonly minPrice: number;
  readonly maxPrice: number;
  /** The lowest price without the sale. */
  readonly regularMinPrice: number;
  readonly onSale: boolean;
  /** Null when no sale runs now. */
  readonly sale: RunningSale | null;
  readonly variantCount: number;
  /** From 1 to 5; null without reviews. */
  readonly ratingAverage: number | null;
  readonly ratingCount: number;
  /** The day from which the shop sends it, like "2026-12-31", while that day is still to come. */
  readonly preorderShipsOn: string | null;
}

export interface Review {
  readonly id: string;
  /** Shortened, like "s***i". */
  readonly reviewerName: string;
  readonly stars: number;
  readonly text: string;
  readonly createdAt: string;
  readonly updatedAt: string;
  /** What the shop answered, if it did. */
  readonly sellerReply: string | null;
  readonly sellerRepliedAt: string | null;
  readonly imageUrls: readonly string[];
  readonly helpfulCount: number;
}

/** The counts are about all reviews of the product, whatever is filtered. */
export interface ReviewPage extends Page<Review> {
  /** With 1 star, 2 stars, and so on. */
  readonly starCounts: readonly number[];
  readonly pictureCount: number;
}

export interface ShopReview {
  readonly review: Review;
  readonly productName: string;
  readonly productSlug: string;
}

/** `answer` is null until the shop answers. */
export interface Question {
  readonly id: string;
  readonly customerName: string;
  readonly text: string;
  readonly askedAt: string;
  readonly answer: string | null;
  readonly answeredAt: string | null;
}

export interface ShopQuestion {
  readonly question: Question;
  readonly productId: string;
  readonly productName: string;
  readonly productSlug: string;
}

export interface OwnReview {
  /** This customer received the product, so they may write or change a review. */
  readonly allowed: boolean;
  readonly review: Review | null;
  /** The reviews of others that helped this customer. */
  readonly helpfulIds: readonly string[];
}

export interface ProductImport {
  readonly created: number;
  readonly updated: number;
  readonly unchanged: number;
  readonly errors: readonly ProductImportError[];
}

/** `code` is one of those in problem.ts. `field` is only there for `field-invalid`. */
export interface ProductImportError {
  readonly line: number;
  readonly product: string;
  readonly code: string;
  readonly field: string | null;
}

export interface ManagedProduct {
  readonly id: string;
  readonly slug: string;
  readonly name: string;
  readonly imageUrl: string | null;
  readonly shopName: string;
  readonly minPrice: number;
  readonly maxPrice: number;
  readonly onSale: boolean;
  readonly variantCount: number;
  readonly blocked: boolean;
  /** By the seller, for a while. Also true for a draft and until `publishAt`. */
  readonly hidden: boolean;
  /** Not finished yet. */
  readonly draft: boolean;
  /** When it goes on sale by itself. Null without a plan. */
  readonly publishAt: string | null;
  readonly sellerBlocked: boolean;
}

/** For the table where a shop changes many prices at once. */
export interface PricedProduct {
  readonly id: string;
  readonly name: string;
  readonly imageUrl: string | null;
  readonly version: number;
  readonly variants: readonly SellerVariant[];
}

export interface PriceChange {
  readonly productId: string;
  /** As it was last read. */
  readonly version: number;
  readonly variants: readonly { readonly id: string; readonly price: number }[];
}

/** `code` is null when it was saved, otherwise one of those in problem.ts. */
export interface PriceChangeResult {
  readonly productId: string;
  readonly code: string | null;
}

export interface StockChange {
  readonly variantId: string;
  readonly onHand: number;
  readonly expectedOnHand: number;
}

/** `code` as in {@link PriceChangeResult}. */
export interface StockChangeResult {
  readonly variantId: string;
  readonly code: string | null;
}

/** How a shop arranged its page. */
export interface ShopFront {
  readonly coverUrl: string | null;
  readonly featured: readonly ProductCard[];
  /** Only groups with something on sale; `products` counts that. */
  readonly groups: readonly {
    readonly id: string;
    readonly name: string;
    readonly products: number;
  }[];
}

/** A group without an id is new. */
export interface ShopGroup {
  readonly id?: string;
  readonly name: string;
  readonly productIds: readonly string[];
}

export interface ShopFrontRequest {
  readonly featuredProductIds: readonly string[];
  readonly groups: readonly ShopGroup[];
}

/** For the shop itself. `products` has the names of all products in it. */
export interface EditedShopFront {
  readonly coverUrl: string | null;
  readonly featuredProductIds: readonly string[];
  readonly groups: readonly (ShopGroup & { readonly id: string })[];
  readonly products: readonly {
    readonly id: string;
    readonly name: string;
    readonly imageUrl: string | null;
  }[];
}

/** What a shop often answers in the chat. */
export type DayOfWeek =
  'MONDAY' | 'TUESDAY' | 'WEDNESDAY' | 'THURSDAY' | 'FRIDAY' | 'SATURDAY' | 'SUNDAY';

/** What the shop answers by itself while it is closed. Times are like "09:00", in Thailand. */
export interface AutoReply {
  readonly text: string;
  readonly openDays: readonly DayOfWeek[];
  readonly opensAt: string;
  /** On the next day when it is not after `opensAt`. */
  readonly closesAt: string;
}

/** Of the questions of the last 30 days. */
export interface ResponseTime {
  /** With an answer within a day. */
  readonly answeredPercent: number;
  /** Half of the answers came faster. Null without any. */
  readonly typicalMinutes: number | null;
}

export interface QuickReplies {
  readonly texts: readonly string[];
}

/** Sellable units of all variants together. */
export interface ProductStockTotal {
  readonly productId: string;
  readonly available: number;
}

export interface OptionGroup {
  readonly name: string;
  readonly values: readonly string[];
}

/** A fact about a product, for example its material. */
export interface Spec {
  readonly name: string;
  readonly value: string;
}

/** `values` has one for each of the `measures`, empty when the shop does not know it. */
export interface SizeChart {
  readonly measures: readonly string[];
  readonly rows: readonly { readonly size: string; readonly values: readonly string[] }[];
}

export interface ProductVariant {
  readonly id: string;
  readonly sku: string;
  /** What a customer pays now. */
  readonly price: number;
  /** Null when no sale makes the price lower. */
  readonly regularPrice: number | null;
  /** One value per option group, in group order. Empty for the default variant. */
  readonly optionValues: readonly string[];
}

export interface ProductDetail {
  readonly id: string;
  readonly slug: string;
  readonly name: string;
  readonly description: string;
  readonly imageUrl: string | null;
  /** Pictures of values of the first option group. Only values that have their own are in it. */
  readonly optionImageUrls: Readonly<Record<string, string>>;
  readonly moreImageUrls: readonly string[];
  /** Null without a clip. */
  readonly videoUrl: string | null;
  readonly category: Category;
  /** Null when the product is in a main category. */
  readonly parentCategory: Category | null;
  readonly shop: Shop;
  readonly ratingAverage: number | null;
  readonly ratingCount: number;
  readonly specs: readonly Spec[];
  /** Null without one. */
  readonly sizeChart: SizeChart | null;
  readonly optionGroups: readonly OptionGroup[];
  readonly variants: readonly ProductVariant[];
  /** Null when no sale runs now. */
  readonly sale: RunningSale | null;
  /** The day from which the shop sends it, like "2026-12-31", while that day is still to come. */
  readonly preorderShipsOn: string | null;
}

/** As the seller entered it, whether or not the sale runs now. */
export interface SellerVariant {
  readonly id: string;
  readonly sku: string;
  readonly price: number;
  readonly salePrice: number | null;
  readonly optionValues: readonly string[];
}

export interface Sale {
  readonly startsAt: string;
  readonly endsAt: string;
  /** How many units there are at this price, together and per customer. Null means no limit. */
  readonly quantity: number | null;
  readonly perCustomer: number | null;
}

export interface SellerProduct {
  readonly id: string;
  readonly name: string;
  readonly description: string;
  readonly imageUrl: string | null;
  readonly optionImageUrls: Readonly<Record<string, string>>;
  readonly moreImageUrls: readonly string[];
  /** Null without a clip. */
  readonly videoUrl: string | null;
  readonly categoryId: string;
  readonly blocked: boolean;
  readonly hidden: boolean;
  readonly draft: boolean;
  readonly publishAt: string | null;
  readonly version: number;
  readonly optionGroups: readonly OptionGroup[];
  readonly variants: readonly SellerVariant[];
  /** `claimed` units are ordered. */
  readonly sale: (Sale & { readonly claimed: number }) | null;
  readonly weightGrams: number;
  readonly specs: readonly Spec[];
  /** Null without one. */
  readonly sizeChart: SizeChart | null;
  /** The day from which the shop sends it, like "2026-12-31", while that day is still to come. */
  readonly preorderShipsOn: string | null;
}

export interface ProductRequest {
  readonly name: string;
  readonly description: string;
  readonly categoryId: string;
  readonly optionGroups: readonly OptionGroup[];
  readonly variants: readonly Omit<SellerVariant, 'id'>[];
  /** Null without a sale; then no variant has a sale price either. */
  readonly sale: Sale | null;
  /** One unit with its packaging. */
  readonly weightGrams: number;
  /** Null when the shop has the product already. */
  readonly preorderShipsOn: string | null;
  readonly specs: readonly Spec[];
  /** Without measures and rows it takes the size chart away; null would leave it as it is. */
  readonly sizeChart: SizeChart;
}

export type SellerApplicationStatus = 'PENDING' | 'APPROVED' | 'REJECTED';

export interface SellerApplicationRequest {
  readonly shopName: string;
  readonly description: string;
  readonly phone: string;
  readonly pickupAddress: string;
}

export interface SellerApplication extends SellerApplicationRequest {
  readonly id: string;
  readonly status: SellerApplicationStatus;
  readonly rejectionReason: string | null;
  readonly createdAt: string;
}

export interface AdminSellerApplication {
  readonly userId: string;
  readonly username: string;
  readonly email: string;
  readonly application: SellerApplication;
}

export interface UserProfile {
  readonly id: string;
  readonly username: string;
  readonly email: string;
  readonly displayName: string;
  readonly blocked: boolean;
}

/** As admins see it; `products` leaves out deleted ones. */
export interface ManagedCategory extends Category {
  readonly products: number;
}

/** An app that gives the code of a two-step login, or a passkey. */
export interface Authenticator {
  readonly id: string;
  /** What the user called the device. */
  readonly label: string | null;
  readonly addedAt: string;
  /** Works instead of the password. */
  readonly passkey: boolean;
}

export type AdminActionKind =
  | 'USER_BLOCKED'
  | 'USER_UNBLOCKED'
  | 'AUTHENTICATOR_REMOVED'
  | 'SELLER_APPROVED'
  | 'SELLER_REJECTED'
  | 'PRODUCT_BLOCKED'
  | 'PRODUCT_UNBLOCKED'
  | 'PRODUCT_DELETED'
  | 'MALL_APPROVED'
  | 'MALL_REJECTED'
  | 'MALL_REVOKED'
  | 'CATEGORY_CREATED'
  | 'CATEGORY_RENAMED'
  | 'CATEGORY_MOVED'
  | 'CATEGORY_DELETED'
  | 'BANNER_CREATED'
  | 'BANNER_CHANGED'
  | 'BANNER_DELETED'
  | 'SYNONYMS_SAVED'
  | 'SYNONYMS_DELETED'
  | 'REVIEW_DELETED'
  | 'QUESTION_DELETED'
  | 'CHAT_CLOSED'
  | 'CHAT_REPORT_DISMISSED'
  | 'CONTENT_REPORT_DISMISSED'
  | 'RETURN_ACCEPTED'
  | 'RETURN_REJECTED';

/** A wide picture on the home page. `link` is an address in this shop, like "/shops/…". */
export interface Banner {
  readonly id: string;
  readonly title: string;
  readonly link: string;
  readonly imageUrl: string;
}

export interface BannerRequest {
  readonly title: string;
  readonly link: string;
  readonly startsAt: string;
  /** Null for no end. */
  readonly endsAt: string | null;
}

/** Customers do not see it without a picture. */
export interface ManagedBanner extends BannerRequest {
  readonly id: string;
  readonly imageUrl: string | null;
}

/** Words that mean the same, in small letters. */
export interface SynonymGroup {
  readonly id: string;
  readonly words: readonly string[];
}

/** What customers searched for without finding it. */
export interface MissedSearch {
  readonly term: string;
  readonly customers: number;
}

/** Something an admin did, with the names as they were at that time. */
export interface AdminAction {
  readonly id: string;
  readonly adminName: string;
  readonly action: AdminActionKind;
  readonly targetName: string;
  readonly reason: string | null;
  readonly at: string;
}

/** An event that a service could not process. */
export interface DeadLetter {
  readonly id: string;
  readonly topic: string;
  readonly messageKey: string | null;
  readonly error: string;
  readonly failedAt: string;
}

/** Money or units that a service recorded otherwise than the orders say. Null means nothing. */
export interface BookDifference {
  readonly id: string;
  readonly checkoutId: string;
  readonly kind: string;
  /** The order; or the variant for stock, and the checkout for a payment. */
  readonly referenceId: string;
  readonly expected: string | null;
  readonly found: string | null;
  readonly foundAt: string;
}

export interface VariantAvailability {
  readonly variantId: string;
  readonly available: number;
}

export interface StockItem extends VariantAvailability {
  readonly onHand: number;
  readonly reserved: number;
}

export interface CartItem {
  readonly variantId: string;
  readonly productSlug: string;
  readonly productName: string;
  readonly optionLabel: string;
  readonly unitPrice: number;
  /** Null when no sale makes the price lower. */
  readonly regularPrice: number | null;
  readonly quantity: number;
  readonly lineTotal: number;
  readonly sellable: boolean;
  /** Null when nobody knows it at the moment. */
  readonly available: number | null;
  readonly imageUrl: string | null;
  /** The day from which the shop sends it, like "2026-12-31", while that day is still to come. */
  readonly preorderShipsOn: string | null;
}

export interface CartShop {
  readonly shopId: string;
  readonly shopName: string;
  readonly mall: boolean;
  /** See {@link Shop.freeShippingFrom}. */
  readonly freeShippingFrom: number | null;
  /** Null unless the shop is closed today. Nobody can order from it until then. */
  readonly opensOn: string | null;
  readonly items: readonly CartItem[];
}

export interface Cart {
  readonly shops: readonly CartShop[];
}

/** Lowest first; a tier includes the coupons of the tiers below it. */
export type MemberTier = 'BRONZE' | 'SILVER' | 'GOLD';
export type BillingPeriod = 'MONTHLY' | 'ANNUAL';
export type PurchaseKind = 'START' | 'UPGRADE' | 'NEXT_TERM';

export interface SubscriptionTerm {
  readonly tier: MemberTier;
  readonly period: BillingPeriod;
  readonly startsAt: string;
  readonly endsAt: string;
}

/** A plan the customer can buy right now. */
export interface SubscriptionOffer extends SubscriptionTerm {
  readonly kind: PurchaseKind;
  /** Less than the full price for an upgrade. */
  readonly amount: number;
  readonly fullPrice: number;
}

/** Paid like a checkout, with its id. */
export interface SubscriptionPurchase {
  readonly id: string;
  readonly kind: PurchaseKind;
  readonly tier: MemberTier;
  readonly period: BillingPeriod;
  readonly amount: number;
  readonly expiresAt: string;
}

/** What is taken from the wallet for the next term and when, or what would be if it were active. */
export interface SubscriptionRenewal {
  readonly active: boolean;
  readonly tier: MemberTier;
  readonly period: BillingPeriod;
  readonly amount: number;
  readonly chargesAt: string;
  /** There was not enough money in the wallet. It is tried again. */
  readonly failed: boolean;
}

export interface SubscriptionOverview {
  readonly current: SubscriptionTerm | null;
  /** Already paid; starts when the current term ends. */
  readonly next: SubscriptionTerm | null;
  readonly pendingPurchase: SubscriptionPurchase | null;
  /** Null without a membership. */
  readonly renewal: SubscriptionRenewal | null;
  readonly plans: readonly {
    readonly tier: MemberTier;
    readonly monthlyPrice: number;
    readonly annualPrice: number;
    readonly monthlyCouponQuota: number;
  }[];
  readonly offers: readonly SubscriptionOffer[];
}

export interface MemberQuota {
  readonly tier: MemberTier;
  readonly monthlyQuota: number;
  readonly used: number;
  readonly periodEnd: string;
}

export type CouponType = 'PRODUCT' | 'SHIPPING';
export type DiscountKind = 'FIXED' | 'PERCENT';
export type CouponIssuer = 'PLATFORM' | 'SHOP';

export type CouponRejection =
  | 'NOT_FOUND'
  | 'INACTIVE'
  | 'NOT_STARTED'
  | 'EXPIRED'
  | 'USED_UP'
  | 'CUSTOMER_LIMIT'
  | 'OTHER_SHOP'
  | 'MALL_ONLY'
  | 'TIER_REQUIRED'
  | 'QUOTA_USED_UP'
  | 'MIN_SPEND'
  | 'NOTHING_TO_DISCOUNT'
  | 'SAME_TYPE'
  | 'OTHER_ISSUER';

export interface CouponTerms {
  readonly code: string;
  readonly type: CouponType;
  readonly discountKind: DiscountKind;
  readonly discountValue: number;
  readonly minSpend: number;
  readonly maxDiscount: number | null;
  /** Null when it can be used from the moment it was created. */
  readonly startsAt: string | null;
  readonly expiresAt: string;
  /** Null when only the total number of uses counts. */
  readonly perCustomerLimit: number | null;
}

export interface Coupon extends CouponTerms {
  readonly id: string;
  readonly issuer: CouponIssuer;
  readonly scope: 'ALL' | 'SHOP' | 'MALL';
  readonly minTier: MemberTier | null;
}

/** One that this customer can use for what they selected. */
export interface UsableCoupon {
  readonly coupon: Coupon;
  /** What it takes off when it is the only one. */
  readonly discount: number;
}

/** One that the customer put aside. */
export interface CollectedCoupon {
  readonly coupon: Coupon;
  /** Why it cannot be used now, whatever is in the cart. */
  readonly rejection: CouponRejection | null;
}

export interface CouponRequest extends CouponTerms {
  readonly usageLimit: number;
}

export interface ManagedCoupon {
  readonly coupon: Coupon;
  readonly usageLimit: number;
  readonly usedCount: number;
  readonly active: boolean;
}

/** Enough units of the products, or one of each of them. */
export type BundleKind = 'QUANTITY' | 'SET';

/** A promotion that lowers the price of what is bought together from one shop. */
export interface BundleRequest {
  readonly name: string;
  readonly kind: BundleKind;
  /** Empty for all products of the shop. */
  readonly productIds: readonly string[];
  /** Null for a set. */
  readonly minQuantity: number | null;
  readonly percent: number;
  readonly startsAt: string | null;
  readonly expiresAt: string;
}

export interface Bundle extends BundleRequest {
  readonly id: string;
}

export interface ManagedBundle {
  readonly bundle: Bundle;
  readonly active: boolean;
  /** Sold orders it was used in, and what it took off them. */
  readonly orders: number;
  readonly discount: number;
}

/** What one of them takes off a checkout. */
export interface AppliedBundle {
  readonly bundleId: string;
  readonly name: string;
  readonly discount: number;
}

/** One that needs a little more: `missing` units, or products of a set. */
export interface BundleHint {
  readonly shopId: string;
  readonly name: string;
  readonly kind: BundleKind;
  readonly percent: number;
  readonly missing: number;
}

export interface AppliedCoupon {
  readonly code: string;
  readonly issuer: CouponIssuer;
  readonly type: CouponType;
  readonly discount: number;
  /** Chosen by the platform in place of a shop coupon that does not apply. */
  readonly replacement: boolean;
}

/** By shop. A shop without a choice uses its usual carrier. */
export type ChosenCarriers = Readonly<Record<string, Carrier>>;

export interface PreviewRequest {
  readonly variantIds: readonly string[];
  readonly couponCodes: readonly string[];
  readonly usePoints: boolean;
  /** Without it the fees are those for Bangkok. */
  readonly postalCode?: string;
  readonly carriers: ChosenCarriers;
  /** Shops that send what they have now, and pre-orders later. */
  readonly apart: readonly string[];
}

export interface ShopPreview {
  readonly shopId: string;
  readonly subtotal: number;
  readonly shippingFee: number;
  readonly weightGrams: number;
  /** The day from which the shop can send all of it. Null when it can now. */
  readonly shipsOn: string | null;
  readonly carrier: Carrier;
  /** What the order of this shop would cost with each carrier. */
  readonly carriers: readonly { readonly carrier: Carrier; readonly fee: number }[];
  /** Null unless the shop has only a part of it now. */
  readonly parcels: {
    readonly apart: boolean;
    readonly feeTogether: number;
    readonly feeApart: number;
  } | null;
}

export interface CheckoutPreview {
  /** Already without what the `bundles` take off. */
  readonly merchandiseTotal: number;
  readonly shippingTotal: number;
  readonly productDiscount: number;
  readonly shippingDiscount: number;
  /** One point is one baht. */
  readonly pointsDiscount: number;
  readonly grandTotal: number;
  /** `usable` of the balance can lower this price, and `earned` come when the orders are received. */
  readonly points: { readonly balance: number; readonly usable: number; readonly earned: number };
  readonly shops: readonly ShopPreview[];
  readonly appliedCoupons: readonly AppliedCoupon[];
  readonly removedCoupons: readonly { readonly code: string; readonly reason: CouponRejection }[];
  readonly bundles: readonly AppliedBundle[];
  readonly bundleHints: readonly BundleHint[];
  readonly cashRefusal: CashRefusal | null;
}

/** Why the customer cannot pay on delivery. */
export type CashRefusal = 'TOO_EXPENSIVE' | 'PARCELS_NOT_ACCEPTED';

export interface DeliveryAddress {
  readonly recipientName: string;
  readonly phone: string;
  readonly address: string;
}

/** One address of a customer who has any is the default. */
export interface SavedAddress extends DeliveryAddress {
  /** Null in an old address that did not end with one. */
  readonly postalCode: string | null;
  readonly id: string;
  readonly isDefault: boolean;
}

/** As in user-service. */
export const MAX_ADDRESSES = 10;

export interface AddressRequest extends DeliveryAddress {
  readonly postalCode: string;
}

export interface CheckoutRequest extends AddressRequest {
  readonly carriers: ChosenCarriers;
  readonly apart: readonly string[];
  readonly variantIds: readonly string[];
  readonly couponCodes: readonly string[];
  readonly expectedTotal: number;
  readonly usePoints: boolean;
  readonly gift: Gift | null;
  readonly cashOnDelivery: boolean;
}

/** The goods are a present. `message` is for whoever gets it, and can be empty. */
export interface Gift {
  readonly message: string;
  /** On what the shop puts into the parcel. */
  readonly hidePrices: boolean;
}

export type OrderStatus =
  | 'PENDING_STOCK'
  | 'PENDING_PAYMENT'
  | 'PAID'
  | 'SHIPPED'
  | 'EXCHANGE_REQUESTED'
  | 'EXCHANGE_ACCEPTED'
  | 'RETURN_REQUESTED'
  | 'RETURN_DISPUTED'
  | 'RETURNED'
  | 'COMPLETED'
  | 'CANCELLED';

export type ExchangeStatus =
  'REQUESTED' | 'ACCEPTED' | 'SHIPPED' | 'REFUSED' | 'SOLD_OUT' | 'EXPIRED' | 'WITHDRAWN';

/** All units of one variant for as many of another one of the same product. */
export interface Exchange {
  readonly variantId: string;
  readonly replacementVariantId: string;
  readonly replacementOptionLabel: string;
  readonly quantity: number;
  readonly reason: string;
  readonly status: ExchangeStatus;
  /** False until the replacement is kept for the customer. */
  readonly stockReserved: boolean;
  /** Why the seller does not agree. */
  readonly refusal: string | null;
  /** How the customer sends the units back. */
  readonly shipment: Shipment | null;
}

export interface ReturnRequest {
  readonly reason: string;
  /** Why the seller does not agree. */
  readonly refusal: string | null;
  /** What an admin said when they decided. */
  readonly decision: string | null;
  readonly requestedAt: string;
  readonly items: readonly ReturnedItem[];
  /** What the customer gets back when the return is accepted. */
  readonly refundAmount: number;
  /** Points that the customer used and gets back, besides the money. */
  readonly pointsBack: number;
  /** When the seller said how many units can be sold again. */
  readonly restockedAt: string | null;
  /** Null until the customer says how the units go back. */
  readonly shipment: Shipment | null;
}

export interface ReturnedItem {
  readonly variantId: string;
  readonly quantity: number;
  readonly restocked: number;
}

/** Some units of a variant of an order. */
export interface Units {
  readonly variantId: string;
  readonly quantity: number;
}

export type CancelReason =
  | 'OUT_OF_STOCK'
  | 'STOCK_TIMEOUT'
  | 'PAYMENT_FAILED'
  | 'PAYMENT_EXPIRED'
  | 'CUSTOMER_CANCELLED'
  | 'NOT_SHIPPED'
  | 'NOT_ACCEPTED'
  | 'SELLER_BLOCKED';

export interface OrderItem {
  readonly variantId: string;
  readonly productSlug: string;
  readonly productName: string;
  readonly optionLabel: string;
  readonly unitPrice: number;
  readonly quantity: number;
  /** As it was at checkout. */
  readonly imageUrl: string | null;
  /** What a promotion of the shop took off all units together. */
  readonly discount: number;
}

export type Carrier =
  'THAILAND_POST' | 'FLASH_EXPRESS' | 'J_AND_T' | 'KEX' | 'SPX' | 'OTHER' | 'SHOP';

/** In this order. */
export type ParcelStep = 'PICKED_UP' | 'SORTED' | 'OUT_FOR_DELIVERY' | 'DELIVERED';

export interface Shipment {
  readonly carrier: Carrier;
  /** Null only when the shop delivers itself. */
  readonly trackingNumber: string | null;
  /** Null when nobody follows the parcel, empty until the carrier picks it up. */
  readonly progress: readonly { readonly step: ParcelStep; readonly at: string }[] | null;
}

export type NewShipment = Omit<Shipment, 'progress'>;

export interface Order {
  readonly id: string;
  readonly checkoutId: string;
  readonly shopId: string;
  readonly shopName: string;
  readonly status: OrderStatus;
  readonly cancelReason: CancelReason | null;
  /** Only set when the order was cancelled after payment, or at least a part of it returned. */
  readonly refundStatus: 'PENDING' | 'PROCESSING' | 'SUCCEEDED' | 'FAILED' | null;
  /** What the customer chose. Null in orders from before there was a choice. */
  readonly delivery: {
    readonly carrier: Carrier;
    readonly weightGrams: number;
    /** The day from which the shop sends it, when it did not have everything yet. */
    readonly shipsOn: string | null;
  } | null;
  /** Null until it was shipped. */
  readonly shipment: Shipment | null;
  readonly returnRequest: ReturnRequest | null;
  readonly exchange: Exchange | null;
  readonly subtotal: number;
  readonly shippingFee: number;
  readonly productDiscount: number;
  readonly shippingDiscount: number;
  readonly pointsDiscount: number;
  readonly total: number;
  /** Null unless it is paid on delivery. `collectedAt` is null until then. */
  readonly cash: { readonly collectedAt: string | null } | null;
  readonly createdAt: string;
  readonly items: readonly OrderItem[];
}

/** For the customer and for admins. */
export interface OrderDetail {
  readonly order: Order;
  readonly shipTo: DeliveryAddress;
  readonly gift: Gift | null;
}

export interface PointsAccount {
  readonly balance: number;
  /** Those that expire first. */
  readonly expiring: { readonly points: number; readonly at: string } | null;
  /** The latest ones. `points` is negative for those that are gone. */
  readonly entries: readonly {
    readonly kind: 'EARNED' | 'RETURNED' | 'USED' | 'EXPIRED';
    readonly points: number;
    /** Null when they were used. */
    readonly orderId: string | null;
    readonly at: string;
    readonly expiresAt: string | null;
  }[];
}

export interface TaxInvoiceRequest {
  readonly name: string;
  readonly taxId: string;
  readonly address: string;
}

/** Simulated. `total` is what the customer paid and kept, with the tax in it. */
export interface TaxInvoice extends TaxInvoiceRequest {
  readonly number: string;
  readonly net: number;
  readonly vat: number;
  readonly total: number;
  readonly issuedAt: string;
}

/** One in the list of a shop. The name is empty when the customer deleted their account. */
export interface IssuedInvoice extends Omit<TaxInvoice, 'address'> {
  readonly orderId: string;
}

export interface Checkout {
  readonly id: string;
  readonly status: OrderStatus;
  readonly cancelReason: CancelReason | null;
  readonly merchandiseTotal: number;
  readonly shippingTotal: number;
  readonly productDiscount: number;
  readonly shippingDiscount: number;
  readonly grandTotal: number;
  readonly recipientName: string;
  readonly phone: string;
  readonly address: string;
  readonly cashOnDelivery: boolean;
  readonly paymentExpiresAt: string | null;
  readonly orders: readonly Order[];
}

export interface SellerOrder {
  readonly order: Order;
  /** Present only while the seller has to deliver. */
  readonly shipTo: {
    readonly recipientName: string;
    readonly phone: string;
    readonly address: string;
  } | null;
  /** Null unless the goods are a present, and as long as `shipTo` is. */
  readonly gift: Gift | null;
  /** When the platform cancels an unshipped order, completes a shipped one or ends an exchange. */
  readonly deadline: string | null;
}

export type PaymentOutcome = 'SUCCESS' | 'FAILURE' | 'TIMEOUT';

/** Pay from the wallet, or with the simulated provider and the answer it should give. */
export type PaymentChoice = PaymentOutcome | 'WALLET';

export interface Payment {
  readonly checkoutId: string;
  readonly amount: number;
  readonly status:
    | 'PENDING'
    | 'PROCESSING'
    | 'SUCCEEDED'
    | 'FAILED'
    | 'CANCELLED'
    | 'PARTIALLY_REFUNDED'
    | 'REFUNDED';
  readonly fromWallet: boolean;
}

export interface Wallet {
  readonly balance: number;
}

export interface WalletEntry {
  readonly kind: 'TOP_UP' | 'PAYMENT' | 'REFUND' | 'SALE' | 'WITHDRAWAL' | 'FORFEITED';
  /** Negative for money that went out. */
  readonly amount: number;
  readonly balanceAfter: number;
  /** Already taken off a sale. */
  readonly commission: number | null;
  readonly referenceId: string;
  readonly createdAt: string;
}

export type NotificationKind =
  | 'ORDER_SHIPPED'
  | 'ORDER_DELIVERED'
  | 'ORDER_NOT_SHIPPED'
  | 'ORDER_NOT_ACCEPTED'
  | 'ORDER_SELLER_BLOCKED'
  | 'ORDER_AUTO_COMPLETED'
  | 'ORDER_REFUNDED'
  | 'ORDER_RETURN_REFUSED'
  | 'ORDER_RETURN_ACCEPTED'
  | 'ORDER_RETURN_REJECTED'
  | 'ORDER_EXCHANGE_ACCEPTED'
  | 'ORDER_EXCHANGE_SHIPPED'
  | 'ORDER_EXCHANGE_REFUSED'
  | 'ORDER_EXCHANGE_SOLD_OUT'
  | 'ORDER_EXCHANGE_EXPIRED'
  | 'SALE_NEW'
  | 'SALE_CANCELLED'
  | 'SALE_NOT_SHIPPED'
  | 'SALE_COMPLETED'
  | 'SALE_RETURN_REQUESTED'
  | 'SALE_RETURNED'
  | 'SALE_RETURN_DELIVERED'
  | 'SALE_EXCHANGE_REQUESTED'
  | 'SALE_EXCHANGE_EXPIRED'
  | 'SHOP_APPROVED'
  | 'SHOP_REJECTED'
  | 'STAFF_INVITED'
  | 'PRODUCT_REVIEWED'
  | 'REVIEW_REPLIED'
  | 'REVIEW_REMINDER'
  | 'PRODUCT_LOW_STOCK'
  | 'COUPON_EXPIRES'
  | 'PRODUCT_QUESTION'
  | 'QUESTION_ANSWERED'
  | 'WISH_BACK_IN_STOCK'
  | 'WISH_PRICE_DROPPED'
  | 'FOLLOWED_NEW_PRODUCT'
  | 'FOLLOWED_SALE_STARTED'
  | 'ADMIN_RETURN_DISPUTED'
  | 'CHAT_FROM_SHOP'
  | 'CHAT_FROM_CUSTOMER'
  | 'MEMBERSHIP_RENEWS_SOON'
  | 'MEMBERSHIP_RENEWED'
  | 'MEMBERSHIP_NOT_PAID'
  | 'MEMBERSHIP_ENDED';

/** `name` is the one of the other side. */
export interface Conversation {
  readonly id: string;
  readonly shopId: string;
  readonly name: string;
  readonly lastText: string;
  readonly lastFromShop: boolean;
  readonly lastMessageAt: string;
  readonly unread: number;
}

/** The product is what the customer was looking at. Ids rise in the order of the messages. */
export interface ChatMessage {
  readonly id: number;
  readonly fromShop: boolean;
  readonly text: string;
  readonly productName: string | null;
  readonly productSlug: string | null;
  /** The text is empty then. */
  readonly pictureId: string | null;
  /** Nobody in the shop wrote it. */
  readonly automatic: boolean;
  readonly sentAt: string;
}

/** A chat that a customer or a shop asked the admins to look at. */
export interface ChatReport {
  readonly id: string;
  readonly shopName: string;
  readonly customerName: string;
  readonly byShop: boolean;
  readonly reason: string;
  readonly createdAt: string;
}

export type ReportCategory = 'FAKE' | 'PROHIBITED' | 'MISLEADING' | 'OFFENSIVE' | 'SPAM' | 'OTHER';

/** What is reported: a product, or one review or question about it. */
export interface ReportTarget {
  readonly productId: string;
  readonly reviewId: string | null;
  readonly questionId: string | null;
}

/** All open reports about the same thing. `complaints` has the first ones. A product has neither `review` nor `question`. */
export interface ContentReport {
  readonly productId: string;
  readonly productName: string;
  readonly productSlug: string;
  readonly shopName: string;
  readonly review: Review | null;
  readonly question: Question | null;
  readonly reports: number;
  readonly complaints: readonly { readonly category: ReportCategory; readonly text: string }[];
  readonly firstReportedAt: string;
}

/** The other side has read the messages up to `otherReadId`. `open` is false when no more can be written. */
export interface ChatThread {
  readonly name: string;
  readonly open: boolean;
  readonly closedByAdmin: boolean;
  /** This side has reported it, and no admin has decided yet. */
  readonly reported: boolean;
  readonly otherReadId: number;
  readonly messages: readonly ChatMessage[];
}

/** What a user is told outside of the shop. */
export interface PushSettings {
  readonly publicKey: string;
  /** Of all browsers of the user that show messages. */
  readonly endpoints: readonly string[];
}

export interface MessageSettings {
  readonly orderEmails: boolean;
  readonly language: 'th' | 'en';
}

export interface AppNotification {
  readonly id: string;
  readonly kind: NotificationKind;
  readonly orderId: string | null;
  readonly shopName: string;
  readonly productName: string | null;
  readonly otherProducts: number;
  /** For news about a product. */
  readonly productSlug: string | null;
  /** When the product became cheaper. */
  readonly price: number | null;
  readonly createdAt: string;
  readonly read: boolean;
}

export interface SalesDay {
  /** YYYY-MM-DD in Thailand */
  readonly date: string;
  readonly orders: number;
  readonly sales: number;
}

/** How often the pages of products were opened. The products with most views first. */
export interface ProductViews {
  /** Of all products, also of those that are not in the list. */
  readonly total: number;
  readonly products: readonly {
    readonly productId: string;
    readonly slug: string;
    readonly name: string;
    readonly views: number;
  }[];
}

/** How often products came into a cart, and in how many orders they were bought. */
export interface ProductInterest {
  readonly carted: number;
  readonly bought: number;
}

export interface ShopInterest {
  readonly total: ProductInterest;
  /** Without those that nobody put into a cart or bought. */
  readonly products: readonly (ProductInterest & { readonly productId: string })[];
}

/** What each service counts for the overview of the platform. */
export interface CatalogCounts {
  readonly shops: number;
  readonly newShops: number;
  /** On sale. */
  readonly products: number;
  readonly mallApplications: number;
  readonly contentReports: number;
  readonly chatReports: number;
}

export interface UserCounts {
  readonly users: number;
  readonly newUsers: number;
  readonly sellerApplications: number;
}

export interface PlatformSales {
  readonly days: readonly SalesDay[];
  readonly bestShops: readonly {
    readonly shopId: string;
    readonly name: string;
    readonly orders: number;
    readonly sales: number;
  }[];
  readonly disputedReturns: number;
}

export interface SalesSummary {
  readonly days: readonly SalesDay[];
  readonly bestSellers: readonly {
    readonly productId: string;
    readonly slug: string;
    readonly name: string;
    readonly units: number;
  }[];
}

export interface VariantName {
  readonly variantId: string;
  readonly productId: string;
  readonly productName: string;
  readonly optionLabel: string;
}

/** A change of the units on hand. */
export interface StockMovement {
  readonly variantId: string;
  readonly reason: 'OPENED' | 'COUNTED' | 'SOLD' | 'CANCELLED' | 'RETURNED';
  readonly change: number;
  readonly onHandAfter: number;
  readonly orderId: string | null;
  /** Who counted. Null as well when the person deleted their account. */
  readonly actorName: string | null;
  readonly changedAt: string;
}

/** A line of the report about orders. */
export interface OrderReportRow {
  readonly id: string;
  readonly createdAt: string;
  readonly status: OrderStatus;
  readonly products: string;
  readonly units: number;
  readonly subtotal: number;
  readonly productDiscount: number;
  readonly shippingFee: number;
  readonly shippingDiscount: number;
  /** Otherwise the platform paid for the discounts. */
  readonly discountByShop: boolean;
  /** Paid by the platform. */
  readonly pointsDiscount: number;
  readonly total: number;
  readonly refund: number | null;
  readonly refundStatus: Order['refundStatus'];
}

export interface PendingEarnings {
  readonly sellerAmount: number;
  readonly commission: number;
}

export interface ShopStaff {
  readonly id: string;
  readonly username: string;
  readonly displayName: string;
  readonly permissions: readonly ShopPermission[];
  /** False while the invitation is not answered. */
  readonly accepted: boolean;
}
