import { Cart, CartItem } from '../../core/api/api.models';
import { buyableIds, selectedTotals, shopShipping } from './cart-selection';

function item(variantId: string, lineTotal: number, extra: Partial<CartItem> = {}): CartItem {
  return {
    variantId,
    productSlug: variantId,
    productName: variantId,
    optionLabel: '',
    unitPrice: lineTotal,
    regularPrice: null,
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
      freeShippingFrom: null,
      items: [item('a', 0.1), item('b', 0.2)],
    },
    {
      shopId: 's2',
      shopName: 'B',
      mall: false,
      shippingFee: 15.5,
      freeShippingFrom: null,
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

  it('starts with only the items that were asked for, and lets the customer change that', () => {
    expect(buyableIds(CART, new Set(), new Set(['b', 'gone']))).toEqual(['b']);
    expect(buyableIds(CART, new Set(['a', 'b']), new Set(['b']))).toEqual(['a']);
  });

  it('sends for free from the amount of the shop, counting only the selected lines', () => {
    const [shop] = CART.shops;
    const free = { ...shop, freeShippingFrom: 0.3 };
    expect(shopShipping(free, new Set(['a']))).toEqual({ fee: 40, missing: 0.2 });
    expect(shopShipping(free, new Set(['a', 'b']))).toEqual({ fee: 0, missing: null });
    expect(shopShipping(shop, new Set(['a', 'b']))).toEqual({ fee: 40, missing: null });
    const cart = { shops: [free, CART.shops[1]] };
    expect(selectedTotals(cart, new Set(['a', 'b', 'c'])).shipping).toBe(15.5);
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
