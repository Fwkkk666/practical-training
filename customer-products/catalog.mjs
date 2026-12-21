import { interval, periods, summary } from './performance.mjs';

function fail(status, message) {
  throw Object.assign(new Error(message), { status });
}

// 所有入口复用发布条件。缺少状态、同步回执或授权时默认拒绝。
function accessible(product, viewer) {
  return product.status === 'LISTED' && Number.isInteger(product.version) && product.version > 0
    && product.syncedVersion === product.version && product.materialsReady === true
    && product.saleOpen === true && viewer.canView(product.id);
}

function segment(product) {
  return product.series.filter(row => row.date >= product.listedAt && row.segment === product.segment);
}

function card(p) {
  return {
    id: p.id, code: p.code, name: p.name, type: p.type, risk: p.risk, minimum: p.minimum,
    ...summary(segment(p))
  };
}

function numberParam(raw, defaultValue, max) {
  if (raw === null) return defaultValue;
  if (!/^[1-9]\d*$/.test(raw) || Number(raw) > max) fail(400, '分页参数无效');
  return Number(raw);
}

// 仅接收由后端会话确定的身份和可见范围，不信任 URL 中的用户或权限。
export function query(products, viewer, id, params) {
  if (!viewer?.id) fail(401, '请先登录');
  if (viewer.role !== 'customer' || !viewer.canView) fail(403, '无权访问客户专区');
  const available = products.filter(p => accessible(p, viewer));
  if (id === null) {
    const page = numberParam(params.get('page'), 1, 100000);
    const size = numberParam(params.get('size'), 5, 50);
    const risk = params.get('risk') || '';
    if (risk && !/^R[1-5]$/.test(risk)) fail(400, '风险等级无效');
    const term = (params.get('q') || '').trim().toLowerCase();
    const filtered = available.filter(p => (!risk || p.risk === risk)
      && (p.name.toLowerCase().includes(term) || p.code.includes(term)));
    return { page, size, total: filtered.length, items: filtered.slice((page-1)*size, page*size).map(card) };
  }

  const p = available.find(item => item.id === id);
  if (!p) fail(404, '产品不存在或暂未开放');
  const period = params.get('period') ?? '3m';
  if (!Object.hasOwn(periods, period)) fail(400, '收益区间无效');

  const report = p.reports.find(r => r.customerId === viewer.id && r.productId === id
    && r.signed === true && r.disclosureAllowed === true && r.released === true);
  return {
    ...card(p), version: p.version, listedAt: p.listedAt, strategy: p.strategy,
    feature: p.feature, manager: p.manager, fee: p.fee, hours: p.hours, dailyLimit: p.dailyLimit,
    warning: p.warning, source: p.source, benchmark: p.benchmark,
    period, ...interval(segment(p), period),
    target: {
      effectiveAt: p.target.effectiveAt, cash: p.target.cash,
      funds: p.target.funds.map(({ code, name, category, weight }) => ({ code, name, category, weight }))
    },
    report: report ? {
      date: report.date, cash: report.cash,
      funds: report.funds.map(({ code, name, weight }) => ({ code, name, weight }))
    } : null
  };
}
