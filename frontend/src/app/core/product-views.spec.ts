import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { ShopApi } from './api/shop-api';
import { AuthStore } from './auth/auth.store';
import { ProductViewsService } from './product-views';

describe('ProductViewsService', () => {
  const countView = vi.fn().mockResolvedValue(undefined);
  const worksForShop = vi.fn().mockReturnValue(false);

  beforeEach(() => {
    sessionStorage.clear();
    TestBed.configureTestingModule({
      providers: [
        { provide: ShopApi, useValue: { countView } },
        {
          provide: AuthStore,
          useValue: { ensureLoaded: () => Promise.resolve(), worksForShop, isAdmin: () => false },
        },
      ],
    });
  });

  it('counts each product once, not for shops, and never fails', async () => {
    const views = TestBed.inject(ProductViewsService);
    countView.mockRejectedValueOnce(new Error('down'));
    for (const id of ['p1', 'p1', 'p1', 'p2']) {
      await views.record(id);
    }
    // The first one failed, so it is sent again, and then never more
    expect(countView.mock.calls).toEqual([['p1'], ['p1'], ['p2']]);
    worksForShop.mockReturnValue(true);
    await views.record('p3');
    expect(countView).toHaveBeenCalledTimes(3);
  });
});
