package com.otobusbileti.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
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

import com.otobusbileti.backend.dto.BiletDetay;
import com.otobusbileti.backend.dto.BiletOzeti;
import com.otobusbileti.backend.dto.DegerlendirmeIstegi;
import com.otobusbileti.backend.dto.DegerlendirmeResponse;
import com.otobusbileti.backend.dto.GirisYaniti;
import com.otobusbileti.backend.dto.GiseDtolari.GunlukSatis;
import com.otobusbileti.backend.dto.GiseDtolari.Siparis;
import com.otobusbileti.backend.dto.IptalSonucu;
import com.otobusbileti.backend.dto.KayitIstegi;
import com.otobusbileti.backend.dto.SatinAlmaRequest;
import com.otobusbileti.backend.dto.SatinAlmaResponse;
import com.otobusbileti.backend.dto.SeferAramaResponse;
import com.otobusbileti.backend.dto.SeferKoltukResponse;
import com.otobusbileti.backend.dto.YolcuBiletIstegi;
import com.otobusbileti.backend.service.AuthService;
import com.otobusbileti.backend.service.BiletPdfService;
import com.otobusbileti.backend.service.BiletService;
import com.otobusbileti.backend.service.DegerlendirmeService;
import com.otobusbileti.backend.service.GiseService;
import com.otobusbileti.backend.service.SatinAlmaService;
import com.otobusbileti.backend.service.SeferService;

/*Hafta 6: Uçtan uca entegrasyon ve çapraz modül senaryoları.
  1) ara -> koltuk seç -> satın al -> Biletlerim/detay/PDF -> iptal et -> koltuk geri açıldı
  2) ara -> al -> yolculuk tamamlanınca değerlendir -> rapor view'ında görünmesi
  3) Müşteri online alınca gişede anında dolu görünmesi ve 409 çakışma koruması
  4) Gişeden misafir & kayıtlı üye satışı -> günlük satış listesi -> gişeden iptal -> koltuğun müşteriye açılması
  5) Gidiş-dönüş rollback (dönüş koltuğu doluysa gidiş bileti ve siparişin tamamen geri alınması)
  6) Gidiş-dönüş eşzamanlı satın alma (deadlock olmadan kilit sırası ve atomik rollback)
  7) Online satışta NAKIT ödeme engeli ve Europe/Istanbul sipariş zamanı tutarlılığı
Test kendi seferlerini ve test kullanıcılarını oluşturur, @AfterEach içinde temizler.*/
@SpringBootTest(properties = "spring.datasource.hikari.data-source-properties.prepareThreshold=0")
class UctanUcaEntegrasyonTest {

    private static final String YOLCU_TC_1 = "99999999801";
    private static final String YOLCU_TC_2 = "99999999802";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private SeferService seferService;
    @Autowired private SatinAlmaService satinAlmaService;
    @Autowired private BiletService biletService;
    @Autowired private BiletPdfService pdfService;
    @Autowired private DegerlendirmeService degerlendirmeService;
    @Autowired private GiseService giseService;
    @Autowired private AuthService authService;

    private final List<Integer> testSeferleri = new ArrayList<>();
    private final List<Integer> testKullanicilar = new ArrayList<>();

    private Integer musteri1;
    private Integer musteri2;
    private Integer gorevli;
    private Integer otobusId;
    private Integer otobusKoltukSayisi;
    private Integer gidisGuzergahId;
    private Integer donusGuzergahId;
    private Integer gidisTahminiSure;
    private Integer kalkisSehirId;
    private Integer varisSehirId;

    @BeforeEach
    void hazirlik() {
        List<Integer> musteriler = jdbc.queryForList(
                "SELECT kullanici_id FROM musteri ORDER BY kullanici_id LIMIT 2", Integer.class);
        musteri1 = musteriler.get(0);
        musteri2 = musteriler.get(1);

        gorevli = jdbc.queryForObject("SELECT MIN(kullanici_id) FROM gise_gorevlisi", Integer.class);

        otobusId = jdbc.queryForObject("SELECT MIN(otobus_id) FROM otobus", Integer.class);
        otobusKoltukSayisi = jdbc.queryForObject(
                "SELECT COUNT(*) FROM koltuk WHERE otobus_id = ?", Integer.class, otobusId);

        // Karşılıklı iki güzergah (A->B ve B->A) bul
        Map<String, Object> cift = jdbc.queryForMap("""
                SELECT g1.guzergah_id AS gidis_id,
                       g1.tahmini_sure AS gidis_sure,
                       g2.guzergah_id AS donus_id,
                       kt1.sehir_id AS sehir_a,
                       vt1.sehir_id AS sehir_b
                FROM guzergah g1
                JOIN terminal kt1 ON kt1.terminal_id = g1.kalkis_terminal_id
                JOIN terminal vt1 ON vt1.terminal_id = g1.varis_terminal_id
                JOIN guzergah g2 ON g2.guzergah_id <> g1.guzergah_id
                JOIN terminal kt2 ON kt2.terminal_id = g2.kalkis_terminal_id
                JOIN terminal vt2 ON vt2.terminal_id = g2.varis_terminal_id
                WHERE kt2.sehir_id = vt1.sehir_id AND vt2.sehir_id = kt1.sehir_id
                ORDER BY g1.guzergah_id, g2.guzergah_id
                LIMIT 1
                """);
        gidisGuzergahId = ((Number) cift.get("gidis_id")).intValue();
        gidisTahminiSure = ((Number) cift.get("gidis_sure")).intValue();
        donusGuzergahId = ((Number) cift.get("donus_id")).intValue();
        kalkisSehirId = ((Number) cift.get("sehir_a")).intValue();
        varisSehirId = ((Number) cift.get("sehir_b")).intValue();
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

        for (Integer k : testKullanicilar) {
            jdbc.update("DELETE FROM kullanici WHERE kullanici_id = ?", k);
        }
        testKullanicilar.clear();
    }

    // Seed aralığının (+45 gün) dışında izole bir sefer oluşturur
    private Integer seferOlustur(Integer guzergahId, String aralik, int tabanFiyat) {
        Integer id = jdbc.queryForObject("""
                INSERT INTO sefer (guzergah_id, otobus_id, muavin_id, kalkis_zamani, taban_fiyat)
                SELECT ?, ?, (SELECT MIN(kullanici_id) FROM muavin),
                       date_trunc('minute', now() AT TIME ZONE 'Europe/Istanbul') + ?::interval, ?
                RETURNING sefer_id
                """, Integer.class, guzergahId, otobusId, aralik, tabanFiyat);
        testSeferleri.add(id);
        return id;
    }

    private LocalDate seferTarihi(Integer seferId) {
        return jdbc.queryForObject(
                "SELECT kalkis_zamani::date FROM sefer WHERE sefer_id = ?", LocalDate.class, seferId);
    }

    private boolean koltukDoluMu(Integer seferId, int koltukNo) {
        return seferService.seferKoltuklariniGetir(seferId.longValue()).stream()
                .filter(k -> k.koltukNo() == koltukNo)
                .findFirst()
                .orElseThrow()
                .dolu();
    }

    private String rastgeleTc() {
        long rastgele = ThreadLocalRandom.current().nextLong(100_000_000L, 999_999_999L);
        return "97" + rastgele;
    }

    // ------------------------------------------------------------ 1) Uçtan uca: ara -> al -> detay/PDF -> iptal -> koltuk açılır

    @Test
    void uctanUca_ara_satinAl_biletlerimDetayPdf_iptalEt_koltukGeriAcilir() {
        Integer seferId = seferOlustur(gidisGuzergahId, "180 days", 350);
        LocalDate tarih = seferTarihi(seferId);

        // 1) Sefer ara: gerçek tahminiSureDakika ve boş koltuk sayısı döner
        List<SeferAramaResponse> bulunanlar = seferService.seferAra(kalkisSehirId, varisSehirId, tarih);
        SeferAramaResponse sefer = bulunanlar.stream()
                .filter(s -> s.getSeferId().equals(seferId.longValue()))
                .findFirst()
                .orElseThrow();
        assertEquals(gidisTahminiSure, sefer.getTahminiSureDakika(), "Gerçek güzergah tahmini süresi dönmeli");
        assertEquals(otobusKoltukSayisi, sefer.getBosKoltukSayisi());

        // 2) Online satın alma (2 koltuk, KREDI_KARTI)
        SatinAlmaRequest req = new SatinAlmaRequest(
                seferId.longValue(),
                "KREDI_KARTI",
                List.of(
                        new YolcuBiletIstegi(1, "Test Yolcu Bir", YOLCU_TC_1, "K"),
                        new YolcuBiletIstegi(2, "Test Yolcu Iki", YOLCU_TC_2, "E")
                )
        );
        SatinAlmaResponse satis = satinAlmaService.biletSatinAl(musteri1, req);
        assertEquals("TEK_YON", satis.seyahatTipi());
        assertEquals(0, new BigDecimal("700").compareTo(satis.toplamTutar()));
        assertEquals(2, satis.biletler().size());

        // siparis_tarihi veritabanı Europe/Istanbul saatiyle uyumlu olmalı
        LocalDateTime dbSimdi = jdbc.queryForObject(
                "SELECT (now() AT TIME ZONE 'Europe/Istanbul')", Timestamp.class).toLocalDateTime();
        assertTrue(Math.abs(Duration.between(satis.islemZamani(), dbSimdi).toMinutes()) <= 5,
                "siparis_tarihi Europe/Istanbul saat diliminde yazılmalı");

        // 3) Biletlerim, detay ve PDF doğrulaması
        Integer ilkBiletId = satis.biletler().get(0).biletId();
        List<BiletOzeti> biletlerim = biletService.biletlerim(musteri1);
        assertTrue(biletlerim.stream().anyMatch(b -> b.biletId().equals(ilkBiletId) && !b.gecmis()));

        BiletDetay detay = biletService.detay(musteri1, ilkBiletId);
        assertEquals("999******01", detay.yolcuTc());
        assertTrue(detay.iptalEdilebilir());
        assertEquals(1, detay.siparisBiletleri().size());

        byte[] pdf = pdfService.olustur(biletService.pdfIcinDetay(musteri1, ilkBiletId));
        assertTrue(pdf.length > 0 && new String(pdf, 0, 4, StandardCharsets.US_ASCII).equals("%PDF"));

        // 4) İptal et -> sipariş komple iptal edilir, koltuklar geri açılır
        IptalSonucu iptal = biletService.iptalEt(musteri1, ilkBiletId);
        assertEquals(2, iptal.iptalEdilenBilet());
        assertEquals(0, new BigDecimal("700").compareTo(iptal.iadeTutari()));

        assertFalse(koltukDoluMu(seferId, 1));
        assertFalse(koltukDoluMu(seferId, 2));

        SeferAramaResponse iptalSonrasi = seferService.seferAra(kalkisSehirId, varisSehirId, tarih).stream()
                .filter(s -> s.getSeferId().equals(seferId.longValue()))
                .findFirst()
                .orElseThrow();
        assertEquals(otobusKoltukSayisi, iptalSonrasi.getBosKoltukSayisi(),
                "İptal sonrası boş koltuk sayısı eski haline dönmeli");
    }

    // ------------------------------------------------------------ 2) Uçtan uca: ara -> al -> yolculuk sonrası değerlendir

    @Test
    void uctanUca_ara_al_seyahatTamamlanincaDegerlendir() {
        Integer seferId = seferOlustur(gidisGuzergahId, "181 days", 400);

        SatinAlmaResponse satis = satinAlmaService.biletSatinAl(musteri1, new SatinAlmaRequest(
                seferId.longValue(),
                "KREDI_KARTI",
                List.of(new YolcuBiletIstegi(3, "Degerlendirme Yolcusu", YOLCU_TC_1, "K"))
        ));
        Integer biletId = satis.biletler().get(0).biletId();

        // Sefer kalkmadan değerlendirme reddedilmeli
        ResponseStatusException erken = assertThrows(ResponseStatusException.class,
                () -> degerlendirmeService.kaydet(musteri1, seferId, new DegerlendirmeIstegi(5, "Erken yorum")));
        assertEquals(HttpStatus.CONFLICT, HttpStatus.valueOf(erken.getStatusCode().value()));

        // Sefer tamamlandı (kalkış zamanını geçmişe çek)
        jdbc.update("""
                UPDATE sefer
                SET kalkis_zamani = date_trunc('minute', now() AT TIME ZONE 'Europe/Istanbul') - interval '2 days'
                WHERE sefer_id = ?
                """, seferId);

        assertTrue(biletService.detay(musteri1, biletId).degerlendirilebilir());

        DegerlendirmeResponse deg = degerlendirmeService.kaydet(
                musteri1, seferId, new DegerlendirmeIstegi(5, "Zamanında ve konforlu yolculuk"));
        assertEquals(5, deg.puan());
        assertEquals("Zamanında ve konforlu yolculuk", deg.yorum());

        BiletDetay detay = biletService.detay(musteri1, biletId);
        assertEquals(5, detay.puan());
        assertEquals("Zamanında ve konforlu yolculuk", detay.yorum());

        BigDecimal ortPuan = jdbc.queryForObject(
                "SELECT ortalama_puan FROM v_rapor_sefer_puan WHERE sefer_id = ?", BigDecimal.class, seferId);
        assertEquals(0, new BigDecimal("5.00").compareTo(ortPuan));
    }

    // ------------------------------------------------------------ 3) Çapraz: Müşteri alır -> gişede anında dolu görünür

    @Test
    void caprazModul_musterininAldigiBilet_gisedeAnindaDoluGorunur_veCiftSatisEngellenir() {
        Integer seferId = seferOlustur(gidisGuzergahId, "182 days", 300);

        // Müşteri online olarak 5 numaralı koltuğu alır
        satinAlmaService.biletSatinAl(musteri1, new SatinAlmaRequest(
                seferId.longValue(),
                "KREDI_KARTI",
                List.of(new YolcuBiletIstegi(5, "Online Musteri", YOLCU_TC_1, "K"))
        ));

        // Gişe aynı seferin koltuklarını sorguladığında 5 numaralı koltuk anında dolu ve 'K' görünür
        SeferKoltukResponse koltuk5 = seferService.seferKoltuklariniGetir(seferId.longValue()).stream()
                .filter(k -> k.koltukNo() == 5)
                .findFirst()
                .orElseThrow();
        assertTrue(koltuk5.dolu());
        assertEquals("K", koltuk5.cinsiyet());

        // Gişe görevlisi aynı koltuğu satmaya çalışırsa 409 CONFLICT alır ve işlem rollback olur
        SatinAlmaRequest giseIstegi = new SatinAlmaRequest(
                seferId.longValue(),
                "NAKIT",
                List.of(
                        new YolcuBiletIstegi(6, "Gise Yolcu Bir", YOLCU_TC_2, "E"),
                        new YolcuBiletIstegi(5, "Gise Yolcu Iki", YOLCU_TC_2, "E")
                )
        );
        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> giseService.biletSat(gorevli, giseIstegi));
        assertEquals(HttpStatus.CONFLICT, HttpStatus.valueOf(ex.getStatusCode().value()));

        // Rollback kanıtı: gişenin ilk seçtiği 6 numaralı koltuk da boş kalmış olmalı
        assertFalse(koltukDoluMu(seferId, 6), "409 sonrası gişe siparişinin önceki koltuğu rollback edilmeli");
        Integer giseBiletSayisi = jdbc.queryForObject(
                "SELECT COUNT(*) FROM bilet WHERE sefer_id = ? AND satis_kanali = 'GISE'", Integer.class, seferId);
        assertEquals(0, giseBiletSayisi);
    }

    // ------------------------------------------------------------ 4) Çapraz: Gişe satış + iptal -> koltuk müşteriye geri açılır

    @Test
    void caprazModul_giseSatisVeIptal_koltukMusteriyeGeriAcilir_uyeSatisBiletlerimdeGorunur() {
        Integer seferId = seferOlustur(gidisGuzergahId, "183 days", 320);

        // A) Gişeden misafir yolcuya nakit satış
        SatinAlmaResponse misafirSatis = giseService.biletSat(gorevli, new SatinAlmaRequest(
                seferId.longValue(),
                "NAKIT",
                List.of(new YolcuBiletIstegi(7, "Misafir Gise Yolcusu", YOLCU_TC_1, "E"))
        ));
        Integer misafirBiletId = misafirSatis.biletler().get(0).biletId();

        // Müşteri koltuğu dolu görür, online almaya çalışırsa 409 alır
        assertTrue(koltukDoluMu(seferId, 7));
        ResponseStatusException cakisma = assertThrows(ResponseStatusException.class,
                () -> satinAlmaService.biletSatinAl(musteri1, new SatinAlmaRequest(
                        seferId.longValue(), "KREDI_KARTI",
                        List.of(new YolcuBiletIstegi(7, "Online Deneme", YOLCU_TC_2, "K"))
                )));
        assertEquals(HttpStatus.CONFLICT, HttpStatus.valueOf(cakisma.getStatusCode().value()));

        // Günlük satış listesinde bugün (Europe/Istanbul) anında görünmeli
        GunlukSatis gunluk = giseService.gunlukSatislar(gorevli, null);
        assertTrue(gunluk.satislar().stream().anyMatch(s -> s.biletId().equals(misafirBiletId)),
                "Gişe satışı aynı günün günlük satış listesinde görünmeli");

        // Gişe bilet no ile siparişi bulup iptal eder
        Siparis bulunanSiparis = giseService.biletleSiparisBul(gorevli, misafirBiletId);
        assertEquals(misafirSatis.siparisId(), bulunanSiparis.siparisId());
        assertFalse(bulunanSiparis.uyeMusteri());
        giseService.iptalEt(gorevli, bulunanSiparis.siparisId());

        // İptal sonrası koltuk müşteriye anında geri açılır ve müşteri o koltuğu satın alabilir
        assertFalse(koltukDoluMu(seferId, 7), "Gişe iptali sonrası koltuk müşteriye geri açılmalı");
        SatinAlmaResponse musteriSatis = satinAlmaService.biletSatinAl(musteri1, new SatinAlmaRequest(
                seferId.longValue(),
                "KREDI_KARTI",
                List.of(new YolcuBiletIstegi(7, "Yeni Online Musteri", YOLCU_TC_2, "K"))
        ));
        assertEquals(1, musteriSatis.biletler().size());
        assertTrue(koltukDoluMu(seferId, 7));

        // B) Gişeden kayıtlı üye satışı: yeni üye oluştur, TC ile bul, gişeden sat -> üyenin Biletlerim'inde görünsün
        String uyeTc = rastgeleTc();
        GirisYaniti yeniUye = authService.kayit(new KayitIstegi(
                "GiseUye", "Test", "giseuye." + UUID.randomUUID() + "@test.local",
                "Test1234!", "05321234567", uyeTc, "K"));
        Integer yeniUyeId = yeniUye.kullanici().kullaniciId();
        testKullanicilar.add(yeniUyeId);

        Map<String, Object> bulunanUye = giseService.uyeBul(uyeTc);
        assertEquals(yeniUyeId, ((Number) bulunanUye.get("musteri_id")).intValue());

        SatinAlmaResponse uyeSatis = giseService.biletSat(gorevli, new SatinAlmaRequest(
                seferId.longValue(),
                "KREDI_KARTI",
                List.of(new YolcuBiletIstegi(8, "GiseUye Test", uyeTc, "K")),
                null, null, uyeTc
        ));
        Integer uyeBiletId = uyeSatis.biletler().get(0).biletId();
        assertTrue(biletService.biletlerim(yeniUyeId).stream().anyMatch(b -> b.biletId().equals(uyeBiletId)),
                "Gişeden kayıtlı üye adına kesilen bilet müşterinin Biletlerim listesinde görünmeli");
    }

    // ------------------------------------------------------------ 5) Gidiş-dönüş rollback

    @Test
    void gidisDonus_donusKoltuguDoluysa_gidisBiletiVeSiparisTamamenRollbackOlur() {
        Integer gidisSeferId = seferOlustur(gidisGuzergahId, "185 days", 300);
        Integer donusSeferId = seferOlustur(donusGuzergahId, "188 days", 310);

        // 1. müşteri dönüş seferinde 10 numaralı koltuğu alır
        satinAlmaService.biletSatinAl(musteri1, new SatinAlmaRequest(
                donusSeferId.longValue(),
                "KREDI_KARTI",
                List.of(new YolcuBiletIstegi(10, "Donus Sahibi", YOLCU_TC_1, "E"))
        ));

        // 2. müşteri gidişte boş (10) + dönüşte dolu (10) koltukla gidiş-dönüş almaya çalışır
        SatinAlmaRequest gidisDonusIstek = new SatinAlmaRequest(
                gidisSeferId.longValue(),
                "KREDI_KARTI",
                List.of(new YolcuBiletIstegi(10, "Rollback Yolcusu", YOLCU_TC_2, "K")),
                donusSeferId.longValue(),
                List.of(new YolcuBiletIstegi(10, "Rollback Yolcusu", YOLCU_TC_2, "K")),
                null
        );

        ResponseStatusException ex = assertThrows(ResponseStatusException.class,
                () -> satinAlmaService.biletSatinAl(musteri2, gidisDonusIstek));
        assertEquals(HttpStatus.CONFLICT, HttpStatus.valueOf(ex.getStatusCode().value()));

        // Rollback kanıtı: gidiş seferindeki 10 numaralı koltuk da boş kalmalı, sipariş/ödeme kaydı olmamalı
        assertFalse(koltukDoluMu(gidisSeferId, 10), "Dönüş koltuğu doluysa gidiş koltuğu rollback edilmeli");
        Integer gidisBiletSayisi = jdbc.queryForObject(
                "SELECT COUNT(*) FROM bilet WHERE sefer_id = ?", Integer.class, gidisSeferId);
        assertEquals(0, gidisBiletSayisi);
    }

    // ------------------------------------------------------------ 6) Gidiş-dönüş eşzamanlı kilit sırası (deadlock önleme)

    @Test
    void gidisDonus_tersIdSirasiVeEszamanliSatinAlma_deadlockOlmadanCalisir() throws Exception {
        // Kasıtlı olarak dönüş seferini önce (küçük sefer_id), gidiş seferini sonra (büyük sefer_id) oluşturuyoruz
        Integer donusSeferId = seferOlustur(donusGuzergahId, "193 days", 280);
        Integer gidisSeferId = seferOlustur(gidisGuzergahId, "190 days", 270);
        Integer ikinciDonusId = seferOlustur(gidisGuzergahId, "196 days", 290);
        assertTrue(gidisSeferId > donusSeferId, "Gidiş sefer_id dönüş sefer_id'den büyük olmalı");

        // İki thread örtüşen sefer çiftlerine (gidis->donus ve donus->ikinciDonus) aynı anda gidiş-dönüş alıyor
        CountDownLatch basla = new CountDownLatch(1);
        List<Throwable> hatalar = Collections.synchronizedList(new ArrayList<>());
        List<SatinAlmaResponse> sonuclar = Collections.synchronizedList(new ArrayList<>());

        Callable<Void> is1 = () -> {
            basla.await();
            try {
                sonuclar.add(satinAlmaService.biletSatinAl(musteri1, new SatinAlmaRequest(
                        gidisSeferId.longValue(), "KREDI_KARTI",
                        List.of(new YolcuBiletIstegi(11, "Paralel Yolcu Bir", YOLCU_TC_1, "K")),
                        donusSeferId.longValue(),
                        List.of(new YolcuBiletIstegi(11, "Paralel Yolcu Bir", YOLCU_TC_1, "K")),
                        null
                )));
            } catch (Throwable t) {
                hatalar.add(t);
            }
            return null;
        };

        Callable<Void> is2 = () -> {
            basla.await();
            try {
                sonuclar.add(satinAlmaService.biletSatinAl(musteri2, new SatinAlmaRequest(
                        donusSeferId.longValue(), "KREDI_KARTI",
                        List.of(new YolcuBiletIstegi(12, "Paralel Yolcu Iki", YOLCU_TC_2, "E")),
                        ikinciDonusId.longValue(),
                        List.of(new YolcuBiletIstegi(12, "Paralel Yolcu Iki", YOLCU_TC_2, "E")),
                        null
                )));
            } catch (Throwable t) {
                hatalar.add(t);
            }
            return null;
        };

        ExecutorService havuz = Executors.newFixedThreadPool(2);
        try {
            Future<Void> f1 = havuz.submit(is1);
            Future<Void> f2 = havuz.submit(is2);
            basla.countDown();
            f1.get();
            f2.get();
        } finally {
            havuz.shutdown();
        }

        assertTrue(hatalar.isEmpty(), "Sıralı kilit alma ile deadlock oluşmamalı: " + hatalar);
        assertEquals(2, sonuclar.size());
        assertTrue(sonuclar.stream().allMatch(s -> "GIDIS_DONUS".equals(s.seyahatTipi()) && s.biletler().size() == 2));
    }

    // ------------------------------------------------------------ 7) Online NAKIT engeli & geçersiz ödeme yöntemi

    @Test
    void onlineSatistaNakitOdemeEngellenir_veGecersizOdemeReddedilir() {
        Integer seferId = seferOlustur(gidisGuzergahId, "195 days", 250);

        ResponseStatusException nakitHata = assertThrows(ResponseStatusException.class,
                () -> satinAlmaService.biletSatinAl(musteri1, new SatinAlmaRequest(
                        seferId.longValue(),
                        "NAKIT",
                        List.of(new YolcuBiletIstegi(1, "Nakit Deneme", YOLCU_TC_1, "E"))
                )));
        assertEquals(HttpStatus.BAD_REQUEST, HttpStatus.valueOf(nakitHata.getStatusCode().value()));

        ResponseStatusException gecersizHata = assertThrows(ResponseStatusException.class,
                () -> satinAlmaService.biletSatinAl(musteri1, new SatinAlmaRequest(
                        seferId.longValue(),
                        "HAVALE",
                        List.of(new YolcuBiletIstegi(1, "Havale Deneme", YOLCU_TC_1, "E"))
                )));
        assertEquals(HttpStatus.BAD_REQUEST, HttpStatus.valueOf(gecersizHata.getStatusCode().value()));

        assertNotNull(nakitHata.getReason());
        Integer biletSayisi = jdbc.queryForObject(
                "SELECT COUNT(*) FROM bilet WHERE sefer_id = ?", Integer.class, seferId);
        assertEquals(0, biletSayisi, "Reddedilen ödeme yöntemlerinde hiç bilet yazılmamalı");
    }
}
