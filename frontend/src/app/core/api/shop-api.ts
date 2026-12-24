import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom, Observable, retry, switchMap, throwError, timer } from 'rxjs';
import { ShopPermission } from '../auth/auth.models';
import {
  BillingPeriod,
  ChatMessage,
  ChatThread,
  MessageSettings,
  Checkout,
  CheckoutPreview,
  CheckoutRequest,
  BundleRequest,
  CouponRequest,
  AddressRequest,
  PreviewRequest,
  ShippingOption,
  MallApplication,
  MemberTier,
  Order,
  Payment,
  PaymentChoice,
  PaymentOutcome,
  ProductDetail,
  ProductImport,
  ProductRequest,
  SellerApplication,
  SellerApplicationRequest,
  SellerProduct,
  NewShipment,
  Shop,
  StockItem,
  SubscriptionPurchase,
  TaxInvoiceRequest,
  Units,
  ReportCategory,
  ReportTarget,
} from './api.models';

const PAYMENT_RETRY_MS = 1000;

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

  inviteStaff(username: string, permissions: readonly ShopPermission[]): Promise<unknown> {
    return this.send(() => this.http.post('/api/v1/seller/staff', { username, permissions }));
  }

  changeStaff(id: string, permissions: readonly ShopPermission[]): Promise<unknown> {
    return this.send(() => this.http.put(`/api/v1/seller/staff/${id}`, { permissions }));
  }

  removeStaff(id: string): Promise<unknown> {
    return this.send(() => this.http.delete(`/api/v1/seller/staff/${id}`));
  }

  acceptStaffInvitation(id: string): Promise<unknown> {
    return this.send(() => this.http.post(`/api/v1/staff-memberships/${id}/accept`, {}));
  }

  /** Declines the invitation or stops working there. */
  leaveShop(id: string): Promise<unknown> {
    return this.send(() => this.http.delete(`/api/v1/staff-memberships/${id}`));
  }

  applyToMall(statement: string): Promise<MallApplication> {
    return this.send(() =>
      this.http.post<MallApplication>('/api/v1/seller/shop/mall-application', { statement }),
    );
  }

  approveMallApplication(id: string): Promise<unknown> {
    return this.send(() => this.http.post(`/api/v1/admin/mall-applications/${id}/approve`, {}));
  }

  refuseMallApplication(
    id: string,
    decision: 'reject' | 'revoke',
    reason: string,
  ): Promise<unknown> {
    return this.send(() =>
      this.http.post(`/api/v1/admin/mall-applications/${id}/${decision}`, { reason }),
    );
  }

  decideDeadLetter(service: string, id: string, decision: 'replay' | 'discard'): Promise<unknown> {
    return this.send(() =>
      this.http.post(`/api/v1/admin/dead-letters/${service}/${id}/${decision}`, {}),
    );
  }

  /** Compares money and stock with the orders now, instead of at night. */
  checkBooks(): Promise<{ readonly checkouts: number }> {
    return this.send(() =>
      this.http.post<{ readonly checkouts: number }>('/api/v1/admin/books/checks', {}),
    );
  }

  settleBookDifference(service: string, id: string, note: string): Promise<unknown> {
    return this.send(() => this.http.post(`/api/v1/admin/books/${service}/${id}/settle`, { note }));
  }

  /** Blocking needs a reason, which other admins can read later. */
  setUserBlocked(id: string, blocked: boolean, reason?: string): Promise<unknown> {
    return this.send(() => this.http.patch(`/api/v1/admin/users/${id}/block`, { blocked, reason }));
  }

  /** For a user who lost the phone. */
  removeAuthenticators(userId: string): Promise<unknown> {
    return this.send(() => this.http.delete(`/api/v1/admin/users/${userId}/authenticators`));
  }

  deleteAccount(username: string, giveUpBalance: boolean): Promise<unknown> {
    return this.send(() =>
      this.http.post('/api/v1/users/me/deletion', { username, giveUpBalance }),
    );
  }

  /** Everything that the services know about the user, by the name of the service. */
  async myData(): Promise<Record<string, unknown>> {
    const services = [
      'user-service',
      'catalog-service',
      'inventory-service',
      'order-service',
      'mock-payment-service',
    ];
    const answers = await Promise.all(
      services.map((service) => firstValueFrom(this.http.get(`/api/v1/my-data/${service}`))),
    );
    return Object.fromEntries(services.map((service, index) => [service, answers[index]]));
  }

  /** Blocking needs a reason, which other admins can read later. */
  setProductBlocked(id: string, blocked: boolean, reason?: string): Promise<unknown> {
    return this.send(() =>
      this.http.patch(`/api/v1/admin/products/${id}/block`, { blocked, reason }),
    );
  }

  deleteProductAsAdmin(id: string, reason: string): Promise<unknown> {
    return this.send(() => this.http.delete(`/api/v1/admin/products/${id}`, { body: { reason } }));
  }

  createCategory(slug: string, name: string): Promise<unknown> {
    return this.send(() => this.http.post('/api/v1/admin/categories', { slug, name }));
  }

  renameCategory(id: string, name: string): Promise<unknown> {
    return this.send(() => this.http.patch(`/api/v1/admin/categories/${id}`, { name }));
  }

  /** Names every category once, in the order customers should see. */
  reorderCategories(ids: readonly string[]): Promise<unknown> {
    return this.send(() => this.http.put('/api/v1/admin/categories/order', ids));
  }

  /** Every product needs a category, so they move to another one. */
  deleteCategory(id: string, moveProductsTo: string, reason: string): Promise<unknown> {
    return this.send(() =>
      this.http.delete(`/api/v1/admin/categories/${id}`, { body: { moveProductsTo, reason } }),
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

  /** `chat` is the address of one conversation. With neither limit it is the newest messages. */
  chatMessages(
    chat: string,
    range: { readonly before?: number; readonly after?: number },
  ): Promise<ChatThread> {
    return firstValueFrom(this.http.get<ChatThread>(`${chat}/messages`, { params: { ...range } }));
  }

  sendChatMessage(chat: string, text: string, productId: string | null): Promise<unknown> {
    return this.send(() => this.http.post(`${chat}/messages`, { text, productId }));
  }

  sendChatPicture(chat: string, picture: Blob): Promise<unknown> {
    return this.send(() =>
      this.http.post(`${chat}/pictures`, picture, { headers: { 'Content-Type': picture.type } }),
    );
  }

  changeMessageSettings(settings: MessageSettings): Promise<unknown> {
    return this.send(() => this.http.put('/api/v1/users/me/message-settings', settings));
  }

  savePushSubscription(
    subscription: PushSubscriptionJSON,
    language: 'th' | 'en',
  ): Promise<unknown> {
    return this.send(() =>
      this.http.post('/api/v1/users/me/push-subscriptions', { ...subscription, language }),
    );
  }

  reportChat(chat: string, reason: string): Promise<unknown> {
    return this.send(() => this.http.post(`${chat}/report`, { reason }));
  }

  reportedMessages(reportId: string, before?: number): Promise<readonly ChatMessage[]> {
    return firstValueFrom(
      this.http.get<readonly ChatMessage[]>(`/api/v1/admin/chat-reports/${reportId}/messages`, {
        params: before === undefined ? {} : { before },
      }),
    );
  }

  decideChatReport(reportId: string, closeChat: boolean, reason: string): Promise<unknown> {
    return this.send(() =>
      this.http.post(`/api/v1/admin/chat-reports/${reportId}/decision`, { closeChat, reason }),
    );
  }

  reportContent(target: ReportTarget, category: ReportCategory, text: string): Promise<unknown> {
    const { productId, reviewId, questionId } = target;
    return this.send(() =>
      this.http.post(`/api/v1/products/${productId}/reports`, {
        reviewId,
        questionId,
        category,
        text,
      }),
    );
  }

  /** With `remove` the product is blocked, or the review or question deleted. */
  decideContentReport(target: ReportTarget, remove: boolean, reason: string): Promise<unknown> {
    return this.send(() =>
      this.http.post('/api/v1/admin/content-reports/decision', { ...target, remove, reason }),
    );
  }

  markChatRead(chat: string, until: number): Promise<unknown> {
    return this.send(() => this.http.post(`${chat}/read`, { until }));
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

  countSearch(q: string): Promise<unknown> {
    return this.send(() => this.http.post('/api/v1/products/popular-searches', { q }));
  }

  /** As it is now: until a page is quiet, Angular would answer with the copy that came with the page. */
  countView(productId: string): Promise<unknown> {
    return this.send(() => this.http.post(`/api/v1/products/${productId}/views`, null));
  }

  getProduct(slug: string): Promise<ProductDetail> {
    return firstValueFrom(
      this.http.get<ProductDetail>(`/api/v1/products/${encodeURIComponent(slug)}`, {
        transferCache: false,
      }),
    );
  }

  /** Days like "2026-12-31", the last one included. */
  report<Row>(url: string, from: string, to: string): Promise<readonly Row[]> {
    return firstValueFrom(this.http.get<readonly Row[]>(url, { params: { from, to } }));
  }

  saveReview(productId: string, stars: number, text: string): Promise<unknown> {
    return this.send(() => this.http.put(ownReviewUrl(productId), { stars, text }));
  }

  addReviewPicture(productId: string, picture: Blob): Promise<unknown> {
    return this.send(() =>
      this.http.post(`${ownReviewUrl(productId)}/pictures`, picture, {
        headers: { 'Content-Type': picture.type },
      }),
    );
  }

  removeReviewPicture(productId: string, imageUrl: string): Promise<unknown> {
    const pictureId = imageUrl.split('/').at(-1);
    return this.send(() => this.http.delete(`${ownReviewUrl(productId)}/pictures/${pictureId}`));
  }

  deleteOwnReview(productId: string): Promise<unknown> {
    return this.send(() => this.http.delete(ownReviewUrl(productId)));
  }

  setReviewHelpful(productId: string, reviewId: string, helpful: boolean): Promise<unknown> {
    const url = `/api/v1/products/${productId}/reviews/${reviewId}/helpful`;
    return this.send(() => (helpful ? this.http.put(url, null) : this.http.delete(url)));
  }

  deleteReviewAsAdmin(id: string, reason: string): Promise<unknown> {
    return this.send(() => this.http.delete(`/api/v1/admin/reviews/${id}`, { body: { reason } }));
  }

  /** Null takes the reply away. */
  replyToReview(id: string, text: string | null): Promise<unknown> {
    const url = `/api/v1/seller/reviews/${id}/reply`;
    return this.send(() => (text === null ? this.http.delete(url) : this.http.put(url, { text })));
  }

  askQuestion(productId: string, text: string): Promise<unknown> {
    return this.send(() => this.http.post(`/api/v1/products/${productId}/questions`, { text }));
  }

  deleteQuestion(productId: string, id: string): Promise<unknown> {
    return this.send(() => this.http.delete(`/api/v1/products/${productId}/questions/${id}`));
  }

  answerQuestion(id: string, text: string): Promise<unknown> {
    return this.send(() => this.http.put(`/api/v1/seller/questions/${id}/answer`, { text }));
  }

  /** `until` is the time of the newest one the user saw. */
  markNotificationsRead(until: string): Promise<unknown> {
    return this.send(() => this.http.post('/api/v1/notifications/read', { until }));
  }

  setWished(productId: string, wished: boolean): Promise<unknown> {
    const url = `/api/v1/wishlist/${productId}`;
    return this.send(() => (wished ? this.http.put(url, {}) : this.http.delete(url)));
  }

  setFollowed(shopId: string, followed: boolean): Promise<unknown> {
    const url = `/api/v1/followed-shops/${shopId}`;
    return this.send(() => (followed ? this.http.put(url, {}) : this.http.delete(url)));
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

  /** Adds an address, or changes the one with this id. */
  saveAddress(address: AddressRequest, id?: string): Promise<unknown> {
    const url = '/api/v1/users/me/addresses';
    return this.send(() =>
      id ? this.http.put(`${url}/${id}`, address) : this.http.post(url, address),
    );
  }

  setDefaultAddress(id: string): Promise<unknown> {
    return this.send(() => this.http.put(`/api/v1/users/me/addresses/${id}/default`, {}));
  }

  deleteAddress(id: string): Promise<unknown> {
    return this.send(() => this.http.delete(`/api/v1/users/me/addresses/${id}`));
  }

  previewCheckout(request: PreviewRequest): Promise<CheckoutPreview> {
    return this.send(() => this.http.post<CheckoutPreview>('/api/v1/checkout/preview', request));
  }

  createPlatformCoupon(
    scope: 'ALL' | 'MALL',
    minTier: MemberTier | null,
    terms: CouponRequest,
  ): Promise<unknown> {
    return this.send(() => this.http.post('/api/v1/admin/coupons', { scope, minTier, terms }));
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

  /** Repeating a call with the same key returns the first checkout instead of placing another one. */
  placeCheckout(request: CheckoutRequest, idempotencyKey: string): Promise<Checkout> {
    return this.send(() =>
      this.http.post<Checkout>('/api/v1/checkout', request, {
        headers: { 'Idempotency-Key': idempotencyKey },
      }),
    );
  }

  issueTaxInvoice(orderId: string, request: TaxInvoiceRequest): Promise<unknown> {
    return this.send(() => this.http.post(`/api/v1/orders/${orderId}/tax-invoice`, request));
  }

  /** Replaces an earlier purchase that is still unpaid. Pay it with {@link pay}. */
  startSubscriptionPurchase(
    tier: MemberTier,
    period: BillingPeriod,
  ): Promise<SubscriptionPurchase> {
    return this.send(() =>
      this.http.post<SubscriptionPurchase>('/api/v1/subscriptions/purchases', { tier, period }),
    );
  }

  /**
   * Pays a checkout or a subscription purchase.
   *
   * The payment is opened by an event just after the checkout asks for it, so a quick customer can be
   * faster (404). Waits for it, with the same key so nothing is ever charged twice.
   */
  pay(checkoutId: string, choice: PaymentChoice, idempotencyKey: string): Promise<Payment> {
    return this.send(() =>
      this.http
        .post<Payment>(
          `/api/v1/payments/${checkoutId}/${choice === 'WALLET' ? 'charge-wallet' : 'charge'}`,
          choice === 'WALLET' ? {} : { outcome: choice },
          { headers: { 'Idempotency-Key': idempotencyKey } },
        )
        .pipe(
          retry({
            count: 5,
            delay: (error: unknown) =>
              error instanceof HttpErrorResponse && error.status === 404
                ? timer(PAYMENT_RETRY_MS)
                : throwError(() => error),
          }),
        ),
    );
  }

  /** Only before payment; a paid order is cancelled with {@link cancelOrder}. */
  cancelCheckout(checkoutId: string): Promise<Checkout> {
    return this.send(() => this.http.post<Checkout>(`/api/v1/checkout/${checkoutId}/cancel`, {}));
  }

  cancelOrder(
    orderId: string,
    simulatedRefundOutcome: PaymentOutcome,
    refundToWallet: boolean,
  ): Promise<Order> {
    return this.send(() =>
      this.http.post<Order>(`/api/v1/orders/${orderId}/cancel`, {
        simulatedRefundOutcome,
        refundToWallet,
      }),
    );
  }

  /** Top-up or withdrawal of a wallet; `outcome` is what the simulated bank answers. */
  transferMoney(
    url: string,
    amount: number,
    outcome: PaymentOutcome,
    idempotencyKey: string,
  ): Promise<unknown> {
    return this.send(() =>
      this.http.post(url, { amount, outcome }, { headers: { 'Idempotency-Key': idempotencyKey } }),
    );
  }

  confirmReceived(orderId: string): Promise<Order> {
    return this.send(() => this.http.post<Order>(`/api/v1/orders/${orderId}/complete`, {}));
  }

  /** Only for a shipped order that is not confirmed yet. */
  requestReturn(
    orderId: string,
    items: readonly Units[],
    reason: string,
    simulatedRefundOutcome: PaymentOutcome,
    refundToWallet: boolean,
  ): Promise<unknown> {
    return this.send(() =>
      this.http.post(`/api/v1/orders/${orderId}/return`, {
        reason,
        items,
        simulatedRefundOutcome,
        refundToWallet,
      }),
    );
  }

  /** Only after the return was accepted. */
  sendBack(orderId: string, shipment: NewShipment): Promise<unknown> {
    return this.send(() => this.http.put(`/api/v1/orders/${orderId}/return/shipment`, shipment));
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

  decideReturn(orderId: string, refund: boolean, reason: string): Promise<unknown> {
    return this.send(() =>
      this.http.post(`/api/v1/admin/returns/${orderId}/decision`, { refund, reason }),
    );
  }

  retryRefund(orderId: string, outcome: PaymentOutcome, idempotencyKey: string): Promise<unknown> {
    return this.send(() =>
      this.http.post(
        `/api/v1/payments/refunds/${orderId}/retry`,
        { outcome },
        { headers: { 'Idempotency-Key': idempotencyKey } },
      ),
    );
  }

  shipOrder(orderId: string, shipment: NewShipment): Promise<unknown> {
    return this.send(() => this.http.post(`/api/v1/seller/orders/${orderId}/ship`, shipment));
  }

  correctShipment(orderId: string, shipment: NewShipment): Promise<unknown> {
    return this.send(() => this.http.put(`/api/v1/seller/orders/${orderId}/shipment`, shipment));
  }

  private setPicture(
    url: string,
    picture: Blob | null,
    params: Record<string, string> = {},
  ): Promise<unknown> {
    return this.send(() =>
      picture
        ? this.http.put(url, picture, { params, headers: { 'Content-Type': picture.type } })
        : this.http.delete(url, { params }),
    );
  }

  /** The gateway only issues the XSRF-TOKEN cookie on request, so ask for it before every write. */
  private send<T>(request: () => Observable<T>): Promise<T> {
    return firstValueFrom(this.http.get('/api/v1/auth/csrf').pipe(switchMap(request)));
  }
}

export function ownReviewUrl(productId: string): string {
  return `/api/v1/products/${productId}/reviews/mine`;
}
