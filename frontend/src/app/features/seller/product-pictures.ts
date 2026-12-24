import { computed, signal } from '@angular/core';
import { SellerProduct } from '../../core/api/api.models';
import { SellerApi } from '../../core/api/seller-api';
import { squarePicture } from './square-picture';

/** Chosen but not uploaded yet. */
interface NewPicture {
  readonly file: Blob;
  readonly url: string;
}

/** One of the pictures after the main one; without a file it is saved already. */
interface MorePicture {
  readonly file?: Blob;
  readonly url: string;
}

/** The pictures of a product while it is edited. They are uploaded when the product is saved. */
export class ProductPictures {
  /** Chosen but not uploaded yet. */
  private readonly main = signal<NewPicture | null>(null);
  private readonly savedMain = signal<string | null>(null);
  readonly mainUrl = computed(() => this.main()?.url ?? this.savedMain());
  private mainRemoved = false;
  /** Not saved yet, by option value. Null for a picture to take away. */
  private readonly optionEdits = signal<Readonly<Record<string, NewPicture | null>>>({});
  private readonly savedOptions = signal<Readonly<Record<string, string>>>({});
  private readonly more = signal<readonly MorePicture[]>([]);
  readonly moreUrls = computed(() => this.more().map((picture) => picture.url));
  /** Saved ones to delete. */
  private removed: readonly string[] = [];

  /** `failed` gets the message for the seller, or nothing when a new attempt starts. */
  constructor(private readonly failed: (message: string) => void) {}

  load(product: SellerProduct): void {
    this.savedMain.set(product.imageUrl);
    this.savedOptions.set(product.optionImageUrls);
    this.more.set(product.moreImageUrls.map((url) => ({ url })));
  }

  /** `optionValues` are those that have a picture of their own. */
  async save(api: SellerApi, productId: string, optionValues: readonly string[]): Promise<void> {
    const main = this.main();
    if (main || this.mainRemoved) {
      await api.setProductPicture(productId, main?.file ?? null);
    }
    await this.saveMore(api, productId);
    for (const [value, edit] of Object.entries(this.optionEdits())) {
      // The picture of a value that is gone is gone too
      if (optionValues.includes(value) && (edit || this.savedOptions()[value])) {
        await api.setOptionPicture(productId, value, edit?.file ?? null);
      }
    }
  }

  /** Gives the memory of the previews back. */
  release(): void {
    this.releaseMain();
    this.more().forEach(release);
    Object.values(this.optionEdits()).forEach(release);
  }

  async choose(file: File | undefined): Promise<void> {
    const picture = await this.open(file);
    if (picture) {
      this.releaseMain();
      this.main.set(picture);
    }
  }

  async add(files: readonly File[]): Promise<void> {
    for (const file of files) {
      const picture = await this.open(file);
      if (!picture) {
        return;
      }
      this.more.update((pictures) => [...pictures, picture]);
    }
  }

  remove(index: number): void {
    const picture = this.more()[index];
    if (!picture.file) {
      this.removed = [...this.removed, picture.url];
    }
    release(picture);
    this.more.update((pictures) => pictures.filter((_, i) => i !== index));
  }

  async chooseOption(value: string, file: File | undefined): Promise<void> {
    const picture = await this.open(file);
    if (picture) {
      this.editOption(value, picture);
    }
  }

  clearOption(value: string): void {
    this.editOption(value, null);
  }

  optionUrl(value: string): string | null {
    const edit = this.optionEdits()[value];
    return edit === undefined ? (this.savedOptions()[value] ?? null) : (edit?.url ?? null);
  }

  clear(): void {
    this.releaseMain();
    this.main.set(null);
    this.mainRemoved = this.savedMain() !== null;
    this.savedMain.set(null);
  }

  /** Remembers every finished step, so saving again after an error goes on where it stopped. */
  private async saveMore(api: SellerApi, productId: string): Promise<void> {
    for (const url of this.removed) {
      await api.removeProductPicture(productId, url);
      this.removed = this.removed.filter((other) => other !== url);
    }
    for (const picture of this.more()) {
      if (picture.file) {
        const { imageUrl } = await api.addProductPicture(productId, picture.file);
        release(picture);
        this.more.update((pictures) =>
          pictures.map((other) => (other === picture ? { url: imageUrl } : other)),
        );
      }
    }
  }

  /** Undefined without a file, and when it is not a picture. */
  private async open(file: File | undefined): Promise<NewPicture | undefined> {
    if (!file) {
      return undefined;
    }
    this.failed('');
    try {
      // Decoding decides, not file.type: browsers leave it empty for types that the system does not know
      const picture = await squarePicture(file);
      return { file: picture, url: URL.createObjectURL(picture) };
    } catch {
      this.failed($localize`เปิดรูปนี้ไม่ได้ กรุณาใช้ไฟล์ JPEG, PNG หรือ WebP`);
      return undefined;
    }
  }

  private editOption(value: string, picture: NewPicture | null): void {
    release(this.optionEdits()[value]);
    this.optionEdits.update((edits) => ({ ...edits, [value]: picture }));
  }

  private releaseMain(): void {
    release(this.main());
  }
}

/** Only chosen files have an address that takes memory. */
function release(picture: MorePicture | null | undefined): void {
  if (picture?.file) {
    URL.revokeObjectURL(picture.url);
  }
}
