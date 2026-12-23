import { ShopPermission } from '../../core/auth/auth.models';

export const SHOP_PERMISSIONS: readonly {
  readonly id: ShopPermission;
  readonly label: string;
  readonly hint: string;
}[] = [
  {
    id: 'PRODUCTS',
    label: $localize`สินค้าและสต็อก`,
    hint: $localize`เพิ่ม แก้ไข ลบสินค้า ราคา รูป และจำนวนคงเหลือ`,
  },
  { id: 'ORDERS', label: $localize`คำสั่งซื้อ`, hint: $localize`จัดส่ง และตอบคำขอคืนสินค้า เห็นที่อยู่ของลูกค้า` },
  { id: 'CHAT', label: $localize`แชตและรีวิว`, hint: $localize`คุยกับลูกค้าในนามร้าน และตอบรีวิว` },
  { id: 'COUPONS', label: $localize`คูปอง`, hint: $localize`สร้าง เปิด และปิดคูปองของร้าน` },
  { id: 'REPORTS', label: $localize`ยอดขาย`, hint: $localize`ดูสรุปยอดขายของร้าน` },
];

export function permissionLabels(permissions: readonly ShopPermission[]): string {
  return SHOP_PERMISSIONS.filter(({ id }) => permissions.includes(id))
    .map(({ label }) => label)
    .join(' · ');
}
