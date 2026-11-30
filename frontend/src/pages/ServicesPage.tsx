import { useEffect, useMemo, useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { shopApi, type CustomerOrder, type ShopPackage, type ShopProduct } from '../api/endpoints'
import { Button, Card, Empty, ErrorNote, Field, Modal, PageTitle, Select, TextArea } from '../components/ui'
import { fieldError } from '../components/table'
import { formatUnitWithThousand, formatVnd } from '../lib/format'

interface Picked {
  product: ShopProduct
  pkg: ShopPackage
}

export function ServicesPage() {
  const services = useQuery({ queryKey: ['shop', 'services'], queryFn: shopApi.services })
  const [platform, setPlatform] = useState('')
  const [categoryId, setCategoryId] = useState('')
  const [q, setQ] = useState('')
  const [picked, setPicked] = useState<Picked | null>(null)

  const data = useMemo(() => services.data ?? [], [services.data])
  const platforms = useMemo(() => [...new Set(data.map((c) => c.platform))], [data])
  const visible = useMemo(() => {
    const needle = q.trim().toLowerCase()
    return data
      .filter((c) => !platform || c.platform === platform)
      .filter((c) => !categoryId || String(c.id) === categoryId)
      .map((c) => ({
        ...c,
        products: c.products.filter(
          (p) => !needle || p.name.toLowerCase().includes(needle) || p.packages.some((k) => k.name.toLowerCase().includes(needle)),
        ),
      }))
      .filter((c) => c.products.length > 0)
  }, [data, platform, categoryId, q])

  return (
    <>
      <PageTitle>Dịch vụ</PageTitle>
      <div className="mb-4 grid gap-3 sm:grid-cols-3">
        <Select label="Nền tảng" value={platform} onChange={(v) => { setPlatform(v); setCategoryId('') }}>
          <option value="">Tất cả</option>
          {platforms.map((p) => (
            <option key={p} value={p}>
              {p}
            </option>
          ))}
        </Select>
        <Select label="Danh mục" value={categoryId} onChange={setCategoryId}>
          <option value="">Tất cả</option>
          {data
            .filter((c) => !platform || c.platform === platform)
            .map((c) => (
              <option key={c.id} value={c.id}>
                {c.name}
              </option>
            ))}
        </Select>
        <Field label="Tìm dịch vụ" value={q} onChange={(e) => setQ(e.target.value)} placeholder="like, follow, view…" />
      </div>

      <ErrorNote error={services.error} />
      {services.data && visible.length === 0 ? <Empty>Không có dịch vụ phù hợp</Empty> : null}

      <div className="flex flex-col gap-5">
        {visible.map((c) => (
          <section key={c.id}>
            <h2 className="mb-2 text-sm font-semibold text-stone-600">
              {c.platform} · {c.name}
            </h2>
            <div className="flex flex-col gap-3">
              {c.products.map((p) => (
                <Card key={p.id}>
                  <p className="font-medium">{p.name}</p>
                  {p.description ? <p className="mt-1 text-sm text-stone-600">{p.description}</p> : null}
                  <ul className="mt-3 divide-y divide-stone-100">
                    {p.packages.map((k) => (
                      <li key={k.id} className="flex flex-wrap items-center justify-between gap-3 py-2" data-testid={`shop-package-${k.id}`}>
                        <div className="min-w-0">
                          <p className="text-sm">{k.name}</p>
                          <p className="text-xs text-stone-500 tabular-nums">
                            Tối thiểu {k.minQty.toLocaleString('vi-VN')} · tối đa {k.maxQty.toLocaleString('vi-VN')}
                            {k.refill ? ' · có bảo hành' : ''}
                          </p>
                        </div>
                        <div className="flex items-center gap-3">
                          <span className="text-sm font-medium tabular-nums">{formatUnitWithThousand(k.unitPrice)}</span>
                          <Button size="sm" onClick={() => setPicked({ product: p, pkg: k })}>
                            Đặt đơn
                          </Button>
                        </div>
                      </li>
                    ))}
                  </ul>
                </Card>
              ))}
            </div>
          </section>
        ))}
      </div>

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
          <Link to="/don-hang" className="inline-flex h-10 items-center rounded-md bg-accent px-4 text-sm font-medium text-white hover:bg-accent-hover">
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
          {pkg.name} · <span className="tabular-nums">{formatUnitWithThousand(pkg.unitPrice)}</span>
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
      <div className="flex items-center justify-between rounded-md bg-stone-100 px-3 py-2 text-sm">
        <span>Tạm tính</span>
        <span className="font-semibold tabular-nums" data-testid="quote-total">
          {qtyValid && quote.data && quote.data.quantity === qty && (!cc || debouncedComments === lines.join('\n')) ? formatVnd(quote.data.total) : '—'}
        </span>
      </div>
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
