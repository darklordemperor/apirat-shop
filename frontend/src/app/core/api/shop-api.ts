import { HttpErrorResponse } from '@angular/common/http';
import { Injectable } from '@angular/core';
import { firstValueFrom, retry, throwError, timer } from 'rxjs';
import {
  BillingPeriod,
  ChatThread,
  MessageSettings,
  Checkout,
  CheckoutPreview,
  CheckoutRequest,
  AddressRequest,
  PreviewRequest,
  MemberTier,
  Order,
  Payment,
  PaymentChoice,
  PaymentOutcome,
  ProductDetail,
  SellerApplication,
  SellerApplicationRequest,
  NewShipment,
  SubscriptionPurchase,
  TaxInvoiceRequest,
  UsableCoupon,
  Units,
  ReportCategory,
  ReportTarget,
} from './api.models';
import { ApiWriter } from './api-writer';

const PAYMENT_RETRY_MS = 1000;

/** What customers and all signed-in users do. Reads use httpResource directly in the pages. */
@Injectable({ providedIn: 'root' })
export class ShopApi extends ApiWriter {
  applyAsSeller(request: SellerApplicationRequest): Promise<SellerApplication> {
    return this.send(() =>
      this.http.post<SellerApplication>('/api/v1/seller-applications', request),
    );
  }

  acceptStaffInvitation(id: string): Promise<unknown> {
    return this.send(() => this.http.post(`/api/v1/staff-memberships/${id}/accept`, {}));
  }

  /** Declines the invitation or stops working there. */
  leaveShop(id: string): Promise<unknown> {
    return this.send(() => this.http.delete(`/api/v1/staff-memberships/${id}`));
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

  markChatRead(chat: string, until: number): Promise<unknown> {
    return this.send(() => this.http.post(`${chat}/read`, { until }));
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

  askQuestion(productId: string, text: string): Promise<unknown> {
    return this.send(() => this.http.post(`/api/v1/products/${productId}/questions`, { text }));
  }

  deleteQuestion(productId: string, id: string): Promise<unknown> {
    return this.send(() => this.http.delete(`/api/v1/products/${productId}/questions/${id}`));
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

  /** Takes an item out of the cart to buy it another time. It keeps its quantity. */
  saveForLater(variantId: string): Promise<unknown> {
    return this.send(() => this.http.post(`/api/v1/cart/items/${variantId}/save`, {}));
  }

  putBackIntoCart(variantId: string): Promise<unknown> {
    return this.send(() => this.http.post(`/api/v1/cart/saved/${variantId}/put-back`, {}));
  }

  removeSaved(variantId: string): Promise<unknown> {
    return this.send(() => this.http.delete(`/api/v1/cart/saved/${variantId}`));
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

  /** The biggest discount first. The coupons and points of the request make no difference. */
  findUsableCoupons(request: PreviewRequest): Promise<UsableCoupon[]> {
    return this.send(() => this.http.post<UsableCoupon[]>('/api/v1/checkout/coupons', request));
  }

  setCouponCollected(id: string, collected: boolean): Promise<unknown> {
    const url = `/api/v1/coupons/${id}/collected`;
    return this.send(() => (collected ? this.http.put(url, {}) : this.http.delete(url)));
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

  /** While it is active, the next term is paid from the wallet. */
  setSubscriptionRenewal(active: boolean): Promise<unknown> {
    return this.send(() => this.http.put('/api/v1/subscriptions/renewal', { active }));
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

  /** All units of `variantId` for as many of another variant of the same product. */
  requestExchange(
    orderId: string,
    variantId: string,
    replacementVariantId: string,
    reason: string,
  ): Promise<unknown> {
    return this.send(() =>
      this.http.post(`/api/v1/orders/${orderId}/exchange`, {
        variantId,
        replacementVariantId,
        reason,
      }),
    );
  }

  /** Only after the exchange was accepted. */
  sendBackForExchange(orderId: string, shipment: NewShipment): Promise<unknown> {
    return this.send(() => this.http.put(`/api/v1/orders/${orderId}/exchange/shipment`, shipment));
  }

  /** Only after the return was accepted. */
  sendBack(orderId: string, shipment: NewShipment): Promise<unknown> {
    return this.send(() => this.http.put(`/api/v1/orders/${orderId}/return/shipment`, shipment));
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
}

export function ownReviewUrl(productId: string): string {
  return `/api/v1/products/${productId}/reviews/mine`;
}
