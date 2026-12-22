export interface Page<T> {
  readonly items: readonly T[];
  readonly page: number;
  readonly size: number;
  readonly totalItems: number;
  readonly totalPages: number;
}

export interface Category {
  readonly id: string;
  readonly slug: string;
  readonly name: string;
}

export interface Shop {
  readonly id: string;
  readonly name: string;
  readonly description: string;
  readonly shippingFee: number;
  readonly mall: boolean;
}

export interface ProductCard {
  readonly id: string;
  readonly slug: string;
  readonly name: string;
  readonly shopId: string;
  readonly shopName: string;
  readonly mall: boolean;
  readonly minPrice: number;
  readonly maxPrice: number;
  readonly variantCount: number;
}

export interface ManagedProduct {
  readonly id: string;
  readonly slug: string;
  readonly name: string;
  readonly shopName: string;
  readonly minPrice: number;
  readonly maxPrice: number;
  readonly variantCount: number;
  readonly blocked: boolean;
  readonly sellerBlocked: boolean;
}

export interface OptionGroup {
  readonly name: string;
  readonly values: readonly string[];
}

export interface ProductVariant {
  readonly id: string;
  readonly sku: string;
  readonly price: number;
  /** One value per option group, in group order. Empty for the default variant. */
  readonly optionValues: readonly string[];
}

export interface ProductDetail {
  readonly id: string;
  readonly slug: string;
  readonly name: string;
  readonly description: string;
  readonly category: Category;
  readonly shop: Shop;
  readonly optionGroups: readonly OptionGroup[];
  readonly variants: readonly ProductVariant[];
}

export interface SellerProduct {
  readonly id: string;
  readonly name: string;
  readonly description: string;
  readonly categoryId: string;
  readonly blocked: boolean;
  readonly version: number;
  readonly optionGroups: readonly OptionGroup[];
  readonly variants: readonly ProductVariant[];
}

export interface ProductRequest {
  readonly name: string;
  readonly description: string;
  readonly categoryId: string;
  readonly optionGroups: readonly OptionGroup[];
  readonly variants: readonly Omit<ProductVariant, 'id'>[];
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
  readonly quantity: number;
  readonly lineTotal: number;
  readonly sellable: boolean;
  readonly available: number;
}

export interface CartShop {
  readonly shopId: string;
  readonly shopName: string;
  readonly shippingFee: number;
  readonly items: readonly CartItem[];
}

export interface Cart {
  readonly shops: readonly CartShop[];
}

export interface CheckoutRequest {
  readonly variantIds: readonly string[];
  readonly expectedTotal: number;
  readonly recipientName: string;
  readonly phone: string;
  readonly address: string;
}

export type OrderStatus =
  'PENDING_STOCK' | 'PENDING_PAYMENT' | 'PAID' | 'SHIPPED' | 'COMPLETED' | 'CANCELLED';

export type CancelReason =
  'OUT_OF_STOCK' | 'PAYMENT_FAILED' | 'PAYMENT_EXPIRED' | 'CUSTOMER_CANCELLED' | 'NOT_SHIPPED';

export interface OrderItem {
  readonly variantId: string;
  readonly productSlug: string;
  readonly productName: string;
  readonly optionLabel: string;
  readonly unitPrice: number;
  readonly quantity: number;
}

export interface Order {
  readonly id: string;
  readonly checkoutId: string;
  readonly shopName: string;
  readonly status: OrderStatus;
  readonly cancelReason: CancelReason | null;
  /** Only set when the order was cancelled after payment. */
  readonly refundStatus: 'PENDING' | 'PROCESSING' | 'SUCCEEDED' | 'FAILED' | null;
  readonly subtotal: number;
  readonly shippingFee: number;
  readonly total: number;
  readonly createdAt: string;
  readonly items: readonly OrderItem[];
}

export interface Checkout {
  readonly id: string;
  readonly status: OrderStatus;
  readonly cancelReason: CancelReason | null;
  readonly merchandiseTotal: number;
  readonly shippingTotal: number;
  readonly grandTotal: number;
  readonly recipientName: string;
  readonly phone: string;
  readonly address: string;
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
  /** When the platform cancels an unshipped order or completes a shipped one. */
  readonly deadline: string | null;
}

export type PaymentOutcome = 'SUCCESS' | 'FAILURE' | 'TIMEOUT';

export interface Payment {
  readonly checkoutId: string;
  readonly amount: number;
  readonly status: 'PENDING' | 'PROCESSING' | 'SUCCEEDED' | 'FAILED' | 'CANCELLED' | 'REFUNDED';
}
