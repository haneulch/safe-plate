const cache = new Map<number, { expires: number; ingredients: string[] }>();
const pending = new Map<number, Promise<string[]>>();

async function load(month: number, key: string): Promise<string[]> {
  const url = new URL('https://apis.data.go.kr/1390803/allbaroFoodMonth/foodList');
  url.search = new URLSearchParams({
    serviceKey: decodeURIComponent(key), format: 'json', srchMonth: String(month), srchFdmtNm: '',
  }).toString();
  const res = await fetch(url, { signal: AbortSignal.timeout(7000), redirect: 'error' });
  if (!res.ok) throw new Error('ingredient service unavailable');
  const payload = await res.json();
  const { header, body } = payload.response ?? payload;
  if (!['0', '00', '000', '0000', '200'].includes(String(header?.resultCode))) {
    throw new Error('ingredient lookup failed');
  }
  const rows = body?.items?.item;
  const explicitlyEmpty = Array.isArray(rows) && rows.length === 0 ||
    (rows == null && (body?.totalCount === 0 || body?.totalCount === '0'));
  const ingredients = new Set<string>();
  for (const row of Array.isArray(rows) ? rows : [rows]) {
    if (typeof row?.fdmtNm === 'string' && row.fdmtNm.trim()) ingredients.add(row.fdmtNm.trim());
  }
  if (!ingredients.size && !explicitlyEmpty) throw new Error('no ingredients');
  const values = [...ingredients];
  cache.set(month, { expires: Date.now() + 86400000, ingredients: values });
  return values;
}

export async function seasonalIngredients(month: number, key: string): Promise<string[]> {
  const cached = cache.get(month);
  if (cached && Date.now() < cached.expires) return cached.ingredients;
  const active = pending.get(month);
  if (active) return active;
  if (!key) throw new Error('ingredient service unavailable');
  const request = load(month, key).finally(() => pending.delete(month));
  pending.set(month, request);
  return request;
}
