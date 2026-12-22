import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { firstValueFrom, Observable, switchMap } from 'rxjs';
import {
  ProductRequest,
  SellerApplication,
  SellerApplicationRequest,
  SellerProduct,
  Shop,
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

  /** The gateway only issues the XSRF-TOKEN cookie on request, so ask for it before every write. */
  private send<T>(request: () => Observable<T>): Promise<T> {
    return firstValueFrom(this.http.get('/api/v1/auth/csrf').pipe(switchMap(request)));
  }
}
