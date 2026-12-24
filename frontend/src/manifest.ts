/** Lets phones and computers install the website like an app. It is the same app in both languages. */
export function webManifest(language: 'th' | 'en'): object {
  return {
    id: '/',
    name: 'Apirat Shop',
    short_name: 'Apirat Shop',
    description:
      language === 'th'
        ? 'ช้อปสินค้าจากร้านค้าที่ผ่านการอนุมัติหลายร้านในที่เดียว'
        : 'Many approved shops in one place',
    lang: language,
    start_url: language === 'th' ? '/' : '/en/',
    scope: '/',
    display: 'standalone',
    theme_color: '#881337',
    background_color: '#fdf8f6',
    icons: [
      { src: '/icons/icon-192.png', sizes: '192x192', type: 'image/png' },
      { src: '/icons/icon-512.png', sizes: '512x512', type: 'image/png' },
      // Android cuts it into the shape of its other icons
      { src: '/icons/maskable-512.png', sizes: '512x512', type: 'image/png', purpose: 'maskable' },
    ],
  };
}
