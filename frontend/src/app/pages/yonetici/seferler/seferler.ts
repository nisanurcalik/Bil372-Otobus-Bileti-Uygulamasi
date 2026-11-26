import { Component, computed, inject, signal } from '@angular/core';
import { FormsModule, NgForm } from '@angular/forms';
import { forkJoin } from 'rxjs';

import { hataMesaji } from '../../../core/api';
import { OnayService } from '../../../core/onay.service';
import { Guzergah, Otobus, Personel, YoneticiService, YonetimSeferi } from '../../../core/yonetici.service';
import { TlPipe } from '../../musteri/tl.pipe';
import { sureYazisi } from '../guzergahlar/guzergahlar';

// Tarayıcının yerel saatine göre "2026-11-27" ve "2026-11-27T14:05"
function yerelTarih(d: Date): string {
  const iki = (n: number) => String(n).padStart(2, '0');
  return `${d.getFullYear()}-${iki(d.getMonth() + 1)}-${iki(d.getDate())}`;
}
function yerelTarihSaat(d: Date): string {
  const iki = (n: number) => String(n).padStart(2, '0');
  return `${yerelTarih(d)}T${iki(d.getHours())}:${iki(d.getMinutes())}`;
}

/*Yönetici: sefer planlama, şoför/muavin atama ve sefer iptali.
Liste seçilen günün seferlerini gösterir (isteğe bağlı güzergah filtresiyle).
Kurallar backend'dedir (SeferYonetimService): ileri tarih, otobüs/personel çakışması, 1–2 şoför.
Seferin otobüsü ve saati sonradan değişmez; yalnızca personel ataması değiştirilebilir.
İptalde o seferde bileti olan siparişler komple iptal edilip iade edilir.*/
@Component({
  selector: 'app-seferler',
  imports: [FormsModule, TlPipe],
  templateUrl: './seferler.html',
  styleUrls: ['../yonetim.scss', './seferler.scss'],
})
export class Seferler {
  private api = inject(YoneticiService);
  private onay = inject(OnayService);

  // Seçim listeleri (bir kez yüklenir)
  guzergahlar = signal<Guzergah[]>([]);
  otobusler = signal<Otobus[]>([]);
  soforler = signal<Personel[]>([]);
  muavinler = signal<Personel[]>([]);

  seferler = signal<YonetimSeferi[]>([]);
  yukleniyor = signal(true);
  gonderiliyor = signal(false);
  hata = signal<string | null>(null);
  basari = signal<string | null>(null);

  // Filtre
  tarih = yerelTarih(new Date());
  filtreGuzergahId: number | null = null;

  // Planlama formu
  formAcik = signal(false);
  guzergahId: number | null = null;
  otobusId: number | null = null;
  // Kalkış tarih + saat + dakika olarak ayrı alınır. datetime-local / time alanları tarayıcı diline göre
  // 12 saatlik (AM/PM) çıkabiliyor; "12:00" yazılıp AM kalınca sefer gece 00:00'a planlanıyordu.
  kalkisTarihi = '';
  kalkisSaat: number | null = null;
  kalkisDakika = 0;
  tabanFiyat: number | null = null;
  muavinId: number | null = null;
  sofor1Id: number | null = null;
  sofor2Id: number | null = null;

  // Satır içi atama düzenleme
  atamaSeferId = signal<number | null>(null);
  atamaMuavinId: number | null = null;
  atamaSofor1Id: number | null = null;
  atamaSofor2Id: number | null = null;

  aktifSayisi = computed(() => this.seferler().filter((s) => s.seferDurumu === 'AKTIF').length);

  protected readonly SAATLER = Array.from({ length: 24 }, (_, i) => i);
  protected readonly DAKIKALAR = Array.from({ length: 12 }, (_, i) => i * 5);
  protected iki = (n: number) => String(n).padStart(2, '0');
  protected sureYazisi = sureYazisi;

  constructor() {
    forkJoin({
      guzergahlar: this.api.guzergahlar(),
      otobusler: this.api.otobusler(),
      soforler: this.api.soforler(),
      muavinler: this.api.muavinler(),
    }).subscribe({
      next: (veri) => {
        this.guzergahlar.set(veri.guzergahlar);
        this.otobusler.set(veri.otobusler);
        this.soforler.set(veri.soforler);
        this.muavinler.set(veri.muavinler);
      },
      error: (err) => this.hata.set(hataMesaji(err)),
    });
    this.seferleriYukle();
  }

  seferleriYukle() {
    if (!this.tarih) return;
    this.yukleniyor.set(true);
    this.atamaSeferId.set(null);
    this.api.seferler(this.tarih, this.filtreGuzergahId).subscribe({
      next: (liste) => {
        this.seferler.set(liste);
        this.yukleniyor.set(false);
      },
      error: (err) => {
        this.hata.set(hataMesaji(err));
        this.yukleniyor.set(false);
      },
    });
  }

  gunKaydir(gun: number) {
    const d = new Date(`${this.tarih}T00:00`);
    d.setDate(d.getDate() + gun);
    this.tarih = yerelTarih(d);
    this.seferleriYukle();
  }

  bugun() {
    this.tarih = yerelTarih(new Date());
    this.seferleriYukle();
  }

  // ------------------------------------------------------------ Planlama

  formuAc() {
    this.mesajlariKapat();
    this.formAcik.set(true);
    if (!this.kalkisTarihi) {
      // Varsayılan: listede seçili günün 09:00'u (geçmişse yarın 09:00)
      const yarin = new Date();
      yarin.setDate(yarin.getDate() + 1);
      this.kalkisTarihi = new Date(`${this.tarih}T09:00`) > new Date() ? this.tarih : yerelTarih(yarin);
      this.kalkisSaat = 9;
      this.kalkisDakika = 0;
    }
  }

  bugununTarihi(): string {
    return yerelTarih(new Date());
  }

  // Backend'e giden değer: "2026-11-27T12:00"
  kalkisZamani(): string | null {
    if (!this.kalkisTarihi || this.kalkisSaat === null) return null;
    return `${this.kalkisTarihi}T${this.iki(this.kalkisSaat)}:${this.iki(this.kalkisDakika)}`;
  }

  gecmisKalkis(): boolean {
    const k = this.kalkisZamani();
    return k !== null && new Date(k) <= new Date();
  }

  // "27 Kasım 2026 Cuma 12:00" — kullanıcı kaydetmeden önce ne girdiğini açıkça görsün
  kalkisOzeti(): string | null {
    const k = this.kalkisZamani();
    if (!k) return null;
    const d = new Date(k);
    const gun = d.toLocaleDateString('tr-TR', { day: 'numeric', month: 'long', year: 'numeric', weekday: 'long' });
    return `${gun} ${this.iki(d.getHours())}:${this.iki(d.getMinutes())}`;
  }

  seciliGuzergah(): Guzergah | undefined {
    return this.guzergahlar().find((g) => g.guzergahId === this.guzergahId);
  }

  // Planlanan seferin tahmini varışı (yalnızca bilgi; asıl hesap backend'de)
  tahminiVaris(): string | null {
    const g = this.seciliGuzergah();
    const k = this.kalkisZamani();
    if (!g || !k) return null;
    const varis = new Date(new Date(k).getTime() + g.tahminiSure * 60_000);
    return `${this.tarihSaat(yerelTarihSaat(varis))}`;
  }

  ayniSofor(s1: number | null, s2: number | null): boolean {
    return s1 !== null && s1 === s2;
  }

  planla(form: NgForm) {
    this.mesajlariKapat();
    this.gonderiliyor.set(true);
    this.api
      .seferPlanla({
        guzergahId: this.guzergahId!,
        otobusId: this.otobusId!,
        kalkisZamani: this.kalkisZamani()!,
        tabanFiyat: this.tabanFiyat!,
        muavinId: this.muavinId!,
        sofor1Id: this.sofor1Id!,
        sofor2Id: this.sofor2Id,
      })
      .subscribe({
        next: (sefer) => {
          this.gonderiliyor.set(false);
          this.basari.set(`${sefer.guzergahAdi} seferi ${this.tarihSaat(sefer.kalkisZamani)} için planlandı`);
          form.resetForm();
          this.formuTemizle();
          // Listeyi yeni seferin gününe götür
          this.tarih = sefer.kalkisZamani.substring(0, 10);
          this.seferleriYukle();
        },
        error: (err) => {
          this.hata.set(hataMesaji(err));
          this.gonderiliyor.set(false);
        },
      });
  }

  vazgec(form: NgForm) {
    form.resetForm();
    this.formuTemizle();
  }

  private formuTemizle() {
    this.formAcik.set(false);
    this.guzergahId = null;
    this.otobusId = null;
    this.kalkisTarihi = '';
    this.kalkisSaat = null;
    this.kalkisDakika = 0;
    this.tabanFiyat = null;
    this.muavinId = null;
    this.sofor1Id = null;
    this.sofor2Id = null;
  }

  // ------------------------------------------------------------ Atama

  degistirilebilir(s: YonetimSeferi): boolean {
    return s.seferDurumu === 'AKTIF' && !s.kalkti;
  }

  atamaAc(s: YonetimSeferi) {
    this.mesajlariKapat();
    if (this.atamaSeferId() === s.seferId) {
      this.atamaSeferId.set(null);
      return;
    }
    this.atamaSeferId.set(s.seferId);
    this.atamaMuavinId = s.muavinId;
    this.atamaSofor1Id = s.sofor1Id;
    this.atamaSofor2Id = s.sofor2Id;
  }

  atamaKaydet(s: YonetimSeferi) {
    this.mesajlariKapat();
    this.gonderiliyor.set(true);
    this.api
      .atamaGuncelle(s.seferId, {
        muavinId: this.atamaMuavinId!,
        sofor1Id: this.atamaSofor1Id!,
        sofor2Id: this.atamaSofor2Id,
      })
      .subscribe({
        next: (guncel) => {
          this.gonderiliyor.set(false);
          this.basari.set(`${guncel.guzergahAdi} (${this.saat(guncel.kalkisZamani)}) personel ataması güncellendi`);
          this.seferler.update((liste) => liste.map((x) => (x.seferId === guncel.seferId ? guncel : x)));
          this.atamaSeferId.set(null);
        },
        error: (err) => {
          this.hata.set(hataMesaji(err));
          this.gonderiliyor.set(false);
        },
      });
  }

  // ------------------------------------------------------------ İptal

  async iptal(s: YonetimSeferi) {
    const biletNotu =
      s.satilanKoltuk > 0
        ? ` Bu seferde ${s.satilanKoltuk} satılmış bilet var; bu biletler iptal edilip ücretleri iade edilecek ` +
          `(gidiş-dönüş siparişlerde diğer yöndeki bilet de iptal edilir).`
        : ' Bu seferde satılmış bilet yok.';
    const onaylandi = await this.onay.sor(
      `${s.guzergahAdi} – ${this.tarihSaat(s.kalkisZamani)} seferi iptal edilsin mi?${biletNotu} Bu işlem geri alınamaz.`,
      { baslik: 'Sefer iptali', onayEtiketi: 'Seferi iptal et' },
    );
    if (!onaylandi) return;

    this.mesajlariKapat();
    this.api.seferIptal(s.seferId).subscribe({
      next: (sonuc) => {
        this.basari.set(
          sonuc.iptalEdilenBilet > 0
            ? `Sefer iptal edildi. ${sonuc.iadeEdilenSiparis} siparişteki ${sonuc.iptalEdilenBilet} bilet iptal edilip iade edildi.`
            : 'Sefer iptal edildi.',
        );
        this.seferleriYukle();
      },
      error: (err) => this.hata.set(hataMesaji(err)),
    });
  }

  // ------------------------------------------------------------ Gösterim

  // "2026-11-27T08:00:00" → "08:00"
  saat(isoTarih: string): string {
    return isoTarih.substring(11, 16);
  }

  // "2026-11-27T08:00:00" → "27.11.2026 08:00"
  tarihSaat(isoTarih: string): string {
    const [y, a, g] = isoTarih.substring(0, 10).split('-');
    return `${g}.${a}.${y} ${this.saat(isoTarih)}`;
  }

  // Varış ertesi güne sarkıyorsa "+1"
  gunFarki(s: YonetimSeferi): number {
    const k = new Date(s.kalkisZamani.substring(0, 10));
    const v = new Date(s.tahminiVaris.substring(0, 10));
    return Math.round((v.getTime() - k.getTime()) / 86_400_000);
  }

  doluluk(s: YonetimSeferi): number {
    return s.toplamKoltuk ? Math.round((s.satilanKoltuk / s.toplamKoltuk) * 100) : 0;
  }

  mesajlariKapat() {
    this.hata.set(null);
    this.basari.set(null);
  }
}
