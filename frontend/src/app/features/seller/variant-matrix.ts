import { OptionGroup, SellerVariant } from '../../core/api/api.models';

export const MAX_VARIANTS = 100;

/** An option group while it is being typed: values are one comma-separated text. */
export interface OptionGroupDraft {
  readonly name: string;
  readonly valuesText: string;
}

/** What the seller typed for one combination, kept even while the combination is not shown. */
export interface VariantEdit {
  readonly sku: string;
  readonly price: string;
  /** Empty for a variant that takes no part in the sale. */
  readonly salePrice: string;
  readonly enabled: boolean;
}

export interface VariantRow extends VariantEdit {
  readonly key: string;
  readonly optionValues: readonly string[];
}

export type VariantEdits = Readonly<Record<string, VariantEdit>>;

const EMPTY_EDIT: VariantEdit = { sku: '', price: '', salePrice: '', enabled: true };

export function variantKey(optionValues: readonly string[]): string {
  return JSON.stringify(optionValues);
}

export function parseGroups(drafts: readonly OptionGroupDraft[]): OptionGroup[] {
  return drafts.map((draft) => ({
    name: draft.name.trim(),
    values: [
      ...new Set(
        draft.valuesText
          .split(',')
          .map((value) => value.trim())
          .filter((value) => value !== ''),
      ),
    ],
  }));
}

export function countCombinations(groups: readonly OptionGroup[]): number {
  return groups.reduce((total, group) => total * group.values.length, 1);
}

/** One row per combination of option values; a product without groups has a single default row. */
export function buildRows(groups: readonly OptionGroup[], edits: VariantEdits): VariantRow[] {
  let combinations: string[][] = [[]];
  for (const group of groups) {
    combinations = combinations.flatMap((prefix) =>
      group.values.map((value) => [...prefix, value]),
    );
  }
  return combinations.map((optionValues) => {
    const key = variantKey(optionValues);
    return { key, optionValues, ...(edits[key] ?? EMPTY_EDIT) };
  });
}

/** Edits for a saved product: combinations the seller does not sell start switched off. */
export function editsFromProduct(
  groups: readonly OptionGroup[],
  variants: readonly SellerVariant[],
): VariantEdits {
  const saved: Record<string, VariantEdit> = {};
  for (const variant of variants) {
    saved[variantKey(variant.optionValues)] = {
      sku: variant.sku,
      price: String(variant.price),
      salePrice: String(variant.salePrice ?? ''),
      enabled: true,
    };
  }
  return Object.fromEntries(
    buildRows(groups, {}).map((row) => [
      row.key,
      saved[row.key] ?? { ...EMPTY_EDIT, enabled: false },
    ]),
  );
}

/** Fills blanks only: price from the first priced row, SKU from the prefix and row number. */
export function fillBlanks(rows: readonly VariantRow[], skuPrefix: string): VariantEdits {
  const price = rows.find((row) => row.price !== '')?.price ?? '';
  return Object.fromEntries(
    rows.map((row, index) => [
      row.key,
      {
        sku: row.sku || `${skuPrefix}-${index + 1}`,
        price: row.price || price,
        salePrice: row.salePrice,
        enabled: row.enabled,
      },
    ]),
  );
}
