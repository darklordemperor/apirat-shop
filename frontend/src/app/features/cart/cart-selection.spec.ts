import { Cart, CartItem } from '../../core/api/api.models';
import { buyableIds, selectedTotals } from './cart-selection';

function item(variantId: string, lineTotal: number, extra: Partial<CartItem> = {}): CartItem {
  return {
    variantId,
    productSlug: variantId,
    productName: variantId,
    optionLabel: '',
    unitPrice: lineTotal,
    quantity: 1,
    lineTotal,
    sellable: true,
    imageUrl: null,
    available: 5,
    ...extra,
  };
}

const CART: Cart = {
  shops: [
    {
      shopId: 's1',
      shopName: 'A',
      mall: false,
      shippingFee: 40,
      items: [item('a', 0.1), item('b', 0.2)],
    },
    {
      shopId: 's2',
      shopName: 'B',
      mall: false,
      shippingFee: 15.5,
      items: [
        item('c', 10),
        item('gone', 5, { sellable: false }),
        item('low', 5, { available: 0 }),
      ],
    },
  ],
};

describe('cart selection', () => {
  it('selects everything that can be bought unless deselected', () => {
    expect(buyableIds(CART, new Set())).toEqual(['a', 'b', 'c']);
    expect(buyableIds(CART, new Set(['b']))).toEqual(['a', 'c']);
  });

  it('counts each selected shop fee once and avoids floating point drift', () => {
    expect(selectedTotals(CART, new Set(['a', 'b']))).toEqual({
      merchandise: 0.3,
      shipping: 40,
      grand: 40.3,
    });
    expect(selectedTotals(CART, new Set(['a', 'c'])).shipping).toBe(55.5);
    expect(selectedTotals(CART, new Set()).grand).toBe(0);
  });
});
