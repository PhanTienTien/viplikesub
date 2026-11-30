import { useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { catalogApi, opsApi, partnerApi, type ImportResult, type ServiceFilter } from '../../api/endpoints'
import { Button, Card, Checkbox, Empty, ErrorNote, Field, PageTitle, Pagination, Select, Status } from '../../components/ui'
import { td, tdNum, th } from '../../components/table'
import { formatUnitPrice, formatUnitWithThousand, formatVnd } from '../../lib/format'

export function PartnerServicesPage() {
  const qc = useQueryClient()
  const [qInput, setQInput] = useState('')
  // Để trống = dùng % lãi mặc định trong Cài đặt (server tự áp dụng).
  const [marginInput, setMarginInput] = useState('')
  const [filter, setFilter] = useState<ServiceFilter>({ present: true, page: 0 })
  const [selected, setSelected] = useState<Set<string>>(new Set())
  const [categoryId, setCategoryId] = useState('')
  const [allowDuplicate, setAllowDuplicate] = useState(false)
  const [result, setResult] = useState<ImportResult | null>(null)

  const list = useQuery({ queryKey: ['admin', 'partner-services', filter], queryFn: () => partnerApi.services(filter) })
  const partnerCategories = useQuery({ queryKey: ['admin', 'partner-categories'], queryFn: partnerApi.categories })
  const webCategories = useQuery({ queryKey: ['admin', 'categories'], queryFn: catalogApi.categories })
  const settings = useQuery({ queryKey: ['admin', 'settings'], queryFn: opsApi.settings })
  const defaultMargin = settings.data?.settings.defaultMarginPercent ?? '30'
  const margin = filter.margin ?? defaultMargin

  const refresh = useMutation({ mutationFn: partnerApi.refresh, onSettled: () => qc.invalidateQueries({ queryKey: ['admin'] }) })
  const doImport = useMutation({
    mutationFn: () => partnerApi.importServices([...selected], Number(categoryId), margin, allowDuplicate),
    onSuccess: (r) => {
      setResult(r)
      setSelected(new Set())
      qc.invalidateQueries({ queryKey: ['admin'] })
    },
  })

  const set = (patch: Partial<ServiceFilter>) => setFilter((f) => ({ ...f, ...patch, page: 0 }))
  const search = (e: FormEvent) => {
    e.preventDefault()
    const m = marginInput.trim().replace(',', '.')
    set({ q: qInput.trim() || undefined, margin: /^\d+(\.\d+)?$/.test(m) ? m : undefined })
  }
  const toggle = (id: string, on: boolean) =>
    setSelected((s) => {
      const n = new Set(s)
      if (on) n.add(id)
      else n.delete(id)
      return n
    })

  return (
    <>
      <PageTitle sub="Bản chụp danh mục smm17 trong cơ sở dữ liệu. Giả định: rate = giá cho 1000 đơn vị (xác nhận bằng đơn thật trước khi bán chính thức).">
        Dịch vụ smm17
      </PageTitle>

      <Card className="mb-4">
        <form onSubmit={search} className="flex flex-wrap items-end gap-3">
          <Field label="Tìm tên / mã dịch vụ" value={qInput} onChange={(e) => setQInput(e.target.value)} className="w-56" />
          <Select label="Nhóm đối tác" value={filter.category ?? ''} onChange={(v) => set({ category: v || undefined })} className="w-56">
            <option value="">Tất cả</option>
            {partnerCategories.data?.map((c) => (
              <option key={c} value={c}>
                {c}
              </option>
            ))}
          </Select>
          <Select label="Loại" value={filter.type ?? ''} onChange={(v) => set({ type: v || undefined })}>
            <option value="">Tất cả</option>
            <option value="Default">Default</option>
            <option value="Custom Comments">Custom Comments</option>
            <option value="Package">Package</option>
            <option value="Special">Special</option>
          </Select>
          <Select label="Bảo hành" value={filter.refill === undefined ? '' : String(filter.refill)} onChange={(v) => set({ refill: v === '' ? undefined : v === 'true' })}>
            <option value="">Tất cả</option>
            <option value="true">Có</option>
            <option value="false">Không</option>
          </Select>
          <Select label="Tình trạng" value={filter.present === undefined ? '' : String(filter.present)} onChange={(v) => set({ present: v === '' ? undefined : v === 'true' })}>
            <option value="true">Đang có</option>
            <option value="false">Đã bị gỡ</option>
            <option value="">Tất cả</option>
          </Select>
          <Field label="Lãi dự kiến (%)" inputMode="decimal" placeholder={`${defaultMargin} (mặc định)`} value={marginInput} onChange={(e) => setMarginInput(e.target.value)} className="w-40" />
          <Button type="submit" variant="secondary">
            Lọc
          </Button>
          <Button type="button" variant="ghost" disabled={refresh.isPending} onClick={() => refresh.mutate()}>
            {refresh.isPending ? 'Đang tải…' : 'Tải lại danh mục'}
          </Button>
        </form>
        {refresh.data ? (
          <p className="mt-3 text-sm text-stone-600" data-testid="refresh-result">
            Tải danh mục: {refresh.data.outcome === 'OK' ? `thành công, ${refresh.data.serviceCount} dịch vụ` : `thất bại — ${refresh.data.error ?? ''}`}
          </p>
        ) : null}
        <ErrorNote error={refresh.error} />
      </Card>

      <Card className="mb-4" title={`Nhập dịch vụ đã chọn (${selected.size})`}>
        <div className="flex flex-wrap items-end gap-3">
          <Select label="Vào danh mục web" value={categoryId} onChange={setCategoryId} className="w-64">
            <option value="">Chọn danh mục</option>
            {webCategories.data?.map((c) => (
              <option key={c.id} value={c.id}>
                {c.platform} · {c.name}
              </option>
            ))}
          </Select>
          <p className="pb-2 text-sm text-stone-600">Lãi {margin}% · giá làm tròn lên 0,01đ</p>
          <Checkbox label="Cho nhập lại dịch vụ đã nhập" checked={allowDuplicate} onChange={setAllowDuplicate} />
          <Button disabled={selected.size === 0 || !categoryId || doImport.isPending} onClick={() => doImport.mutate()}>
            {doImport.isPending ? 'Đang nhập…' : 'Nhập thành sản phẩm'}
          </Button>
        </div>
        <p className="mt-2 text-sm text-stone-500">Sản phẩm mới nhập ở trạng thái ẩn, chưa bán cho tới khi bạn rà và bật ở trang Sản phẩm &amp; gói.</p>
        <ErrorNote error={doImport.error} />
        {result ? (
          <div className="mt-3 text-sm" data-testid="import-result">
            <p>
              Đã nhập {result.imported.length}, bỏ qua {result.skipped.length}.
            </p>
            {result.skipped.length > 0 ? (
              <ul className="mt-1 list-disc pl-5 text-stone-600">
                {result.skipped.map((s) => (
                  <li key={s.serviceId}>
                    {s.serviceId}: {s.reason}
                  </li>
                ))}
              </ul>
            ) : null}
          </div>
        ) : null}
      </Card>

      <Card>
        <ErrorNote error={list.error} />
        {list.data && list.data.items.length === 0 ? <Empty>Chưa có dịch vụ. Bấm "Tải lại danh mục".</Empty> : null}
        {list.data && list.data.items.length > 0 ? (
          <>
            <div className="-mx-4 overflow-x-auto">
              <table className="w-full">
                <thead className="border-b border-stone-200">
                  <tr>
                    <th className={th}>
                      <span className="sr-only">Chọn</span>
                    </th>
                    <th className={th}>Mã</th>
                    <th className={th}>Tên</th>
                    <th className={th}>Loại</th>
                    <th className={`${th} text-right`}>Rate / 1000</th>
                    <th className={`${th} text-right`}>Giá vốn / đơn vị</th>
                    <th className={`${th} text-right`}>Giá bán dự kiến</th>
                    <th className={`${th} text-right`}>Min–max</th>
                    <th className={th}>Tình trạng</th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-stone-100">
                  {list.data.items.map((s) => {
                    const disabled = !s.sellable || !s.present
                    return (
                      <tr key={s.serviceId} data-testid={`service-row-${s.serviceId}`} className={disabled ? 'text-stone-400' : undefined}>
                        <td className={td}>
                          <input
                            type="checkbox"
                            aria-label={`Chọn dịch vụ ${s.serviceId}`}
                            className="size-4 accent-accent"
                            disabled={disabled}
                            checked={selected.has(s.serviceId)}
                            onChange={(e) => toggle(s.serviceId, e.target.checked)}
                          />
                        </td>
                        <td className={`${td} tabular-nums`}>{s.serviceId}</td>
                        <td className={td}>
                          {s.name}
                          <p className="text-xs text-stone-500">{s.category}</p>
                        </td>
                        <td className={`${td} whitespace-nowrap`}>
                          {s.type}
                          {!s.sellable ? <p className="text-xs">Không bán được</p> : null}
                        </td>
                        <td className={tdNum}>{formatVnd(s.rate)}</td>
                        <td className={tdNum}>{formatUnitPrice(s.costPerUnit)}</td>
                        <td className={tdNum}>{formatUnitWithThousand(s.estimatedPrice)}</td>
                        <td className={tdNum}>
                          {s.min.toLocaleString('vi-VN')}–{s.max.toLocaleString('vi-VN')}
                        </td>
                        <td className={`${td} whitespace-nowrap`}>
                          {!s.present ? <Status tone="danger">Đã bị gỡ</Status> : s.importedCount > 0 ? <Status tone="info">Đã nhập ({s.importedCount})</Status> : <Status tone="neutral">Chưa nhập</Status>}
                          {s.refill ? <p className="text-xs text-stone-500">Có bảo hành</p> : null}
                        </td>
                      </tr>
                    )
                  })}
                </tbody>
              </table>
            </div>
            <Pagination page={list.data.page} size={list.data.size} total={list.data.total} onPage={(p) => setFilter((f) => ({ ...f, page: p }))} />
          </>
        ) : null}
      </Card>
    </>
  )
}
