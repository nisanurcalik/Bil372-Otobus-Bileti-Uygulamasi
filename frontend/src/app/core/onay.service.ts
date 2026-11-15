import { Injectable, signal } from '@angular/core';

export interface OnayIstegi {
  baslik: string;
  mesaj: string;
  onayEtiketi: string;
  coz: (sonuc: boolean) => void;
}

/*Tarayıcının confirm() penceresi yerine uygulamanın kendi onay kutusu.
Başlığı tarayıcıya göre değişmez ("Code", "localhost diyor ki" gibi) ve uygulama stiline uyar.
Kutu layout/onay-kutusu.ts içinde çizilir; Panel iskeletine bir kez eklenmiştir.

Kullanım:
  if (await this.onay.sor('"Ankara" şehri silinsin mi?')) { ... }*/
@Injectable({ providedIn: 'root' })
export class OnayService {
  private readonly aktif = signal<OnayIstegi | null>(null);
  readonly istek = this.aktif.asReadonly();

  sor(mesaj: string, secenekler: { baslik?: string; onayEtiketi?: string } = {}): Promise<boolean> {
    this.yanitla(false); // açık kalmış eski bir soru varsa "vazgeç" sayılır
    return new Promise<boolean>((coz) => {
      this.aktif.set({
        baslik: secenekler.baslik ?? 'Silme onayı',
        mesaj,
        onayEtiketi: secenekler.onayEtiketi ?? 'Sil',
        coz,
      });
    });
  }

  yanitla(sonuc: boolean): void {
    const istek = this.aktif();
    if (!istek) return;
    this.aktif.set(null);
    istek.coz(sonuc);
  }
}
