/** Côté long, en pixels. */
const COTE = 480;

export const estImage = (f: File) => /\.(png|jpe?g|webp|gif)$/i.test(f.name);

/** L'API n'a pas de bibliothèque d'image : la miniature se fait ici. null si l'image ne se lit pas. */
export async function faireMiniature(f: File, octetsMax: number): Promise<Blob | null> {
  try {
    const image = await createImageBitmap(f);
    const k = COTE / Math.max(image.width, image.height);
    const toile = document.createElement('canvas');
    toile.width = Math.max(1, Math.round(image.width * k));
    toile.height = Math.max(1, Math.round(image.height * k));
    const dessin = toile.getContext('2d')!;
    // Une petite texture s'agrandit : ses pixels restent nets.
    dessin.imageSmoothingEnabled = k < 1;
    dessin.imageSmoothingQuality = 'high';
    dessin.drawImage(image, 0, 0, toile.width, toile.height);
    image.close();
    // Safari n'écrit pas le WebP et rend un PNG, souvent trop lourd : le JPEG prend la suite.
    for (const [type, qualite] of [['image/webp', 0.85], ['image/webp', 0.6], ['image/jpeg', 0.7]] as const) {
      const b = await new Promise<Blob | null>((ok) => toile.toBlob(ok, type, qualite));
      if (b && b.size <= octetsMax) return b;
    }
  } catch {
    // Image abîmée ou trop grande pour le navigateur : la réalisation part sans miniature.
  }
  return null;
}
