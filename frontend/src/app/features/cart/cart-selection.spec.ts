import { Cart, CartItem } from '../../core/api/api.models';
import { buyableIds, missingForFree, selectedMerchandise } from './cart-selection';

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
      freeShippingFrom: null,
      items: [item('a', 0.1), item('b', 0.2)],
    },
    {
      shopId: 's2',
      shopName: 'B',
      mall: false,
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

  it('tells how much is missing for free shipping, counting only the selected lines', () => {
    const [shop] = CART.shops;
    const free = { ...shop, freeShippingFrom: 0.3 };
    expect(missingForFree(free, new Set(['a']))).toBe(0.2);
    expect(missingForFree(free, new Set(['a', 'b']))).toBeNull();
    expect(missingForFree(shop, new Set(['a']))).toBeNull();
  });

  it('avoids floating point drift', () => {
    expect(selectedMerchandise(CART, new Set(['a', 'b']))).toBe(0.3);
    expect(selectedMerchandise(CART, new Set(['a', 'c']))).toBe(10.1);
    expect(selectedMerchandise(CART, new Set())).toBe(0);
  });
});
