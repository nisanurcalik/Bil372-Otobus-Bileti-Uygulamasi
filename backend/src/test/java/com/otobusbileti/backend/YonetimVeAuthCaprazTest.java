package com.otobusbileti.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadLocalRandom;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import com.otobusbileti.backend.dto.GirisIstegi;
import com.otobusbileti.backend.dto.GirisYaniti;
import com.otobusbileti.backend.dto.GuzergahIstegi;
import com.otobusbileti.backend.dto.GuzergahResponse;
import com.otobusbileti.backend.dto.KayitIstegi;
import com.otobusbileti.backend.dto.KoltukResponse;
import com.otobusbileti.backend.dto.KullaniciBilgisi;
import com.otobusbileti.backend.dto.OtobusIstegi;
import com.otobusbileti.backend.dto.OtobusResponse;
import com.otobusbileti.backend.dto.PersonelIstegi;
import com.otobusbileti.backend.dto.PersonelResponse;
import com.otobusbileti.backend.dto.ProfilIstegi;
import com.otobusbileti.backend.dto.SatinAlmaRequest;
import com.otobusbileti.backend.dto.SatinAlmaResponse;
import com.otobusbileti.backend.dto.SeferAtamaIstegi;
import com.otobusbileti.backend.dto.SeferIptalResponse;
import com.otobusbileti.backend.dto.SeferPlanIstegi;
import com.otobusbileti.backend.dto.SehirIstegi;
import com.otobusbileti.backend.dto.SehirResponse;
import com.otobusbileti.backend.dto.SifreDegistirmeIstegi;
import com.otobusbileti.backend.dto.SubeIstegi;
import com.otobusbileti.backend.dto.SubeResponse;
import com.otobusbileti.backend.dto.TerminalIstegi;
import com.otobusbileti.backend.dto.TerminalResponse;
import com.otobusbileti.backend.dto.YolcuBiletIstegi;
import com.otobusbileti.backend.dto.YonetimSeferResponse;
import com.otobusbileti.backend.service.AuthService;
import com.otobusbileti.backend.service.GuzergahService;
import com.otobusbileti.backend.service.OtobusService;
import com.otobusbileti.backend.service.PersonelService;
import com.otobusbileti.backend.service.SatinAlmaService;
import com.otobusbileti.backend.service.SeferYonetimService;
import com.otobusbileti.backend.service.TanimService;

/*Hafta 6 çapraz test (Yönetim ve Yetki Modülü):
  - AuthService: kayıt, benzersiz e-posta/TC, şoför/muavin giriş engeli, profil güncelleme & TC tek seferlik kuralı, şifre değişimi
  - TanimService: şehir -> terminal -> şube hiyerarşisi ve ON DELETE RESTRICT korumaları
  - OtobusService: plaka normalizasyonu, 2+1 / 2+2 otomatik koltuk üretimi, 3'ün katı kuralı, ON DELETE CASCADE & RESTRICT
  - GuzergahService: aynı terminal engeli, varsayılan ad üretimi, seferi olan güzergahta terminal kilidi & silme engeli
  - SeferYonetimService: otobüs/şoför/muavin zaman çakışması, eşzamanlı planlama kilidi, atama güncelleme, sefer iptalinde gidiş-dönüş komple iade
  - PersonelService: disjoint 3 tablo (kullanici -> personel -> alt sınıf) kaydı, otomatik sicil no, seferi olan personelin silinememesi
Test tüm verisini kendi üretir ve @AfterEach içinde temizler.*/
@SpringBootTest(properties = "spring.datasource.hikari.data-source-properties.prepareThreshold=0")
class YonetimVeAuthCaprazTest {

    @Autowired private JdbcTemplate jdbc;
    @Autowired private AuthService authService;
    @Autowired private TanimService tanimService;
    @Autowired private OtobusService otobusService;
    @Autowired private GuzergahService guzergahService;
    @Autowired private SeferYonetimService seferYonetimService;
    @Autowired private PersonelService personelService;
    @Autowired private SatinAlmaService satinAlmaService;

    private final List<Integer> testSeferleri = new ArrayList<>();
    private final List<Integer> testGuzergahlar = new ArrayList<>();
    private final List<Integer> testOtobusler = new ArrayList<>();
    private final List<Integer> testSubeler = new ArrayList<>();
    private final List<Integer> testTerminaller = new ArrayList<>();
    private final List<Integer> testSehirler = new ArrayList<>();
    private final List<Integer> testKullanicilar = new ArrayList<>();

    private Integer genelYoneticiId;
    private Integer mevcutSubeId;
    private Integer mevcutMusteriId;

    @BeforeEach
    void hazirlik() {
        // Test genel yöneticisi (seviye 2) oluştur
        genelYoneticiId = jdbc.queryForObject("""
                INSERT INTO kullanici (ad, soyad, eposta, sifre_hash, kullanici_tipi)
                VALUES ('Capraz', 'Yonetici', ?, 'kullanilmaz', 'PERSONEL')
                RETURNING kullanici_id
                """, Integer.class, "capraz.yon." + UUID.randomUUID() + "@test.local");
        testKullanicilar.add(genelYoneticiId);
        jdbc.update("""
                INSERT INTO personel (kullanici_id, sicil_no, ise_giris_tarihi, personel_tipi)
                VALUES (?, ?, CURRENT_DATE, 'YONETICI')
                """, genelYoneticiId, "CY" + genelYoneticiId);
        jdbc.update("INSERT INTO yonetici (kullanici_id, yetki_seviyesi) VALUES (?, 2)", genelYoneticiId);

        mevcutSubeId = jdbc.queryForObject("SELECT MIN(sube_id) FROM sube", Integer.class);
        mevcutMusteriId = jdbc.queryForObject("SELECT MIN(kullanici_id) FROM musteri", Integer.class);
    }

    @AfterEach
    void temizle() {
        Set<Integer> siparisler = new HashSet<>();
        for (Integer s : testSeferleri) {
            siparisler.addAll(jdbc.queryForList(
                    "SELECT DISTINCT siparis_id FROM bilet WHERE sefer_id = ?", Integer.class, s));
            jdbc.update("DELETE FROM degerlendirme WHERE sefer_id = ?", s);
            jdbc.update("DELETE FROM bilet WHERE sefer_id = ?", s);
        }
        for (Integer sp : siparisler) {
            jdbc.update("DELETE FROM bilet WHERE siparis_id = ?", sp);
            jdbc.update("DELETE FROM odeme WHERE siparis_id = ?", sp);
            jdbc.update("DELETE FROM siparis WHERE siparis_id = ?", sp);
        }
        for (Integer s : testSeferleri) {
            jdbc.update("DELETE FROM sefer WHERE sefer_id = ?", s);
        }
        testSeferleri.clear();

        for (Integer g : testGuzergahlar) {
            jdbc.update("DELETE FROM guzergah WHERE guzergah_id = ?", g);
        }
        testGuzergahlar.clear();

        for (Integer o : testOtobusler) {
            jdbc.update("DELETE FROM otobus WHERE otobus_id = ?", o);
        }
        testOtobusler.clear();

        for (Integer k : testKullanicilar) {
            jdbc.update("DELETE FROM kullanici WHERE kullanici_id = ?", k);
        }
        testKullanicilar.clear();

        for (Integer sb : testSubeler) {
            jdbc.update("DELETE FROM sube WHERE sube_id = ?", sb);
        }
        testSubeler.clear();

        for (Integer t : testTerminaller) {
            jdbc.update("DELETE FROM terminal WHERE terminal_id = ?", t);
        }
        testTerminaller.clear();

        for (Integer sh : testSehirler) {
            jdbc.update("DELETE FROM sehir WHERE sehir_id = ?", sh);
        }
        testSehirler.clear();
    }

    private static HttpStatus durum(ResponseStatusException e) {
        return HttpStatus.valueOf(e.getStatusCode().value());
    }

    private static String rastgeleTc() {
        long r = ThreadLocalRandom.current().nextLong(100_000_000L, 999_999_999L);
        return "96" + r;
    }

    private static String rastgelePlaka() {
        int num = ThreadLocalRandom.current().nextInt(1000, 9999);
        return "81 ZZZ " + num;
    }

    private static String rastgeleEposta(String onEk) {
        return onEk + "." + UUID.randomUUID().toString().substring(0, 8) + "@test.local";
    }

    private OtobusResponse testOtobus(String duzen, int koltukSayisi) {
        OtobusResponse o = otobusService.otobusEkle(
                new OtobusIstegi(rastgelePlaka(), "Mercedes Tourismo", duzen, koltukSayisi));
        testOtobusler.add(o.otobusId());
        return o;
    }

    private PersonelResponse testPersonel(String tip) {
        PersonelIstegi istek = switch (tip) {
            case "SOFOR" -> new PersonelIstegi("Test", "Sofor", rastgeleEposta("sofor"), "05321112233",
                    LocalDate.now(), "SOFOR", null, "D", "SRC" + ThreadLocalRandom.current().nextInt(10000, 99999), null, null);
            case "MUAVIN" -> new PersonelIstegi("Test", "Muavin", rastgeleEposta("muavin"), "05321112244",
                    LocalDate.now(), "MUAVIN", null, null, null, null, null);
            case "GISE_GOREVLISI" -> new PersonelIstegi("Test", "Gise", rastgeleEposta("gise"), "05321112255",
                    LocalDate.now(), "GISE_GOREVLISI", "Test1234!", null, null, mevcutSubeId, null);
            default -> throw new IllegalArgumentException(tip);
        };
        PersonelResponse p = personelService.personelEkle(istek, genelYoneticiId);
        testKullanicilar.add(p.kullaniciId());
        return p;
    }

    // ------------------------------------------------------------ 1) AuthService: kayıt, TC/profil, şifre

    @Test
    void auth_kayitBenzersizlik_profilTcKurali_veSifreDegistirme() {
        String eposta = rastgeleEposta("musteri");
        String tc = rastgeleTc();

        GirisYaniti kayit = authService.kayit(new KayitIstegi(
                "Ayse", "Demir", eposta, "IlkSifre1!", "05301112233", tc, "K"));
        Integer uid = kayit.kullanici().kullaniciId();
        testKullanicilar.add(uid);

        assertEquals("MUSTERI", kayit.kullanici().rol());
        assertEquals(tc.substring(0, 3) + "******" + tc.substring(9), kayit.kullanici().tcKimlikNo());

        // Aynı e-posta ile ikinci kayıt 409
        ResponseStatusException dupMail = assertThrows(ResponseStatusException.class,
                () -> authService.kayit(new KayitIstegi("Baska", "Kisi", eposta.toUpperCase(Locale.ROOT), "Sifre123!", "", rastgeleTc(), "E")));
        assertEquals(HttpStatus.CONFLICT, durum(dupMail));

        // Aynı TC ile ikinci kayıt 409
        ResponseStatusException dupTc = assertThrows(ResponseStatusException.class,
                () -> authService.kayit(new KayitIstegi("Baska", "Kisi", rastgeleEposta("m2"), "Sifre123!", "", tc, "E")));
        assertEquals(HttpStatus.CONFLICT, durum(dupTc));

        // Kayıtlı TC profilden değiştirilemez (400)
        ResponseStatusException tcDegistir = assertThrows(ResponseStatusException.class,
                () -> authService.profilGuncelle(uid, new ProfilIstegi("Ayse", "Yilmaz", "05309998877", rastgeleTc(), "K")));
        assertEquals(HttpStatus.BAD_REQUEST, durum(tcDegistir));

        // Ad/soyad/telefon güncellemesi başarılı
        KullaniciBilgisi guncel = authService.profilGuncelle(uid,
                new ProfilIstegi("Ayse", "Yilmaz", "05309998877", null, "K"));
        assertEquals("Yilmaz", guncel.soyad());
        assertEquals("05309998877", guncel.telefon());

        // Şifre değiştirme: yanlış mevcut şifre 400, aynı şifre 400, geçerli şifre -> yeni şifreyle giriş 200
        assertEquals(HttpStatus.BAD_REQUEST, durum(assertThrows(ResponseStatusException.class,
                () -> authService.sifreDegistir(uid, new SifreDegistirmeIstegi("Yanlis123!", "YeniSifre2!")))));
        assertEquals(HttpStatus.BAD_REQUEST, durum(assertThrows(ResponseStatusException.class,
                () -> authService.sifreDegistir(uid, new SifreDegistirmeIstegi("IlkSifre1!", "IlkSifre1!")))));

        authService.sifreDegistir(uid, new SifreDegistirmeIstegi("IlkSifre1!", "YeniSifre2!"));
        GirisYaniti yeniGiris = authService.giris(new GirisIstegi(eposta, "YeniSifre2!"));
        assertEquals(uid, yeniGiris.kullanici().kullaniciId());
    }

    @Test
    void auth_soforVeMuavinSistemeGirisYapamaz() {
        PersonelResponse sofor = testPersonel("SOFOR");
        // Şoförün şifresini bilerek güncelle ve giriş dene -> 403 FORBIDDEN (rol null)
        jdbc.update("UPDATE kullanici SET sifre_hash = (SELECT sifre_hash FROM kullanici WHERE eposta = 'yonetici@otobus.test') WHERE kullanici_id = ?",
                sofor.kullaniciId());

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> authService.giris(new GirisIstegi(sofor.eposta(), "Test1234!")));
        assertEquals(HttpStatus.FORBIDDEN, durum(ex));
    }

    // ------------------------------------------------------------ 2) TanimService: şehir -> terminal -> şube + RESTRICT

    @Test
    void tanimlar_hiyerarsiCrud_veAltKayitVarkenSilmeRestrict() {
        String ek = UUID.randomUUID().toString().substring(0, 6);
        SehirResponse sehir = tanimService.sehirEkle(new SehirIstegi("TestSehir-" + ek));
        testSehirler.add(sehir.sehirId());

        // Aynı şehir adı 409
        assertEquals(HttpStatus.CONFLICT, durum(assertThrows(ResponseStatusException.class,
                () -> tanimService.sehirEkle(new SehirIstegi("TestSehir-" + ek)))));

        TerminalResponse terminal = tanimService.terminalEkle(new TerminalIstegi(sehir.sehirId(), "Merkez Otogar " + ek));
        testTerminaller.add(terminal.terminalId());

        SubeResponse sube = tanimService.subeEkle(new SubeIstegi(terminal.terminalId(), "Gise 1 " + ek, "03121112233"));
        testSubeler.add(sube.subeId());

        // Altında terminal varken şehir silinemez (409)
        assertEquals(HttpStatus.CONFLICT, durum(assertThrows(ResponseStatusException.class,
                () -> tanimService.sehirSil(sehir.sehirId()))));

        // Altında şube varken terminal silinemez (409)
        assertEquals(HttpStatus.CONFLICT, durum(assertThrows(ResponseStatusException.class,
                () -> tanimService.terminalSil(terminal.terminalId()))));

        // Alttan üste doğru silindiğinde hepsi temiz silinir
        tanimService.subeSil(sube.subeId());
        testSubeler.remove(sube.subeId());
        tanimService.terminalSil(terminal.terminalId());
        testTerminaller.remove(terminal.terminalId());
        tanimService.sehirSil(sehir.sehirId());
        testSehirler.remove(sehir.sehirId());
    }

    // ------------------------------------------------------------ 3) OtobusService: plaka normalizasyonu, koltuk üretimi, silme

    @Test
    void otobus_plakaNormalizasyonu_koltukUretimi_veCascadeSilme() {
        // 2+1 düzende 3'ün katı olmayan koltuk sayısı 400
        assertEquals(HttpStatus.BAD_REQUEST, durum(assertThrows(ResponseStatusException.class,
                () -> otobusService.otobusEkle(new OtobusIstegi(rastgelePlaka(), "Setra", "2+1", 31)))));

        int num = ThreadLocalRandom.current().nextInt(1000, 9999);
        String hamPlaka = "06tst" + num;
        OtobusResponse otobus = otobusService.otobusEkle(new OtobusIstegi(hamPlaka, "Setra S516", "2+1", 12));
        testOtobusler.add(otobus.otobusId());

        // Plaka tek biçime dönüştürülür ve boşluklu tekrar girişi 409 alır
        assertEquals("06 TST " + num, otobus.plaka());
        assertEquals(HttpStatus.CONFLICT, durum(assertThrows(ResponseStatusException.class,
                () -> otobusService.otobusEkle(new OtobusIstegi("06  TST " + num, "Setra", "2+1", 12)))));

        // 2+1 kuralı: koltuk_no % 3 == 1 -> TEKLI, diğerleri CIFTLI
        List<KoltukResponse> koltuklar = otobusService.koltuklar(otobus.otobusId());
        assertEquals(12, koltuklar.size());
        assertEquals("TEKLI", koltuklar.get(0).koltukTipi());   // 1
        assertEquals("CIFTLI", koltuklar.get(1).koltukTipi());  // 2
        assertEquals("CIFTLI", koltuklar.get(2).koltukTipi());  // 3
        assertEquals("TEKLI", koltuklar.get(3).koltukTipi());   // 4

        // Seferi olmayan otobüs silinince koltuklar ON DELETE CASCADE ile gider
        otobusService.otobusSil(otobus.otobusId());
        testOtobusler.remove(otobus.otobusId());
        Integer kalanKoltuk = jdbc.queryForObject(
                "SELECT COUNT(*) FROM koltuk WHERE otobus_id = ?", Integer.class, otobus.otobusId());
        assertEquals(0, kalanKoltuk);
    }

    // ------------------------------------------------------------ 4) GuzergahService + SeferYonetimService: çakışma, atama, sefer iptali

    @Test
    void guzergahVeSeferYonetimi_cakismaKontrolu_terminalKilidi_veSeferIptalindeKompleIade() {
        List<Integer> terminaller = jdbc.queryForList(
                "SELECT terminal_id FROM terminal ORDER BY terminal_id LIMIT 3", Integer.class);
        Integer t1 = terminaller.get(0);
        Integer t2 = terminaller.get(1);
        Integer t3 = terminaller.get(2);

        // Aynı kalkış/varış terminali 400
        assertEquals(HttpStatus.BAD_REQUEST, durum(assertThrows(ResponseStatusException.class,
                () -> guzergahService.guzergahEkle(new GuzergahIstegi("", t1, t1, 120, 100)))));

        // Ad boş bırakılırsa otomatik "Kalkış - Varış" üretilir
        GuzergahResponse gGidis = guzergahService.guzergahEkle(new GuzergahIstegi("  ", t1, t2, 180, 250));
        testGuzergahlar.add(gGidis.guzergahId());
        assertTrue(gGidis.guzergahAdi().contains(" - "));

        GuzergahResponse gDonus = guzergahService.guzergahEkle(new GuzergahIstegi("Capraz Donus", t2, t1, 180, 250));
        testGuzergahlar.add(gDonus.guzergahId());

        OtobusResponse otobus1 = testOtobus("2+1", 12);
        OtobusResponse otobus2 = testOtobus("2+2", 16);
        PersonelResponse muavin1 = testPersonel("MUAVIN");
        PersonelResponse muavin2 = testPersonel("MUAVIN");
        PersonelResponse sofor1 = testPersonel("SOFOR");
        PersonelResponse sofor2 = testPersonel("SOFOR");

        LocalDateTime kalkis = LocalDateTime.now().plusDays(200).withHour(10).withMinute(0).withSecond(0).withNano(0);

        // Geçmiş tarihli sefer 400, aynı şoför 1 ve 2 olarak 400
        assertEquals(HttpStatus.BAD_REQUEST, durum(assertThrows(ResponseStatusException.class,
                () -> seferYonetimService.seferPlanla(new SeferPlanIstegi(
                        gGidis.guzergahId(), otobus1.otobusId(), LocalDateTime.now().minusHours(2),
                        new BigDecimal("300"), muavin1.kullaniciId(), sofor1.kullaniciId(), null)))));
        assertEquals(HttpStatus.BAD_REQUEST, durum(assertThrows(ResponseStatusException.class,
                () -> seferYonetimService.seferPlanla(new SeferPlanIstegi(
                        gGidis.guzergahId(), otobus1.otobusId(), kalkis,
                        new BigDecimal("300"), muavin1.kullaniciId(), sofor1.kullaniciId(), sofor1.kullaniciId())))));

        // Geçerli gidiş seferi planla (10:00 - 13:00)
        YonetimSeferResponse sGidis = seferYonetimService.seferPlanla(new SeferPlanIstegi(
                gGidis.guzergahId(), otobus1.otobusId(), kalkis,
                new BigDecimal("300"), muavin1.kullaniciId(), sofor1.kullaniciId(), null));
        testSeferleri.add(sGidis.seferId());

        // Seferi olan güzergahın terminali değiştirilemez (409), ama süresi/adı güncellenebilir
        assertEquals(HttpStatus.CONFLICT, durum(assertThrows(ResponseStatusException.class,
                () -> guzergahService.guzergahGuncelle(gGidis.guzergahId(),
                        new GuzergahIstegi("Yeni Ad", t1, t3, 180, 250)))));
        GuzergahResponse guncelGuz = guzergahService.guzergahGuncelle(gGidis.guzergahId(),
                new GuzergahIstegi("Guncel Capraz Hat", t1, t2, 180, 260));
        assertEquals("Guncel Capraz Hat", guncelGuz.guzergahAdi());

        // Seferi olan otobüs, güzergah ve şoför/muavin silinemez (409 RESTRICT)
        assertEquals(HttpStatus.CONFLICT, durum(assertThrows(ResponseStatusException.class,
                () -> otobusService.otobusSil(otobus1.otobusId()))));
        assertEquals(HttpStatus.CONFLICT, durum(assertThrows(ResponseStatusException.class,
                () -> guzergahService.guzergahSil(gGidis.guzergahId()))));
        assertEquals(HttpStatus.CONFLICT, durum(assertThrows(ResponseStatusException.class,
                () -> personelService.personelSil(sofor1.kullaniciId(), genelYoneticiId))));
        assertEquals(HttpStatus.CONFLICT, durum(assertThrows(ResponseStatusException.class,
                () -> personelService.personelSil(muavin1.kullaniciId(), genelYoneticiId))));

        // Çakışma kontrolü: 11:00'de (10:00-13:00 aralığıyla kesişiyor) aynı otobüs/şoför/muavin 409 verir
        LocalDateTime cakisanSaat = kalkis.plusHours(1);
        assertEquals(HttpStatus.CONFLICT, durum(assertThrows(ResponseStatusException.class,
                () -> seferYonetimService.seferPlanla(new SeferPlanIstegi(
                        gDonus.guzergahId(), otobus1.otobusId(), cakisanSaat,
                        new BigDecimal("300"), muavin2.kullaniciId(), sofor2.kullaniciId(), null)))));
        assertEquals(HttpStatus.CONFLICT, durum(assertThrows(ResponseStatusException.class,
                () -> seferYonetimService.seferPlanla(new SeferPlanIstegi(
                        gDonus.guzergahId(), otobus2.otobusId(), cakisanSaat,
                        new BigDecimal("300"), muavin1.kullaniciId(), sofor2.kullaniciId(), null)))));
        assertEquals(HttpStatus.CONFLICT, durum(assertThrows(ResponseStatusException.class,
                () -> seferYonetimService.seferPlanla(new SeferPlanIstegi(
                        gDonus.guzergahId(), otobus2.otobusId(), cakisanSaat,
                        new BigDecimal("300"), muavin2.kullaniciId(), sofor1.kullaniciId(), null)))));

        // Atama güncelleme: 2. şoför ekle
        YonetimSeferResponse atamali = seferYonetimService.atamaGuncelle(sGidis.seferId(),
                new SeferAtamaIstegi(muavin2.kullaniciId(), sofor1.kullaniciId(), sofor2.kullaniciId()));
        assertEquals(muavin2.kullaniciId(), atamali.muavinId());
        assertEquals(sofor2.kullaniciId(), atamali.sofor2Id());

        // Dönüş seferi planla (3 gün sonra) ve gidiş-dönüş bilet sat
        YonetimSeferResponse sDonus = seferYonetimService.seferPlanla(new SeferPlanIstegi(
                gDonus.guzergahId(), otobus1.otobusId(), kalkis.plusDays(3),
                new BigDecimal("320"), muavin1.kullaniciId(), sofor1.kullaniciId(), null));
        testSeferleri.add(sDonus.seferId());

        SatinAlmaResponse satis = satinAlmaService.biletSatinAl(mevcutMusteriId, new SatinAlmaRequest(
                sGidis.seferId().longValue(), "KREDI_KARTI",
                List.of(new YolcuBiletIstegi(1, "Sefer Iptal Yolcu", "99999999701", "K")),
                sDonus.seferId().longValue(),
                List.of(new YolcuBiletIstegi(1, "Sefer Iptal Yolcu", "99999999701", "K")),
                null
        ));

        // Yönetici gidiş seferini iptal edince gidiş-dönüş siparişindeki İKİ bilet de iptal + ödeme IADE_EDILDI olur
        SeferIptalResponse iptal = seferYonetimService.seferIptal(sGidis.seferId());
        assertEquals(2, iptal.iptalEdilenBilet());
        assertEquals(1, iptal.iadeEdilenSiparis());

        Map<String, Object> db = jdbc.queryForMap("""
                SELECT sp.siparis_durumu, sp.iptal_tarihi, od.odeme_durumu, od.iade_tarihi,
                       (SELECT COUNT(*) FROM bilet b WHERE b.siparis_id = sp.siparis_id AND b.bilet_durumu = 'AKTIF') AS aktif
                FROM siparis sp
                JOIN odeme od ON od.siparis_id = sp.siparis_id
                WHERE sp.siparis_id = ?
                """, satis.siparisId());
        assertEquals("IPTAL", db.get("siparis_durumu"));
        assertEquals("IADE_EDILDI", db.get("odeme_durumu"));
        assertEquals(0L, ((Number) db.get("aktif")).longValue());
        assertNotNull(db.get("iptal_tarihi"));
        assertNotNull(db.get("iade_tarihi"));
    }

    // ------------------------------------------------------------ 5) Eşzamanlı sefer planlama (FOR UPDATE kilidi)

    @Test
    void seferPlanlama_ayniOtobusEszamanliPlanlaninca_yalnizcaBiriBasarili() throws Exception {
        OtobusResponse otobus = testOtobus("2+1", 12);
        PersonelResponse m1 = testPersonel("MUAVIN");
        PersonelResponse m2 = testPersonel("MUAVIN");
        PersonelResponse s1 = testPersonel("SOFOR");
        PersonelResponse s2 = testPersonel("SOFOR");
        Integer guzergahId = jdbc.queryForObject("SELECT MIN(guzergah_id) FROM guzergah", Integer.class);
        LocalDateTime kalkis = LocalDateTime.now().plusDays(210).withHour(14).withMinute(0).withSecond(0).withNano(0);

        CountDownLatch basla = new CountDownLatch(1);
        List<YonetimSeferResponse> basarili = Collections.synchronizedList(new ArrayList<>());
        List<Throwable> hatalar = Collections.synchronizedList(new ArrayList<>());

        Runnable plan1 = () -> {
            try {
                basla.await();
                YonetimSeferResponse r = seferYonetimService.seferPlanla(new SeferPlanIstegi(
                        guzergahId, otobus.otobusId(), kalkis, new BigDecimal("250"), m1.kullaniciId(), s1.kullaniciId(), null));
                basarili.add(r);
            } catch (Throwable t) {
                hatalar.add(t);
            }
        };

        Runnable plan2 = () -> {
            try {
                basla.await();
                YonetimSeferResponse r = seferYonetimService.seferPlanla(new SeferPlanIstegi(
                        guzergahId, otobus.otobusId(), kalkis.plusMinutes(30), new BigDecimal("250"), m2.kullaniciId(), s2.kullaniciId(), null));
                basarili.add(r);
            } catch (Throwable t) {
                hatalar.add(t);
            }
        };

        ExecutorService havuz = Executors.newFixedThreadPool(2);
        try {
            Future<?> f1 = havuz.submit(plan1);
            Future<?> f2 = havuz.submit(plan2);
            basla.countDown();
            f1.get();
            f2.get();
        } finally {
            havuz.shutdown();
        }

        basarili.forEach(r -> testSeferleri.add(r.seferId()));
        assertEquals(1, basarili.size(), "Aynı otobüse çakışan saatte yalnızca 1 sefer planlanabilmeli");
        assertEquals(1, hatalar.size());
        assertTrue(hatalar.get(0) instanceof ResponseStatusException);
        assertEquals(HttpStatus.CONFLICT, durum((ResponseStatusException) hatalar.get(0)));
    }

    // ------------------------------------------------------------ 6) PersonelService: 3 tablo hiyerarşi ve sicil no

    @Test
    void personel_ucTabloSpecialization_otomatikSicilNo_veCascadeSilme() {
        PersonelResponse gise = testPersonel("GISE_GOREVLISI");
        assertEquals("P" + String.format("%04d", gise.kullaniciId()), gise.sicilNo());
        assertEquals(mevcutSubeId, gise.subeId());

        // 3 tabloda da kayıt oluşmuş olmalı
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM kullanici WHERE kullanici_id = ? AND kullanici_tipi = 'PERSONEL'",
                Integer.class, gise.kullaniciId()));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM personel WHERE kullanici_id = ? AND personel_tipi = 'GISE_GOREVLISI'",
                Integer.class, gise.kullaniciId()));
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM gise_gorevlisi WHERE kullanici_id = ? AND sube_id = ?",
                Integer.class, gise.kullaniciId(), mevcutSubeId));

        // Gişe görevlisi için şifre eksikse 400
        assertEquals(HttpStatus.BAD_REQUEST, durum(assertThrows(ResponseStatusException.class,
                () -> personelService.personelEkle(new PersonelIstegi(
                        "Kisa", "Sifre", rastgeleEposta("kisa"), "", LocalDate.now(),
                        "GISE_GOREVLISI", "123", null, null, mevcutSubeId, null), genelYoneticiId))));

        // Silme ON DELETE CASCADE ile alt tabloları da siler
        personelService.personelSil(gise.kullaniciId(), genelYoneticiId);
        testKullanicilar.remove(gise.kullaniciId());
        assertEquals(0, jdbc.queryForObject(
                "SELECT COUNT(*) FROM gise_gorevlisi WHERE kullanici_id = ?", Integer.class, gise.kullaniciId()));
    }
}
