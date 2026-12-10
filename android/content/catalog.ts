import { journal } from './journal';
import { STRINGS } from '../../src/lib/i18n';
import { ALLERGENS, CONDITIONS, RELIGIOUS, NATIONS, SPOKEN_LANGS, CARE_LANGS, PROF_HINT, DISHES_GLOBAL, TAG_LABEL } from '../../src/lib/i18n/labels';
import { DISH_CATALOG, CATEGORY_LABEL, DISH_CATEGORIES } from '../../src/lib/dishes/catalog';
import { MOCK_RESTAURANTS } from '../../src/lib/tourapi/mock';
import { FOOD_CAT_FILTERS, FOOD_CAT_LABEL } from '../../src/lib/tourapi/foodCat';
import { MOCK_PRODUCTS } from '../../src/lib/mfds/mock';
import { productToMenu } from '../../src/lib/inference/ingredients';
import { koRestrictions } from '../../src/lib/careCard';
import { EMPTY_PROFILE } from '../../src/lib/types';

const care = Object.fromEntries(Object.entries({ alg: ALLERGENS, rel: RELIGIOUS, cond: CONDITIONS })
  .flatMap(([group, items]) => items.map(({ id }) => [id, koRestrictions({ ...EMPTY_PROFILE, [group]: [id] })])));

const strings = Object.fromEntries(Object.entries(STRINGS).map(([lang, s]) => [lang, {
  ...s, restCount: s.restCount('{0}', 8765).replace('8765', '{1}'),
  vSafe: [1, 2].flatMap(n => [0, 1].map(c => s.vSafe(n === 1 ? 1 : 8765, c ? 8766 : 0)
    .replace(n === 1 ? '1' : '8765', '{0}').replace('8766', '{1}'))),
  vCond: [s.vCond(1), s.vCond(8765).replace('8765', '{0}')],
  detailSub: s.detailSub('{0}'), r_contain: s.r_contain('{0}'), r_adjust: s.r_adjust('{0}'),
  r_cross: s.r_cross('{0}'), recoTitle: s.recoTitle('{0}', '{1}'), recoRank: s.recoRank(8765).replace('8765', '{0}'),
}]));

export const catalog = {
  journal, strings, care, careLangs: CARE_LANGS, hint: PROF_HINT, tags: TAG_LABEL,
  nation: NATIONS, langs: SPOKEN_LANGS, cond: CONDITIONS, alg: ALLERGENS, rel: RELIGIOUS,
  globalPicks: DISHES_GLOBAL, dishes: DISH_CATALOG, categories: DISH_CATEGORIES, categoryNames: CATEGORY_LABEL,
  foodFilters: FOOD_CAT_FILTERS, foodNames: FOOD_CAT_LABEL, restaurants: MOCK_RESTAURANTS,
  products: MOCK_PRODUCTS.map(product => ({ product, menu: productToMenu(product.name, product.ingredients), source: 'mock' })),
};
