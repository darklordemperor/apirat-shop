import { Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import { ShopPermission } from '../auth/auth.models';
import {
  AutoReply,
  BundleRequest,
  CouponRequest,
  EditedShopFront,
  ShippingOption,
  MallApplication,
  PriceChange,
  PriceChangeResult,
  ProductImport,
  ProductRequest,
  QuickReplies,
  SellerProduct,
  NewShipment,
  Shop,
  ShopFrontRequest,
  StockChange,
  StockChangeResult,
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

  /** A draft is not on sale and needs no description. */
  createProduct(product: ProductRequest, draft = false): Promise<SellerProduct> {
    return this.send(() =>
      this.http.post<SellerProduct>('/api/v1/seller/products', product, {
        params: draft ? { draft } : {},
      }),
    );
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

  /** Null takes the video away. */
  setProductVideo(id: string, video: Blob | null): Promise<unknown> {
    return this.setPicture(`/api/v1/seller/products/${id}/video`, video);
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

  /** A hidden one can go on sale by itself at `publishAt`. */
  setProductHidden(id: string, hidden: boolean, publishAt: string | null = null): Promise<unknown> {
    return this.send(() =>
      this.http.put(`/api/v1/seller/products/${id}/hidden`, { hidden, publishAt }),
    );
  }

  /** Every product is saved on its own; the answer has one entry for each. */
  changePrices(changes: readonly PriceChange[]): Promise<readonly PriceChangeResult[]> {
    return this.send(() =>
      this.http.put<readonly PriceChangeResult[]>('/api/v1/seller/products/prices', changes),
    );
  }

  /** As {@link changePrices}, by variant. */
  changeStock(changes: readonly StockChange[]): Promise<readonly StockChangeResult[]> {
    return this.send(() =>
      this.http.put<readonly StockChangeResult[]>('/api/v1/seller/inventory', changes),
    );
  }

  arrangeShop(front: ShopFrontRequest): Promise<EditedShopFront> {
    return this.send(() => this.http.put<EditedShopFront>('/api/v1/seller/shop/front', front));
  }

  replaceShopCover(picture: Blob): Promise<{ readonly imageUrl: string }> {
    return this.send(() =>
      this.http.put<{ readonly imageUrl: string }>('/api/v1/seller/shop/front/cover', picture, {
        headers: { 'Content-Type': picture.type },
      }),
    );
  }

  removeShopCover(): Promise<unknown> {
    return this.send(() => this.http.delete('/api/v1/seller/shop/front/cover'));
  }

  /** Null to answer nothing. */
  saveAutoReply(reply: AutoReply | null): Promise<unknown> {
    const url = '/api/v1/seller/conversations/auto-reply';
    return this.send(() => (reply ? this.http.put(url, reply) : this.http.delete(url)));
  }

  /** All of them, in the order in which they are shown. */
  saveQuickReplies(replies: QuickReplies): Promise<unknown> {
    return this.send(() => this.http.put('/api/v1/seller/conversations/quick-replies', replies));
  }

  deleteProduct(id: string): Promise<unknown> {
    return this.send(() => this.http.delete(`/api/v1/seller/products/${id}`));
  }

  setStock(variantId: string, onHand: number, expectedOnHand: number): Promise<StockItem> {
    return this.send(() =>
      this.http.put<StockItem>(`/api/v1/seller/inventory/${variantId}`, { onHand, expectedOnHand }),
    );
  }

  /** `units` is null for never, and 0 for only when it is sold out. */
  setLowStockWarning(productId: string, units: number | null): Promise<unknown> {
    return this.send(() =>
      this.http.put(`/api/v1/seller/inventory/low-stock/${productId}`, { units }),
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

  acceptExchange(orderId: string): Promise<unknown> {
    return this.send(() => this.http.post(`/api/v1/seller/orders/${orderId}/exchange/accept`, {}));
  }

  refuseExchange(orderId: string, reason: string): Promise<unknown> {
    return this.send(() =>
      this.http.post(`/api/v1/seller/orders/${orderId}/exchange/refuse`, { reason }),
    );
  }

  /** `restock` puts the units that came back on sale again. */
  shipReplacement(orderId: string, shipment: NewShipment, restock: boolean): Promise<unknown> {
    return this.send(() =>
      this.http.post(`/api/v1/seller/orders/${orderId}/exchange/ship`, { shipment, restock }),
    );
  }

  shipOrder(orderId: string, shipment: NewShipment): Promise<unknown> {
    return this.send(() => this.http.post(`/api/v1/seller/orders/${orderId}/ship`, shipment));
  }

  /** The parcel of an order that is paid on delivery came back. */
  markNotAccepted(orderId: string): Promise<unknown> {
    return this.send(() => this.http.post(`/api/v1/seller/orders/${orderId}/not-accepted`, {}));
  }

  correctShipment(orderId: string, shipment: NewShipment): Promise<unknown> {
    return this.send(() => this.http.put(`/api/v1/seller/orders/${orderId}/shipment`, shipment));
  }
}
