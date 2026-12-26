import { Injectable } from '@angular/core';
import { firstValueFrom } from 'rxjs';
import {
  BannerRequest,
  ChatMessage,
  CouponRequest,
  ManagedBanner,
  MemberTier,
  ReportTarget,
} from './api.models';
import { ApiWriter } from './api-writer';

/** What only admins do. Reads use httpResource directly in the pages. */
@Injectable({ providedIn: 'root' })
export class AdminApi extends ApiWriter {
  approveApplication(id: string): Promise<unknown> {
    return this.send(() => this.http.post(`/api/v1/admin/seller-applications/${id}/approve`, {}));
  }

  rejectApplication(id: string, reason: string): Promise<unknown> {
    return this.send(() =>
      this.http.post(`/api/v1/admin/seller-applications/${id}/reject`, { reason }),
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

  /** Blocking needs a reason, which other admins can read later. */
  setProductBlocked(id: string, blocked: boolean, reason?: string): Promise<unknown> {
    return this.send(() =>
      this.http.patch(`/api/v1/admin/products/${id}/block`, { blocked, reason }),
    );
  }

  deleteProductAsAdmin(id: string, reason: string): Promise<unknown> {
    return this.send(() => this.http.delete(`/api/v1/admin/products/${id}`, { body: { reason } }));
  }

  /** `parentId` is null for a main category. */
  createCategory(slug: string, name: string, parentId: string | null): Promise<unknown> {
    return this.send(() => this.http.post('/api/v1/admin/categories', { slug, name, parentId }));
  }

  renameCategory(id: string, name: string): Promise<unknown> {
    return this.send(() => this.http.patch(`/api/v1/admin/categories/${id}`, { name }));
  }

  /** Below another category, or with null to the main ones. */
  moveCategory(id: string, parentId: string | null): Promise<unknown> {
    return this.send(() => this.http.put(`/api/v1/admin/categories/${id}/parent`, { parentId }));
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

  /** A new one without an `id`. */
  saveBanner(banner: BannerRequest, id?: string): Promise<ManagedBanner> {
    const url = '/api/v1/admin/banners';
    return this.send(() =>
      id
        ? this.http.put<ManagedBanner>(`${url}/${id}`, banner)
        : this.http.post<ManagedBanner>(url, banner),
    );
  }

  setBannerPicture(id: string, picture: Blob): Promise<unknown> {
    return this.setPicture(`/api/v1/admin/banners/${id}/picture`, picture);
  }

  deleteBanner(id: string): Promise<unknown> {
    return this.send(() => this.http.delete(`/api/v1/admin/banners/${id}`));
  }

  /** A new group without an `id`. */
  saveSynonyms(words: readonly string[], id?: string): Promise<unknown> {
    const url = '/api/v1/admin/search/synonyms';
    return this.send(() =>
      id ? this.http.put(`${url}/${id}`, { words }) : this.http.post(url, { words }),
    );
  }

  deleteSynonyms(id: string): Promise<unknown> {
    return this.send(() => this.http.delete(`/api/v1/admin/search/synonyms/${id}`));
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

  /** With `remove` the product is blocked, or the review or question deleted. */
  decideContentReport(target: ReportTarget, remove: boolean, reason: string): Promise<unknown> {
    return this.send(() =>
      this.http.post('/api/v1/admin/content-reports/decision', { ...target, remove, reason }),
    );
  }

  deleteReviewAsAdmin(id: string, reason: string): Promise<unknown> {
    return this.send(() => this.http.delete(`/api/v1/admin/reviews/${id}`, { body: { reason } }));
  }

  createPlatformCoupon(
    scope: 'ALL' | 'MALL',
    minTier: MemberTier | null,
    terms: CouponRequest,
  ): Promise<unknown> {
    return this.send(() => this.http.post('/api/v1/admin/coupons', { scope, minTier, terms }));
  }

  decideReturn(orderId: string, refund: boolean, reason: string): Promise<unknown> {
    return this.send(() =>
      this.http.post(`/api/v1/admin/returns/${orderId}/decision`, { refund, reason }),
    );
  }
}
