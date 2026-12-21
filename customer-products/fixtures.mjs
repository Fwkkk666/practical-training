// 固定种子与截止日使验收结果可复现。工作日序列不代表真实交易日历。
function history(seed, start, drift, volatility) {
  let state = seed;
  const random = () => (state = state * 16807 % 2147483647) / 2147483647 - 0.5;
  const rows = [];
  let nav = 1, benchmark = 1;
  for (let t = Date.parse(start); t <= Date.parse('2026-12-18'); t += 86400000) {
    const d = new Date(t);
    if ([0, 6].includes(d.getUTCDay())) continue;
    if (rows.length) {
      const market = random();
      benchmark *= 1 + 0.0001 + market * 0.014;
      nav *= 1 + drift + (market * 0.55 + random()) * volatility;
    }
    rows.push({ date: d.toISOString().slice(0, 10), nav, benchmark, segment: 1 });
  }
  return rows;
}

const funds = [
  ['010201', '远山宽基指数', '权益类'], ['010202', '星河红利指数', '权益类'],
  ['010203', '澄海利率债指数', '债券类'], ['010204', '云帆短债', '债券类'],
  ['010205', '朝露货币', '货币类']
];
const constituents = weights => weights.flatMap((weight, i) => {
  const [code, name, category] = funds[i];
  return weight ? [{ code, name, category, weight }] : [];
});
const specs = [
  ['远山均衡优选', 'R3', '股债均衡', [25, 15, 30, 15, 10], '以宽基指数和利率债为核心，每季度按目标比例再平衡。'],
  ['清泉短债组合', 'R2', '稳健固收', [0, 0, 50, 20, 25], '配置利率债与短债基金，保留部分货币类资产应对流动性需求。'],
  ['星河成长精选', 'R4', '权益增强', [45, 25, 15, 5, 5], '以权益指数为主，搭配少量债券基金，组合波动较大。'],
  ['朝露现金管理', 'R1', '现金管理', [0, 0, 0, 0, 90], '以货币基金为主，保留现金用于日常流动性管理。'],
  ['长风红利配置', 'R3', '红利策略', [10, 35, 25, 15, 10], '侧重红利指数，结合债券与现金分散单一风格风险。'],
  ['云帆权益进取', 'R5', '权益成长', [60, 30, 0, 0, 5], '集中配置权益指数，适合能承担较大净值波动的长期投资者。'],
  ['远山稳健新选', 'R2', '稳健固收', [5, 5, 45, 15, 20], '以债券基金为主，通过少量指数基金参与权益市场。']
];

function product([name, risk, type, weights, strategy], i) {
  const level = Number(risk[1]);
  const listedAt = i === 6 ? '2026-12-18' : '2025-01-02';
  const code = String(100217 + i);
  return {
    id: 'p' + (i + 1), code, name, risk, type, listedAt, version: 2, syncedVersion: 2,
    status: 'LISTED', materialsReady: true, saleOpen: true,
    minimum: i === 0 ? 10000 : 1000, dailyLimit: 100000, strategy,
    feature: type + '型组合，按季度检视配置偏离程度。',
    manager: '林澈 · 多资产配置研究员，负责基金筛选与组合再平衡。',
    hours: '交易日 15:00 前受理，当日截止后顺延至下一交易日。',
    fee: '按资产净值收取投顾服务费，年费率 0.30%。',
    warning: '净值会随市场波动，可能发生本金损失。历史表现不代表未来收益。',
    source: '实训本地模拟净值与基准，非实盘数据', benchmark: '沪深 300',
    segment: 1, series: i === 6 ? [] : history(72 + i, listedAt, 0.00012 * level, 0.0035 * level),
    target: { effectiveAt: listedAt, funds: constituents(weights), cash: 100 - weights.reduce((a,b) => a+b) },
    reports: []
  };
}

export const products = specs.map(product);
products[0].reports.push({
  productId: 'p1', customerId: 'demo', signed: true, disclosureAllowed: true, released: true,
  date: '2026-09-30', funds: constituents([26.3, 14.2, 29, 15.5, 9]), cash: 6
});
products.push({ ...products[0], id: 'draft', code: '100299', name: '未上架样例', status: 'DRAFT' });
export const demoViewer = { id: 'demo', role: 'customer', canView: () => true };
