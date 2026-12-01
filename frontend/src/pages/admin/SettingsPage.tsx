import { useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { opsApi, type SiteSettings } from '../../api/endpoints'
import { Button, Card, ErrorNote, Field, PageTitle, Status } from '../../components/ui'
import { fieldError } from '../../components/table'

export function SettingsPage() {
  const q = useQuery({ queryKey: ['admin', 'settings'], queryFn: opsApi.settings })
  return (
    <>
      <PageTitle sub="Token Telegram và key đối tác chỉ nằm trong biến môi trường máy chủ, không sửa ở đây">Cài đặt</PageTitle>
      <ErrorNote error={q.error} />
      {q.data ? <SettingsForm initial={q.data.settings} telegramConfigured={q.data.telegramConfigured} /> : null}
    </>
  )
}

function SettingsForm({ initial, telegramConfigured }: { initial: SiteSettings; telegramConfigured: boolean }) {
  const qc = useQueryClient()
  const [s, setS] = useState<SiteSettings>(initial)
  const [saved, setSaved] = useState(false)

  const save = useMutation({
    mutationFn: () => opsApi.updateSettings(s),
    onSuccess: (r) => {
      setS(r.settings)
      setSaved(true)
      qc.setQueryData(['admin', 'settings'], r)
      qc.invalidateQueries({ queryKey: ['site'] })
      qc.invalidateQueries({ queryKey: ['topup-info'] })
    },
  })
  const test = useMutation({ mutationFn: opsApi.telegramTest })

  const set = <K extends keyof SiteSettings>(k: K) => (e: { target: { value: string } }) =>
    setS({ ...s, [k]: k === 'balanceMaxAgeMinutes' || k === 'favoriteFreeSlots' ? Number(e.target.value) : e.target.value })
  const err = save.error
  const f = (k: keyof SiteSettings) => fieldError(err, k)

  const submit = (e: FormEvent) => {
    e.preventDefault()
    setSaved(false)
    save.mutate()
  }

  return (
    <form onSubmit={submit} className="flex flex-col gap-4">
      <div className="grid gap-4 lg:grid-cols-2">
        <Card title="Website và liên hệ">
          <div className="flex flex-col gap-3">
            <Field label="Tên website" value={s.siteName} onChange={set('siteName')} error={f('siteName')} required />
            <Field label="Số điện thoại" value={s.contactPhone} onChange={set('contactPhone')} error={f('contactPhone')} />
            <Field label="Zalo" value={s.contactZalo} onChange={set('contactZalo')} error={f('contactZalo')} />
            <Field label="Email hỗ trợ" type="email" value={s.contactEmail} onChange={set('contactEmail')} error={f('contactEmail')} />
            <Field label="Link hỗ trợ" placeholder="https://…" value={s.supportUrl} onChange={set('supportUrl')} error={f('supportUrl')} />
          </div>
        </Card>
        <Card title="Ngưỡng số dư đối tác">
          <div className="flex flex-col gap-3">
            <Field label="Ngưỡng cảnh báo (đ)" inputMode="decimal" value={s.balanceWarnThreshold} onChange={set('balanceWarnThreshold')} error={f('balanceWarnThreshold')} hint="Dưới mức này: gửi cảnh báo" />
            <Field label="Ngưỡng dừng nhận đơn (đ)" inputMode="decimal" value={s.balanceStopThreshold} onChange={set('balanceStopThreshold')} error={f('balanceStopThreshold')} hint="Dưới mức này: khách thấy “Dịch vụ đang bảo trì”" />
            <Field label="Số dư cũ tối đa (phút)" type="number" value={String(s.balanceMaxAgeMinutes)} onChange={set('balanceMaxAgeMinutes')} error={f('balanceMaxAgeMinutes')} hint="Lần đo gần nhất cũ hơn mức này thì tạm dừng nhận đơn" />
          </div>
        </Card>
        <Card title="Nạp tiền và giá">
          <div className="flex flex-col gap-3">
            <Field label="Nạp tối thiểu (đ)" inputMode="numeric" value={s.topupMin} onChange={set('topupMin')} error={f('topupMin')} />
            <Field label="Nạp tối đa (đ)" inputMode="numeric" value={s.topupMax} onChange={set('topupMax')} error={f('topupMax')} />
            <Field label="% lãi mặc định khi nhập dịch vụ" inputMode="decimal" value={s.defaultMarginPercent} onChange={set('defaultMarginPercent')} error={f('defaultMarginPercent')} />
          </div>
        </Card>
        <Card title="Gói yêu thích của khách">
          <div className="flex flex-col gap-3">
            <Field
              label="Số tiền trong ví cho mỗi gói yêu thích (đ)"
              inputMode="numeric"
              value={s.favoriteAmountPerSlot}
              onChange={set('favoriteAmountPerSlot')}
              error={f('favoriteAmountPerSlot')}
              hint="VD 50000: ví 500.000đ được thêm 10 gói, ngoài số gói miễn phí"
            />
            <Field
              label="Số gói yêu thích miễn phí"
              type="number"
              value={String(s.favoriteFreeSlots)}
              onChange={set('favoriteFreeSlots')}
              error={f('favoriteFreeSlots')}
              hint="Cộng thêm cho mọi khách, kể cả ví trống. Tối đa toàn bộ 500 gói"
            />
          </div>
        </Card>
        <Card title="Cảnh báo Telegram">
          <div className="flex flex-col items-start gap-3 text-sm">
            {telegramConfigured ? <Status tone="success">Đã cấu hình</Status> : <Status tone="neutral">Chưa cấu hình TELEGRAM_BOT_TOKEN / TELEGRAM_CHAT_ID</Status>}
            <p className="text-stone-500">Gửi cảnh báo mức Cảnh báo và Nghiêm trọng, mỗi 30 giây.</p>
            <Button type="button" variant="secondary" disabled={!telegramConfigured || test.isPending} onClick={() => test.mutate()}>
              {test.isPending ? 'Đang gửi…' : 'Gửi thử Telegram'}
            </Button>
            {test.data ? (
              test.data.ok ? <p className="text-emerald-700">Đã gửi tin thử</p> : <p className="text-red-700">Gửi thất bại: {test.data.error}</p>
            ) : null}
            <ErrorNote error={test.error} />
          </div>
        </Card>
      </div>
      {err && !Object.keys((err as { fields?: object }).fields ?? {}).length ? <ErrorNote error={err} /> : null}
      <div className="flex items-center gap-3">
        <Button type="submit" disabled={save.isPending}>
          {save.isPending ? 'Đang lưu…' : 'Lưu cài đặt'}
        </Button>
        {saved ? <span className="text-sm text-emerald-700">Đã lưu</span> : null}
      </div>
    </form>
  )
}
