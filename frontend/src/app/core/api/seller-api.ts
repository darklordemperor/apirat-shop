import { Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { ShopPermission } from '../auth/auth.models';
import {
  BundleRequest,
  CouponRequest,
  ShippingOption,
  MallApplication,
  ProductImport,
  ProductRequest,
  SellerProduct,
  NewShipment,
  Shop,
  StockItem,
  Units,
} from './api.models';
import { ApiWriter } from './api-writer';

/** What a shop does: the owner, and the staff with the permission. Reads use httpResource directly in the pages. */
@Injectable({ providedIn: 'root' })
export class SellerApi extends ApiWriter {
  inviteStaff(username: string, permissions: readonly ShopPermission[]): Promise<unknown> {
    return this.send(() => this.http.post('/api/v1/seller/staff', { username, permissions }));
  }

  changeStaff(id: string, permissions: readonly ShopPermission[]): Promise<unknown> {
    return this.send(() => this.http.put(`/api/v1/seller/staff/${id}`, { permissions }));
  }

  removeStaff(id: string): Promise<unknown> {
    return this.send(() => this.http.delete(`/api/v1/seller/staff/${id}`));
  }

  applyToMall(statement: string): Promise<MallApplication> {
    return this.send(() =>
      this.http.post<MallApplication>('/api/v1/seller/shop/mall-application', { statement }),
    );
  }

  /** Null when the shop never sends for free. */
  updateShipping(
    shippingOptions: readonly ShippingOption[],
    freeShippingFrom: number | null,
  ): Promise<Shop> {
    return this.send(() =>
      this.http.patch<Shop>('/api/v1/seller/shop', { shippingOptions, freeShippingFrom }),
    );
  }

  /** Orders that exist already keep the old name. */
  updateShopProfile(name: string, description: string): Promise<Shop> {
    return this.send(() =>
      this.http.put<Shop>('/api/v1/seller/shop/profile', { name, description }),
    );
  }

  /** Customers cannot order from `closedFrom` until the day before `opensOn`. */
  planHoliday(closedFrom: string, opensOn: string): Promise<Shop> {
    return this.send(() =>
      this.http.put<Shop>('/api/v1/seller/shop/holiday', { closedFrom, opensOn }),
    );
  }

  /** Also opens a shop that is closed right now. */
  cancelHoliday(): Promise<Shop> {
    return this.send(() => this.http.delete<Shop>('/api/v1/seller/shop/holiday'));
  }

  createProduct(product: ProductRequest): Promise<SellerProduct> {
    return this.send(() => this.http.post<SellerProduct>('/api/v1/seller/products', product));
  }

  updateProduct(id: string, version: number, product: ProductRequest): Promise<SellerProduct> {
    return this.send(() =>
      this.http.put<SellerProduct>(`/api/v1/seller/products/${id}`, { version, product }),
    );
  }

  /** Null takes the picture away. */
  setProductPicture(id: string, picture: Blob | null): Promise<unknown> {
    return this.setPicture(`/api/v1/seller/products/${id}/picture`, picture);
  }

  /** For one value of the first option group. */
  setOptionPicture(id: string, value: string, picture: Blob | null): Promise<unknown> {
    return this.setPicture(`/api/v1/seller/products/${id}/option-picture`, picture, { value });
  }

  /** Shown after the other pictures of the product. */
  addProductPicture(id: string, picture: Blob): Promise<{ readonly imageUrl: string }> {
    return this.send(() =>
      this.http.post<{ readonly imageUrl: string }>(
        `/api/v1/seller/products/${id}/pictures`,
        picture,
        { headers: { 'Content-Type': picture.type } },
      ),
    );
  }

  /** For a picture of {@link addProductPicture}. */
  removeProductPicture(id: string, imageUrl: string): Promise<unknown> {
    const pictureId = imageUrl.split('/').at(-1);
    return this.send(() => this.http.delete(`/api/v1/seller/products/${id}/pictures/${pictureId}`));
  }

  /** A file in the format of /api/v1/seller/products/csv. */
  importProducts(file: Blob): Promise<ProductImport> {
    return this.send(() =>
      this.http.post<ProductImport>('/api/v1/seller/products/csv', file, {
        headers: { 'Content-Type': 'text/csv' },
      }),
    );
  }

  setProductHidden(id: string, hidden: boolean): Promise<unknown> {
    return this.send(() => this.http.put(`/api/v1/seller/products/${id}/hidden`, { hidden }));
  }

  deleteProduct(id: string): Promise<unknown> {
    return this.send(() => this.http.delete(`/api/v1/seller/products/${id}`));
  }

  setStock(variantId: string, onHand: number, expectedOnHand: number): Promise<StockItem> {
    return this.send(() =>
      this.http.put<StockItem>(`/api/v1/seller/inventory/${variantId}`, { onHand, expectedOnHand }),
    );
  }

  /** Days like "2026-12-31", the last one included. */
  report<Row>(url: string, from: string, to: string): Promise<readonly Row[]> {
    return firstValueFrom(this.http.get<readonly Row[]>(url, { params: { from, to } }));
  }

  /** Null takes the reply away. */
  replyToReview(id: string, text: string | null): Promise<unknown> {
    const url = `/api/v1/seller/reviews/${id}/reply`;
    return this.send(() => (text === null ? this.http.delete(url) : this.http.put(url, { text })));
  }

  answerQuestion(id: string, text: string): Promise<unknown> {
    return this.send(() => this.http.put(`/api/v1/seller/questions/${id}/answer`, { text }));
  }

  createShopCoupon(terms: CouponRequest): Promise<unknown> {
    return this.send(() => this.http.post('/api/v1/seller/coupons', terms));
  }

  createBundle(bundle: BundleRequest): Promise<unknown> {
    return this.send(() => this.http.post('/api/v1/seller/bundles', bundle));
  }

  setBundleActive(id: string, active: boolean): Promise<unknown> {
    return this.send(() => this.http.put(`/api/v1/seller/bundles/${id}/active`, { active }));
  }

  setCouponActive(issuer: 'admin' | 'seller', id: string, active: boolean): Promise<unknown> {
    return this.send(() => this.http.put(`/api/v1/${issuer}/coupons/${id}/active`, { active }));
  }

  acceptReturn(orderId: string): Promise<unknown> {
    return this.send(() => this.http.post(`/api/v1/seller/orders/${orderId}/return/accept`, {}));
  }

  /** Once per order, for the returned units that can be sold again. */
  restockReturn(orderId: string, items: readonly Units[]): Promise<unknown> {
    return this.send(() =>
      this.http.post(`/api/v1/seller/orders/${orderId}/return/restock`, { items }),
    );
  }

  refuseReturn(orderId: string, reason: string): Promise<unknown> {
    return this.send(() =>
      this.http.post(`/api/v1/seller/orders/${orderId}/return/refuse`, { reason }),
    );
  }

  shipOrder(orderId: string, shipment: NewShipment): Promise<unknown> {
    return this.send(() => this.http.post(`/api/v1/seller/orders/${orderId}/ship`, shipment));
  }

  correctShipment(orderId: string, shipment: NewShipment): Promise<unknown> {
    return this.send(() => this.http.put(`/api/v1/seller/orders/${orderId}/shipment`, shipment));
  }
}
