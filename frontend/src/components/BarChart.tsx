import { useEffect, useId, useMemo, useRef, useState } from 'react'

export interface BarDatum {
  key: string
  /** Nhãn trục X (ngắn). */
  label: string
  value: number
  /** Chuỗi hiển thị trong tooltip / bảng. */
  display: string
}

/** Chiều rộng thật của phần tử: SVG vẽ 1 đơn vị = 1px để chữ trục không bị co lại trên màn nhỏ. */
function useWidth<T extends HTMLElement>(): [React.RefObject<T | null>, number] {
  const ref = useRef<T>(null)
  const [width, setWidth] = useState(0)
  useEffect(() => {
    const el = ref.current
    if (!el) return
    const ro = new ResizeObserver(([entry]) => setWidth(Math.round(entry.contentRect.width)))
    ro.observe(el)
    return () => ro.disconnect()
  }, [])
  return [ref, width]
}

/**
 * Biểu đồ cột 1 chuỗi (không cần chú thích: tiêu đề đã gọi tên chuỗi). Cột mảnh, đầu bo 4px neo ở trục, khe ≥2px,
 * lưới mờ, tooltip khi rê chuột / chạm (vùng bắt rộng bằng cả cột ngày), kèm bảng số liệu để đọc không cần màu.
 */
/** Cột trung tính khi có cột được nhấn (đạt tương phản ≥ 3:1 trên nền trắng, đã kiểm bằng validate_palette). */
const NEUTRAL_BAR = '#8b8b93'

export function BarChart({
  title,
  data,
  height = 180,
  integer = false,
  highlight,
}: {
  title: string
  data: BarDatum[]
  height?: number
  integer?: boolean
  /** Chỉ số cột mang màu nhấn (VD hôm nay); các cột khác trung tính. Bỏ trống = mọi cột màu nhấn. */
  highlight?: number
}) {
  const id = useId()
  const [boxRef, measured] = useWidth<HTMLDivElement>()
  const [active, setActive] = useState<number | null>(null)
  const max = useMemo(() => Math.max(0, ...data.map((d) => d.value)), [data])
  const ticks = useMemo(() => niceTicks(max, integer), [max, integer])
  const top = ticks[ticks.length - 1] || 1

  const w = Math.max(240, measured || 480)
  const padL = 44
  const padR = 8
  const padB = 22
  const padT = 8
  const plotW = w - padL - padR
  const plotH = height - padB - padT
  const step = plotW / Math.max(1, data.length)
  const barW = Math.max(3, Math.min(24, step * 0.6, step - 2))
  const y = (v: number) => padT + plotH - (v / top) * plotH
  // Đủ chỗ cho nhãn "dd/mm" (~36px).
  const labelEvery = Math.max(1, Math.ceil(40 / step))

  const a = active === null ? null : data[active]
  return (
    <figure className="m-0">
      <figcaption id={`${id}-t`} className="mb-2 text-sm font-medium text-stone-700">
        {title}
      </figcaption>
      <div className="relative" ref={boxRef}>
        <svg width={w} height={height} viewBox={`0 0 ${w} ${height}`} className="block max-w-full" role="img" aria-labelledby={`${id}-t`} onMouseLeave={() => setActive(null)}>
          {ticks.map((t) => (
            <g key={t}>
              <line x1={padL} x2={w - padR} y1={y(t)} y2={y(t)} stroke="#e7e5e4" strokeWidth={1} />
              <text x={padL - 6} y={y(t) + 4} textAnchor="end" fontSize={11} className="fill-stone-500 tabular-nums">
                {compact(t)}
              </text>
            </g>
          ))}
          {data.map((d, i) => {
            const cx = padL + step * i + step / 2
            const h = Math.max(0, y(0) - y(d.value))
            const r = Math.min(4, h, barW / 2)
            const x0 = cx - barW / 2
            const yTop = y(0) - h
            const showLabel = (data.length - 1 - i) % labelEvery === 0
            return (
              <g key={d.key}>
                {h > 0 ? (
                  <path
                    d={`M${x0},${y(0)} V${yTop + r} Q${x0},${yTop} ${x0 + r},${yTop} H${x0 + barW - r} Q${x0 + barW},${yTop} ${x0 + barW},${yTop + r} V${y(0)} Z`}
                    fill={highlight === undefined || highlight === i ? 'var(--color-chart)' : NEUTRAL_BAR}
                    opacity={active === null || active === i ? 1 : 0.45}
                  />
                ) : null}
                {showLabel ? (
                  <text x={cx} y={height - 6} textAnchor="middle" fontSize={11} className="fill-stone-500 tabular-nums">
                    {d.label}
                  </text>
                ) : null}
                {/* Vùng bắt rộng cả cột ngày */}
                <rect
                  x={padL + step * i}
                  y={padT}
                  width={step}
                  height={plotH}
                  fill="transparent"
                  onMouseEnter={() => setActive(i)}
                  onFocus={() => setActive(i)}
                  onClick={() => setActive(i)}
                  tabIndex={0}
                  aria-label={`${d.label}: ${d.display}`}
                />
              </g>
            )
          })}
          <line x1={padL} x2={w - padR} y1={y(0)} y2={y(0)} stroke="#a8a29e" strokeWidth={1} />
        </svg>
        {a ? (
          <div
            className="pointer-events-none absolute top-0 whitespace-nowrap rounded-md border border-stone-200 bg-white px-2 py-1 text-xs shadow-sm"
            style={{ left: Math.min(Math.max(padL + step * (active ?? 0) + step / 2, 60), w - 60), transform: 'translateX(-50%)' }}
            role="status"
          >
            <span className="text-stone-500">{a.label}</span> <span className="font-medium tabular-nums text-stone-900">{a.display}</span>
          </div>
        ) : null}
      </div>
      <details className="mt-2 text-sm">
        <summary className="cursor-pointer text-stone-500">Xem dạng bảng</summary>
        <table className="mt-2 w-full max-w-sm text-sm">
          <tbody className="divide-y divide-stone-100">
            {data.map((d) => (
              <tr key={d.key}>
                <td className="py-1 text-stone-600 tabular-nums">{d.label}</td>
                <td className="py-1 text-right tabular-nums">{d.display}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </details>
    </figure>
  )
}

function niceTicks(max: number, integer: boolean): number[] {
  if (max <= 0) return [0, 1]
  const raw = max / 4
  const mag = 10 ** Math.floor(Math.log10(raw))
  let stepV = [1, 2, 2.5, 5, 10].map((m) => m * mag).find((s) => s >= raw) ?? 10 * mag
  if (integer) stepV = Math.max(1, Math.ceil(stepV))
  const out: number[] = []
  for (let t = 0; t <= max + stepV * 0.001; t += stepV) out.push(Math.round(t * 100) / 100)
  if (out[out.length - 1] < max) out.push(out[out.length - 1] + stepV)
  return out
}

function compact(v: number): string {
  if (v >= 1_000_000) return `${(v / 1_000_000).toLocaleString('vi-VN', { maximumFractionDigits: 1 })}tr`
  if (v >= 1_000) return `${(v / 1_000).toLocaleString('vi-VN', { maximumFractionDigits: 1 })}k`
  return v.toLocaleString('vi-VN', { maximumFractionDigits: 2 })
}
