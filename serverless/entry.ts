import { seasonalIngredients } from './seasonal';
import { GET as list } from '../src/app/api/restaurants/route';
import { GET as detail } from '../src/app/api/restaurants/[id]/route';
import { GET as product } from '../src/app/api/products/[barcode]/route';
import { sanitizeProfile } from '../src/lib/stats/profile-validate';
import { sanitizeSnapshot } from '../src/lib/stats/snapshot';

const json = (value: unknown, status = 200) => Response.json(value, { status, headers: { 'Cache-Control': 'no-store' } });
const base = Deno.env.get('SUPABASE_URL')!;
const projectKeys = (name: string): Record<string, string> => JSON.parse(Deno.env.get(name) || '{}');
const publicKeys = [...Object.values(projectKeys('SUPABASE_PUBLISHABLE_KEYS')), Deno.env.get('SUPABASE_ANON_KEY')].filter(Boolean);
const serviceKey = projectKeys('SUPABASE_SECRET_KEYS').default || Deno.env.get('SUPABASE_SERVICE_ROLE_KEY');

async function payload(req: Request) {
  const reader = req.body?.getReader();
  if (!reader) return null;
  const chunks = [];
  let size = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    size += value.length;
    if (size > 8192) { await reader.cancel(); return null; }
    chunks.push(value);
  }
  return JSON.parse(await new Blob(chunks).text());
}

async function storage(path: string, method = 'GET', body?: unknown) {
  if (!serviceKey) throw new Error('storage unavailable');
  const res = await fetch(base + '/rest/v1/' + path, {
    method, headers: {
      apikey: serviceKey, ...(serviceKey.startsWith('sb_secret_') ? {} : { Authorization: 'Bearer ' + serviceKey }),
      'Content-Type': 'application/json', Prefer: 'resolution=merge-duplicates,return=minimal',
    }, body: body === undefined ? undefined : JSON.stringify(body),
  });
  if (!res.ok) throw new Error('storage unavailable');
  return res;
}

async function profile(req: Request) {
  const token = req.headers.get('Authorization');
  if (!token?.startsWith('Bearer ')) return json({ error: 'unauthorized' }, 401);
  const auth = await fetch(base + '/auth/v1/user', { headers: { apikey: req.headers.get('apikey')!, Authorization: token } });
  if (!auth.ok) return json({ error: 'unauthorized' }, auth.status === 401 || auth.status === 403 ? 401 : 503);
  const user = await auth.json();
  if (!user.id) return json({ error: 'unauthorized' }, 401);
  if (req.method === 'GET') {
    const res = await storage('safeplate_profiles?select=profile,updated_at&user_id=eq.' + encodeURIComponent(user.id));
    const [row] = await res.json();
    return json({ profile: row?.profile ?? null, updatedAt: row?.updated_at ?? null });
  }
  const value = sanitizeProfile((await payload(req))?.profile);
  if (!value) return json({ error: 'invalid profile' }, 400);
  await storage('safeplate_profiles?on_conflict=user_id', 'POST', {
    user_id: user.id, profile: value, updated_at: new Date().toISOString(),
  });
  return json({ ok: true });
}

Deno.serve(async req => {
  if (!publicKeys.includes(req.headers.get('apikey') || '')) return json({ error: 'invalid application key' }, 401);
  const url = new URL(req.url);
  const parts = url.pathname.replace(/^\/(?:functions\/v1\/)?safeplate\/?/, '').split('/');
  const [route, id] = parts;
  try {
    if (parts.length > 2) return json({ error: 'not found' }, 404);
    if (route === 'profile' && !id && ['GET', 'PUT'].includes(req.method)) return await profile(req);
    if (route === 'stats' && !id && req.method === 'POST') {
      const stats = sanitizeSnapshot(await payload(req));
      if (!stats) return json({ error: 'invalid snapshot' }, 400);
      const { hasEtc, ...rest } = stats;
      await storage('safeplate_stats', 'POST', { ...rest, has_etc: hasEtc, ts: new Date().toISOString().slice(0, 13) + ':00:00Z' });
      return json({ ok: true });
    }
    if (req.method !== 'GET') return json({ error: 'method not allowed' }, 405);
    if (route === 'seasonal' && !id) {
      const month = Number(url.searchParams.get('month'));
      if (!Number.isInteger(month) || month < 1 || month > 12) return json({ error: 'invalid month' }, 400);
      const ingredients = await seasonalIngredients(month, Deno.env.get('RDA_FOOD_MONTH_KEY') || Deno.env.get('TOUR_API_KEY') || '');
      return json({ month, ingredients });
    }
    const request = Object.assign(req, { nextUrl: url }) as Parameters<typeof list>[0];
    if (route === 'restaurants') {
      return id ? await detail(request, { params: Promise.resolve({ id }) }) : await list(request);
    }
    if (route === 'products' && id) return await product(request, { params: Promise.resolve({ barcode: id }) });
    return json({ error: 'not found' }, 404);
  } catch (e) {
    return e instanceof SyntaxError ? json({ error: 'invalid JSON' }, 400) : json({ error: 'service unavailable' }, 503);
  }
});
