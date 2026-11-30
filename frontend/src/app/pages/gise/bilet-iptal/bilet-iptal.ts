import { DatePipe } from '@angular/common';
import { Component, inject, signal } from '@angular/core';
import { FormsModule } from '@angular/forms';

import { hataMesaji } from '../../../core/api';
import { YON_ETIKETI } from '../../../core/bilet.service';
import { GiseService, GiseSiparis } from '../../../core/gise.service';
import { OnayService } from '../../../core/onay.service';
import { TlPipe } from '../../musteri/tl.pipe';

type AramaTipi = 'bilet' | 'siparis';

/*Gişe: bilet ya da sipariş numarasıyla bilet iptali.
İptal sipariş bazındadır (gidiş-dönüşte iki ayak, çok koltukta bütün koltuklar birlikte); süre kuralı backend'de
uygulanır. Yalnızca görevlinin şubesinde satılmış siparişler bulunur (Hafta 6 şube kısıtı); online ya da başka
şubenin siparişi için backend 404 döner. Yolcu TC'si maskeli gösterilir;
görevli kimliği karşıdan kontrol eder. Ödeme için iade kaydı tutulur, gerçek iade yapılmaz.*/
@Component({
  selector: 'app-gise-bilet-iptal',
  imports: [DatePipe, FormsModule, TlPipe],
  templateUrl: './bilet-iptal.html',
  styleUrls: ['../../yonetici/yonetim.scss', '../../musteri/bilet.scss'],
})
export class GiseBiletIptal {
  private api = inject(GiseService);
  private onay = inject(OnayService);

  protected readonly yonEtiketi = YON_ETIKETI;

  aramaTipi: AramaTipi = 'bilet';
  numara: number | null = null;

  siparis = signal<GiseSiparis | null>(null);
  araniyor = signal(false);
  iptalEdiliyor = signal(false);
  hata = signal<string | null>(null);
  basari = signal<string | null>(null);

  ara() {
    if (!this.numara) return;
    this.hata.set(null);
    this.basari.set(null);
    this.siparis.set(null);
    this.araniyor.set(true);
    const istek = this.aramaTipi === 'bilet' ? this.api.biletinSiparisi(this.numara) : this.api.siparis(this.numara);
    istek.subscribe({
      next: (s) => {
        this.siparis.set(s);
        this.araniyor.set(false);
      },
      error: (err) => {
        this.hata.set(hataMesaji(err));
        this.araniyor.set(false);
      },
    });
  }

  async iptalEt() {
    const s = this.siparis();
    if (!s) return;
    const aktif = s.biletler.filter((b) => b.biletDurumu === 'AKTIF').length;
    const kapsam =
      s.seyahatTipi === 'GIDIS_DONUS'
        ? `Gidiş-dönüş siparişi: gidiş ve dönüş biletleri birlikte (${aktif} bilet) iptal edilecek.`
        : `Sipariş #${s.siparisId} içindeki ${aktif} bilet iptal edilecek.`;
    const iade = s.odemeYontemi === 'NAKIT' ? 'nakit' : 'kredi kartına';
    const onay = await this.onay.sor(
      `${kapsam} Yolcuya ${new TlPipe().transform(s.odemeTutari)} ${iade} iade edilecek olarak kaydedilir. Bu işlem geri alınamaz.`,
      { baslik: 'Gişeden bilet iptali', onayEtiketi: 'İptal et' },
    );
    if (!onay) return;

    this.iptalEdiliyor.set(true);
    this.hata.set(null);
    this.api.iptal(s.siparisId).subscribe({
      next: (sonuc) => {
        this.iptalEdiliyor.set(false);
        this.basari.set(
          `Sipariş #${sonuc.siparisId} iptal edildi (${sonuc.iptalEdilenBilet} bilet). İade tutarı: ${new TlPipe().transform(sonuc.iadeTutari)}`,
        );
        this.api.siparis(s.siparisId).subscribe((guncel) => this.siparis.set(guncel));
      },
      error: (err) => {
        this.iptalEdiliyor.set(false);
        this.hata.set(hataMesaji(err));
      },
    });
  }
}
