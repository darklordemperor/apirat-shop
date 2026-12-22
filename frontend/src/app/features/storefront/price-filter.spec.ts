import { knownPrice, priceRange } from './price-filter';

describe('price filter', () => {
  it('drops what the catalog would refuse', () => {
    expect(['100', ' 99.50 ', '', '-1', '1.234', '1e9', 'abc', null].map(knownPrice)).toEqual([
      '100',
      '99.50',
      ...Array(6).fill(null),
    ]);
  });

  it('puts the lower price first', () => {
    expect(priceRange('500', '99')).toEqual({ minPrice: '99', maxPrice: '500' });
    expect(priceRange('500', '')).toEqual({ minPrice: '500', maxPrice: null });
  });
});
