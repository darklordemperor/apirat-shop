import { ReportCategory } from '../core/api/api.models';

export const REPORT_CATEGORIES: Readonly<Record<ReportCategory, string>> = {
  FAKE: $localize`ของปลอมหรือละเมิดลิขสิทธิ์`,
  PROHIBITED: $localize`สินค้าผิดกฎหมายหรือต้องห้าม`,
  MISLEADING: $localize`ข้อมูลไม่ตรงความจริง`,
  OFFENSIVE: $localize`หยาบคายหรือไม่เหมาะสม`,
  SPAM: $localize`สแปมหรือโฆษณา`,
  OTHER: $localize`เรื่องอื่น`,
};
