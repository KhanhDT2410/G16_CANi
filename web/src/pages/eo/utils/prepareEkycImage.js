const MAX_UPLOAD_BYTES = 5 * 1024 * 1024;
const COMPRESSION_THRESHOLD = 1024 * 1024;
const MAX_EDGE = 2000;
const SUPPORTED_TYPES = ['image/jpeg', 'image/png', 'image/webp'];

export async function prepareEkycImage(file) {
  const hasKnownExtension = /\.(jpe?g|png|webp)$/i.test(file.name);
  const isUnspecifiedType = !file.type || file.type === 'application/octet-stream';
  if (!SUPPORTED_TYPES.includes(file.type) && !(isUnspecifiedType && hasKnownExtension)) {
    throw new Error('Vui lòng chọn ảnh JPG, PNG hoặc WebP để xác thực danh tính.');
  }
  if (file.size <= COMPRESSION_THRESHOLD) return file;

  let bitmap;
  try {
    bitmap = await createImageBitmap(file);
    const scale = Math.min(1, MAX_EDGE / Math.max(bitmap.width, bitmap.height));
    const canvas = document.createElement('canvas');
    canvas.width = Math.max(1, Math.round(bitmap.width * scale));
    canvas.height = Math.max(1, Math.round(bitmap.height * scale));
    const context = canvas.getContext('2d', { alpha: false });
    if (context) {
      context.fillStyle = '#fff';
      context.fillRect(0, 0, canvas.width, canvas.height);
      context.drawImage(bitmap, 0, 0, canvas.width, canvas.height);
      const encoded = await new Promise((resolve) => canvas.toBlob(resolve, 'image/jpeg', 0.88));
      if (encoded?.type === 'image/jpeg' && encoded.size > 0
          && encoded.size <= MAX_UPLOAD_BYTES && encoded.size < file.size) {
        return new File([encoded], file.name.replace(/\.[^.]+$/, '') + '.jpg', { type: 'image/jpeg' });
      }
    }
  } catch {
    // Use the original when this browser cannot decode or resize the image.
  } finally {
    bitmap?.close();
  }

  if (file.size > MAX_UPLOAD_BYTES) {
    throw new Error('Ảnh vượt quá 5 MB. Vui lòng chọn ảnh nhỏ hơn và bảo đảm chữ trên CCCD vẫn rõ.');
  }
  return file;
}
