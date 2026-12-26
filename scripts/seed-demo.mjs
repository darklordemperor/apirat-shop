// Fills the local development databases and Keycloak with demo data.
//
//   docker compose up -d        then start every service once, so Flyway creates the tables
//   node scripts/seed-demo.mjs
//   node scripts/seed-demo.mjs --products 1000     fills the shops up to that many demo products
//
// Running it again adds only what is missing and changes nothing that exists. Rows are written straight to
// the databases, without Kafka events, so the same facts are repeated in every service that needs them.
import { spawnSync } from "node:child_process";
import { createHash } from "node:crypto";
import { existsSync, readFileSync } from "node:fs";
import { fileURLToPath } from "node:url";
import { parseArgs } from "node:util";
import { DOCKER, mainDatabase } from "./docker.mjs";

const ROOT = fileURLToPath(new URL("..", import.meta.url));
const REALM = "apirat-shop";
const PICTURES = new URL("../frontend/public/product-images/", import.meta.url);
const MINUTE = 60_000;
const DAY = 24 * 60 * MINUTE;
const NOW = Date.now();
const { values: ARGS } = parseArgs({
  options: { products: { type: "string", default: "0" } },
});
const ago = (days, minutes = 0) =>
  new Date(NOW - days * DAY + minutes * MINUTE);

// ---------------------------------------------------------------------------------------------- helpers

function compose(service, command, input) {
  const result = spawnSync(
    DOCKER,
    ["compose", "exec", "-T", service, ...command],
    {
      cwd: ROOT,
      input,
      encoding: "utf8",
      maxBuffer: 64 * 1024 * 1024,
    },
  );
  if (result.status !== 0) {
    throw new Error(
      `${service}: ${result.stderr || result.error || result.stdout}`,
    );
  }
  return result.stdout;
}

const DATABASE = mainDatabase(ROOT);

/** One transaction; the first error undoes all of it. */
const sql = (database, text) =>
  compose(
    DATABASE,
    [
      "psql",
      "-U",
      "postgres",
      "-d",
      database,
      "-v",
      "ON_ERROR_STOP=1",
      "-qAt",
      "-1",
      "-f",
      "-",
    ],
    text,
  );
const query = (database, text) =>
  JSON.parse(
    sql(database, `SELECT coalesce(json_agg(q), '[]') FROM (${text}) q;`),
  );

const id = (key) => {
  const hex = createHash("md5").update(`apirat-demo:${key}`).digest("hex");
  return `${hex.slice(0, 8)}-${hex.slice(8, 12)}-4${hex.slice(13, 16)}-8${hex.slice(17, 20)}-${hex.slice(20)}`;
};

function literal(value) {
  if (value === null || value === undefined) return "NULL";
  if (value instanceof Date) return `'${value.toISOString()}'`;
  if (Array.isArray(value))
    return `ARRAY[${value.map(literal).join(",")}]::text[]`;
  if (typeof value === "number" || typeof value === "boolean")
    return String(value);
  return `'${value.replaceAll("'", "''")}'`;
}

function insert(table, rows) {
  if (rows.length === 0) return "";
  const columns = Object.keys(rows[0]);
  const values = rows.map(
    (row) => `(${columns.map((c) => literal(row[c])).join(",")})`,
  );
  return `INSERT INTO ${table} (${columns.join(",")}) VALUES\n${values.join(",\n")}\nON CONFLICT DO NOTHING;\n`;
}

/** Same numbers on every run. */
let state = 20261222;
function random(min, max) {
  state = (Math.imul(state, 1103515245) + 12345) & 0x7fffffff;
  return min + ((state >>> 8) % (max - min + 1));
}

const baht = (satang) => (satang / 100).toFixed(2);
const sum = (values) => values.reduce((total, value) => total + value, 0);

// ------------------------------------------------------------------------------------------------- data

const USERS = [
  // username, first name, last name, phone
  ["customer1", "Somchai", "Buyer", "0810000001"],
  ["customer2", "Malee", "Bronze", "0810000002"],
  ["customer3", "Prasert", "Silver", "0810000003"],
  ["customer4", "Kanya", "Gold", "0810000004"],
  ["customer5", "Anan", "Applicant", "0810000005"],
  ["customer6", "Wipa", "Rejected", "0810000006"],
  ["customer7", "Tawan", "Shopper", "0810000007"],
  ["customer8", "Decha", "Blocked", "0810000008"],
  ["seller1", "Nicha", "Merchant", "0820000001"],
  ["seller2", "Pim", "Fashion", "0820000002"],
  ["seller3", "Somsak", "Home", "0820000003"],
  ["seller4", "Orn", "Kitchen", "0820000004"],
  ["seller5", "Ploy", "Beauty", "0820000005"],
  ["seller6", "Krit", "Sports", "0820000006"],
  ["admin1", "Apirat", "Admin", "0830000001"],
].map(([username, firstName, lastName, phone]) => ({
  username,
  firstName,
  lastName,
  phone,
}));
const BLOCKED = "customer8";
/** Days since the current month of the membership began; a member coupon was used in that month. */
const MEMBERS = [
  {
    username: "customer2",
    tier: "BRONZE",
    period: "MONTHLY",
    price: 5900,
    startedDaysAgo: 12,
  },
  {
    username: "customer3",
    tier: "SILVER",
    period: "MONTHLY",
    price: 12900,
    startedDaysAgo: 12,
  },
  {
    username: "customer4",
    tier: "GOLD",
    period: "ANNUAL",
    price: 249000,
    startedDaysAgo: 12,
  },
];

const SIZES = { ขนาด: ["S", "M", "L"] };
const colors = (...values) => ({ สี: values });
// Product: slug, name, price in baht, options, description. Each value of the last option adds 10% to the price.
const SHOPS = [
  {
    seller: "seller1",
    name: "TechHub Official",
    description: "อุปกรณ์อิเล็กทรอนิกส์ของแท้ รับประกันศูนย์ไทย",
    fee: 40,
    category: "electronics",
    mall: {
      status: "APPROVED",
      statement: "ตัวแทนจำหน่ายทางการ มีใบรับรองจากแบรนด์",
    },
    products: [
      [
        "wireless-earbuds",
        "หูฟังไร้สายตัดเสียงรบกวน",
        1290,
        colors("ดำ", "ขาว"),
        "ฟังเพลงต่อเนื่อง 8 ชั่วโมง กันน้ำระดับ IPX4",
      ],
      [
        "mechanical-keyboard",
        "คีย์บอร์ด Mechanical 75%",
        1890,
        { สวิตช์: ["Red", "Brown", "Blue"] },
        "ถอดเปลี่ยนสวิตช์ได้ เชื่อมต่อได้ทั้งสายและ Bluetooth",
      ],
      [
        "gaming-mouse",
        "เมาส์เกมมิ่งไร้สาย",
        990,
        colors("ดำ", "ชมพู"),
        "น้ำหนัก 63 กรัม แบตเตอรี่ใช้ได้ 70 ชั่วโมง",
      ],
      [
        "power-bank",
        "พาวเวอร์แบงก์ชาร์จเร็ว",
        690,
        { ความจุ: ["10000 mAh", "20000 mAh"] },
        "ชาร์จเร็ว 22.5W พกขึ้นเครื่องได้",
      ],
      [
        "usb-c-hub",
        "USB-C Hub 7 in 1",
        890,
        {},
        "ต่อจอ 4K การ์ดความจำ และชาร์จไฟได้พร้อมกัน",
      ],
      [
        "smart-watch",
        "นาฬิกาสุขภาพ Smart Watch",
        2490,
        colors("ดำ", "เงิน"),
        "วัดชีพจรและการนอน แบตเตอรี่ใช้ได้ 10 วัน",
      ],
      [
        "bluetooth-speaker",
        "ลำโพง Bluetooth พกพา",
        1190,
        colors("น้ำเงิน", "แดง"),
        "กันน้ำกันฝุ่น IP67 เปิดต่อเนื่อง 12 ชั่วโมง",
      ],
      [
        "webcam-1080p",
        "เว็บแคม Full HD 1080p",
        790,
        {},
        "มีไมโครโฟนคู่และฝาปิดเลนส์",
      ],
    ],
  },
  {
    seller: "seller2",
    name: "Pim Studio",
    description: "เสื้อผ้าออกแบบเอง ใส่ได้ทุกวัน",
    fee: 35,
    category: "fashion",
    mall: {
      status: "APPROVED",
      statement: "แบรนด์ของเราเอง จดทะเบียนเครื่องหมายการค้าแล้ว",
    },
    products: [
      [
        "cotton-tshirt",
        "เสื้อยืดผ้าฝ้าย Basic",
        250,
        { ...colors("ดำ", "ขาว"), ...SIZES },
        "ผ้าฝ้าย 100% เนื้อนุ่ม ไม่หดหลังซัก",
      ],
      ["linen-shirt", "เสื้อเชิ้ตลินิน", 690, SIZES, "ลินินผสมฝ้าย ระบายอากาศดี"],
      [
        "wide-leg-pants",
        "กางเกงขากว้างเอวสูง",
        590,
        SIZES,
        "ทรงขากว้าง เอวยางยืดด้านหลัง",
      ],
      ["denim-jacket", "แจ็กเก็ตยีนส์", 1290, SIZES, "ยีนส์ฟอกนุ่ม ทรงหลวม"],
      [
        "canvas-tote",
        "กระเป๋าผ้าแคนวาส",
        290,
        colors("ครีม", "ดำ"),
        "ใส่โน้ตบุ๊ก 14 นิ้วได้ มีช่องซิปด้านใน",
      ],
      [
        "leather-belt",
        "เข็มขัดหนังแท้",
        490,
        colors("น้ำตาล", "ดำ"),
        "หนังวัวแท้ กว้าง 3 ซม.",
      ],
      ["summer-dress", "เดรสลายดอก", 790, SIZES, "ผ้าพลิ้ว มีซับในและกระเป๋าข้าง"],
      ["bucket-hat", "หมวกบักเก็ต", 220, {}, "ใส่ได้สองด้าน พับเก็บได้"],
    ],
  },
  {
    seller: "seller3",
    name: "บ้านสมศักดิ์",
    description: "ของแต่งบ้านและของใช้ในครัวเรือน",
    fee: 60,
    category: "home-living",
    mall: {
      status: "PENDING",
      statement: "ขายของแต่งบ้านมา 5 ปี ผลิตในโรงงานของตัวเอง",
    },
    products: [
      [
        "desk-lamp",
        "โคมไฟตั้งโต๊ะ LED",
        590,
        colors("ขาว", "ดำ"),
        "ปรับแสงได้ 5 ระดับ มีช่องชาร์จ USB",
      ],
      [
        "storage-box",
        "กล่องเก็บของพับได้",
        199,
        { ขนาด: ["30 ลิตร", "60 ลิตร"] },
        "พับเก็บได้ รับน้ำหนัก 30 กก.",
      ],
      [
        "cotton-bedsheet",
        "ชุดผ้าปูที่นอนผ้าฝ้าย",
        1290,
        { ขนาด: ["3.5 ฟุต", "5 ฟุต", "6 ฟุต"] },
        "ทอ 300 เส้นด้าย รวมปลอกหมอน",
      ],
      [
        "ceramic-mug",
        "แก้วเซรามิกทำมือ",
        180,
        colors("ฟ้า", "เขียว"),
        "ความจุ 350 มล. เข้าไมโครเวฟได้",
      ],
      ["wall-clock", "นาฬิกาแขวนผนังไม้", 450, {}, "เดินเงียบ เส้นผ่านศูนย์กลาง 30 ซม."],
      [
        "frying-pan",
        "กระทะเคลือบกันติด",
        690,
        { ขนาด: ["24 ซม.", "28 ซม."] },
        "ใช้ได้กับเตาทุกชนิด รวมถึงเตาแม่เหล็กไฟฟ้า",
      ],
      [
        "floor-rug",
        "พรมปูพื้นขนสั้น",
        890,
        colors("เทา", "ครีม"),
        "ขนาด 120 x 160 ซม. มีกันลื่นด้านล่าง",
      ],
      ["plant-pot", "กระถางต้นไม้พร้อมจานรอง", 149, {}, "ดินเผาเคลือบ ขนาด 6 นิ้ว"],
    ],
  },
  {
    seller: "seller4",
    name: "ครัวคุณอร",
    description: "ขนม กาแฟ และของกินจากผู้ผลิตรายเล็ก",
    fee: 30,
    category: "food-beverage",
    products: [
      [
        "arabica-coffee",
        "กาแฟอาราบิก้าดอยช้าง 250 กรัม",
        280,
        { การบด: ["เมล็ด", "บดละเอียด"] },
        "คั่วกลาง หอมถั่วและช็อกโกแลต",
      ],
      ["dried-mango", "มะม่วงอบแห้ง", 120, {}, "ไม่เติมน้ำตาล น้ำหนัก 200 กรัม"],
      [
        "chili-paste",
        "น้ำพริกเผาสูตรโบราณ",
        95,
        { รส: ["เผ็ดน้อย", "เผ็ดมาก"] },
        "ขวด 220 กรัม ไม่ใส่วัตถุกันเสีย",
      ],
      ["thai-tea", "ชาไทยใบแท้", 150, {}, "ห่อ 400 กรัม ชงได้ประมาณ 40 แก้ว"],
      [
        "cashew-nuts",
        "เม็ดมะม่วงหิมพานต์อบเกลือ",
        220,
        { น้ำหนัก: ["250 กรัม", "500 กรัม"] },
        "เม็ดเต็ม อบสดใหม่ทุกสัปดาห์",
      ],
      ["wild-honey", "น้ำผึ้งป่าแท้", 350, {}, "ขวด 700 มล. จากจังหวัดเชียงใหม่"],
      [
        "butter-cookies",
        "คุกกี้เนยสด",
        180,
        { รส: ["เนย", "ช็อกโกแลต"] },
        "กล่อง 24 ชิ้น อบใหม่ตามคำสั่งซื้อ",
      ],
      [
        "jasmine-rice",
        "ข้าวหอมมะลิใหม่ 5 กก.",
        265,
        {},
        "ข้าวใหม่ต้นฤดูจากทุ่งกุลาร้องไห้",
      ],
    ],
  },
  {
    seller: "seller5",
    name: "Ploy Beauty",
    description: "สกินแคร์และเครื่องสำอางสำหรับผิวแพ้ง่าย",
    fee: 35,
    category: "health-beauty",
    mall: {
      status: "REJECTED",
      statement: "ร้านขายดี อยากได้ป้าย Mall",
      reason: "กรุณาระบุเอกสารตัวแทนจำหน่ายของแบรนด์ที่ขาย",
    },
    products: [
      [
        "daily-sunscreen",
        "กันแดด SPF50+ PA++++",
        390,
        {},
        "เนื้อบางเบา ไม่ทิ้งคราบขาว 50 มล.",
      ],
      [
        "vitamin-c-serum",
        "เซรั่มวิตามินซี",
        590,
        { ขนาด: ["15 มล.", "30 มล."] },
        "วิตามินซี 10% สำหรับผิวหมองคล้ำ",
      ],
      ["gentle-cleanser", "เจลล้างหน้าสูตรอ่อนโยน", 250, {}, "ไม่มีน้ำหอม ค่า pH 5.5"],
      [
        "velvet-lipstick",
        "ลิปสติกเนื้อกำมะหยี่",
        290,
        colors("แดง", "ชมพู", "ส้ม"),
        "ติดทน 8 ชั่วโมง ไม่ตกร่อง",
      ],
      ["sheet-mask", "แผ่นมาสก์หน้า 10 แผ่น", 199, {}, "ไฮยาลูรอนิก เติมน้ำให้ผิว"],
      ["hair-oil", "น้ำมันบำรุงผม", 320, {}, "น้ำมันอาร์แกน ลดผมชี้ฟู 100 มล."],
      [
        "body-lotion",
        "โลชั่นบำรุงผิวกาย",
        220,
        { กลิ่น: ["ลาเวนเดอร์", "ซากุระ"] },
        "ซึมไว ขวด 400 มล.",
      ],
      [
        "makeup-brush-set",
        "ชุดแปรงแต่งหน้า 8 ชิ้น",
        490,
        {},
        "ขนสังเคราะห์นุ่ม พร้อมกระเป๋าเก็บ",
      ],
    ],
  },
  {
    seller: "seller6",
    name: "Krit Sport",
    description: "อุปกรณ์กีฬาและออกกำลังกายที่บ้าน",
    fee: 50,
    category: "sports-hobby",
    mall: {
      status: "REVOKED",
      statement: "ผู้นำเข้าอุปกรณ์กีฬารายใหญ่",
      reason: "ใบอนุญาตนำเข้าหมดอายุ",
    },
    products: [
      [
        "yoga-mat",
        "เสื่อโยคะหนา 6 มม.",
        450,
        colors("ม่วง", "เขียว"),
        "วัสดุ TPE กันลื่นสองด้าน",
      ],
      [
        "adjustable-dumbbell",
        "ดัมเบลปรับน้ำหนัก",
        2590,
        { น้ำหนัก: ["10 กก.", "20 กก."] },
        "ปรับน้ำหนักได้ในข้างเดียว ประหยัดพื้นที่",
      ],
      [
        "running-shoes",
        "รองเท้าวิ่งพื้นนุ่ม",
        1890,
        { ไซซ์: ["40", "41", "42", "43"] },
        "หนัก 240 กรัม เหมาะกับการวิ่งถนน",
      ],
      [
        "badminton-racket",
        "ไม้แบดมินตันคาร์บอน",
        1290,
        {},
        "หนัก 83 กรัม ขึ้นเอ็นพร้อมใช้",
      ],
      [
        "resistance-bands",
        "ยางยืดออกกำลังกาย 5 เส้น",
        290,
        {},
        "แรงต้าน 5 ระดับ พร้อมถุงเก็บ",
      ],
      [
        "water-bottle",
        "ขวดน้ำสเตนเลสเก็บความเย็น",
        390,
        { ความจุ: ["500 มล.", "1 ลิตร"] },
        "เก็บเย็น 24 ชั่วโมง ไม่รั่วซึม",
      ],
      [
        "camping-chair",
        "เก้าอี้แคมป์ปิ้งพับได้",
        690,
        colors("เขียว", "ดำ"),
        "หนัก 1.1 กก. รับน้ำหนัก 120 กก.",
      ],
      ["jump-rope", "เชือกกระโดดนับรอบ", 190, {}, "มีตัวนับดิจิทัล ปรับความยาวได้"],
    ],
  },
];

/** Slug, name, and the products in it. */
const SUBCATEGORIES = {
  electronics: [
    ["audio", "หูฟังและลำโพง", ["wireless-earbuds", "bluetooth-speaker"]],
    [
      "computer-accessories",
      "อุปกรณ์คอมพิวเตอร์",
      ["mechanical-keyboard", "gaming-mouse", "usb-c-hub", "webcam-1080p"],
    ],
  ],
  fashion: [
    ["tops", "เสื้อ", ["cotton-tshirt", "linen-shirt", "denim-jacket"]],
    ["pants", "กางเกง", ["wide-leg-pants"]],
    [
      "fashion-accessories",
      "กระเป๋าและเครื่องประดับ",
      ["canvas-tote", "leather-belt", "bucket-hat"],
    ],
  ],
};
const SPECS = {
  "wireless-earbuds": {
    การเชื่อมต่อ: "Bluetooth 5.3",
    แบตเตอรี่: "8 ชั่วโมง",
    กันน้ำ: "IPX4",
    น้ำหนัก: "5 กรัมต่อข้าง",
  },
  "bluetooth-speaker": {
    การเชื่อมต่อ: "Bluetooth 5.3",
    แบตเตอรี่: "12 ชั่วโมง",
    กันน้ำ: "IP67",
    น้ำหนัก: "540 กรัม",
  },
  "mechanical-keyboard": {
    การเชื่อมต่อ: "USB-C, Bluetooth",
    แบตเตอรี่: "4000 mAh",
    จำนวนปุ่ม: "84",
  },
  "gaming-mouse": {
    การเชื่อมต่อ: "ไร้สาย 2.4 GHz",
    แบตเตอรี่: "70 ชั่วโมง",
    น้ำหนัก: "63 กรัม",
  },
  "smart-watch": {
    การเชื่อมต่อ: "Bluetooth 5.2",
    แบตเตอรี่: "10 วัน",
    กันน้ำ: "5 ATM",
  },
  "cotton-tshirt": {
    วัสดุ: "ผ้าฝ้าย 100%",
    ทรง: "พอดีตัว",
    การซัก: "ซักเครื่องได้ น้ำเย็น",
  },
  "linen-shirt": { วัสดุ: "ลินิน 55% ผ้าฝ้าย 45%", ทรง: "หลวม", การซัก: "ซักมือ" },
  "denim-jacket": {
    วัสดุ: "ผ้าฝ้าย 98% สแปนเด็กซ์ 2%",
    ทรง: "หลวม",
    การซัก: "ซักเครื่องได้ กลับด้าน",
  },
  "wide-leg-pants": { วัสดุ: "โพลีเอสเตอร์ 95% สแปนเด็กซ์ 5%", ทรง: "ขากว้าง เอวสูง" },
  "summer-dress": { วัสดุ: "เรยอน 100%", ทรง: "เข้ารูปช่วงเอว", การซัก: "ซักมือ" },
  "running-shoes": {
    วัสดุ: "ตาข่ายระบายอากาศ",
    น้ำหนัก: "240 กรัม",
    ส้นสูงกว่าหน้าเท้า: "8 มม.",
  },
};
/** The measures, and their values by size. */
const SIZE_CHARTS = {
  "cotton-tshirt": [
    ["รอบอก (ซม.)", "ความยาว (ซม.)"],
    { S: ["92", "66"], M: ["98", "69"], L: ["104", "72"] },
  ],
  "linen-shirt": [
    ["รอบอก (ซม.)", "ความยาว (ซม.)", "แขน (ซม.)"],
    { S: ["100", "70", "58"], M: ["106", "72", "60"], L: ["112", "74", ""] },
  ],
  "wide-leg-pants": [
    ["รอบเอว (ซม.)", "รอบสะโพก (ซม.)"],
    { S: ["64–70", "92"], M: ["70–76", "98"], L: ["76–82", "104"] },
  ],
  "running-shoes": [
    ["ความยาวเท้า (ซม.)", "US"],
    {
      40: ["25", "7"],
      41: ["26", "8"],
      42: ["26.5", "8.5"],
      43: ["27.5", "9.5"],
    },
  ],
};

// Money in baht. `shop` makes it a shop coupon.
const COUPONS = [
  {
    code: "WELCOME50",
    type: "PRODUCT",
    kind: "FIXED",
    value: 50,
    min: 300,
    limit: 1000,
  },
  {
    code: "FREESHIP",
    type: "SHIPPING",
    kind: "PERCENT",
    value: 100,
    min: 200,
    max: 40,
    limit: 1000,
  },
  {
    code: "MALL15",
    type: "PRODUCT",
    scope: "MALL",
    kind: "PERCENT",
    value: 15,
    min: 500,
    max: 300,
    limit: 500,
  },
  {
    code: "BRONZE10",
    type: "PRODUCT",
    kind: "PERCENT",
    value: 10,
    min: 0,
    max: 100,
    limit: 500,
    tier: "BRONZE",
  },
  {
    code: "SILVERSHIP",
    type: "SHIPPING",
    kind: "PERCENT",
    value: 100,
    min: 0,
    limit: 500,
    tier: "SILVER",
  },
  {
    code: "GOLD20",
    type: "PRODUCT",
    kind: "PERCENT",
    value: 20,
    min: 0,
    max: 500,
    limit: 500,
    tier: "GOLD",
  },
  {
    code: "FLASH2",
    type: "PRODUCT",
    kind: "FIXED",
    value: 100,
    min: 500,
    limit: 2,
  },
  {
    code: "OLDSALE",
    type: "PRODUCT",
    kind: "FIXED",
    value: 80,
    min: 200,
    limit: 100,
    expiresInDays: -10,
  },
  {
    code: "PAUSED20",
    type: "PRODUCT",
    kind: "PERCENT",
    value: 20,
    min: 0,
    max: 200,
    limit: 100,
    active: false,
  },
  {
    code: "TECH100",
    type: "PRODUCT",
    kind: "FIXED",
    value: 100,
    min: 1000,
    limit: 200,
    shop: "seller1",
  },
  {
    code: "PIM10",
    type: "PRODUCT",
    kind: "PERCENT",
    value: 10,
    min: 400,
    max: 150,
    limit: 200,
    shop: "seller2",
  },
  {
    code: "HOMESHIP",
    type: "SHIPPING",
    kind: "PERCENT",
    value: 100,
    min: 500,
    limit: 200,
    shop: "seller3",
  },
];

// Promotions of a shop: `units` of the products together, or without it one of each. `percent` off.
const BUNDLES = [
  {
    name: "ของว่างยกโต๊ะ",
    shop: "seller4",
    products: ["dried-mango", "cashew-nuts", "butter-cookies"],
    units: 3,
    percent: 10,
  },
  {
    name: "ชากับน้ำผึ้ง",
    shop: "seller4",
    products: ["thai-tea", "wild-honey"],
    percent: 15,
  },
  {
    name: "เริ่มออกกำลังที่บ้าน",
    shop: "seller6",
    products: ["yoga-mat", "resistance-bands"],
    percent: 20,
  },
];

// Checkout: customer, days ago, outcome of each order as `seller:outcome`, coupon codes (single-shop orders only).
// Outcomes that end the whole checkout: OUT_OF_STOCK, PAYMENT_FAILED, PAYMENT_EXPIRED.
const CHECKOUTS = [
  ["customer1", 58, "seller1:COMPLETED", "TECH100"],
  ["customer7", 56, "seller2:COMPLETED"],
  ["customer2", 55, "seller4:COMPLETED seller5:COMPLETED"],
  ["customer8", 54, "seller6:COMPLETED"],
  ["customer3", 52, "seller3:COMPLETED", "HOMESHIP"],
  ["customer4", 50, "seller1:COMPLETED seller2:COMPLETED"],
  ["customer1", 48, "seller4:COMPLETED"],
  ["customer5", 46, "seller5:COMPLETED"],
  ["customer6", 45, "seller3:COMPLETED seller6:COMPLETED"],
  ["customer7", 43, "seller1:COMPLETED", "FLASH2"],
  ["customer3", 41, "seller6:COMPLETED", "FLASH2"],
  ["customer1", 39, "seller2:COMPLETED", "PIM10"],
  ["customer2", 37, "seller1:PAYMENT_FAILED"],
  ["customer2", 37, "seller1:COMPLETED"],
  ["customer4", 35, "seller3:COMPLETED seller4:COMPLETED seller5:COMPLETED"],
  ["customer1", 33, "seller6:NOT_SHIPPED"],
  ["customer5", 31, "seller2:COMPLETED"],
  ["customer7", 30, "seller4:COMPLETED"],
  ["customer6", 28, "seller1:COMPLETED", "WELCOME50"],
  ["customer3", 26, "seller2:COMPLETED", "MALL15"],
  ["customer1", 24, "seller3:CUSTOMER_CANCELLED"],
  ["customer4", 23, "seller6:COMPLETED"],
  ["customer2", 21, "seller5:COMPLETED", "WELCOME50"],
  ["customer7", 20, "seller3:OUT_OF_STOCK"],
  ["customer1", 18, "seller1:COMPLETED seller4:COMPLETED"],
  ["customer5", 17, "seller6:PAYMENT_EXPIRED"],
  ["customer6", 16, "seller2:COMPLETED seller5:CUSTOMER_CANCELLED"],
  ["customer4", 15, "seller1:COMPLETED", "MALL15"],
  ["customer3", 14, "seller4:COMPLETED"],
  ["customer2", 9, "seller2:COMPLETED", "BRONZE10"],
  ["customer4", 8, "seller3:COMPLETED", "GOLD20"],
  ["customer1", 5, "seller2:SHIPPED"],
  ["customer3", 5, "seller1:SHIPPED", "SILVERSHIP"],
  ["customer7", 4, "seller5:RETURN_REQUESTED seller6:RETURN_DISPUTED"],
  ["customer1", 3, "seller5:REFUND_FAILED"],
  ["customer6", 3, "seller3:SHIPPED"],
  ["customer5", 2, "seller4:PAID"],
  ["customer2", 1, "seller1:PAID seller3:PAID"],
  ["customer4", 1, "seller2:PAID", "MALL15"],
  [
    "customer1",
    0,
    "seller1:PAID seller2:PAID",
    "",
    "สุขสันต์วันเกิดนะ ขอให้มีความสุขมาก ๆ",
  ],
];

/** What some shops show on their own page, and the answers they keep for their chats. */
const FRONTS = {
  seller1: {
    featured: [
      "mechanical-keyboard",
      "wireless-earbuds",
      "smart-watch",
      "power-bank",
    ],
    groups: {
      จัดโต๊ะทำงาน: ["mechanical-keyboard", "gaming-mouse", "usb-c-hub"],
      พกไปข้างนอก: [
        "wireless-earbuds",
        "power-bank",
        "bluetooth-speaker",
        "smart-watch",
      ],
    },
    replies: [
      "ชำระเงินก่อนบ่ายสอง ส่งวันนี้เลยค่ะ",
      "สินค้าทุกชิ้นมีประกันร้าน 1 ปีค่ะ",
      "ขอบคุณที่อุดหนุนนะคะ",
    ],
  },
  seller2: {
    featured: ["linen-shirt", "summer-dress", "canvas-tote"],
    groups: {
      ใส่ไปทำงาน: ["linen-shirt", "wide-leg-pants", "leather-belt"],
      วันสบาย: ["cotton-tshirt", "denim-jacket", "summer-dress"],
    },
    replies: ["วัดไซซ์จากเสื้อที่ใส่พอดี วางราบแล้ววัดรอบอกกับความยาวได้เลยค่ะ"],
  },
};
/** Of completed orders, in turns: stars, text and answer of the shop, or null for customers who write nothing. */
const REVIEWS = [
  [5, "ของตรงปก แพ็กมาดีมาก ส่งไวด้วย"],
  [
    4,
    "คุณภาพดีเกินราคา แต่สีเข้มกว่าในรูปนิดหน่อย",
    "ขอบคุณค่ะ ร้านจะถ่ายรูปใหม่ให้สีตรงกว่าเดิมนะคะ",
  ],
  null,
  [5, "ซื้อซ้ำรอบที่สองแล้ว ร้านตอบแชตเร็ว"],
  [3, "ใช้ได้ตามราคา กล่องบุบมาเล็กน้อย"],
  [5, ""],
  [2, "ใช้ไปสองสัปดาห์เริ่มมีปัญหา", "ขออภัยด้วยค่ะ ทักแชตมาที่ร้านได้เลย ร้านดูแลให้นะคะ"],
];
/** Customer, seller, days ago, and what they write in turns. The customer starts, about the first product of the shop. */
const CHATS = [
  [
    "customer1",
    "seller1",
    2,
    "สินค้าตัวนี้มีประกันไหมครับ",
    "มีประกันร้าน 1 ปีค่ะ",
    "ขอบคุณครับ เดี๋ยวสั่งเลย",
  ],
  [
    "customer2",
    "seller1",
    1,
    "สั่งวันนี้ส่งวันไหนคะ",
    "ถ้าชำระเงินก่อนบ่ายสอง ส่งวันนี้เลยค่ะ",
  ],
  ["customer1", "seller2", 0, "มีส่วนลดถ้าซื้อหลายชิ้นไหมครับ"],
];
const CART = {
  customer: "customer1",
  products: ["wireless-earbuds", "ceramic-mug", "arabica-coffee"],
};

// -------------------------------------------------------------------------------------------- Keycloak

function importUsers() {
  const realm = JSON.parse(
    readFileSync(
      new URL("../docker/keycloak/realm-export.json", import.meta.url),
      "utf8",
    ),
  );
  // New accounts get the credentials of the first account of their kind, so there is nothing new to remember.
  const users = USERS.map(({ username, firstName, lastName }) => {
    const model = realm.users.find(
      (user) => user.username === username.replace(/\d+$/, "1"),
    );
    return {
      ...model,
      username,
      email: `${username}@apirat.local`,
      firstName,
      lastName,
      enabled: username !== BLOCKED,
    };
  });
  const script = `
    config=$(mktemp)
    trap 'rm -f "$config"' EXIT
    kc="/opt/keycloak/bin/kcadm.sh"
    $kc config credentials --config "$config" --server http://localhost:8080 --realm master \\
      --user "$KC_BOOTSTRAP_ADMIN_USERNAME" --password "$KC_BOOTSTRAP_ADMIN_PASSWORD" >&2 &&
    $kc create partialImport --config "$config" -r ${REALM} -f - >&2 &&
    $kc get users --config "$config" -r ${REALM} --limit 1000 --fields id,username`;
  const found = JSON.parse(
    compose(
      "keycloak",
      ["sh", "-c", script],
      JSON.stringify({ ifResourceExists: "SKIP", users }),
    ),
  );
  return new Map(found.map((user) => [user.username, user.id]));
}

// ------------------------------------------------------------------------------------------------ build

function requireTables() {
  for (const [database, table] of [
    ["user_db", "subscription_terms"],
    ["catalog_db", "search_terms"],
    ["inventory_db", "stock_items"],
    ["order_db", "cart_additions"],
    ["payment_db", "refunds"],
  ]) {
    if (
      !query(
        database,
        `SELECT to_regclass('public.${table}') IS NOT NULL AS found`,
      )[0].found
    ) {
      throw new Error(
        `${database} has no table ${table} yet. Start every service once, then run this again.`,
      );
    }
  }
}

function buildShops(users) {
  return SHOPS.map((shop) => {
    const shopId = id(`shop:${shop.seller}`);
    const products = shop.products.map(
      ([slug, name, price, options, description], index) => {
        const names = Object.keys(options);
        const combinations = names.reduce(
          (rows, option) =>
            rows.flatMap((row) =>
              options[option].map((value) => [...row, value]),
            ),
          [[]],
        );
        const last = options[names.at(-1)] ?? [];
        return {
          id: id(`product:${slug}`),
          slug,
          original: slug,
          name,
          description,
          options,
          createdAt: ago(80 - index * 7, random(0, 600)),
          variants: combinations.map((values, position) => ({
            id: id(`variant:${slug}:${position}`),
            values,
            position,
            sku: `${slug}${values.length ? `-${position + 1}` : ""}`.toUpperCase(),
            price: Math.round(
              price * (100 + 10 * Math.max(0, last.indexOf(values.at(-1)))),
            ),
            label: values.map((value, i) => `${names[i]}: ${value}`).join(", "),
            // The last product of a shop is sold out, some variants are nearly sold out
            stock:
              index === 7
                ? 0
                : random(1, 5) === 1
                  ? random(1, 3)
                  : random(10, 80),
          })),
        };
      },
    );
    return {
      ...shop,
      id: shopId,
      owner: users.get(shop.seller),
      fee: shop.fee * 100,
      products,
    };
  });
}

/**
 * More products for lists, search and paging: numbered models of the products above. They are older than those,
 * so the first pages stay the same, and no order contains them.
 */
function addModels(shops, target) {
  const originals = shops.flatMap((shop) =>
    shop.products.map((product) => ({ shop, product })),
  );
  for (let n = originals.length; n < target; n++) {
    const { shop, product } = originals[n % originals.length];
    const model = Math.floor(n / originals.length) + 1;
    const slug = `${product.slug}-${model}`;
    const percent = random(70, 160);
    shop.products.push({
      ...product,
      id: id(`product:${slug}`),
      slug,
      name: `${product.name} รุ่น ${model}`,
      createdAt: ago(random(33, 82), random(0, 600)),
      variants: product.variants.map((variant) => ({
        ...variant,
        id: id(`variant:${slug}:${variant.position}`),
        sku: `${slug}${variant.values.length ? `-V${variant.position + 1}` : ""}`.toUpperCase(),
        price: Math.round((variant.price * percent) / 10_000) * 100,
        stock: random(0, 80),
      })),
    });
  }
}

/**
 * Shows the pictures found in frontend/public/product-images, one per product above and shared by its models.
 * The hash makes browsers load a picture again after it was replaced.
 */
function seedPictures(shops) {
  const slugs = SHOPS.flatMap((shop) => shop.products.map(([slug]) => slug));
  const pictures = slugs.map((slug) => {
    const file = ["webp", "jpg", "png"]
      .map((type) => `${slug}.${type}`)
      .find((name) => existsSync(new URL(name, PICTURES)));
    if (!file) return { slug, url: null };
    const hash = createHash("md5")
      .update(readFileSync(new URL(file, PICTURES)))
      .digest("hex")
      .slice(0, 8);
    return { slug, url: `/product-images/${file}?v=${hash}` };
  });
  const values = pictures
    .map(({ slug, url }) => `(${literal(slug)}, ${literal(url)})`)
    .join(",");
  sql(
    "catalog_db",
    `UPDATE products p SET image_url = v.url
       FROM (VALUES ${values}) v (slug, url)
      WHERE p.slug ~ ('^' || v.slug || '(-[0-9]{1,5})?$') AND p.image_url IS DISTINCT FROM v.url
        AND p.shop_id IN (${shops.map((shop) => literal(shop.id)).join(",")});`,
  );
  // Orders keep the picture of the day they were placed; the ones of this script have none yet
  sql(
    "order_db",
    `UPDATE order_items i SET image_url = v.url
       FROM (VALUES ${values}) v (slug, url)
      WHERE i.product_slug ~ ('^' || v.slug || '(-[0-9]{1,5})?$') AND i.image_url IS NULL AND v.url IS NOT NULL
        AND i.order_id IN (SELECT id FROM orders WHERE shop_id IN (${shops.map((shop) => literal(shop.id)).join(",")}));`,
  );
  const missing = pictures
    .filter((picture) => !picture.url)
    .map((picture) => picture.slug);
  console.log(
    `Product pictures: ${slugs.length - missing.length} of ${slugs.length}${missing.length ? `, missing: ${missing.join(", ")}` : ""}`,
  );
}

function buildCoupons(shops) {
  return COUPONS.map((coupon) => ({
    ...coupon,
    id: id(`coupon:${coupon.code}`),
    owner: shops.find((shop) => shop.seller === coupon.shop),
    used: 0,
  }));
}

function discount(coupon, subtotal, fee) {
  if (subtotal < coupon.min * 100)
    throw new Error(`${coupon.code}: minimum spend not reached (${subtotal})`);
  const base = coupon.type === "PRODUCT" ? subtotal : fee;
  const amount =
    coupon.kind === "FIXED"
      ? coupon.value * 100
      : Math.round((base * coupon.value) / 100);
  return Math.min(amount, base, coupon.max ? coupon.max * 100 : Infinity);
}

const ENDS_CHECKOUT = ["OUT_OF_STOCK", "PAYMENT_FAILED", "PAYMENT_EXPIRED"];

function buildOrder(checkout, shop, outcome, codes, coupons) {
  const products = shop.products.filter(
    (product) => product.createdAt < checkout.at,
  );
  const first = random(0, products.length - 1);
  const items = [products[first], products[(first + 1) % products.length]].map(
    (product) => {
      const variant = product.variants[random(0, product.variants.length - 1)];
      return {
        product,
        variant,
        quantity: variant.price < 50_000 ? random(1, 3) : 1,
      };
    },
  );
  const subtotal = sum(
    items.map(({ variant, quantity }) => variant.price * quantity),
  );
  const used = codes.map((code) =>
    coupons.find((coupon) => coupon.code === code),
  );
  const saved = (type) =>
    sum(
      used
        .filter((coupon) => coupon.type === type)
        .map((coupon) => discount(coupon, subtotal, shop.fee)),
    );
  const [productDiscount, shippingDiscount] = [
    saved("PRODUCT"),
    saved("SHIPPING"),
  ];

  const paidAt = new Date(checkout.at.getTime() + 3 * MINUTE);
  const later = (hours) =>
    new Date(Math.min(paidAt.getTime() + hours * 60 * MINUTE, NOW));
  const [status, changedAt, cancelReason, refund] = {
    PAID: ["PAID", paidAt],
    SHIPPED: ["SHIPPED", later(20)],
    RETURN_REQUESTED: ["RETURN_REQUESTED", later(72)],
    RETURN_DISPUTED: ["RETURN_DISPUTED", later(72)],
    COMPLETED: ["COMPLETED", later(96)],
    CUSTOMER_CANCELLED: [
      "CANCELLED",
      later(2),
      "CUSTOMER_CANCELLED",
      "SUCCEEDED",
    ],
    REFUND_FAILED: ["CANCELLED", later(2), "CUSTOMER_CANCELLED", "FAILED"],
    NOT_SHIPPED: ["CANCELLED", later(7 * 24), "NOT_SHIPPED", "SUCCEEDED"],
    OUT_OF_STOCK: ["CANCELLED", checkout.at, "OUT_OF_STOCK"],
    PAYMENT_FAILED: ["CANCELLED", paidAt, "PAYMENT_FAILED"],
    PAYMENT_EXPIRED: [
      "CANCELLED",
      new Date(checkout.at.getTime() + 15 * MINUTE),
      "PAYMENT_EXPIRED",
    ],
  }[outcome];
  return {
    id: id(`order:${checkout.key}:${shop.seller}`),
    shop,
    items,
    used,
    subtotal,
    productDiscount,
    shippingDiscount,
    total: subtotal + shop.fee - productDiscount - shippingDiscount,
    status,
    shipped: [
      "SHIPPED",
      "RETURN_REQUESTED",
      "RETURN_DISPUTED",
      "COMPLETED",
    ].includes(status),
    changedAt,
    cancelReason,
    refund,
  };
}

function buildCheckouts(shops, coupons, terms) {
  return CHECKOUTS.map(([customer, days, plan, codes = "", gift], index) => {
    const checkout = {
      key: index + 1,
      customer,
      gift,
      at: ago(days, -random(30, 300)),
    };
    const plans = plan.split(" ").map((entry) => entry.split(":"));
    checkout.orders = plans.map(([seller, outcome]) =>
      buildOrder(
        checkout,
        shops.find((shop) => shop.seller === seller),
        outcome,
        codes.split(" ").filter(Boolean),
        coupons,
      ),
    );
    checkout.failure = plans
      .map(([, outcome]) => outcome)
      .find((outcome) => ENDS_CHECKOUT.includes(outcome));
    checkout.coupons = checkout.orders.flatMap((order) => order.used);
    for (const coupon of checkout.coupons) {
      coupon.used++;
      const term = terms.get(customer);
      if (coupon.tier && !(checkout.at >= term))
        throw new Error(`${coupon.code}: ${customer} was no member yet`);
    }
    return checkout;
  });
}

// ------------------------------------------------------------------------------------------------- SQL

function seedUsers(subs) {
  sql(
    "user_db",
    insert(
      "users",
      USERS.map((user, index) => ({
        id: id(`user:${user.username}`),
        keycloak_sub: subs.get(user.username),
        username: user.username,
        email: `${user.username}@apirat.local`,
        display_name: `${user.firstName} ${user.lastName}`,
        blocked: user.username === BLOCKED,
        created_at: ago(90 - index),
        updated_at: ago(90 - index),
      })),
    ),
  );
  const names = USERS.map((user) => literal(subs.get(user.username))).join(",");
  const rows = query(
    "user_db",
    `SELECT id, username FROM users WHERE keycloak_sub IN (${names})`,
  );
  return new Map(rows.map((row) => [row.username, row.id]));
}

function seedMemberships(userIds, subs) {
  const phone = (username) =>
    USERS.find((user) => user.username === username).phone;
  const applications = [
    ...SHOPS.map((shop) => ({
      username: shop.seller,
      name: shop.name,
      description: shop.description,
      status: "APPROVED",
      days: 85,
    })),
    {
      username: "customer5",
      name: "อนันต์การเกษตร",
      description: "ขายเมล็ดพันธุ์และอุปกรณ์ทำสวน",
      status: "PENDING",
      days: 1,
    },
    {
      username: "customer6",
      name: "Wipa Shop",
      description: "ขายของทั่วไป",
      status: "REJECTED",
      days: 10,
      reason: "กรุณาอธิบายว่าจะขายสินค้าอะไร",
    },
  ];
  // Bangkok has no daylight saving time, so whole months can be counted in the database
  const terms = MEMBERS.map(
    (
      member,
    ) => `(${literal(id(`term:${member.username}`))}, ${literal(userIds.get(member.username))}, ${literal(member.tier)},
      ${literal(member.period)}, ${baht(member.price)}, ${literal(ago(member.startedDaysAgo))},
      ((timestamptz ${literal(ago(member.startedDaysAgo))} AT TIME ZONE 'Asia/Bangkok')
        + interval '${member.period === "ANNUAL" ? 12 : 1} months') AT TIME ZONE 'Asia/Bangkok',
      ${literal(ago(member.startedDaysAgo))}, ${literal(ago(member.startedDaysAgo))})`,
  );
  sql(
    "user_db",
    insert(
      "seller_applications",
      applications.map((application) => ({
        // The shop keeps the id of its application
        id: id(
          application.status === "APPROVED"
            ? `shop:${application.username}`
            : `application:${application.username}`,
        ),
        user_id: userIds.get(application.username),
        shop_name: application.name,
        description: application.description,
        phone: phone(application.username),
        pickup_address: "99/1 ถนนสุขุมวิท แขวงคลองเตย เขตคลองเตย กรุงเทพฯ 10110",
        status: application.status,
        rejection_reason: application.reason,
        reviewed_by:
          application.status === "PENDING" ? null : subs.get("admin1"),
        reviewed_at:
          application.status === "PENDING" ? null : ago(application.days, 600),
        created_at: ago(application.days),
      })),
    ) +
      `INSERT INTO subscription_terms (id, user_id, tier, period, full_price, starts_at, ends_at, created_at, updated_at)
       VALUES ${terms.join(",\n")} ON CONFLICT DO NOTHING;\n` +
      insert(
        "subscription_purchases",
        MEMBERS.map((member) => ({
          id: id(`purchase:${member.username}`),
          user_id: userIds.get(member.username),
          kind: "START",
          tier: member.tier,
          period: member.period,
          amount: baht(member.price),
          full_price: baht(member.price),
          status: "PAID",
          expires_at: ago(member.startedDaysAgo, 13),
          created_at: ago(member.startedDaysAgo, -2),
          updated_at: ago(member.startedDaysAgo),
        })),
      ),
  );
  // Read back: on a second run the terms are older than this run would make them
  const ids = MEMBERS.map((member) =>
    literal(id(`term:${member.username}`)),
  ).join(",");
  return new Map(
    query(
      "user_db",
      `SELECT u.username, t.starts_at FROM subscription_terms t JOIN users u ON u.id = t.user_id WHERE t.id IN (${ids})`,
    ).map((row) => [row.username, row.starts_at]),
  );
}

/** Who may review what, and what they wrote. */
function reviewSql(checkouts, subs) {
  const purchases = checkouts.flatMap((checkout) =>
    checkout.orders
      .filter((order) => order.status === "COMPLETED")
      .flatMap((order) =>
        order.items.map(({ product }) => ({
          customer: checkout.customer,
          shop: order.shop,
          product,
          completedAt: order.changedAt,
        })),
      ),
  );
  const reviews = purchases.flatMap(
    ({ customer, product, completedAt }, index) => {
      const review = REVIEWS[index % REVIEWS.length];
      const at = new Date(Math.min(completedAt.getTime() + DAY, NOW));
      return review
        ? [
            {
              customer,
              product,
              stars: review[0],
              text: review[1],
              reply: review[2] ?? null,
              at,
            },
          ]
        : [];
    },
  );
  // Whoever bought from a shop follows it
  const followers = new Map(
    purchases.map(({ customer, shop, completedAt }) => [
      `${customer}:${shop.id}`,
      {
        customer_keycloak_sub: subs.get(customer),
        shop_id: shop.id,
        followed_at: completedAt,
      },
    ]),
  );
  return (
    insert("shop_followers", [...followers.values()]) +
    insert(
      "purchases",
      purchases.map(({ customer, product, completedAt }) => ({
        customer_keycloak_sub: subs.get(customer),
        product_id: product.id,
        completed_at: completedAt,
      })),
    ) +
    insert(
      "reviews",
      reviews.map(({ customer, product, stars, text, reply, at }) => ({
        id: id(`review:${customer}:${product.id}`),
        product_id: product.id,
        customer_keycloak_sub: subs.get(customer),
        reviewer_name: `${customer.at(0)}***${customer.at(-1)}`,
        stars,
        text,
        seller_reply: reply,
        seller_replied_at: reply && at,
        created_at: at,
        updated_at: at,
      })),
    ) +
    `UPDATE products SET rating_count = r.count, rating_sum = r.sum
     FROM (SELECT product_id, count(*) AS count, sum(stars) AS sum FROM reviews GROUP BY product_id) r
     WHERE r.product_id = products.id;
     UPDATE products SET buyer_count = b.count
     FROM (SELECT product_id, count(*) AS count FROM purchases GROUP BY product_id) b
     WHERE b.product_id = products.id AND products.buyer_count < b.count;
     INSERT INTO review_votes (review_id, customer_keycloak_sub)
     SELECT r.id, voter FROM reviews r, unnest(${literal([...new Set(purchases.map(({ customer }) => subs.get(customer)))])}) voter
     WHERE r.id IN (${reviews.map(({ customer, product }) => literal(id(`review:${customer}:${product.id}`))).join(",")})
       AND voter <> r.customer_keycloak_sub AND abs(hashtext(r.id || voter)) % 3 = 0
     ON CONFLICT DO NOTHING;
     UPDATE reviews r SET helpful_count = (SELECT count(*) FROM review_votes v WHERE v.review_id = r.id);\n`
  );
}

function chatSql(shops, subs) {
  const existing = new Set(
    query("catalog_db", "SELECT id FROM conversations").map((row) => row.id),
  );
  const chats = CHATS.map(([customer, seller, days, ...texts]) => ({
    id: id(`conversation:${customer}:${seller}`),
    customer,
    shop: shops.find((shop) => shop.seller === seller),
    messages: texts.map((text, index) => ({
      text,
      fromShop: index % 2 === 1,
      at: ago(days, index * 9 - 60),
    })),
  })).filter((chat) => !existing.has(chat.id));
  return (
    insert(
      "conversations",
      chats.map(({ id: chatId, customer, shop, messages }) => ({
        id: chatId,
        shop_id: shop.id,
        customer_keycloak_sub: subs.get(customer),
        customer_name: customer,
        last_message_at: messages.at(-1).at,
      })),
    ) +
    // The customer may have started a conversation with this shop already
    chats
      .flatMap(({ id: chatId, shop, messages }) =>
        messages.map(({ text, fromShop, at }, index) => {
          const product = index === 0 ? shop.products[0].id : null;
          return `INSERT INTO chat_messages (conversation_id, from_shop, text, product_id, sent_at)
            SELECT id, ${literal(fromShop)}, ${literal(text)}, ${literal(product)}, ${literal(at)}
            FROM conversations WHERE id = ${literal(chatId)};\n`;
        }),
      )
      .join("") +
    // Whoever wrote has read everything before
    chats
      .map(
        ({ id: chatId }) => `UPDATE conversations c SET
            customer_read_id = (SELECT coalesce(max(id), 0) FROM chat_messages WHERE conversation_id = c.id AND NOT from_shop),
            shop_read_id = (SELECT coalesce(max(id), 0) FROM chat_messages WHERE conversation_id = c.id AND from_shop)
          WHERE id = ${literal(chatId)};\n`,
      )
      .join("")
  );
}

/** One unit with its box, in grams. */
const WEIGHTS = {
  electronics: 800,
  fashion: 300,
  "home-living": 1200,
  "food-beverage": 600,
  "health-beauty": 250,
  "sports-hobby": 1500,
};

/** The first product of some shops is on a limited sale. Each run starts those again that are over. */
function flashSales(shops) {
  return shops
    .slice(0, 4)
    .map((shop, index) => {
      const product = shop.products[0].id;
      return `WITH started AS (
          UPDATE products SET sale_starts_at = date_trunc('second', now()), sale_ends_at = now() + INTERVAL '${[8, 26, 50, 98][index]} hours',
                              sale_quantity = 30, sale_per_customer = 2, sale_claimed = 0, sale_claim_revision = 0
           WHERE id = '${product}' AND (sale_ends_at IS NULL OR sale_ends_at < now()) AND deleted_at IS NULL
          RETURNING id)
        UPDATE product_variants v SET sale_price = round(v.price * 0.8, 2) FROM started WHERE v.product_id = started.id;\n`;
    })
    .join("");
}

/** Leaves alone what a seller has filled in or put somewhere else. */
function productFacts(shops, categories) {
  const products = shops.flatMap((shop) => shop.products);
  const idsOf = (slugs) =>
    products
      .filter(({ original }) => slugs.includes(original))
      .map((product) => literal(product.id))
      .join(",");
  const subcategories = Object.entries(SUBCATEGORIES).flatMap(([main, below]) =>
    below.map(([slug, name, slugs]) => ({
      main: categories.get(main),
      slug,
      name,
      slugs,
    })),
  );
  return (
    subcategories
      .filter(({ main }) => main)
      .map(
        ({
          main,
          slug,
          name,
          slugs,
        }) => `INSERT INTO categories (id, slug, name, parent_id, position)
          SELECT ${literal(id(`category:${slug}`))}, ${literal(slug)}, ${literal(name)}, ${literal(main)}, max(position) + 1
          FROM categories ON CONFLICT DO NOTHING;
        UPDATE products p SET category_id = c.id FROM categories c
         WHERE c.slug = ${literal(slug)} AND p.category_id = ${literal(main)} AND p.id IN (${idsOf(slugs)});\n`,
      )
      .join("") +
    Object.entries(SPECS)
      .map(([slug, facts]) => {
        const specs = Object.entries(facts).map(([name, value]) => ({
          name,
          value,
        }));
        const [measures, sizes] = SIZE_CHARTS[slug] ?? [];
        const chart = measures && {
          measures,
          rows: Object.entries(sizes).map(([size, values]) => ({
            size,
            values,
          })),
        };
        return `UPDATE products SET specs = ${literal(JSON.stringify(specs))}, size_chart = ${literal(chart && JSON.stringify(chart))}
          WHERE id IN (${idsOf([slug])}) AND specs = '[]' AND size_chart IS NULL;\n`;
      })
      .join("")
  );
}

/** The first one costs what the orders of the demo paid. */
function shippingOptions({ fee }) {
  const extras = { upcountryExtra: 10, remoteExtra: 50, extraKgFee: 15 };
  return JSON.stringify([
    { carrier: "FLASH_EXPRESS", baseFee: fee / 100, ...extras },
    { carrier: "THAILAND_POST", baseFee: fee / 100 + 15, ...extras },
  ]);
}

function catalogSql(shops, userIds, subs, categories, existing) {
  // A seller may have changed the options of an existing product since
  const products = shops
    .flatMap((shop) => shop.products.map((product) => ({ shop, product })))
    .filter(({ product }) => !existing.has(product.id));
  const groups = products.flatMap(({ product }) =>
    Object.entries(product.options).map(([name, values], position) => ({
      id: id(`group:${product.slug}:${position}`),
      product,
      name,
      values,
      position,
    })),
  );
  return (
    insert("user_block_states", [
      { user_id: userIds.get(BLOCKED), blocked: true, updated_at: ago(40) },
    ]) +
    insert(
      "shops",
      shops.map((shop) => ({
        id: shop.id,
        owner_user_id: userIds.get(shop.seller),
        owner_keycloak_sub: shop.owner,
        name: shop.name,
        description: shop.description,
        shipping_options: shippingOptions(shop),
        is_mall: shop.mall?.status === "APPROVED",
        created_at: ago(84),
        updated_at: ago(84),
      })),
    ) +
    // Shops from before customers could choose, unless the seller changed something since
    shops
      .map(
        (
          shop,
        ) => `UPDATE shops SET shipping_options = '${shippingOptions(shop)}' WHERE id = '${shop.id}'
          AND jsonb_array_length(shipping_options) = 1 AND shipping_options -> 0 ->> 'carrier' = 'OTHER';\n`,
      )
      .join("") +
    insert(
      "mall_applications",
      shops
        .filter((shop) => shop.mall)
        .map((shop) => ({
          id: id(`mall:${shop.seller}`),
          shop_id: shop.id,
          statement: shop.mall.statement,
          status: shop.mall.status,
          decision_reason: shop.mall.reason,
          decided_by:
            shop.mall.status === "PENDING" ? null : subs.get("admin1"),
          decided_at: shop.mall.status === "PENDING" ? null : ago(75),
          created_at: shop.mall.status === "PENDING" ? ago(2) : ago(78),
        })),
    ) +
    insert(
      "products",
      products.map(({ shop, product }) => ({
        id: product.id,
        shop_id: shop.id,
        category_id: categories.get(shop.category),
        slug: product.slug,
        name: product.name,
        description: product.description,
        min_price: baht(
          Math.min(...product.variants.map((variant) => variant.price)),
        ),
        weight_grams: WEIGHTS[shop.category],
        created_at: product.createdAt,
        updated_at: product.createdAt,
      })),
    ) +
    insert(
      "product_option_groups",
      groups.map((group) => ({
        id: group.id,
        product_id: group.product.id,
        name: group.name,
        position: group.position,
      })),
    ) +
    insert(
      "product_option_values",
      groups.flatMap((group) =>
        group.values.map((value, position) => ({
          id: id(`value:${group.id}:${position}`),
          group_id: group.id,
          value,
          position,
        })),
      ),
    ) +
    insert(
      "product_variants",
      products.flatMap(({ shop, product }) =>
        product.variants.map((variant) => ({
          id: variant.id,
          product_id: product.id,
          shop_id: shop.id,
          sku: variant.sku,
          price: baht(variant.price),
          option_values: variant.values,
          position: variant.position,
          created_at: product.createdAt,
        })),
      ),
    ) +
    neverSoldStock(shops) +
    shopFronts(shops) +
    flashSales(shops) +
    productFacts(shops, categories) +
    insert(
      "product_views",
      attentionRows(shops, (product, day) => ({
        product_id: product.id,
        day,
        views: attention(product, day).views,
      })),
    ) +
    popularSearches()
  );
}

/** What inventory-service would have told about products of this script; it tells later changes by itself. */
function neverSoldStock(shops) {
  const variants = shops.flatMap((shop) =>
    shop.products.flatMap((product) =>
      product.variants
        .filter(({ stock }) => stock > 0)
        .map((variant) => literal(variant.id)),
    ),
  );
  return `UPDATE product_variants v SET in_stock = TRUE FROM products p
      WHERE p.id = v.product_id AND p.stock_changed_at IS NULL AND NOT v.in_stock
        AND v.id IN (${variants.join(",")});
    UPDATE products p SET in_stock = TRUE
      WHERE p.stock_changed_at IS NULL AND NOT p.in_stock
        AND EXISTS (SELECT 1 FROM product_variants v WHERE v.product_id = p.id AND v.in_stock);\n`;
}

/** Only for shops that did not arrange anything themselves. */
function shopFronts(shops) {
  return shops
    .filter((shop) => FRONTS[shop.seller])
    .map((shop) => {
      const { featured, groups, replies } = FRONTS[shop.seller];
      const productId = (slug) =>
        literal(shop.products.find((one) => one.slug === slug).id);
      const untouched = (table) =>
        `NOT EXISTS (SELECT 1 FROM ${table} WHERE shop_id = ${literal(shop.id)})`;
      const products = featured.map(
        (slug, position) => `(${productId(slug)}::uuid, ${position})`,
      );
      const named = Object.entries(groups).map(([name, slugs], position) => ({
        groupId: literal(id(`shop-group:${shop.seller}:${name}`)),
        name,
        position,
        slugs,
      }));
      return `INSERT INTO shop_featured_products (shop_id, product_id, position)
          SELECT ${literal(shop.id)}, f.id, f.position FROM (VALUES ${products.join(",")}) f (id, position)
          WHERE ${untouched("shop_featured_products")};
        WITH added AS (
          INSERT INTO shop_groups (id, shop_id, name, position)
          SELECT g.id, ${literal(shop.id)}, g.name, g.position
          FROM (VALUES ${named
            .map(
              ({ groupId, name, position }) =>
                `(${groupId}::uuid, ${literal(name)}, ${position})`,
            )
            .join(",")}) g (id, name, position)
          WHERE ${untouched("shop_groups")} RETURNING id)
        INSERT INTO shop_group_products (group_id, product_id, position)
          SELECT added.id, m.product_id, m.position
          FROM (VALUES ${named
            .flatMap(({ groupId, slugs }) =>
              slugs.map(
                (slug, place) =>
                  `(${groupId}::uuid, ${productId(slug)}::uuid, ${place})`,
              ),
            )
            .join(
              ",",
            )}) m (group_id, product_id, position) JOIN added ON added.id = m.group_id;
        UPDATE shops SET quick_replies = ${literal(replies)}
          WHERE id = ${literal(shop.id)} AND quick_replies = '{}';\n`;
    })
    .join("");
}

/** What several customers searched for in the last days. */
function popularSearches() {
  return `INSERT INTO search_terms (day, term, customer_keycloak_sub)
    SELECT current_date - n % 3, term, 'demo-search-' || n
    FROM unnest(ARRAY['หูฟัง', 'กาแฟ', 'คีย์บอร์ด', 'กระเป๋า', 'เสื้อ']) WITH ORDINALITY AS t (term, place),
      generate_series(1, (9 - place)::int) n
    ON CONFLICT DO NOTHING;`;
}

function inventorySql(shops, checkouts) {
  return (
    insert(
      "stock_items",
      shops.flatMap((shop) =>
        shop.products.flatMap((product) =>
          product.variants.map((variant) => ({
            variant_id: variant.id,
            product_id: product.id,
            shop_id: shop.id,
            seller_keycloak_sub: shop.owner,
            on_hand: variant.stock,
            created_at: product.createdAt,
            updated_at: product.createdAt,
          })),
        ),
      ),
    ) +
    `INSERT INTO product_stock_states (product_id, in_stock, available_variants)
      SELECT product_id, bool_or(on_hand > reserved),
        coalesce(array_agg(variant_id ORDER BY variant_id) FILTER (WHERE on_hand > reserved), '{}')
      FROM stock_items GROUP BY product_id ON CONFLICT DO NOTHING;\n` +
    insert(
      "reservations",
      checkouts.map((checkout) => ({
        checkout_id: id(`checkout:${checkout.key}`),
        status: !checkout.failure
          ? "COMMITTED"
          : checkout.failure === "OUT_OF_STOCK"
            ? "REJECTED"
            : "RELEASED",
        created_at: checkout.at,
        updated_at: checkout.at,
      })),
    ) +
    insert(
      "reservation_items",
      checkouts
        .filter((checkout) => checkout.failure !== "OUT_OF_STOCK")
        .flatMap((checkout) =>
          checkout.orders.flatMap((order) =>
            order.items.map(({ variant, quantity }) => ({
              checkout_id: id(`checkout:${checkout.key}`),
              variant_id: variant.id,
              quantity,
            })),
          ),
        ),
    )
  );
}

/** How often a product is looked at on a day, and put into a cart: few of those who look. Not random(), see below. */
function attention(product, day) {
  const number = Number.parseInt(
    createHash("sha256")
      .update(`${product.slug}:${day}`)
      .digest("hex")
      .slice(0, 6),
    16,
  );
  const views = 3 + (number % 25);
  return { views, carted: Math.floor(views / (4 + (number % 5))) };
}

/** The last 30 days in Thailand, for all products but those that were made only to have many. */
function attentionRows(shops, row) {
  const originals = new Set(
    SHOPS.flatMap((shop) => shop.products.map(([slug]) => slug)),
  );
  return shops.flatMap((shop) =>
    shop.products
      .filter((product) => originals.has(product.slug))
      .flatMap((product) =>
        Array.from({ length: 30 }, (_, back) => {
          const day = new Date(NOW - back * 24 * 60 * MINUTE + 7 * 60 * MINUTE)
            .toISOString()
            .slice(0, 10);
          return row(product, day, shop);
        }),
      ),
  );
}

function orderSql(shops, coupons, checkouts, subs, terms, firstRun) {
  const quotas = new Map();
  for (const checkout of checkouts) {
    const uses = checkout.coupons.filter((coupon) => coupon.tier).length;
    if (uses)
      quotas.set(
        checkout.customer,
        (quotas.get(checkout.customer) ?? 0) + uses,
      );
  }
  const orders = checkouts.flatMap((checkout) =>
    checkout.orders.map((order) => ({ checkout, order })),
  );
  const total = (checkout, field) =>
    baht(sum(checkout.orders.map((order) => order[field])));
  return (
    insert(
      "cart_additions",
      attentionRows(shops, (product, day, shop) => ({
        product_id: product.id,
        day,
        seller_keycloak_sub: shop.owner,
        times: attention(product, day).carted,
      })).filter(({ times }) => times > 0),
    ) +
    insert(
      "bundles",
      BUNDLES.map((bundle) => {
        const shop = shops.find(({ seller }) => seller === bundle.shop);
        return {
          id: id(`bundle:${bundle.name}`),
          shop_id: shop.id,
          seller_keycloak_sub: shop.owner,
          name: bundle.name,
          kind: bundle.units ? "QUANTITY" : "SET",
          product_ids: `{${bundle.products.map((slug) => shop.products.find((product) => product.slug === slug).id).join(",")}}`,
          min_quantity: bundle.units,
          percent: bundle.percent,
          expires_at: ago(-365),
          created_at: ago(10),
          updated_at: ago(10),
        };
      }),
    ) +
    insert(
      "coupons",
      coupons.map((coupon) => ({
        id: coupon.id,
        code: coupon.code,
        issuer: coupon.owner ? "SHOP" : "PLATFORM",
        scope: coupon.owner ? "SHOP" : (coupon.scope ?? "ALL"),
        shop_id: coupon.owner?.id,
        seller_keycloak_sub: coupon.owner?.owner,
        type: coupon.type,
        discount_kind: coupon.kind,
        discount_value: coupon.value,
        min_spend: coupon.min,
        max_discount: coupon.max,
        min_tier: coupon.tier,
        expires_at: ago(-(coupon.expiresInDays ?? 365)),
        usage_limit: coupon.limit,
        used_count: coupon.used,
        active: coupon.active ?? true,
        created_at: ago(70),
        updated_at: ago(70),
      })),
    ) +
    insert(
      "checkouts",
      checkouts.map((checkout) => ({
        id: id(`checkout:${checkout.key}`),
        customer_keycloak_sub: subs.get(checkout.customer),
        idempotency_key: `demo-${checkout.key}`,
        request_fingerprint: createHash("sha256")
          .update(`demo-${checkout.key}`)
          .digest("hex"),
        status: checkout.failure ? "CANCELLED" : "PAID",
        cancel_reason: checkout.failure,
        merchandise_total: total(checkout, "subtotal"),
        shipping_total: baht(
          sum(checkout.orders.map((order) => order.shop.fee)),
        ),
        product_discount: total(checkout, "productDiscount"),
        shipping_discount: total(checkout, "shippingDiscount"),
        grand_total: total(checkout, "total"),
        ...recipient(checkout.customer),
        gift_message: checkout.gift,
        gift_hides_prices: Boolean(checkout.gift),
        payment_expires_at:
          checkout.failure === "OUT_OF_STOCK"
            ? null
            : new Date(checkout.at.getTime() + 15 * MINUTE),
        created_at: checkout.at,
        updated_at: new Date(checkout.at.getTime() + 3 * MINUTE),
      })),
    ) +
    insert(
      "orders",
      orders.map(({ checkout, order }) => ({
        id: order.id,
        checkout_id: id(`checkout:${checkout.key}`),
        customer_keycloak_sub: subs.get(checkout.customer),
        shop_id: order.shop.id,
        shop_name: order.shop.name,
        seller_keycloak_sub: order.shop.owner,
        status: order.status,
        cancel_reason: order.cancelReason,
        refund_status: order.refund,
        // Not random(): that would change all data after it
        carrier: order.shipped ? "FLASH_EXPRESS" : null,
        tracking_number: order.shipped
          ? `TH${order.id.slice(0, 8).toUpperCase()}`
          : null,
        subtotal: baht(order.subtotal),
        shipping_fee: baht(order.shop.fee),
        product_discount: baht(order.productDiscount),
        shipping_discount: baht(order.shippingDiscount),
        total: baht(order.total),
        created_at: checkout.at,
        updated_at: order.changedAt,
        status_changed_at: order.changedAt,
      })),
    ) +
    insert(
      "order_items",
      orders.flatMap(({ order }) =>
        order.items.map(({ product, variant, quantity }, position) => ({
          order_id: order.id,
          variant_id: variant.id,
          product_id: product.id,
          product_slug: product.slug,
          product_name: product.name,
          option_label: variant.label,
          sku: variant.sku,
          unit_price: baht(variant.price),
          quantity,
          position,
        })),
      ),
    ) +
    insert(
      "parcels",
      orders
        .filter(({ order }) => firstRun && order.shipped)
        .map(({ checkout, order }) => {
          // Those on their way stay so for a day, so there is something to follow
          const delivered = order.status !== "SHIPPED";
          const reached = [1, 2, 3, 4]
            .slice(0, delivered ? 4 : 2)
            .map((step) => checkout.at.getTime() + step * 5 * 60 * MINUTE);
          return {
            order_id: order.id,
            is_return: false,
            reached_at: `{${reached.map((at) => new Date(at).toISOString()).join(",")}}`,
            next_step_at: delivered ? null : ago(-1),
          };
        }),
    ) +
    // On later runs these orders may have moved on
    insert(
      "order_returns",
      orders
        .filter(({ order }) => firstRun && order.status.startsWith("RETURN_"))
        .map(({ order }) => ({
          order_id: order.id,
          items_amount: baht(order.subtotal),
          refund_amount: baht(order.total),
          reason: "สินค้าไม่ตรงกับที่สั่ง ขอคืนครับ",
          refund_to_wallet: false,
          simulated_refund_outcome: "SUCCESS",
          refusal:
            order.status === "RETURN_DISPUTED"
              ? "ตรวจก่อนส่งแล้ว สินค้าตรงตามที่สั่งทุกชิ้น"
              : null,
          requested_at: order.changedAt,
        })),
    ) +
    insert(
      "order_return_items",
      orders
        .filter(({ order }) => firstRun && order.status.startsWith("RETURN_"))
        .flatMap(({ order }) =>
          order.items.map(({ variant, quantity }) => ({
            order_id: order.id,
            variant_id: variant.id,
            quantity,
          })),
        ),
    ) +
    insert(
      "checkout_coupons",
      checkouts.flatMap((checkout) =>
        checkout.coupons.map((coupon) => ({
          checkout_id: id(`checkout:${checkout.key}`),
          coupon_id: coupon.id,
          type: coupon.type,
          discount: total(
            checkout,
            coupon.type === "PRODUCT" ? "productDiscount" : "shippingDiscount",
          ),
          quota_period_start: coupon.tier ? terms.get(checkout.customer) : null,
        })),
      ),
    ) +
    insert(
      "member_coupon_quotas",
      [...quotas].map(([customer, used]) => ({
        customer_keycloak_sub: subs.get(customer),
        period_start: terms.get(customer),
        used,
      })),
    ) +
    insert(
      "cart_items",
      (firstRun ? CART.products : []).map((slug, index) => ({
        customer_keycloak_sub: subs.get(CART.customer),
        variant_id: shops
          .flatMap((shop) => shop.products)
          .find((product) => product.slug === slug).variants[0].id,
        quantity: index + 1,
        added_at: ago(0, -30 + index),
      })),
    )
  );
}

function recipient(username) {
  const user = USERS.find((candidate) => candidate.username === username);
  return {
    recipient_name: `${user.firstName} ${user.lastName}`,
    recipient_phone: user.phone,
    shipping_address: `${username.slice(-1)}2/34 ถนนพหลโยธิน แขวงจตุจักร เขตจตุจักร กรุงเทพฯ 10900`,
  };
}

function paymentSql(checkouts, subs) {
  const payments = checkouts
    .filter((checkout) => checkout.failure !== "OUT_OF_STOCK")
    .map((checkout) => {
      const amount = sum(checkout.orders.map((order) => order.total));
      const refunded = sum(
        checkout.orders
          .filter((order) => order.refund === "SUCCEEDED")
          .map((order) => order.total),
      );
      const paid =
        refunded === 0
          ? "SUCCEEDED"
          : refunded === amount
            ? "REFUNDED"
            : "PARTIALLY_REFUNDED";
      return {
        id: id(`payment:${checkout.key}`),
        checkout_id: id(`checkout:${checkout.key}`),
        customer_keycloak_sub: subs.get(checkout.customer),
        amount: baht(amount),
        status:
          { PAYMENT_FAILED: "FAILED", PAYMENT_EXPIRED: "CANCELLED" }[
            checkout.failure
          ] ?? paid,
        refunded_amount: baht(refunded),
        expires_at: new Date(checkout.at.getTime() + 15 * MINUTE),
        created_at: checkout.at,
        updated_at: new Date(checkout.at.getTime() + 3 * MINUTE),
      };
    });
  const memberships = MEMBERS.map((member) => ({
    id: id(`payment:${member.username}`),
    checkout_id: id(`purchase:${member.username}`),
    customer_keycloak_sub: subs.get(member.username),
    amount: baht(member.price),
    status: "SUCCEEDED",
    refunded_amount: "0.00",
    expires_at: ago(member.startedDaysAgo, 13),
    created_at: ago(member.startedDaysAgo, -2),
    updated_at: ago(member.startedDaysAgo),
  }));
  const refunds = checkouts.flatMap((checkout) =>
    checkout.orders
      .filter((order) => order.refund)
      .map((order) => ({
        id: id(`refund:${order.id}`),
        payment_id: id(`payment:${checkout.key}`),
        order_id: order.id,
        amount: baht(order.total),
        status: order.refund,
        created_at: order.changedAt,
        updated_at: order.changedAt,
      })),
  );
  const all = [...payments, ...memberships];
  return (
    insert("payments", all) +
    insert(
      "payment_attempts",
      all
        .filter((payment) => payment.status !== "CANCELLED")
        .map((payment) => ({
          payment_id: payment.id,
          idempotency_key: "demo",
          outcome: payment.status === "FAILED" ? "FAILURE" : "SUCCESS",
          created_at: payment.updated_at,
        })),
    ) +
    insert("refunds", refunds) +
    insert(
      "refund_attempts",
      refunds.map((refund) => ({
        refund_id: refund.id,
        idempotency_key: "demo",
        outcome: refund.status === "FAILED" ? "FAILURE" : "SUCCESS",
        created_at: refund.created_at,
      })),
    )
  );
}

// ------------------------------------------------------------------------------------------------- main

function main() {
  const target = Number(ARGS.products);
  if (!Number.isInteger(target) || target < 0 || target > 20_000) {
    throw new Error("--products must be a whole number up to 20000");
  }
  requireTables();
  const subs = importUsers();
  const shops = buildShops(subs);
  const others = query(
    "catalog_db",
    `SELECT name FROM shops WHERE owner_keycloak_sub IN (${shops.map((shop) => literal(shop.owner)).join(",")})
       AND id NOT IN (${shops.map((shop) => literal(shop.id)).join(",")})`,
  );
  if (others.length) {
    throw new Error(
      `A demo seller already has another shop (${others.map((shop) => shop.name).join(", ")}).`,
    );
  }
  const categories = new Map(
    query("catalog_db", "SELECT id, slug FROM categories").map((row) => [
      row.slug,
      row.id,
    ]),
  );

  const userIds = seedUsers(subs);
  const terms = seedMemberships(userIds, subs);
  const coupons = buildCoupons(shops);
  const checkouts = buildCheckouts(
    shops,
    coupons,
    new Map([...terms].map(([name, start]) => [name, new Date(start)])),
  );
  addModels(shops, target);
  const existing = new Set(
    query("catalog_db", "SELECT id FROM products").map((product) => product.id),
  );
  const firstRun =
    query(
      "order_db",
      `SELECT 1 FROM checkouts WHERE id = ${literal(id("checkout:1"))}`,
    ).length === 0;
  sql("catalog_db", catalogSql(shops, userIds, subs, categories, existing));
  sql("catalog_db", reviewSql(checkouts, subs));
  sql("catalog_db", chatSql(shops, subs));
  sql("inventory_db", inventorySql(shops, checkouts));
  sql("order_db", orderSql(shops, coupons, checkouts, subs, terms, firstRun));
  sql("payment_db", paymentSql(checkouts, subs));
  seedPictures(shops);
  // Without fresh statistics PostgreSQL picks slow plans until autovacuum gets to the new rows
  for (const database of [
    "user_db",
    "catalog_db",
    "inventory_db",
    "order_db",
    "payment_db",
  ])
    sql(database, "ANALYZE;");

  console.log("Rows in the databases now:");
  for (const [database, tables] of [
    ["user_db", ["users", "seller_applications", "subscription_terms"]],
    [
      "catalog_db",
      [
        "shops",
        "mall_applications",
        "products",
        "product_variants",
        "reviews",
        "chat_messages",
        "product_views",
      ],
    ],
    ["inventory_db", ["stock_items"]],
    [
      "order_db",
      [
        "bundles",
        "coupons",
        "checkouts",
        "orders",
        "order_items",
        "cart_items",
      ],
    ],
    ["payment_db", ["payments", "refunds"]],
  ]) {
    for (const table of tables) {
      console.log(
        `  ${table.padEnd(22)}${query(database, `SELECT count(*) AS n FROM ${table}`)[0].n}`,
      );
    }
  }
}

try {
  main();
} catch (error) {
  console.error(error.message);
  process.exitCode = 1;
}
