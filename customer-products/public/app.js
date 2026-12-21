import { pct, plot } from './chart.js';

const $ = selector => document.querySelector(selector);
const risk = ['低风险','中低风险','中风险','中高风险','高风险'];
const periods = { '1m': '近1月', '3m': '近3月', '6m': '近6月', '1y': '近1年', '3y': '近3年', all: '本段累计' };
const tabs = ['目标配置', '我的持仓报告', '策略介绍', '交易规则'];
const escape = s => String(s).replaceAll('&','&amp;').replaceAll('<','&lt;').replaceAll('>','&gt;').replaceAll('"','&quot;');
const money = n => n.toLocaleString('zh-CN') + ' 元';
const color = n => n > 0 ? 'up' : n < 0 ? 'down' : '';
const percent = n => `<span class="${color(n)}">${pct(n)}</span>`;
const badge = r => `<span class="badge ${escape(r)}">${escape(r)} ${risk[Number(r[1])-1]}</span>`;
const narrow = matchMedia('(max-width: 800px)');
let page = 1, period = '3m', tab = 0, items = [], listRequest = 0, detailRequest = 0;
let active = null, observer;
async function get(url) {
  const res = await fetch(url);
  const data = await res.json();
  if (!res.ok) throw new Error(data.message);
  return data;
}

function showList() {
  $('#list').innerHTML = items.map(p => `
    <a class="item" aria-current="${p.id === active}" href="?id=${encodeURIComponent(p.id)}">
      <div><strong>${escape(p.name)}</strong><small>${escape(p.code)} · ${escape(p.type)}</small></div>
      <div class="returns">${percent(p.year)}<small>近一年收益</small></div>
      <div class="meta">${badge(p.risk)} <span>${money(p.minimum)}起</span></div>
    </a>`).join('') || '<div class="empty">没有符合条件的产品</div>';
  document.querySelectorAll('.item').forEach((link, i) => link.onclick = e => {
    if (e.ctrlKey || e.metaKey || e.shiftKey || e.altKey) return;
    e.preventDefault();
    open(items[i].id, true);
    if (narrow.matches) window.scrollTo(0,0);
  });
}

async function loadList(initial = false) {
  const request = ++listRequest;
  $('#next').disabled = $('#prev').disabled = true;
  const params = new URLSearchParams({ page, risk: $('#risk').value, q: $('#search').value });
  try {
    const data = await get('/api/products?' + params);
    if (request !== listRequest) return;
    items = data.items;
    $('#count').textContent = data.total + ' 只';
    $('#page').textContent = page + ' / ' + Math.max(1, Math.ceil(data.total / data.size));
    $('#prev').disabled = page <= 1;
    $('#next').disabled = page * data.size >= data.total;
    const id = initial && new URLSearchParams(location.search).get('id');
    if (!id) history.replaceState(null,'','/');
    open(id || items[0]?.id, Boolean(id), false);
  } catch (e) {
    if (request !== listRequest) return;
    items = [];
    $('#count').textContent = $('#page').textContent = '';
    open(null, false, false);
    $('#list').textContent = '产品读取失败，请刷新重试';
  }
}

function open(id, explicit, push = true) {
  if (push) history.pushState(null, '', id ? '?id=' + encodeURIComponent(id) : '/');
  document.body.classList.toggle('expanded', explicit);
  active = id;
  tab = 0;
  period = '3m';
  showList();
  if (active && narrow.matches && !explicit) {
    detailRequest++;
    observer?.disconnect();
    $('#detail').replaceChildren();
    return;
  }
  loadDetail();
}

async function loadDetail() {
  const request = ++detailRequest;
  observer?.disconnect();
  const area = $('#detail');
  area.innerHTML = '<div class="panel empty">' + (active ? '正在读取产品…' : '请调整搜索或筛选条件') + '</div>';
  if (!active) return;
  try {
    if (!/^[\w-]+$/.test(active)) throw new Error('产品不存在或暂未开放');
    const p = await get('/api/products/' + encodeURIComponent(active) + '?period=' + period);
    if (request !== detailRequest) return;
    render(p);
  } catch (e) {
    if (request !== detailRequest) return;
    area.innerHTML = '<div class="panel empty"><p>' + escape(e.message) + '</p><button id="back">返回列表</button></div>';
    $('#back').onclick = () => loadList();
  }
}

function render(p) {
  const last = p.points.at(-1);
  $('#detail').innerHTML = `
    <button id="back">‹　返回产品列表</button>
    <article class="panel">
      <div class="headline">
        <div><h1>${escape(p.name)} ${badge(p.risk)}</h1>
        <small>${escape(p.code)} · ${escape(p.type)} · ${escape(p.listedAt)} 上架</small></div>
        <button class="primary" id="sign">模拟签约　→</button>
      </div>
      <div class="metrics">
        <div><small>近一年收益率</small><b>${percent(p.year)}</b></div>
        <div><small>最新净值</small><b>${p.nav?.toFixed(4) ?? '—'}</b></div>
        <div><small>日涨跌幅</small><b>${percent(p.daily)}</b></div>
        <div><small>首次起购（元）</small><b>${p.minimum.toLocaleString('zh-CN')}</b></div>
      </div>
      <div class="charthead">
        <h2>收益走势</h2>
        <div class="ranges">${Object.entries(periods).map(([value,label]) =>
          `<button data-period="${value}" aria-pressed="${period === value}">${label}</button>`).join('')}</div>
      </div>
      <div class="legend">
        <span><i></i>本组合 <b>${pct(p.gain)}</b></span>
        <span><i class="gold"></i>${escape(p.benchmark)} <b>${pct(last?.benchmark)}</b></span>
        <span>最大回撤 <b>${pct(p.drawdown, false)}</b></span>
      </div>
      <div id="plot"></div>
      <div class="source"><span>${escape(p.source)}</span><span>${p.asOf ? '估值日 ' + escape(p.asOf) : '暂无估值'}</span></div>
    </article>
    <article class="panel lower">
      <div class="tabs">${tabs.map((name,i) => `<button data-tab="${i}">${name}</button>`).join('')}</div>
      <div id="content"></div>
    </article>
    <p class="notice">${escape(p.warning)}</p>`;
  $('#back').onclick = () => open(items[0]?.id, false);
  $('#sign').onclick = () => {
    const detail = { productId: p.id, version: p.version };
    if (window.dispatchEvent(new CustomEvent('subscription:start', { detail, cancelable: true }))) {
      $('#payload').textContent = p.name + ' · 产品 ID ' + p.id + ' · 版本 ' + p.version;
      $('#handoff').showModal();
    }
  };
  document.querySelectorAll('[data-period]').forEach(button => button.onclick = () => {
    period = button.dataset.period;
    loadDetail();
  });
  document.querySelectorAll('[data-tab]').forEach((button,i) => button.onclick = () => {
    tab = i;
    content(p);
  });
  content(p);
  const chart = $('#plot');
  observer = new ResizeObserver(() => {
    if (chart.clientWidth) plot(chart, p.points, p.benchmark);
  });
  observer.observe(chart);
}

function content(p) {
  document.querySelectorAll('[data-tab]').forEach((button,i) => button.setAttribute('aria-pressed', tab === i));
  const box = $('#content');
  if (tab >= 2) {
    const lines = tab === 2 ? [['投资策略', p.strategy], ['产品特征', p.feature], ['负责人', p.manager]]
      : [['首次起购', money(p.minimum)], ['每日转入上限', money(p.dailyLimit)], ['交易时间', p.hours], ['服务费', p.fee]];
    box.innerHTML = '<dl>' + lines.map(([k,v]) => `<dt>${k}</dt><dd>${escape(v)}</dd>`).join('') + '</dl>';
    return;
  }
  const data = tab ? p.report : p.target;
  if (!data || !data.funds.length && data.cash == null) {
    box.innerHTML = '<div class="empty">' + (tab ? '暂无可披露的本人持仓报告' : '暂无目标配置') + '</div>';
    return;
  }
  const rows = [...data.funds, { name: '现金', code: '—', category: '现金', weight: data.cash }];
  const groups = new Map();
  for (const row of rows) {
    const category = tab ? row.name : row.category;
    groups.set(category, (groups.get(category) || 0) + row.weight);
  }
  const colors = ['#2b60ef','#22ac9d','#efa741','#99afdc','#9875d3','#8692a9'];
  let start = 0;
  const arcs = [], labels = [];
  for (const [key, value] of groups) {
    const paint = colors[arcs.length % colors.length];
    arcs.push(paint + ' ' + start + '% ' + (start + value) + '%');
    labels.push(`<span><i style="background:${paint}"></i>${escape(key)}　${value.toFixed(2)}%</span>`);
    start += value;
  }
  box.innerHTML = `
    <div class="caption">${tab ? '本人持仓快照 · 报告估值日 ' + escape(data.date) : '目标配置 · 生效日 ' + escape(data.effectiveAt) + ' · 非实际持仓'}</div>
    <div class="allocation">
      <div class="distribution"><div class="ring" style="background:conic-gradient(${arcs.join(',')})"><span>${data.funds.length} 只<br><small>基金</small></span></div>
        <div class="keys">${labels.join('')}</div></div>
      <table><thead><tr><th>基金名称</th><th>代码</th><th>${tab ? '持仓占比' : '目标比例'}</th></tr></thead>
        <tbody>${rows.map(r => `<tr><td>${escape(r.name)}</td><td>${escape(r.code)}</td><td>${r.weight?.toFixed(2) ?? '—'}${r.weight == null ? '' : '%'}</td></tr>`).join('')}</tbody>
      </table>
    </div>`;
}

let timer;
$('#search').oninput = () => {
  clearTimeout(timer);
  timer = setTimeout(() => { page = 1; loadList(); }, 200);
};
$('#risk').onchange = () => { page = 1; loadList(); };
$('#prev').onclick = () => { page--; loadList(); };
$('#next').onclick = () => { page++; loadList(); };
narrow.onchange = () => {
  if (!narrow.matches && !$('#detail').childElementCount) loadDetail();
};
window.onpopstate = () => loadList(true);
loadList(true);
