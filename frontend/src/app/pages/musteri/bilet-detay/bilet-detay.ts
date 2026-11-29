import { DatePipe } from '@angular/common';
import { Component, effect, inject, signal, untracked } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { map } from 'rxjs';

import { hataMesaji } from '../../../core/api';
import { BiletDetay as Detay, BiletService, YON_ETIKETI, dosyaIndir } from '../../../core/bilet.service';
import { OnayService } from '../../../core/onay.service';
import { TlPipe } from '../tl.pipe';

const tlYazisi = (tutar: number) => new TlPipe().transform(tutar);

/*Müşteri: bilet detayı (sefer, koltuk, yolcu, ödeme), PDF indirme, iptal ve değerlendirme.
Aynı siparişteki diğer biletler (gidiş-dönüş eşi, diğer koltuklar) altta listelenir.
Başka bir müşterinin bilet numarası girilirse backend 404 döner.
İptal sipariş bazındadır; süre kuralı backend'de uygulanır, ekrandaki iptalEdilebilir bilgisi de oradan gelir.
Değerlendirme yalnızca gerçekleşmiş (kalkmış, iptal edilmemiş) seferlerde gösterilir; tekrar gönderilirse güncellenir.*/
@Component({
  selector: 'app-bilet-detay',
  imports: [DatePipe, FormsModule, RouterLink, TlPipe],
  templateUrl: './bilet-detay.html',
  styleUrls: ['../../yonetici/yonetim.scss', '../bilet.scss'],
})
export class BiletDetay {
  private api = inject(BiletService);

  protected readonly yonEtiketi = YON_ETIKETI;

  bilet = signal<Detay | null>(null);
  yukleniyor = signal(true);
  hata = signal<string | null>(null);
  indiriliyor = signal(false);
  isleniyor = signal(false); // iptal / değerlendirme isteği sürüyor
  basari = signal<string | null>(null);

  // Değerlendirme formu
  protected readonly PUANLAR = [1, 2, 3, 4, 5];
  secilenPuan = signal<number | null>(null);
  yorum = '';

  private onay = inject(OnayService);

  // Aynı component içinde başka bilete geçilince (sipariş biletleri) yeniden yüklenir
  private id = toSignal(inject(ActivatedRoute).paramMap.pipe(map((p) => Number(p.get('id')))));

  constructor() {
    effect(() => {
      const id = this.id();
      if (id)
        untracked(() => {
          this.basari.set(null);
          this.yukle(id);
        });
    });
  }

  yukle(id: number) {
    this.yukleniyor.set(this.bilet()?.biletId !== id); // aynı bilet yenileniyorsa ekran boşaltılmaz
    this.hata.set(null);
    this.api.detay(id).subscribe({
      next: (b) => {
        this.bilet.set(b);
        this.secilenPuan.set(b.puan);
        this.yorum = b.yorum ?? '';
        this.yukleniyor.set(false);
      },
      error: (err) => {
        this.bilet.set(null);
        this.hata.set(hataMesaji(err));
        this.yukleniyor.set(false);
      },
    });
  }

  pdfIndir() {
    const id = this.id();
    if (!id) return;
    this.indiriliyor.set(true);
    this.api.pdf(id).subscribe({
      next: (blob) => {
        dosyaIndir(blob, `bilet-${id}.pdf`);
        this.indiriliyor.set(false);
      },
      error: (err) => {
        this.hata.set(hataMesaji(err));
        this.indiriliyor.set(false);
      },
    });
  }

  // Sipariş komple iptal edilir; gidiş-dönüş / çok koltuk ise kullanıcıya hepsinin iptal olacağı söylenir
  async iptalEt() {
    const b = this.bilet();
    if (!b) return;
    const biletSayisi = b.siparisBiletleri.length + 1;
    const kapsam =
      b.seyahatTipi === 'GIDIS_DONUS'
        ? `Gidiş-dönüş siparişi olduğu için gidiş ve dönüş biletleri birlikte (${biletSayisi} bilet) iptal edilecek.`
        : biletSayisi > 1
          ? `Sipariş #${b.siparisId} içindeki ${biletSayisi} biletin hepsi iptal edilecek.`
          : 'Bilet iptal edilecek.';
    const onay = await this.onay.sor(`${kapsam} Ödenen ${tlYazisi(b.odemeTutari)} için iade kaydı oluşturulur. Bu işlem geri alınamaz.`, {
      baslik: 'Bilet iptali',
      onayEtiketi: 'İptal et',
    });
    if (!onay) return;

    this.isleniyor.set(true);
    this.hata.set(null);
    this.api.iptal(b.biletId).subscribe({
      next: (s) => {
        this.isleniyor.set(false);
        this.basari.set(`${s.iptalEdilenBilet} bilet iptal edildi, ${tlYazisi(s.iadeTutari)} iade kaydı oluşturuldu.`);
        this.yukle(b.biletId);
      },
      error: (err) => {
        this.isleniyor.set(false);
        this.hata.set(hataMesaji(err));
      },
    });
  }

  degerlendir() {
    const b = this.bilet();
    const puan = this.secilenPuan();
    if (!b || !puan) return;
    this.isleniyor.set(true);
    this.hata.set(null);
    this.api.degerlendir(b.seferId, puan, this.yorum.trim()).subscribe({
      next: (d) => {
        this.isleniyor.set(false);
        this.bilet.set({ ...b, puan: d.puan, yorum: d.yorum });
        this.basari.set('Değerlendirmeniz kaydedildi. Teşekkürler!');
      },
      error: (err) => {
        this.isleniyor.set(false);
        this.hata.set(hataMesaji(err));
      },
    });
  }

  sure(dakika: number): string {
    const s = Math.floor(dakika / 60);
    const d = dakika % 60;
    return `${s} sa${d ? ` ${d} dk` : ''}`;
  }
}
