import { Globe } from 'lucide-react'
import {
  siDiscord,
  siFacebook,
  siGoogle,
  siInstagram,
  siShopee,
  siSoundcloud,
  siSpotify,
  siTelegram,
  siThreads,
  siTiktok,
  siTwitch,
  siX,
  siYoutube,
  siZalo,
  type SimpleIcon,
} from 'simple-icons'

/*
 * Icon thương hiệu từ simple-icons (CC0). Tên nền tảng do admin tự đặt nên khớp theo từ khoá, không phân biệt hoa thường.
 * Thứ tự quan trọng: "threads" trước "x", "youtube" trước "google".
 */
const BRANDS: [RegExp, SimpleIcon][] = [
  [/facebook|\bfb\b/i, siFacebook],
  [/tik\s*tok/i, siTiktok],
  [/youtube|\byt\b/i, siYoutube],
  [/instagram|\big\b/i, siInstagram],
  [/threads/i, siThreads],
  [/telegram/i, siTelegram],
  [/twitter|^x$|\bx\.com\b/i, siX],
  [/shopee/i, siShopee],
  [/zalo/i, siZalo],
  [/twitch/i, siTwitch],
  [/discord/i, siDiscord],
  [/spotify/i, siSpotify],
  [/soundcloud/i, siSoundcloud],
  [/google/i, siGoogle],
]

function brandOf(platform: string): SimpleIcon | undefined {
  return BRANDS.find(([re]) => re.test(platform.trim()))?.[1]
}

/** Ô vuông bo góc màu thương hiệu, glyph trắng: đọc được cả trên nền sáng lẫn thanh bên tối. */
export function PlatformIcon({ platform, size = 20, className = '' }: { platform: string; size?: number; className?: string }) {
  const brand = brandOf(platform)
  const glyph = Math.round(size * 0.6)
  return (
    <span
      aria-hidden
      className={`inline-flex shrink-0 items-center justify-center rounded-md ${brand ? '' : 'bg-stone-500'} ${className}`}
      style={{ width: size, height: size, ...(brand ? { backgroundColor: `#${brand.hex}` } : {}) }}
    >
      {brand ? (
        <svg viewBox="0 0 24 24" width={glyph} height={glyph} fill="#fff">
          <path d={brand.path} />
        </svg>
      ) : (
        <Globe size={glyph} strokeWidth={1.75} color="#fff" />
      )}
    </span>
  )
}
