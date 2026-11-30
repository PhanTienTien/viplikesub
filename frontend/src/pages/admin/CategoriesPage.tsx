import { useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { catalogApi, type Category } from '../../api/endpoints'
import { Button, Card, Checkbox, ConfirmDialog, Empty, ErrorNote, Field, Modal, PageTitle, Status } from '../../components/ui'
import { fieldError, td, tdNum, th } from '../../components/table'

type Draft = Omit<Category, 'id'>
const blank: Draft = { platform: '', name: '', sortOrder: 0, visible: true }

export function CategoriesPage() {
  const qc = useQueryClient()
  const list = useQuery({ queryKey: ['admin', 'categories'], queryFn: catalogApi.categories })
  const [editing, setEditing] = useState<Category | 'new' | null>(null)
  const [deleting, setDeleting] = useState<Category | null>(null)

  const remove = useMutation({
    mutationFn: (id: number) => catalogApi.deleteCategory(id),
    onSuccess: () => {
      setDeleting(null)
      qc.invalidateQueries({ queryKey: ['admin', 'categories'] })
    },
  })

  return (
    <>
      <PageTitle sub="Danh mục hiển thị cho khách, nhóm theo nền tảng.">Danh mục</PageTitle>
      <Card title="Danh sách" actions={<Button size="sm" onClick={() => setEditing('new')}>Thêm danh mục</Button>}>
        <ErrorNote error={list.error} />
        {list.data && list.data.length === 0 ? <Empty>Chưa có danh mục</Empty> : null}
        {list.data && list.data.length > 0 ? (
          <div className="-mx-4 overflow-x-auto">
            <table className="w-full">
              <thead className="border-b border-stone-200">
                <tr>
                  <th className={th}>Nền tảng</th>
                  <th className={th}>Tên</th>
                  <th className={`${th} text-right`}>Thứ tự</th>
                  <th className={th}>Hiển thị</th>
                  <th className={th}>
                    <span className="sr-only">Thao tác</span>
                  </th>
                </tr>
              </thead>
              <tbody className="divide-y divide-stone-100">
                {list.data.map((c) => (
                  <tr key={c.id}>
                    <td className={td}>{c.platform}</td>
                    <td className={`${td} font-medium`}>{c.name}</td>
                    <td className={tdNum}>{c.sortOrder}</td>
                    <td className={td}>{c.visible ? <Status tone="success">Hiện</Status> : <Status tone="neutral">Ẩn</Status>}</td>
                    <td className={`${td} text-right whitespace-nowrap`}>
                      <Button size="sm" variant="ghost" onClick={() => setEditing(c)}>
                        Sửa
                      </Button>
                      <Button size="sm" variant="ghost" className="text-red-700" onClick={() => { remove.reset(); setDeleting(c) }}>
                        Xoá
                      </Button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        ) : null}
      </Card>

      <Modal open={editing !== null} title={editing === 'new' ? 'Thêm danh mục' : 'Sửa danh mục'} onClose={() => setEditing(null)}>
        {editing !== null ? <CategoryForm initial={editing === 'new' ? null : editing} onDone={() => setEditing(null)} /> : null}
      </Modal>

      <ConfirmDialog
        open={deleting !== null}
        title={`Xoá danh mục ${deleting?.name ?? ''}`}
        description="Chỉ xoá được danh mục chưa có sản phẩm."
        confirmLabel="Xoá"
        danger
        reasonLabel="Ghi chú"
        pending={remove.isPending}
        error={remove.error}
        onClose={() => setDeleting(null)}
        onConfirm={() => deleting && remove.mutate(deleting.id)}
      />
    </>
  )
}

function CategoryForm({ initial, onDone }: { initial: Category | null; onDone: () => void }) {
  const qc = useQueryClient()
  const [d, setD] = useState<Draft>(initial ?? blank)
  const save = useMutation({
    mutationFn: () => (initial ? catalogApi.updateCategory(initial.id, d) : catalogApi.createCategory(d)),
    onSuccess: () => {
      qc.invalidateQueries({ queryKey: ['admin', 'categories'] })
      onDone()
    },
  })
  const submit = (e: FormEvent) => {
    e.preventDefault()
    save.mutate()
  }
  return (
    <form onSubmit={submit} className="flex flex-col gap-3">
      <Field label="Nền tảng" placeholder="Facebook, TikTok, YouTube…" value={d.platform} onChange={(e) => setD({ ...d, platform: e.target.value })} error={fieldError(save.error, 'platform')} required />
      <Field label="Tên danh mục" value={d.name} onChange={(e) => setD({ ...d, name: e.target.value })} error={fieldError(save.error, 'name')} required />
      <Field label="Thứ tự" type="number" value={String(d.sortOrder)} onChange={(e) => setD({ ...d, sortOrder: Number(e.target.value) || 0 })} />
      <Checkbox label="Hiển thị cho khách" checked={d.visible} onChange={(v) => setD({ ...d, visible: v })} />
      <ErrorNote error={save.error} />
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
