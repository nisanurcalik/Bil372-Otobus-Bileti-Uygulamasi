import { inject } from '@angular/core';
import { Routes } from '@angular/router';

import { misafirGuard, rolGuard } from './core/auth.guards';
import { AuthService } from './core/auth.service';
import { Panel } from './layout/panel';
import { GiseBiletIptal } from './pages/gise/bilet-iptal/bilet-iptal';
import { GiseBiletSatis } from './pages/gise/bilet-satis/bilet-satis';
import { GunlukSatislar } from './pages/gise/gunluk-satislar/gunluk-satislar';
import { Giris } from './pages/giris/giris';
import { Kayit } from './pages/kayit/kayit';
import { BiletDetay } from './pages/musteri/bilet-detay/bilet-detay';
import { Biletlerim } from './pages/musteri/biletlerim/biletlerim';
import { Profil } from './pages/profil/profil';
import { SeferArama } from './pages/sefer-arama/sefer-arama';
import { Yakinda } from './pages/yakinda/yakinda';
import { Guzergahlar } from './pages/yonetici/guzergahlar/guzergahlar';
import { Otobusler } from './pages/yonetici/otobusler/otobusler';
import { PersonelYonetimi } from './pages/yonetici/personel/personel';
import { Seferler } from './pages/yonetici/seferler/seferler';
import { Tanimlar } from './pages/yonetici/tanimlar/tanimlar';

/*Üç modül (müşteri, gişe, yönetici) aynı Panel iskeletini kullanır; menü data.menu'dan gelir.
Yeni bir ekran yapıldığında ilgili satırdaki Yakinda yerine o ekranın component'i yazılır.*/
export const routes: Routes = [
  // Kök adres: giriş yapılmışsa rolün ana sayfası, yapılmamışsa giriş sayfası
  { path: '', pathMatch: 'full', redirectTo: () => inject(AuthService).anaSayfa() },

  { path: 'giris', component: Giris, canActivate: [misafirGuard] },
  { path: 'kayit', component: Kayit, canActivate: [misafirGuard] },

  {
    path: 'musteri',
    component: Panel,
    canActivate: [rolGuard('MUSTERI')],
    data: {
      baslik: 'Müşteri',
      menu: [
        { etiket: 'Sefer Ara', yol: 'sefer-ara' },
        { etiket: 'Biletlerim', yol: 'biletlerim' },
        { etiket: 'Profil', yol: 'profil' },
      ],
    },
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'sefer-ara' },
      { path: 'sefer-ara', component: SeferArama },
      { path: 'biletlerim', component: Biletlerim },
      { path: 'biletlerim/:id', component: BiletDetay },
      { path: 'profil', component: Profil },
    ],
  },

  {
    path: 'gise',
    component: Panel,
    canActivate: [rolGuard('GISE_GOREVLISI')],
    data: {
      baslik: 'Gişe',
      menu: [
        { etiket: 'Bilet Satışı', yol: 'satis' },
        { etiket: 'Bilet İptali', yol: 'iptal' },
        { etiket: 'Günlük Satışlar', yol: 'gunluk-satislar' },
        { etiket: 'Profil', yol: 'profil' },
      ],
    },
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'satis' },
      { path: 'satis', component: GiseBiletSatis },
      { path: 'iptal', component: GiseBiletIptal },
      { path: 'gunluk-satislar', component: GunlukSatislar },
      { path: 'profil', component: Profil },
    ],
  },

  {
    path: 'yonetici',
    component: Panel,
    canActivate: [rolGuard('YONETICI')],
    data: {
      baslik: 'Yönetici',
      menu: [
        { etiket: 'Şehir / Terminal / Şube', yol: 'tanimlar' },
        { etiket: 'Otobüsler', yol: 'otobusler' },
        { etiket: 'Güzergahlar', yol: 'guzergahlar' },
        { etiket: 'Seferler', yol: 'seferler' },
        { etiket: 'Personel', yol: 'personel' },
        { etiket: 'Raporlar', yol: 'raporlar' },
        { etiket: 'Profil', yol: 'profil' },
      ],
    },
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'tanimlar' },
      { path: 'tanimlar', component: Tanimlar },
      { path: 'otobusler', component: Otobusler },
      { path: 'guzergahlar', component: Guzergahlar },
      { path: 'seferler', component: Seferler },
      { path: 'personel', component: PersonelYonetimi },
      { path: 'raporlar', component: Yakinda, data: { baslik: 'Raporlar' } },
      { path: 'profil', component: Profil },
    ],
  },

  { path: '**', redirectTo: '' },
];