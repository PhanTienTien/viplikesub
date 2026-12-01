import { useEffect, useMemo, useState, type CSSProperties, type FormEvent } from 'react'
import { Link, useSearchParams } from 'react-router'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { shopApi, type CustomerOrder, type ShopPackage, type ShopProduct } from '../api/endpoints'
import { MessageSquareText, ShieldCheck } from 'lucide-react'
import { PlatformIcon } from '../components/PlatformIcon'
import { Button, Empty, ErrorNote, Field, Modal, Money, PageTitle, Receipt, Select, TextArea } from '../components/ui'
import { fieldError } from '../components/table'
import { formatUnitPrice, formatUnitWithThousand, formatVnd, per1000 } from '../lib/format'

interface Picked {
  product: ShopProduct
  pkg: ShopPackage
}

const PRICE_HELP = 'Giá cho 1000 lượt, làm tròn để dễ so sánh. Tiền thật tính theo giá từng lượt × số lượng'

/** Nút lọc nền tảng: icon thương hiệu + tên + số dịch vụ. */
function PlatformChip({ label, platform, count, active, onClick }: { label: string; platform?: string; count: number; active: boolean; onClick: () => void }) {
  return (
    <button
      type="button"
      aria-pressed={active}
      onClick={onClick}
      className={`flex h-10 shrink-0 items-center gap-2 rounded-full border pr-3.5 text-sm font-medium transition-[color,background-color,border-color] duration-150 ${
        platform ? 'pl-1.5' : 'pl-3.5'
      } ${active ? 'border-stone-900 bg-stone-900 text-white' : 'border-stone-200 bg-white text-stone-700 hover:border-stone-300'}`}
    >
      {platform ? <PlatformIcon platform={platform} size={28} className="rounded-full" /> : null}
      {label}
      <span className={`text-xs tabular-nums ${active ? 'text-stone-300' : 'text-stone-500'}`}>{count}</span>
    </button>
  )
}

export function ServicesPage() {
  const services = useQuery({ queryKey: ['shop', 'services'], queryFn: shopApi.services })
  const [categoryId, setCategoryId] = useState('')
  const [q, setQ] = useState('')
  const [picked, setPicked] = useState<Picked | null>(null)

  // Lọc qua đường dẫn để thanh bên trái và trang này cùng một trạng thái: ?nen-tang=… hoặc ?san-pham=ID.
  const [params, setParams] = useSearchParams()
  const productId = params.get('san-pham')
  const platform = params.get('nen-tang') ?? ''
  const setPlatform = (v: string) => {
    setCategoryId('')
    setParams(v ? { 'nen-tang': v } : {})
  }

  const data = useMemo(() => services.data ?? [], [services.data])
  const platforms = useMemo(() => {
    const m = new Map<string, number>()
    for (const c of data) m.set(c.platform, (m.get(c.platform) ?? 0) + c.products.length)
    return [...m.entries()]
  }, [data])
  const total = platforms.reduce((s, [, n]) => s + n, 0)
  const focused = useMemo(
    () => (productId ? data.flatMap((c) => c.products.map((p) => ({ c, p }))).find((x) => String(x.p.id) === productId) : undefined),
    [data, productId],
  )
  const visible = useMemo(() => {
    const needle = q.trim().toLowerCase()
    return data
      .filter((c) => !platform || c.platform === platform)
      .filter((c) => !categoryId || String(c.id) === categoryId)
      .map((c) => ({
        ...c,
        products: c.products.filter(
          (p) =>
            (!productId || String(p.id) === productId) &&
            (!needle || p.name.toLowerCase().includes(needle) || p.packages.some((k) => k.name.toLowerCase().includes(needle))),
        ),
      }))
      .filter((c) => c.products.length > 0)
  }, [data, platform, categoryId, q, productId])

  return (
    <>
      <PageTitle sub="Chọn gói, dán link và số lượng. Tổng tiền hiện trước khi đặt">Dịch vụ</PageTitle>

      <div className="mb-4 flex gap-2 overflow-x-auto pb-1" role="group" aria-label="Lọc theo nền tảng">
        <PlatformChip label="Tất cả" count={total} active={!platform && !productId} onClick={() => setPlatform('')} />
        {platforms.map(([p, n]) => (
          <PlatformChip key={p} label={p} platform={p} count={n} active={platform === p} onClick={() => setPlatform(platform === p ? '' : p)} />
        ))}
      </div>

      <div className="mb-6 grid gap-3 rounded-xl border border-stone-200 bg-white p-4 sm:grid-cols-[minmax(0,2fr)_minmax(0,1fr)]">
        <Field label="Tìm dịch vụ" value={q} onChange={(e) => setQ(e.target.value)} placeholder="like, follow, view…" />
        <Select label="Danh mục" value={categoryId} onChange={setCategoryId}>
          <option value="">Tất cả</option>
          {data
            .filter((c) => !platform || c.platform === platform)
            .map((c) => (
              <option key={c.id} value={c.id}>
                {c.platform} · {c.name}
              </option>
            ))}
        </Select>
      </div>

      {focused ? (
        <div className="mb-4 flex flex-wrap items-center gap-3 rounded-lg bg-accent-soft px-4 py-2.5 text-sm">
          <span className="text-stone-700">
            Đang xem <span className="font-medium text-stone-900">{focused.p.name}</span> · {focused.c.platform}
          </span>
          <button type="button" className="font-medium text-accent hover:underline" onClick={() => setParams({})}>
            Xem tất cả dịch vụ
          </button>
        </div>
      ) : null}

      <ErrorNote error={services.error} />
      {services.data && visible.length === 0 ? <Empty>Không có dịch vụ phù hợp</Empty> : null}

      {visible.length > 0 ? (
        <div className="overflow-hidden rounded-xl border border-stone-200 bg-white">
          {/* Tiêu đề cột (từ md). Một khối markup cho mọi cỡ màn: dưới md mỗi hàng tự xuống dòng. */}
          <div className="hidden grid-cols-[minmax(0,1fr)_10rem_6rem_7rem_7rem] gap-4 border-b border-stone-200 px-5 py-3 text-xs font-medium text-stone-500 md:grid">
            <span>Dịch vụ</span>
            <span className="text-right" title={PRICE_HELP}>
              Giá / 1000
            </span>
            <span className="text-right">Tối thiểu</span>
            <span className="text-right">Tối đa</span>
            <span />
          </div>
          {visible.map((c, i) => (
            <section key={c.id} className="rise-in" style={{ '--i': i } as CSSProperties}>
              <h2 className="flex items-center gap-2.5 border-b border-stone-200 bg-stone-100/70 px-5 py-2.5 text-sm font-medium text-stone-900">
                <PlatformIcon platform={c.platform} size={22} />
                {c.platform}
                <span className="text-stone-300">/</span>
                <span className="text-stone-600">{c.name}</span>
              </h2>
              <ul className="divide-y divide-stone-200/70">
                {c.products.flatMap((p) =>
                  p.packages.map((k) => (
                    <li
                      key={k.id}
                      data-testid={`shop-package-${k.id}`}
                      className="grid grid-cols-[minmax(0,1fr)_auto] items-center gap-x-4 gap-y-2 px-5 py-3.5 transition-colors hover:bg-stone-50 md:grid-cols-[minmax(0,1fr)_10rem_6rem_7rem_7rem]"
                    >
                      <div className="col-span-2 min-w-0 md:col-span-1">
                        <p className="text-[15px] text-stone-900">{k.name}</p>
                        {p.name !== k.name ? <p className="mt-0.5 text-xs text-stone-500">{p.name}</p> : null}
                        {p.description ? <p className="mt-0.5 text-xs text-stone-500">{p.description}</p> : null}
                        {k.refill || k.customComments ? (
                          <div className="mt-1.5 flex flex-wrap gap-1.5">
                            {k.refill ? (
                              <span className="inline-flex items-center gap-1 rounded-md bg-emerald-50 px-1.5 py-0.5 text-xs text-emerald-800 ring-1 ring-emerald-200 ring-inset">
                                <ShieldCheck size={12} strokeWidth={1.75} aria-hidden />
                                Có bảo hành
                              </span>
                            ) : null}
                            {k.customComments ? (
                              <span className="inline-flex items-center gap-1 rounded-md bg-sky-50 px-1.5 py-0.5 text-xs text-sky-800 ring-1 ring-sky-200 ring-inset">
                                <MessageSquareText size={12} strokeWidth={1.75} aria-hidden />
                                Bình luận theo yêu cầu
                              </span>
                            ) : null}
                          </div>
                        ) : null}
                      </div>
                      <div className="md:text-right">
                        <span className="money text-base font-medium text-accent">{formatVnd(per1000(k.unitPrice))}</span>
                        <span className="text-xs text-stone-500 md:hidden"> / 1000 lượt</span>
                        <span className="money block text-xs text-stone-500">{formatUnitPrice(k.unitPrice)} / lượt</span>
                      </div>
                      <span className="hidden text-right text-sm text-stone-700 tabular-nums md:block">{k.minQty.toLocaleString('vi-VN')}</span>
                      <span className="hidden text-right text-sm text-stone-700 tabular-nums md:block">{k.maxQty.toLocaleString('vi-VN')}</span>
                      <div className="row-span-1 flex flex-col items-end gap-1 md:block md:text-right">
                        <Button size="sm" onClick={() => setPicked({ product: p, pkg: k })}>
                          Đặt đơn
                        </Button>
                        <span className="text-xs text-stone-500 tabular-nums md:hidden">
                          {k.minQty.toLocaleString('vi-VN')} – {k.maxQty.toLocaleString('vi-VN')}
                        </span>
                      </div>
                    </li>
                  )),
                )}
              </ul>
            </section>
          ))}
        </div>
      ) : null}

      <Modal open={picked !== null} title="Đặt đơn" onClose={() => setPicked(null)}>
        {picked ? <OrderForm picked={picked} onClose={() => setPicked(null)} /> : null}
      </Modal>
    </>
  )
}

function useDebounced<T>(value: T, ms: number): T {
  const [v, setV] = useState(value)
  useEffect(() => {
    const t = setTimeout(() => setV(value), ms)
    return () => clearTimeout(t)
  }, [value, ms])
  return v
}

function OrderForm({ picked, onClose }: { picked: Picked; onClose: () => void }) {
  const qc = useQueryClient()
  const { pkg, product } = picked
  const [link, setLink] = useState('')
  const [quantity, setQuantity] = useState(String(pkg.minQty))
  const [note, setNote] = useState('')
  const [comments, setComments] = useState('')
  const [done, setDone] = useState<CustomerOrder | null>(null)

  const cc = pkg.customComments
  // Custom Comments: số lượng = số dòng không trống (server tính lại, đây chỉ để hiển thị).
  const lines = comments.split(/\r?\n|\r/).map((l) => l.trim()).filter((l) => l.length > 0)
  const qty = cc ? lines.length : Number(quantity)
  const qtyValid = Number.isInteger(qty) && qty >= pkg.minQty && qty <= pkg.maxQty
  const debouncedQty = useDebounced(qty, 300)
  const debouncedComments = useDebounced(cc ? lines.join('\n') : '', 300)
  const quote = useQuery({
    queryKey: ['shop', 'quote', pkg.id, debouncedQty, debouncedComments],
    queryFn: () => shopApi.quote(pkg.id, cc ? null : debouncedQty, cc ? debouncedComments : null),
    enabled: Number.isInteger(debouncedQty) && debouncedQty >= pkg.minQty && debouncedQty <= pkg.maxQty,
  })

  const place = useMutation({
    mutationFn: () => shopApi.place(pkg.id, link.trim(), cc ? null : qty, note.trim(), cc ? comments : null),
    onSuccess: (o) => {
      setDone(o)
      qc.invalidateQueries({ queryKey: ['me'] })
      qc.invalidateQueries({ queryKey: ['shop', 'orders'] })
    },
  })

  const submit = (e: FormEvent) => {
    e.preventDefault()
    place.mutate()
  }

  if (done) {
    return (
      <div className="flex flex-col gap-3" data-testid="order-done">
        <p className="text-sm">
          Đã đặt đơn <strong>#{done.id}</strong>, trừ <strong className="tabular-nums">{formatVnd(done.total)}</strong>. Hệ thống sẽ xử lý trong ít phút.
        </p>
        <div className="flex justify-end gap-2">
          <Button variant="secondary" onClick={onClose}>
            Đặt tiếp
          </Button>
          <Link to="/don-hang" className="inline-flex h-10 items-center rounded-lg bg-accent px-4 text-sm font-medium text-white transition-colors hover:bg-accent-hover">
            Xem đơn hàng
          </Link>
        </div>
      </div>
    )
  }

  const err = place.error
  const hasField = ['link', 'quantity', 'note', 'packageId', 'comments'].some((f) => fieldError(err, f))
  return (
    <form onSubmit={submit} className="flex flex-col gap-3">
      <div className="text-sm">
        <p className="font-medium">{product.name}</p>
        <p className="text-stone-600">
          {pkg.name} · <Money>{formatUnitWithThousand(pkg.unitPrice)}</Money>
        </p>
      </div>
      <Field label="Link" placeholder="https://…" value={link} onChange={(e) => setLink(e.target.value)} error={fieldError(err, 'link')} required />
      {cc ? (
        <>
          <TextArea label="Bình luận (mỗi dòng 1 bình luận)" value={comments} onChange={setComments} error={fieldError(err, 'comments')} />
          <p className={`-mt-1 text-sm tabular-nums ${comments && !qtyValid ? 'text-red-700' : 'text-stone-500'}`} data-testid="comment-count">
            {lines.length} bình luận · cần từ {pkg.minQty.toLocaleString('vi-VN')} đến {pkg.maxQty.toLocaleString('vi-VN')}
          </p>
        </>
      ) : (
        <Field
          label="Số lượng"
          type="number"
          inputMode="numeric"
          min={pkg.minQty}
          max={pkg.maxQty}
          value={quantity}
          onChange={(e) => setQuantity(e.target.value)}
          hint={`Từ ${pkg.minQty.toLocaleString('vi-VN')} đến ${pkg.maxQty.toLocaleString('vi-VN')}`}
          error={fieldError(err, 'quantity') ?? (quantity && !qtyValid ? 'Số lượng ngoài giới hạn' : undefined)}
          required
        />
      )}
      <Field label="Ghi chú (chỉ bạn thấy)" value={note} onChange={(e) => setNote(e.target.value)} error={fieldError(err, 'note')} />
      <Receipt
        lines={[
          { label: 'Đơn giá', value: `${formatUnitPrice(pkg.unitPrice)} / lượt` },
          { label: cc ? 'Số bình luận' : 'Số lượng', value: qtyValid ? qty.toLocaleString('vi-VN') : '—' },
        ]}
        totalLabel="Tạm tính"
        totalTestId="quote-total"
        total={qtyValid && quote.data && quote.data.quantity === qty && (!cc || debouncedComments === lines.join('\n')) ? formatVnd(quote.data.total) : '—'}
      />
      {err && !hasField ? <ErrorNote error={err} /> : null}
      {fieldError(err, 'packageId') ? <ErrorNote error={err} /> : null}
      <div className="flex justify-end gap-2">
        <Button type="button" variant="secondary" onClick={onClose}>
          Huỷ
        </Button>
        <Button type="submit" disabled={place.isPending || !qtyValid || !link.trim()}>
          {place.isPending ? 'Đang đặt…' : 'Đặt đơn'}
        </Button>
      </div>
    </form>
  )
}
