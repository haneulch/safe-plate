import { EMPTY_PROFILE, type Profile, type Menu } from '../../src/lib/types';
import { ALLERGENS, RELIGIOUS, CONDITIONS } from '../../src/lib/i18n/labels';
import { judgeMenu } from '../../src/lib/verdict/engine';
import { catalog } from './catalog';

const profiles: Profile[] = [EMPTY_PROFILE];
for (const [field, options] of Object.entries({ alg: ALLERGENS, rel: RELIGIOUS, cond: CONDITIONS })) {
  for (const item of options) profiles.push({ ...EMPTY_PROFILE, [field]: [item.id] });
}
profiles.push({ ...EMPTY_PROFILE, alg: ALLERGENS.map(x => x.id), cond: CONDITIONS.map(x => x.id), rel: RELIGIOUS.map(x => x.id) });
const menus: Menu[] = [...catalog.dishes, ...catalog.restaurants.flatMap(r => r.menus),
  ...catalog.products.map(p => p.menu), { name: { ko: '?' }, tags: [], inference: { source: 'keyword', confidence: 'low' } }];
export const fixtures = { profiles, menus, expected: profiles.map(p => menus.map(m => judgeMenu(p, m))) };
