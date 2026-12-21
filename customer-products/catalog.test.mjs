import test from 'node:test';
import assert from 'node:assert/strict';
import { query } from './catalog.mjs';
import { products, demoViewer } from './fixtures.mjs';
import { interval, summary } from './performance.mjs';

const first = products[0];
const read = (id, search = '', viewer = demoViewer, catalog = products) =>
  query(catalog, viewer, id, new URLSearchParams(search));
const check = (actual, expected) => {
  assert.ok(Number.isFinite(actual) && Math.abs(actual-expected) < 1e-12, actual + ' ≠ ' + expected);
};
const row = (date, nav, benchmark = 1) => ({ date, nav, benchmark, segment: 1 });

test('分页前过滤，按名称、产品代码和风险等级查找', () => {
  assert.equal(read(null).total, 7);
  assert.equal(read(null, 'page=2').items.length, 2);
  assert.equal(read(null, 'q=远山&risk=R2').items[0].code, '100223');
  assert.equal(read(null, 'q=100217').items[0].id, 'p1');
  assert.deepEqual(read(null, 'q=未上架').items, []);
  assert.deepEqual(read(null, 'page=999').items, []);
});
test('拒绝非法的分页、区间和风险参数', () => {
  for (const s of ['page=0','page=1.5','size=51','risk=R6','size=-2']) {
    assert.throws(() => read(null,s), { status: 400 });
  }
  assert.throws(() => read('p1','period=toString'), { status: 400 });
});
test('未登录、非客户与产品范围受限', () => {
  assert.throws(() => read('p1','',null), { status: 401 });
  assert.throws(() => read(null,'',{ ...demoViewer, role:'advisor' }), { status: 403 });
  const viewer = { ...demoViewer, canView: id => id !== first.id };
  assert.throws(() => read('p1','',viewer), { status: 404 });
  assert.equal(read(null,'',viewer).total, 6);
});
test('未上架、版本未同步、停售、缺发布材料时列表与直达详情均不可见', () => {
  for (const state of [{status:'DRAFT'}, {status:'DELISTED'}, {syncedVersion:1},
    {saleOpen:false}, {materialsReady:false}, {syncedVersion:undefined,version:undefined}]) {
    const catalog = [{ ...first,...state }];
    assert.equal(read(null,'',demoViewer,catalog).total, 0);
    assert.throws(() => read('p1','',demoViewer,catalog), { status: 404 });
  }
});
test('客户只能读到本人已签约且获准披露的当期报告，不含内部字段', () => {
  const report = read('p1').report;
  assert.equal(report.funds[0].weight, 26.3);
  assert.equal(read('p1').target.funds[0].weight, 25);
  assert.equal(report.customerId, undefined);
  assert.equal(read('p1','customerId=demo',{...demoViewer,id:'other'}).report, null);
  for (const change of [{signed:false},{released:false},{disclosureAllowed:false},{productId:'p2'}]) {
    const p = { ...first, reports:[{ ...first.reports[0], ...change }] };
    assert.equal(read('p1','',demoViewer,[p]).report, null);
  }
  for (const p of products.filter(p => p.status === 'LISTED')) {
    const {target, version} = read(p.id);
    assert.equal(target.funds.reduce((sum,f) => sum+f.weight,target.cash),100);
    assert.equal(version,p.version);
    assert.ok(!('reports' in read(p.id)));
  }
});
test('1.00 到 1.05 为 5%，曲线从零开始，基准同日归零', () => {
  const value = interval([row('2026-01-02',1,8),row('2026-02-02',1.05,9)],'1m');
  check(value.gain,0.05);
  check(value.points.at(-1).benchmark,0.125);
  assert.deepEqual(value.points[0], { date:'2026-01-02', product:0, benchmark:0 });
});
test('1.00 → 1.10 → 0.99 区间收益 -1%，最大回撤 10%', () => {
  const value = interval([row('2026-01-01',1),row('2026-01-02',1.1),row('2026-01-03',0.99)],'all');
  check(value.gain,-0.01);
  check(value.drawdown,0.10);
});
test('自然月倒推处理闰年、月末与非估值日，切换区间同步换起点', () => {
  const data = [row('2023-12-29',1),row('2024-02-29',1.02),row('2024-03-01',1.04),row('2024-03-31',1.08)];
  assert.equal(interval(data,'1m').points[0].date,'2024-02-29');
  assert.equal(interval(data,'3m').points[0].date,'2023-12-29');
  assert.equal(interval(data,'1y').gain,null);
  assert.notEqual(read('p1','period=1m').gain,read('p1','period=3m').gain);
});
test('空序列、净值缺失和零分母不补零或跨缺口，基准缺数保留组合', () => {
  assert.equal(summary([]).nav,null);
  assert.equal(summary([row('2026-01-01',1)]).daily,null);
  for (const bad of [0,null,NaN]) {
    const rows = [row('2026-01-01',1),row('2026-01-02',bad),row('2026-01-03',1.1)];
    assert.equal(interval(rows,'all').gain,null);
    assert.equal(summary(rows).daily,null);
  }
  const result = interval([row('2026-01-01',1),row('2026-01-02',1.1,null),row('2026-01-03',1.2,1.1)],'all');
  check(result.gain,0.2);
  assert.equal(result.points[1].benchmark,null);
  check(result.points.at(-1).benchmark,0.1);
  assert.deepEqual(read('p7').points,[]);
});
test('排除上架前序列和全部退出前的旧段', () => {
  const series = [row('2024-01-01',2),{...row('2025-02-01',3),segment:0},row('2026-01-02',1),row('2026-02-02',1.05)];
  const result = read('p1','period=all',demoViewer,[{ ...first,series }]);
  assert.equal(result.points.length,2);
  check(result.gain,0.05);
});
