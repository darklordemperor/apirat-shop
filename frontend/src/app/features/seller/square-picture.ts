import { redrawPicture } from '../../shared/shrink-picture';

/** Crops the middle of a picture to the square that product pages show. */
export function squarePicture(file: Blob): Promise<Blob> {
  return cropPicture(file, 800, 800);
}

/** Crops the middle of a picture to the wide one on top of a shop page. */
export function coverPicture(file: Blob): Promise<Blob> {
  return cropPicture(file, 1500, 500);
}

function cropPicture(file: Blob, newWidth: number, newHeight: number): Promise<Blob> {
  return redrawPicture(file, (fullWidth, fullHeight) => {
    const scale = Math.min(fullWidth / newWidth, fullHeight / newHeight);
    const width = newWidth * scale;
    const height = newHeight * scale;
    return {
      x: (fullWidth - width) / 2,
      y: (fullHeight - height) / 2,
      width,
      height,
      newWidth,
      newHeight,
    };
  });
}
