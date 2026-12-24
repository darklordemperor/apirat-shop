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
    preorderShipsOn: null,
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
      opensOn: null,
      items: [item('a', 0.1), item('b', 0.2)],
    },
    {
      shopId: 's2',
      shopName: 'B',
      mall: false,
      freeShippingFrom: null,
      opensOn: null,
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

  it('leaves out shops that are closed', () => {
    const [first, second] = CART.shops;
    const cart = { shops: [{ ...first, opensOn: '2099-01-05' }, second] };
    expect(buyableIds(cart, new Set())).toEqual(['c']);
  });

  it('tells how much is missing for free shipping', () => {
    expect(missingForFree(0.3, 0.1)).toBe(0.2);
    expect(missingForFree(0.3, 0.3)).toBeNull();
    expect(missingForFree(null, 0.1)).toBeNull();
  });

  it('avoids floating point drift', () => {
    expect(selectedMerchandise(CART, new Set(['a', 'b']))).toBe(0.3);
    expect(selectedMerchandise(CART, new Set(['a', 'c']))).toBe(10.1);
    expect(selectedMerchandise(CART, new Set())).toBe(0);
  });
});
