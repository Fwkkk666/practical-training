// 输入为按日期升序的估值序列。非估值日省略，清算缺失须显式标为 null。
export const periods = { '1m': 1, '3m': 3, '6m': 6, '1y': 12, '3y': 36, all: 0 };

function monthsBefore(date, months) {
  const d = new Date(date);
  const lastDay = new Date(Date.UTC(d.getUTCFullYear(), d.getUTCMonth() - months + 1, 0));
  lastDay.setUTCDate(Math.min(d.getUTCDate(), lastDay.getUTCDate()));
  return lastDay.toISOString().slice(0, 10);
}

const valid = value => Number.isFinite(value) && value > 0;
const change = (end, start) => valid(end) && valid(start) ? end / start - 1 : null;

export function interval(series, period) {
  const empty = { points: [], gain: null, drawdown: null };
  if (series.length < 2) return empty;
  const target = monthsBefore(series.at(-1).date, periods[period]);
  const start = period === 'all' ? 0 : series.findLastIndex(row => row.date <= target);
  if (start < 0 || start === series.length - 1) return empty;
  const rows = series.slice(start);
  if (rows.some(row => !valid(row.nav))) return empty;
  let peak = rows[0].nav, drawdown = 0;
  const points = rows.map(({ date, nav, benchmark }) => {
    peak = Math.max(peak, nav);
    drawdown = Math.max(drawdown, 1 - nav / peak);
    return { date, product: change(nav, rows[0].nav), benchmark: change(benchmark, rows[0].benchmark) };
  });
  return { points, gain: points.at(-1).product, drawdown };
}

export function summary(series) {
  const last = series.at(-1);
  return {
    asOf: last?.date ?? null,
    nav: valid(last?.nav) ? last.nav : null,
    daily: change(last?.nav, series.at(-2)?.nav),
    year: interval(series, '1y').gain
  };
}
