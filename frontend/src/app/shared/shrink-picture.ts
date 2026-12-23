const JPEG_QUALITY = 0.85;

/** Which part of a picture to take, and how large it becomes. */
interface Part {
  readonly x: number;
  readonly y: number;
  readonly width: number;
  readonly height: number;
  readonly newWidth: number;
  readonly newHeight: number;
}

/**
 * Draws a picture again as a JPEG that is small enough to upload. This also drops hidden data of phone cameras, such
 * as the place where it was taken.
 */
export async function redrawPicture(
  file: Blob,
  choose: (width: number, height: number) => Part,
): Promise<Blob> {
  const image = await createImageBitmap(file);
  try {
    const part = choose(image.width, image.height);
    const canvas = document.createElement('canvas');
    canvas.width = part.newWidth;
    canvas.height = part.newHeight;
    const context = canvas.getContext('2d');
    if (!context) {
      throw new Error('Canvas is not available');
    }
    // JPEG has no transparency
    context.fillStyle = '#fff';
    context.fillRect(0, 0, part.newWidth, part.newHeight);
    context.drawImage(
      image,
      part.x,
      part.y,
      part.width,
      part.height,
      0,
      0,
      part.newWidth,
      part.newHeight,
    );
    return await new Promise<Blob>((resolve, reject) =>
      canvas.toBlob(
        (blob) => (blob ? resolve(blob) : reject(new Error('Picture could not be encoded'))),
        'image/jpeg',
        JPEG_QUALITY,
      ),
    );
  } finally {
    image.close();
  }
}

/** The whole picture, with no side longer than `longest` pixels. */
export function shrinkPicture(file: Blob, longest: number): Promise<Blob> {
  return redrawPicture(file, (width, height) => {
    const scale = Math.min(1, longest / Math.max(width, height));
    return {
      x: 0,
      y: 0,
      width,
      height,
      newWidth: Math.max(1, Math.round(width * scale)),
      newHeight: Math.max(1, Math.round(height * scale)),
    };
  });
}
