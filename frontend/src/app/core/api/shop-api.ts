import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom, Observable, switchMap } from 'rxjs';
import {
  Checkout,
  CheckoutRequest,
  Payment,
  PaymentOutcome,
  ProductRequest,
  SellerApplication,
  SellerApplicationRequest,
  SellerProduct,
  Shop,
  StockItem,
} from './api.models';

/**
 * State-changing calls to the BFF. Reads use httpResource directly in the pages.
 */
@Injectable({ providedIn: 'root' })
export class ShopApi {
  private readonly http = inject(HttpClient);

  applyAsSeller(request: SellerApplicationRequest): Promise<SellerApplication> {
    return this.send(() =>
      this.http.post<SellerApplication>('/api/v1/seller-applications', request),
    );
  }

  approveApplication(id: string): Promise<unknown> {
    return this.send(() => this.http.post(`/api/v1/admin/seller-applications/${id}/approve`, {}));
  }

  rejectApplication(id: string, reason: string): Promise<unknown> {
    return this.send(() =>
      this.http.post(`/api/v1/admin/seller-applications/${id}/reject`, { reason }),
    );
  }

  setUserBlocked(id: string, blocked: boolean): Promise<unknown> {
    return this.send(() => this.http.patch(`/api/v1/admin/users/${id}/block`, { blocked }));
  }

  setProductBlocked(id: string, blocked: boolean): Promise<unknown> {
    return this.send(() => this.http.patch(`/api/v1/admin/products/${id}/block`, { blocked }));
  }

  deleteProductAsAdmin(id: string): Promise<unknown> {
    return this.send(() => this.http.delete(`/api/v1/admin/products/${id}`));
  }

  updateShippingFee(shippingFee: number): Promise<Shop> {
    return this.send(() => this.http.patch<Shop>('/api/v1/seller/shop', { shippingFee }));
  }

  createProduct(product: ProductRequest): Promise<SellerProduct> {
    return this.send(() => this.http.post<SellerProduct>('/api/v1/seller/products', product));
  }

  updateProduct(id: string, version: number, product: ProductRequest): Promise<SellerProduct> {
    return this.send(() =>
      this.http.put<SellerProduct>(`/api/v1/seller/products/${id}`, { version, product }),
    );
  }

  deleteProduct(id: string): Promise<unknown> {
    return this.send(() => this.http.delete(`/api/v1/seller/products/${id}`));
  }

  setStock(variantId: string, onHand: number, expectedOnHand: number): Promise<StockItem> {
    return this.send(() =>
      this.http.put<StockItem>(`/api/v1/seller/inventory/${variantId}`, { onHand, expectedOnHand }),
    );
  }

  addToCart(variantId: string, quantity: number): Promise<unknown> {
    return this.send(() => this.http.post('/api/v1/cart/items', { variantId, quantity }));
  }

  setCartQuantity(variantId: string, quantity: number): Promise<unknown> {
    return this.send(() => this.http.put(`/api/v1/cart/items/${variantId}`, { quantity }));
  }

  removeFromCart(variantId: string): Promise<unknown> {
    return this.send(() => this.http.delete(`/api/v1/cart/items/${variantId}`));
  }

  /** Repeating a call with the same key returns the first checkout instead of placing another one. */
  placeCheckout(request: CheckoutRequest, idempotencyKey: string): Promise<Checkout> {
    return this.send(() =>
      this.http.post<Checkout>('/api/v1/checkout', request, {
        headers: { 'Idempotency-Key': idempotencyKey },
      }),
    );
  }

  pay(checkoutId: string, outcome: PaymentOutcome, idempotencyKey: string): Promise<Payment> {
    return this.send(() =>
      this.http.post<Payment>(
        `/api/v1/payments/${checkoutId}/charge`,
        { outcome },
        { headers: { 'Idempotency-Key': idempotencyKey } },
      ),
    );
  }

  /** The gateway only issues the XSRF-TOKEN cookie on request, so ask for it before every write. */
  private send<T>(request: () => Observable<T>): Promise<T> {
    return firstValueFrom(this.http.get('/api/v1/auth/csrf').pipe(switchMap(request)));
  }
}
