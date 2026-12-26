import { toCsv } from './csv';

describe('toCsv', () => {
  it('quotes what would break the columns, and never hands formulas to a spreadsheet', () => {
    expect(
      toCsv([
        ['ชื่อ', 'n'],
        ['a, "b"\nc', -1.5],
        ['=HYPERLINK("x")', null],
      ]),
    ).toBe('\uFEFFชื่อ,n\r\n"a, ""b""\nc",-1.5\r\n"\'=HYPERLINK(""x"")",\r\n');
  });
});
