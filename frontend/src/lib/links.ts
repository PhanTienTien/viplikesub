/*
 * Hướng dẫn nhập link ở form đặt đơn. Server mới là nơi chuẩn hoá thật (OrderLinks.java); ở đây chỉ để khách thấy trước.
 */

const VIDEO_ID = /^[A-Za-z0-9_-]{11}$/

function parse(link: string): URL | null {
  try {
    const u = new URL(link.trim())
    return u.protocol === 'http:' || u.protocol === 'https:' ? u : null
  } catch {
    return null
  }
}

/** Giống OrderLinks.normalize: youtu.be/ID và (www.|m.)youtube.com/watch?v=ID → https://www.youtube.com/watch?v=ID. */
export function normalizeYoutube(link: string): string | null {
  const u = parse(link)
  if (!u) return null
  const host = u.hostname.toLowerCase()
  let id: string | null = null
  if (host === 'youtu.be' || host === 'www.youtu.be') {
    id = u.pathname.replace(/^\//, '').replace(/\/$/, '')
  } else if (['youtube.com', 'www.youtube.com', 'm.youtube.com'].includes(host) && (u.pathname === '/watch' || u.pathname === '/watch/')) {
    id = u.searchParams.get('v')
  }
  return id && VIDEO_ID.test(id) ? `https://www.youtube.com/watch?v=${id}` : null
}

/** Link chia sẻ Facebook (facebook.com/share/..., fb.watch/...): là link chuyển hướng, nên mở ra và copy link gốc. */
export function isFacebookShareLink(link: string): boolean {
  const u = parse(link)
  if (!u) return false
  const host = u.hostname.toLowerCase()
  if (host === 'fb.watch' || host === 'www.fb.watch') return true
  return /(^|\.)facebook\.com$/.test(host) && u.pathname.startsWith('/share/')
}

interface LinkGuide {
  hint: string
  example: string
}

/** Tên nền tảng do admin đặt nên khớp theo từ khoá, giống PlatformIcon. */
const GUIDES: [RegExp, LinkGuide][] = [
  [/youtube|\byt\b/i, { hint: 'Dán link video YouTube, để chế độ công khai', example: 'https://www.youtube.com/watch?v=…' }],
  [/facebook|\bfb\b/i, { hint: 'Dán link gốc của bài viết, video hoặc reel Facebook, để chế độ công khai', example: 'https://www.facebook.com/reel/…' }],
  [/tik\s*tok/i, { hint: 'Dán link video TikTok, tài khoản để công khai', example: 'https://www.tiktok.com/@ten/video/…' }],
  [/instagram|\big\b/i, { hint: 'Dán link bài viết hoặc reel Instagram, tài khoản để công khai', example: 'https://www.instagram.com/reel/…' }],
]

const DEFAULT_GUIDE: LinkGuide = { hint: 'Dán link đầy đủ của bài viết hoặc video, để chế độ công khai', example: 'https://…' }

export function linkGuide(platform: string): LinkGuide {
  return GUIDES.find(([re]) => re.test(platform))?.[1] ?? DEFAULT_GUIDE
}
