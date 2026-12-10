import month01 from './01.json';
import month02 from './02.json';
import month03 from './03.json';
import month04 from './04.json';
import month05 from './05.json';
import month06 from './06.json';
import month07 from './07.json';
import month08 from './08.json';
import month09 from './09.json';
import month10 from './10.json';
import month11 from './11.json';
import month12 from './12.json';
import ingredientNames from './ingredients.json';

export { ingredientNames };
export const recipes = [
  ...month01, ...month02, ...month03, ...month04, ...month05, ...month06,
  ...month07, ...month08, ...month09, ...month10, ...month11, ...month12,
];

const unitLabels = {
  tbsp: ['큰술', 'tbsp', '大さじ', '汤匙', 'ملعقة كبيرة'],
  tsp: ['작은술', 'tsp', '小さじ', '茶匙', 'ملعقة صغيرة'],
  cup: ['컵', 'cup', 'カップ', '杯', 'كوب'],
  sheet: ['장', 'sheet', '枚', '片', 'شريحة'],
  root: ['뿌리', 'root', '本', '根', 'جذر'],
  stalk: ['대', 'stalk', '本', '根', 'عود'],
  bowl: ['공기', 'bowl', '膳', '碗', 'وعاء'],
  head: ['통', 'head', '玉', '颗', 'رأس'],
  clove: ['쪽', 'clove', '片', '瓣', 'فص'],
  handful: ['줌', 'handful', 'つかみ', '把', 'حفنة'],
  block: ['모', 'block', '丁', '块', 'قالب'],
  little: ['약간', 'to taste', '少々', '少许', 'قليل'],
  asNeeded: ['적당량', 'as needed', '適量', '适量', 'حسب الحاجة'],
  count: ['개', '', '個', '个', ''],
  g: ['g', 'g', 'g', '克', 'غ'],
  ml: ['ml', 'ml', 'ml', '毫升', 'مل'],
  cm: ['cm', 'cm', 'cm', '厘米', 'سم'],
};

export const units = Object.fromEntries(Object.entries(unitLabels).map(([unit, [ko, en, ja, zh, ar]]) =>
  [unit, { ko, en, ja, zh, ar }]));
