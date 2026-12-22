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
