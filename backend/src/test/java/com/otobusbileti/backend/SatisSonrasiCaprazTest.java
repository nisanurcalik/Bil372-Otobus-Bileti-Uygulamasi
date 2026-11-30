package com.otobusbileti.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import com.otobusbileti.backend.dto.BiletDetay;
import com.otobusbileti.backend.dto.BiletOzeti;
import com.otobusbileti.backend.dto.DegerlendirmeIstegi;
import com.otobusbileti.backend.dto.GiseDtolari.GunlukSatis;
import com.otobusbileti.backend.dto.IptalSonucu;
import com.otobusbileti.backend.service.BiletPdfService;
import com.otobusbileti.backend.service.BiletService;
import com.otobusbileti.backend.service.DegerlendirmeService;
import com.otobusbileti.backend.service.GiseService;

/*Hafta 6 çapraz test (Nisanur → Furkan'ın modülü): satış sonrası işlemler, gişe ve raporlar.
Furkan'ın kendi testlerinde (BiletIptalVeDegerlendirmeTest, GiseVeRaporTest) olmayan senaryolar:
eşzamanlı iptal, iptalden sonra koltuğun yeniden satılması, Biletlerim geçmiş/gelecek ayrımı, PDF,
değerlendirmenin ret durumları, günlük satışta şube ayrımı, aylık ciro ve puan view'larının hesapları.
Test kendi seferlerini ve siparişlerini oluşturur, sonunda siler.*/
@SpringBootTest(properties = "spring.datasource.hikari.data-source-properties.prepareThreshold=0")
class SatisSonrasiCaprazTest {

    private static final String TEST_TC = "99999999944";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private BiletService biletService;
    @Autowired private BiletPdfService pdfService;
    @Autowired private DegerlendirmeService degerlendirmeService;
    @Autowired private GiseService giseService;

    private final List<Integer> testSeferleri = new ArrayList<>();
    private Integer musteri;
    private Integer digerMusteri;
    private Integer gorevli;
    private Integer subeA;
    private Integer subeB;

    @BeforeEach
    void hazirlik() {
        List<Integer> musteriler = jdbc.queryForList(
                "SELECT kullanici_id FROM musteri ORDER BY kullanici_id LIMIT 2", Integer.class);
        musteri = musteriler.get(0);
        digerMusteri = musteriler.get(1);
        gorevli = jdbc.queryForObject("SELECT MIN(kullanici_id) FROM gise_gorevlisi", Integer.class);
        subeA = jdbc.queryForObject("SELECT sube_id FROM gise_gorevlisi WHERE kullanici_id = ?", Integer.class, gorevli);
        subeB = jdbc.queryForObject("SELECT MIN(sube_id) FROM sube WHERE sube_id <> ?", Integer.class, subeA);
    }

    @AfterEach
    void temizle() {
        for (Integer s : testSeferleri) {
            List<Integer> siparisler = jdbc.queryForList(
                    "SELECT DISTINCT siparis_id FROM bilet WHERE sefer_id = ?", Integer.class, s);
            jdbc.update("DELETE FROM degerlendirme WHERE sefer_id = ?", s);
            jdbc.update("DELETE FROM bilet WHERE sefer_id = ?", s);
            for (Integer sp : siparisler) {
                jdbc.update("DELETE FROM odeme WHERE siparis_id = ?", sp);
                jdbc.update("DELETE FROM siparis WHERE siparis_id = ?", sp);
            }
            jdbc.update("DELETE FROM sefer WHERE sefer_id = ?", s);
        }
        testSeferleri.clear();
    }

    // ------------------------------------------------------------ Yardımcılar

    // Şimdiden (Türkiye saati) "aralik" kadar sonra kalkan sefer; ör. '10 days', '-2 days'
    private Integer sefer(String aralik) {
        Integer id = jdbc.queryForObject("""
                INSERT INTO sefer (guzergah_id, otobus_id, muavin_id, kalkis_zamani, taban_fiyat)
                SELECT 1, 1, (SELECT MIN(kullanici_id) FROM muavin),
                       date_trunc('minute', now() AT TIME ZONE 'Europe/Istanbul') + ?::interval, 250
                RETURNING sefer_id
                """, Integer.class, aralik);
        testSeferleri.add(id);
        return id;
    }

    // Bugün (Türkiye saati) verilmiş tek biletlik sipariş; musteriId → online, subeId → gişe. Bilet id döner
    private Integer satis(Integer seferId, int koltuk, Integer musteriId, Integer subeId) {
        Integer siparisId = jdbc.queryForObject("""
                INSERT INTO siparis (musteri_id, siparis_tarihi)
                VALUES (?, now() AT TIME ZONE 'Europe/Istanbul')
                RETURNING siparis_id
                """, Integer.class, musteriId);
        Integer biletId = jdbc.queryForObject("""
                INSERT INTO bilet (siparis_id, sefer_id, koltuk_no, sube_id, yolcu_ad_soyad, yolcu_tc, cinsiyet,
                                   bilet_fiyati, satis_kanali)
                VALUES (?, ?, ?, ?, 'Capraz Yolcu', ?, 'E', 250, ?)
                RETURNING bilet_id
                """, Integer.class, siparisId, seferId, koltuk, subeId, TEST_TC, subeId == null ? "ONLINE" : "GISE");
        jdbc.update("INSERT INTO odeme (siparis_id, tutar, odeme_yontemi) VALUES (?, 250, 'KREDI_KARTI')", siparisId);
        return biletId;
    }

    private static int durum(ResponseStatusException e) {
        return e.getStatusCode().value();
    }

    private Map<String, Object> buAyinCirosu() {
        List<Map<String, Object>> satir = jdbc.queryForList("""
                SELECT ciro, iade_tutari, bilet_sayisi FROM v_rapor_aylik_ciro
                WHERE ay = date_trunc('month', now() AT TIME ZONE 'Europe/Istanbul')::date
                """);
        return satir.isEmpty() ? Map.of("ciro", BigDecimal.ZERO, "iade_tutari", BigDecimal.ZERO, "bilet_sayisi", 0)
                : satir.get(0);
    }

    // ------------------------------------------------------------ İptal

    /*Aynı siparişe aynı anda iki iptal isteği (çift tıklama / iki sekme): FOR UPDATE kilidi sayesinde
    biri başarılı olur, diğeri "zaten iptal" (409) alır; iade bir kez yazılır.*/
    @Test
    void esZamanliIkiIptal_yalnizcaBiriBasarili() throws Exception {
        Integer bilet = satis(sefer("10 days"), 20, musteri, null);
        CountDownLatch basla = new CountDownLatch(1);
        Callable<Object> iptal = () -> {
            basla.await();
            try {
                return biletService.iptalEt(musteri, bilet);
            } catch (ResponseStatusException e) {
                return e;
            }
        };

        ExecutorService havuz = Executors.newFixedThreadPool(2);
        try {
            Future<Object> a = havuz.submit(iptal);
            Future<Object> b = havuz.submit(iptal);
            basla.countDown();
            List<Object> sonuclar = List.of(a.get(), b.get());

            assertEquals(1, sonuclar.stream().filter(IptalSonucu.class::isInstance).count());
            ResponseStatusException hata = (ResponseStatusException) sonuclar.stream()
                    .filter(ResponseStatusException.class::isInstance).findFirst().orElseThrow();
            assertEquals(HttpStatus.CONFLICT.value(), durum(hata));
        } finally {
            havuz.shutdown();
        }
    }

    // Partial unique index: aktif biletli koltuk ikinci kez satılamaz, iptalden sonra yeniden satılabilir
    @Test
    void iptalEdilenKoltuk_yenidenSatilabilir() {
        Integer s = sefer("10 days");
        Integer bilet = satis(s, 21, musteri, null);

        assertThrows(DuplicateKeyException.class, () -> satis(s, 21, digerMusteri, null));

        biletService.iptalEt(musteri, bilet);
        Integer yeni = satis(s, 21, digerMusteri, null);
        assertEquals("AKTIF", jdbc.queryForObject(
                "SELECT bilet_durumu FROM bilet WHERE bilet_id = ?", String.class, yeni));
    }

    // ------------------------------------------------------------ Biletlerim / detay / PDF

    @Test
    void biletlerim_gecmisGelecekAyrimi_veYalnizcaKendiBiletleri() {
        Integer gelecek = satis(sefer("5 days"), 22, musteri, null);
        Integer gecmis = satis(sefer("-5 days"), 22, musteri, null);

        List<BiletOzeti> benim = biletService.biletlerim(musteri);
        BiletOzeti g = benim.stream().filter(b -> b.biletId().equals(gelecek)).findFirst().orElseThrow();
        BiletOzeti e = benim.stream().filter(b -> b.biletId().equals(gecmis)).findFirst().orElseThrow();
        assertFalse(g.gecmis());
        assertTrue(e.gecmis());

        assertTrue(biletService.biletlerim(digerMusteri).stream()
                .noneMatch(b -> b.biletId().equals(gelecek) || b.biletId().equals(gecmis)));
    }

    // Ekranda TC maskeli, PDF'te tam (yolcu kimliğiyle eşleşmeli); iptal edilen biletin de PDF'i üretilir
    @Test
    void detayMaskeli_pdfTamTc_veIptalEdilenBiletinPdfiUretilir() {
        Integer bilet = satis(sefer("10 days"), 23, musteri, null);

        assertEquals("999******44", biletService.detay(musteri, bilet).yolcuTc());
        BiletDetay pdfDetay = biletService.pdfIcinDetay(musteri, bilet);
        assertEquals(TEST_TC, pdfDetay.yolcuTc());
        assertTrue(pdfMi(pdfService.olustur(pdfDetay)));

        biletService.iptalEt(musteri, bilet);
        BiletDetay iptalli = biletService.pdfIcinDetay(musteri, bilet);
        assertEquals("IPTAL", iptalli.biletDurumu());
        assertTrue(pdfMi(pdfService.olustur(iptalli)));
    }

    private static boolean pdfMi(byte[] dosya) {
        return dosya.length > 0 && new String(dosya, 0, 4, StandardCharsets.US_ASCII).equals("%PDF");
    }

    // ------------------------------------------------------------ Değerlendirme

    @Test
    void iptalEdilenSefer_degerlendirilemez() {
        Integer s = sefer("-2 days");
        satis(s, 24, musteri, null);
        jdbc.update("UPDATE sefer SET sefer_durumu = 'IPTAL' WHERE sefer_id = ?", s);

        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> degerlendirmeService.kaydet(musteri, s, new DegerlendirmeIstegi(5, null)));
        assertEquals(HttpStatus.CONFLICT.value(), durum(e));
    }

    @Test
    void iptalEdilenBiletinSeferi_degerlendirilemez() {
        Integer s = sefer("-2 days");
        Integer bilet = satis(s, 25, musteri, null);
        jdbc.update("UPDATE bilet SET bilet_durumu = 'IPTAL' WHERE bilet_id = ?", bilet);

        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> degerlendirmeService.kaydet(musteri, s, new DegerlendirmeIstegi(4, "iyi")));
        assertEquals(HttpStatus.CONFLICT.value(), durum(e));
    }

    // ------------------------------------------------------------ Gişe

    @Test
    void gunlukSatis_yalnizcaKendiSubesininSatislarini_listeler() {
        Integer s = sefer("10 days");
        Integer bizim = satis(s, 26, null, subeA);
        Integer baskasi = satis(s, 27, null, subeB);

        GunlukSatis rapor = giseService.gunlukSatislar(gorevli, null);
        assertTrue(rapor.satislar().stream().anyMatch(x -> x.biletId().equals(bizim)));
        assertTrue(rapor.satislar().stream().noneMatch(x -> x.biletId().equals(baskasi)));
    }

    // ------------------------------------------------------------ Rapor view'ları

    // Satış bu ayın cirosunu artırır; iptal edilince ciro düşer, tutar iade sütununa geçer
    @Test
    void aylikCiro_satisVeIptaliDogruYansitir() {
        Map<String, Object> once = buAyinCirosu();
        Integer bilet = satis(sefer("10 days"), 28, musteri, null);
        Map<String, Object> satistan = buAyinCirosu();

        assertEquals(0, ((BigDecimal) once.get("ciro")).add(new BigDecimal("250"))
                .compareTo((BigDecimal) satistan.get("ciro")));

        biletService.iptalEt(musteri, bilet);
        Map<String, Object> iptalden = buAyinCirosu();
        assertEquals(0, ((BigDecimal) once.get("ciro")).compareTo((BigDecimal) iptalden.get("ciro")));
        assertEquals(0, ((BigDecimal) once.get("iade_tutari")).add(new BigDecimal("250"))
                .compareTo((BigDecimal) iptalden.get("iade_tutari")));
    }

    @Test
    void seferPuanView_ortalamaEnDusukEnYuksekDogru() {
        Integer s = sefer("-3 days");
        satis(s, 29, musteri, null);
        satis(s, 30, digerMusteri, null);
        degerlendirmeService.kaydet(musteri, s, new DegerlendirmeIstegi(4, null));
        degerlendirmeService.kaydet(digerMusteri, s, new DegerlendirmeIstegi(5, "çok iyi"));

        Map<String, Object> p = jdbc.queryForMap(
                "SELECT degerlendirme_sayisi, ortalama_puan, en_dusuk_puan, en_yuksek_puan FROM v_rapor_sefer_puan WHERE sefer_id = ?", s);
        assertEquals(2, ((Number) p.get("degerlendirme_sayisi")).intValue());
        assertEquals(0, new BigDecimal("4.50").compareTo((BigDecimal) p.get("ortalama_puan")));
        assertEquals(4, ((Number) p.get("en_dusuk_puan")).intValue());
        assertEquals(5, ((Number) p.get("en_yuksek_puan")).intValue());
    }
}
