import { useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { catalogApi, type AdminPackage, type PackageFilter, type PackageStatus, type Tier } from '../../api/endpoints'
import { Button, Card, Checkbox, Empty, ErrorNote, Field, Modal, PageTitle, Pagination, Select, Status } from '../../components/ui'
import { fieldError, td, tdNum, th } from '../../components/table'
import { formatUnitPrice, formatUnitWithThousand } from '../../lib/format'
import { packageStatus, TIERS, tierLabel } from '../../lib/labels'

export function PackagesPage() {
  const qc = useQueryClient()
  const [qInput, setQInput] = useState('')
  const [filter, setFilter] = useState<PackageFilter>({ page: 0 })
  const [editing, setEditing] = useState<AdminPackage | null>(null)

  const list = useQuery({ queryKey: ['admin', 'packages', filter], queryFn: () => catalogApi.packages(filter) })
  const categories = useQuery({ queryKey: ['admin', 'categories'], queryFn: catalogApi.categories })

  const toggle = useMutation({
    mutationFn: (p: AdminPackage) => (p.status === 'ACTIVE' ? catalogApi.hide(p.id) : catalogApi.activate(p.id)),
    onSettled: () => qc.invalidateQueries({ queryKey: ['admin', 'packages'] }),
  })

  const set = (patch: Partial<PackageFilter>) => setFilter((f) => ({ ...f, ...patch, page: 0 }))
  const search = (e: FormEvent) => {
    e.preventDefault()
    set({ q: qInput.trim() || undefined })
  }

  return (
    <>
      <PageTitle sub="Giá lưu theo đơn vị. Gói mới nhập ở trạng thái ẩn; chỉ bật bán được khi còn lãi ở mọi cấp khách.">Sản phẩm &amp; gói</PageTitle>
      <Card>
        <form onSubmit={search} className="mb-4 flex flex-wrap items-end gap-3">
          <Field label="Tìm tên / mã dịch vụ" value={qInput} onChange={(e) => setQInput(e.target.value)} className="w-56" />
          <Select label="Trạng thái" value={filter.status ?? ''} onChange={(v) => set({ status: (v || undefined) as PackageStatus | undefined })}>
            <option value="">Tất cả</option>
            <option value="HIDDEN">Đang ẩn</option>
            <option value="ACTIVE">Đang bán</option>
            <option value="STOPPED">Ngừng bán</option>
          </Select>
          <Select label="Danh mục" value={filter.categoryId ? String(filter.categoryId) : ''} onChange={(v) => set({ categoryId: v ? Number(v) : undefined })} className="w-56">
            <option value="">Tất cả</option>
            {categories.data?.map((c) => (
              <option key={c.id} value={c.id}>
                {c.platform} · {c.name}
              </option>
            ))}
          </Select>
          <Button type="submit" variant="secondary">
            Lọc
          </Button>
        </form>

        <ErrorNote error={list.error ?? toggle.error} />
        {list.data && list.data.items.length === 0 ? <Empty>Chưa có gói. Nhập từ trang Dịch vụ smm17.</Empty> : null}
        {list.data && list.data.items.length > 0 ? (
          <>
            <div className="-mx-4 overflow-x-auto">
              <table className="w-full">
                <thead className="border-b border-stone-200">
                  <tr>
                    <th className={th}>Gói</th>
                    <th className={th}>Danh mục</th>
                    <th className={th}>Dịch vụ đối tác</th>
                    <th className={`${th} text-right`}>Giá vốn</th>
                    <th className={`${th} text-right`}>Giá bán</th>
                    <th className={`${th} text-right`}>Lãi</th>
                    <th className={`${th} text-right`}>Min–max</th>
                    <th className={th}>Trạng thái</th>
                    <th className={th}>
                      <span className="sr-only">Thao tác</span>
                    </th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-stone-100">
                  {list.data.items.map((p) => (
                    <tr key={p.id} data-testid={`package-row-${p.partnerServiceId}`}>
                      <td className={td}>
                        <span className="font-medium">{p.name}</span>
                        {p.productName !== p.name ? <p className="text-xs text-stone-500">{p.productName}</p> : null}
                      </td>
                      <td className={`${td} text-stone-600`}>
                        {p.platform} · {p.categoryName}
                      </td>
                      <td className={`${td} whitespace-nowrap`}>
                        <span className="tabular-nums">{p.partnerServiceId}</span>
                        <p className="text-xs text-stone-500">
                          {p.partnerType}
                          {p.refillEnabled ? ' · bảo hành' : ''}
                        </p>
                      </td>
                      <td className={tdNum}>{formatUnitPrice(p.costPerUnit)}</td>
                      <td className={tdNum} data-testid="unit-price">
                        {formatUnitWithThousand(p.unitPrice)}
                        {Object.keys(p.tierPrices).length > 0 ? <p className="text-xs text-stone-500">thấp nhất {formatUnitPrice(p.lowestPrice)}</p> : null}
                      </td>
                      <td className={tdNum}>{p.marginPercent ? `${p.marginPercent.replace('.', ',')}%` : '—'}</td>
                      <td className={tdNum}>
                        {p.minQty.toLocaleString('vi-VN')}–{p.maxQty.toLocaleString('vi-VN')}
                      </td>
                      <td className={`${td} max-w-56`}>
                        <Status tone={packageStatus[p.status].tone}>{packageStatus[p.status].label}</Status>
                        {p.stopReason ? <p className="mt-0.5 text-xs text-red-700">{p.stopReason}</p> : null}
                      </td>
                      <td className={`${td} whitespace-nowrap text-right`}>
                        <Button size="sm" variant="ghost" onClick={() => setEditing(p)}>
                          Sửa
                        </Button>
                        <Button size="sm" variant={p.status === 'ACTIVE' ? 'ghost' : 'secondary'} disabled={toggle.isPending} onClick={() => toggle.mutate(p)}>
                          {p.status === 'ACTIVE' ? 'Ẩn' : 'Bật bán'}
                        </Button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            <Pagination page={list.data.page} size={list.data.size} total={list.data.total} onPage={(pg) => setFilter((f) => ({ ...f, page: pg }))} />
          </>
        ) : null}
      </Card>

      <Modal open={editing !== null} title={`Sửa gói #${editing?.id ?? ''}`} onClose={() => setEditing(null)} wide>
        {editing ? <PackageForm p={editing} onDone={() => setEditing(null)} /> : null}
      </Modal>
    </>
  )
}

function PackageForm({ p, onDone }: { p: AdminPackage; onDone: () => void }) {
  const qc = useQueryClient()
  const categories = useQuery({ queryKey: ['admin', 'categories'], queryFn: catalogApi.categories })
  const [name, setName] = useState(p.name)
  const [unitPrice, setUnitPrice] = useState(p.unitPrice)
  const [minQty, setMinQty] = useState(String(p.minQty))
  const [maxQty, setMaxQty] = useState(String(p.maxQty))
  const [sortOrder, setSortOrder] = useState(String(p.sortOrder))
  const [tiers, setTiers] = useState<Partial<Record<Tier, string>>>(p.tierPrices)
  const [productName, setProductName] = useState(p.productName)
  const [description, setDescription] = useState(p.productDescription ?? '')
  const [categoryId, setCategoryId] = useState(String(p.categoryId))
  const [visible, setVisible] = useState(p.productVisible)

  const save = useMutation({
    mutationFn: async () => {
      const tierPrices: Partial<Record<Tier, string>> = {}
      for (const t of TIERS) {
        const v = tiers[t]?.trim().replace(',', '.')
        if (v) tierPrices[t] = v
      }
      await catalogApi.updatePackage(p.id, {
        name,
        unitPrice: unitPrice.trim().replace(',', '.'),
        minQty: Number(minQty),
        maxQty: Number(maxQty),
        sortOrder: Number(sortOrder) || 0,
        tierPrices,
      })
      await catalogApi.updateProduct(p.productId, { categoryId: Number(categoryId), name: productName, description, visible })
    },
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['admin', 'packages'] })
      onDone()
    },
  })

  const submit = (e: FormEvent) => {
    e.preventDefault()
    save.mutate()
  }

  const err = save.error
  return (
    <form onSubmit={submit} className="flex flex-col gap-4">
      <p className="text-sm text-stone-600">
        Dịch vụ {p.partnerServiceId} ({p.partnerType}) · giá vốn {formatUnitWithThousand(p.costPerUnit)} · đối tác cho phép {p.partnerMin?.toLocaleString('vi-VN')}–
        {p.partnerMax?.toLocaleString('vi-VN')}
      </p>
      <fieldset className="grid gap-3 sm:grid-cols-2">
        <legend className="mb-2 text-sm font-semibold">Gói</legend>
        <Field label="Tên gói" value={name} onChange={(e) => setName(e.target.value)} error={fieldError(err, 'name')} required className="sm:col-span-2" />
        <Field label="Giá chung / đơn vị (đ)" inputMode="decimal" value={unitPrice} onChange={(e) => setUnitPrice(e.target.value)} error={fieldError(err, 'unitPrice')} hint={formatUnitWithThousand(unitPrice.replace(',', '.'))} required />
        <Field label="Thứ tự" type="number" value={sortOrder} onChange={(e) => setSortOrder(e.target.value)} />
        <Field label="Số lượng tối thiểu" type="number" value={minQty} onChange={(e) => setMinQty(e.target.value)} error={fieldError(err, 'minQty')} required />
        <Field label="Số lượng tối đa" type="number" value={maxQty} onChange={(e) => setMaxQty(e.target.value)} error={fieldError(err, 'maxQty')} required />
      </fieldset>
      <fieldset className="grid gap-3 sm:grid-cols-3">
        <legend className="mb-2 text-sm font-semibold">Giá theo cấp (để trống = giá chung)</legend>
        {TIERS.map((t) => (
          <Field key={t} label={tierLabel[t]} inputMode="decimal" value={tiers[t] ?? ''} onChange={(e) => setTiers({ ...tiers, [t]: e.target.value })} error={fieldError(err, `tierPrices.${t}`)} />
        ))}
      </fieldset>
      <fieldset className="grid gap-3 sm:grid-cols-2">
        <legend className="mb-2 text-sm font-semibold">Sản phẩm</legend>
        <Field label="Tên sản phẩm" value={productName} onChange={(e) => setProductName(e.target.value)} required />
        <Select label="Danh mục" value={categoryId} onChange={setCategoryId}>
          {categories.data?.map((c) => (
            <option key={c.id} value={c.id}>
              {c.platform} · {c.name}
            </option>
          ))}
        </Select>
        <Field label="Mô tả" value={description} onChange={(e) => setDescription(e.target.value)} className="sm:col-span-2" />
        <Checkbox label="Hiện sản phẩm cho khách" checked={visible} onChange={setVisible} />
      </fieldset>
      <ErrorNote error={err} />
      <div className="flex justify-end gap-2">
        <Button type="button" variant="secondary" onClick={onDone}>
          Huỷ
        </Button>
        <Button type="submit" disabled={save.isPending}>
          Lưu
        </Button>
      </div>
    </form>
  )
}
