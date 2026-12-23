import {
  buildRows,
  countCombinations,
  editsFromProduct,
  fillBlanks,
  parseGroups,
  variantKey,
} from './variant-matrix';

describe('variant matrix', () => {
  const groups = parseGroups([
    { name: ' Color ', valuesText: 'Black, White, ,Black' },
    { name: 'Size', valuesText: 'S,M' },
  ]);

  it('parses comma-separated values, dropping blanks and duplicates', () => {
    expect(groups[0]).toEqual({ name: 'Color', values: ['Black', 'White'] });
  });

  it('builds every combination and one default row without groups', () => {
    expect(countCombinations(groups)).toBe(4);
    expect(buildRows(groups, {}).map((row) => row.optionValues.join('/'))).toEqual([
      'Black/S',
      'Black/M',
      'White/S',
      'White/M',
    ]);
    expect(buildRows([], {}).map((row) => row.optionValues)).toEqual([[]]);
  });

  it('keeps what was typed when the options change', () => {
    const edits = {
      [variantKey(['White', 'M'])]: { sku: 'W-M', price: '99', salePrice: '', enabled: true },
    };
    const reordered = parseGroups([
      { name: 'Color', valuesText: 'White, Red' },
      { name: 'Size', valuesText: 'M' },
    ]);
    expect(buildRows(reordered, edits).map((row) => row.sku)).toEqual(['W-M', '']);
  });

  it('switches off combinations a saved product does not sell', () => {
    const edits = editsFromProduct(groups, [
      { id: '1', sku: 'B-S', price: 10.5, salePrice: 8.25, optionValues: ['Black', 'S'] },
    ]);
    const rows = buildRows(groups, edits);
    expect(rows.map((row) => row.enabled)).toEqual([true, false, false, false]);
    expect([rows[0].price, rows[0].salePrice]).toEqual(['10.5', '8.25']);
  });

  it('fills only blank cells', () => {
    const edits = {
      [variantKey(['Black', 'M'])]: { sku: 'KEEP', price: '50', salePrice: '45', enabled: true },
    };
    const filled = buildRows(groups, fillBlanks(buildRows(groups, edits), 'KB'));
    expect(filled.map((row) => row.sku)).toEqual(['KB-1', 'KEEP', 'KB-3', 'KB-4']);
    expect(filled.every((row) => row.price === '50')).toBe(true);
    // Which variants are cheaper in a sale is a decision of the seller
    expect(filled.map((row) => row.salePrice)).toEqual(['', '45', '', '']);
  });
});
