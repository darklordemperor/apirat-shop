import { redrawPicture } from '../../shared/shrink-picture';

const SIZE = 800;

/** Crops the middle of a picture to the square that product pages show. */
export function squarePicture(file: Blob): Promise<Blob> {
  return redrawPicture(file, (width, height) => {
    const side = Math.min(width, height);
    return {
      x: (width - side) / 2,
      y: (height - side) / 2,
      width: side,
      height: side,
      newWidth: SIZE,
      newHeight: SIZE,
    };
  });
}
