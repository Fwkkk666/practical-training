export function pct(n, signed = true) {
  if (!Number.isFinite(n)) return '—';
  const rounded = Number((n * 100).toFixed(2));
  return (signed && rounded > 0 ? '+' : '') + rounded.toFixed(2) + '%';
}

export function plot(element, points, benchmarkName) {
  if (!points.length) {
    element.innerHTML = '<div class="empty">区间历史不足或估值缺失，暂无可比走势</div>';
    return;
  }
  const width = element.clientWidth, height = 214;
  const left = 54, right = width - 8, bottom = height - 28;
  const values = points.flatMap(p => [p.product, p.benchmark]).filter(Number.isFinite);
  const high = Math.max(...values), low = Math.min(...values);
  const step = Math.max(0.0001, Math.ceil((high - low) * 1000 / 4) / 1000);
  const max = Math.ceil(high / step) * step;
  const min = Math.min(max - 4 * step, Math.floor(low / step) * step);
  const x = i => left + i * (right - left) / (points.length - 1);
  const y = n => 12 + (max - n) / (max - min) * (bottom - 12);
  function path(key) {
    let pen = 'M', line = '';
    points.forEach((p, i) => {
      if (p[key] === null) { pen = 'M'; return; }
      line += pen + x(i).toFixed(2) + ' ' + y(p[key]).toFixed(2);
      pen = 'L';
    });
    return line;
  }
  const grid = [];
  for (let n = max; n >= min - step / 2; n -= step) {
    grid.push(`<path d="M${left} ${y(n)}H${right}" stroke="#dce3ed" stroke-dasharray="4 4"/>
      <text x="0" y="${y(n)+4}">${Number((n*100).toFixed(2))}%</text>`);
  }
  const ticks = Math.min(width < 500 ? 2 : 4, points.length - 1);
  for (let j = 0; j <= ticks; j++) {
    const i = Math.round(j * (points.length - 1) / ticks);
    const date = new Date(points[i].date).toISOString().slice(0, 10);
    grid.push(`<text x="${x(i)}" y="${height-3}" text-anchor="${j === 0 ? 'start' : j === ticks ? 'end' : 'middle'}">${width < 500 ? date.slice(5) : date}</text>`);
  }
  const line = path('product');
  element.innerHTML = `<svg width="100%" height="${height}" role="img" aria-label="组合与基准的区间收益走势" tabindex="0">
    <defs><linearGradient id="fill" x2="0" y2="1"><stop stop-color="#316AFF" stop-opacity=".16"/><stop offset="1" stop-color="#316AFF" stop-opacity="0"/></linearGradient></defs>
    ${grid.join('')}
    <path d="${line} L${right} ${bottom} H${left}Z" fill="url(#fill)"/>
    <path d="${path('benchmark')}" stroke="#df922f" stroke-width="1.8" fill="none"/>
    <path d="${line}" stroke="#285bef" stroke-width="2.4" stroke-linejoin="round" fill="none"/>
    <circle cx="${right}" cy="${y(points.at(-1).product)}" r="4" fill="#285bef"/>
    <line id="cursor" y1="12" y2="${bottom}" stroke="#617392" stroke-dasharray="3 3" visibility="hidden"/>
    </svg><div class="tooltip" hidden></div>`;
  const svg = element.querySelector('svg'), tip = element.querySelector('.tooltip');
  const cursor = element.querySelector('line');
  let index = points.length - 1;
  function show(i) {
    index = Math.max(0, Math.min(i, points.length - 1));
    const p = points[index];
    cursor.setAttribute('x1', x(index));
    cursor.setAttribute('x2', x(index));
    cursor.setAttribute('visibility', 'visible');
    tip.hidden = false;
    tip.textContent = p.date + '\n本组合  ' + pct(p.product) + '\n' + benchmarkName + '  ' + pct(p.benchmark);
    tip.style.left = Math.max(0, Math.min(width - tip.offsetWidth, x(index) + 10)) + 'px';
  }
  svg.onpointermove = e => show(Math.round((e.clientX - svg.getBoundingClientRect().left - left) / (right-left) * (points.length-1)));
  svg.onfocus = () => show(index);
  svg.onkeydown = e => {
    if (['ArrowLeft','ArrowRight'].includes(e.key)) {
      e.preventDefault();
      show(index + (e.key === 'ArrowLeft' ? -1 : 1));
    }
  };
  svg.onblur = svg.onpointerleave = () => {
    cursor.setAttribute('visibility', 'hidden');
    tip.hidden = true;
  };
}
