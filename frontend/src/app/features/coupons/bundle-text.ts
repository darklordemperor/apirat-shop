import { BundleHint, BundleRequest } from '../../core/api/api.models';

/** For example "ซื้อ 2 ชิ้นขึ้นไป ลด 10%". */
export function describeBundle(bundle: BundleRequest): string {
  return bundle.kind === 'SET'
    ? $localize`ซื้อครบชุด ลด ${bundle.percent}%`
    : $localize`ซื้อ ${bundle.minQuantity} ชิ้นขึ้นไป ลด ${bundle.percent}%`;
}

export function describeHint(hint: BundleHint): string {
  return hint.kind === 'SET'
    ? $localize`${hint.name} — เพิ่มสินค้าในชุดอีก ${hint.missing} อย่าง ลด ${hint.percent}%`
    : $localize`${hint.name} — เพิ่มอีก ${hint.missing} ชิ้น ลด ${hint.percent}%`;
}
