import test from 'node:test';
import assert from 'node:assert/strict';
import vm from 'node:vm';
import { readFile } from 'node:fs/promises';

const bundle = await readFile(new URL('../supabase/functions/safeplate/index.js',import.meta.url),'utf8');
function service(fetch = () => { throw Error('unexpected outbound request'); }, extra = {}) {
  let handler;
  const env = { SUPABASE_URL: 'https://example.test', SUPABASE_SECRET_KEYS: '{"default":"sb_secret_fixture"}', SUPABASE_ANON_KEY: 'public-test', ...extra };
  vm.runInNewContext(bundle, { Request, Response, URL, URLSearchParams, AbortSignal, Blob, fetch, console, Deno: { env: { get: k => env[k] }, serve: h => { handler=h; } } });
  return (path, init = {}) => handler(new Request('https://example.test/functions/v1/safeplate/'+path,
    { ...init, headers: { apikey:'public-test', ...init.headers } }));
}
test('guest coordinates, restaurants, detail and labeled ingredients',async () => {
  const call=service();
  assert.equal((await call('restaurants?lat=wrong')).status,400);
  const result=await (await call('restaurants?lat=37.56&lng=126.98&lang=ko')).json();
  assert.equal(result.source,'mock');
  assert.ok(result.restaurants.length);
  const detail=await (await call('restaurants/'+result.restaurants[0].id)).json();
  assert.ok(detail.restaurant.menus.length);
  const barcode=await (await call('products/8801234500028')).json();
  assert.ok(barcode.menu.cross.includes('peanut'));
  assert.equal((await call('profile')).status,401);
  assert.equal((await call('stats',{method:'POST',body:'{}'})).status,400);
});
test('profile reads and writes use the verified account',async () => {
  const calls=[];
  const call=service(async (url,init) => {
    if (url.endsWith('/auth/v1/user')) {
      assert.equal(init.headers.Authorization,'Bearer test-user');
      return Response.json({id:'verified-user'});
    }
    calls.push([url,init]);
    return init.method==='GET' ? Response.json([]) : new Response(null,{status:201});
  });
  const headers={Authorization:'Bearer test-user'};
  assert.equal((await call('profile',{headers})).status,200);
  assert.ok(calls[0][0].endsWith('user_id=eq.verified-user'));
  const profile={nation:null,langs:[],alg:['milk'],rel:[],cond:[],etc:'',onboarded:true};
  assert.equal((await call('profile',{method:'PUT',headers,body:JSON.stringify({user_id:'other',profile})})).status,200);
  assert.equal(JSON.parse(calls[1][1].body).user_id,'verified-user');
  assert.equal((await call('profile',{method:'PUT',headers,body:'{'})).status,400);
});
test('live adapters use the selected TourAPI service and both food-safety lookups',async () => {
  const calls=[];
  const call=service(async input => {
    const url=new URL(input); calls.push(url.pathname);
    if(url.host==='apis.data.go.kr') {
      const item = url.pathname.includes('EngService2') ? [] :
        [{contentid:'123',title:'식당',cat3:'A05020100',mapx:'126.98',mapy:'37.56',firstmenu:'비빔밥'}];
      return Response.json({response:{header:{resultCode:'0000'},body:{items:{item}}}});
    }
    const key=url.pathname.includes('C005') ? 'C005' : 'C002';
    return Response.json({[key]:{RESULT:{CODE:'INFO-000'},row:[{PRDLST_REPORT_NO:'55',PRDLST_NM:'쿠키',RAWMTRL_NM:'밀가루, 우유'}]}});
  },{TOUR_API_KEY:'test',MFDS_API_KEY:'test'});
  const {restaurants,source}=await (await call('restaurants?lat=37.56&lng=126.98&lang=en')).json();
  assert.equal(source,'tourapi');
  assert.equal(restaurants[0].svcLang,'ko');
  const {restaurant}=await (await call('restaurants/123?lang=en&svc=ko')).json();
  assert.equal(restaurant.menus[0].name.ko,'비빔밥');
  const item=await (await call('products/1234567890123')).json();
  assert.equal(item.source,'mfds');
  assert.ok(item.menu.tags.includes('milk'));
  assert.equal(calls.length,6);
});
test('anonymous statistics exclude identifiers and free text',async () => {
  let saved;
  const call=service(async (_url,init) => { saved=JSON.parse(init.body); return new Response(null,{status:201}); });
  const payload={v:1,nation:null,langs:[],cond:[],alg:['egg'],rel:[],hasEtc:true,etc:'private',user_id:'private',lat:37};
  const res=await call('stats',{method:'POST',body:JSON.stringify(payload)});
  assert.equal(res.status,200);
  assert.deepEqual(Object.keys(saved).sort(),['v','nation','langs','cond','alg','rel','has_etc','ts'].sort());
});

test('seasonal lookup validates the month and caches only successful ingredient lists', async () => {
  let calls = 0;
  const call = service(async input => {
    const url = new URL(input);
    assert.equal(url.pathname, '/1390803/allbaroFoodMonth/foodList');
    assert.equal(url.searchParams.get('srchMonth'), '12');
    assert.equal(url.searchParams.get('serviceKey'), 'fixture');
    calls++;
    if (calls === 1) return Response.json({ header: { resultCode: '999' } });
    return Response.json({ response: { header: { resultCode: '200' },
      body: { items: { item: [{ fdmtNm: '팥' }, { fdmtNm: '밤' }, { fdmtNm: '팥' }] } } } });
  }, { RDA_FOOD_MONTH_KEY: 'fixture' });
  assert.equal((await call('seasonal?month=0')).status, 400);
  assert.equal((await call('seasonal?month=12')).status, 503);
  for (let i = 0; i < 2; i++)
    assert.deepEqual(await (await call('seasonal?month=12')).json(), { month: 12, ingredients: ['팥', '밤'] });
  assert.equal(calls, 2);
});

test('seasonal lookup accepts an explicitly empty month with the shared public data key', async () => {
  let calls = 0;
  const call = service(async input => {
    assert.equal(new URL(input).searchParams.get('serviceKey'), 'shared+/=');
    calls++;
    return Response.json({ header: { resultCode: '00' }, body: { totalCount: 0, items: '' } });
  }, { TOUR_API_KEY: 'shared%2B%2F%3D' });
  for (let i = 0; i < 2; i++)
    assert.deepEqual(await (await call('seasonal?month=1')).json(), { month: 1, ingredients: [] });
  assert.equal(calls, 1);
});
