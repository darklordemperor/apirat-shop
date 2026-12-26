import { RenderMode, ServerRoute } from '@angular/ssr';

const onServer = (path: string): ServerRoute => ({ path, renderMode: RenderMode.Server });
const onClient = (path: string): ServerRoute => ({ path, renderMode: RenderMode.Client });

/** Only public pages are rendered on the server. Every other known page needs a login, or what the browser remembers. */
export const serverRoutes: ServerRoute[] = [
  ...['', 'products/:slug', 'shops/:id'].map(onServer),
  ...[
    'compare',
    'cart',
    'checkout',
    'checkout/**',
    'orders/**',
    'membership',
    'addresses',
    'points',
    'coupons',
    'security',
    'wishlist',
    'following',
    'notifications',
    'messages/**',
    'wallet',
    'sell',
    'staff-invitations',
    'seller/**',
    'admin/**',
    'unauthorized',
  ].map(onClient),
  { path: '**', renderMode: RenderMode.Server, status: 404 },
];
