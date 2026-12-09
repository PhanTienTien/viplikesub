import { useEffect, useRef, type ImgHTMLAttributes } from 'react'

/**
 * Ảnh từ 1 Blob (VD ảnh cần đăng nhập, tải bằng fetch). URL `blob:` tạo và thu hồi theo vòng đời của chính ảnh
 * này, không để trong cache của TanStack Query: cache còn giữ khi component cũ đã thu hồi URL thì trang khác dùng
 * lại sẽ ra ảnh hỏng. CSP của Caddy phải cho `blob:` trong img-src.
 */
export function BlobImage({ blob, ...props }: { blob: Blob } & Omit<ImgHTMLAttributes<HTMLImageElement>, 'src'>) {
  const img = useRef<HTMLImageElement>(null)
  useEffect(() => {
    const url = URL.createObjectURL(blob)
    if (img.current) img.current.src = url
    return () => URL.revokeObjectURL(url)
  }, [blob])
  return <img ref={img} {...props} />
}
