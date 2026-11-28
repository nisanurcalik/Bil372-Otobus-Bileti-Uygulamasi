package com.otobusbileti.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import com.otobusbileti.backend.dto.BiletDetay;
import com.otobusbileti.backend.dto.DegerlendirmeIstegi;
import com.otobusbileti.backend.dto.DegerlendirmeResponse;
import com.otobusbileti.backend.dto.IptalSonucu;
import com.otobusbileti.backend.service.BiletService;
import com.otobusbileti.backend.service.DegerlendirmeService;
import com.otobusbileti.backend.service.SeferYonetimService;

/*Hafta 4: bilet iptali (süre kuralı, sipariş bazında komple iptal, iade kaydı) ve sefer değerlendirme.
Test kendi seferlerini ve siparişlerini oluşturur, sonunda hepsini siler; seed verisine dokunmaz.
Seferler doğrudan SQL ile eklenir (planlama kuralları bu testin konusu değil).*/
@SpringBootTest(properties = "spring.datasource.hikari.data-source-properties.prepareThreshold=0")
class BiletIptalVeDegerlendirmeTest {

    private static final String TEST_TC = "99999999911";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private BiletService biletService;
    @Autowired private DegerlendirmeService degerlendirmeService;
    @Autowired private SeferYonetimService seferYonetimService;

    private final List<Integer> testSeferleri = new ArrayList<>();
    private Integer musteri;
    private Integer digerMusteri;

    @BeforeEach
    void hazirlik() {
        List<Integer> musteriler = jdbc.queryForList(
                "SELECT kullanici_id FROM musteri ORDER BY kullanici_id LIMIT 2", Integer.class);
        musteri = musteriler.get(0);
        digerMusteri = musteriler.get(1);
    }

    @AfterEach
    void temizle() {
        if (testSeferleri.isEmpty()) return;
        Integer[] seferler = testSeferleri.toArray(Integer[]::new);
        String yer = String.join(",", testSeferleri.stream().map(s -> "?").toList());
        List<Integer> siparisler = jdbc.queryForList(
                "SELECT DISTINCT siparis_id FROM bilet WHERE sefer_id IN (" + yer + ")", Integer.class, (Object[]) seferler);
        jdbc.update("DELETE FROM degerlendirme WHERE sefer_id IN (" + yer + ")", (Object[]) seferler);
        jdbc.update("DELETE FROM bilet WHERE sefer_id IN (" + yer + ")", (Object[]) seferler);
        for (Integer s : siparisler) {
            jdbc.update("DELETE FROM odeme WHERE siparis_id = ?", s);
            jdbc.update("DELETE FROM siparis WHERE siparis_id = ?", s);
        }
        jdbc.update("DELETE FROM sefer WHERE sefer_id IN (" + yer + ")", (Object[]) seferler);
        testSeferleri.clear();
    }

    // Şimdiden (Türkiye saati) "aralik" kadar sonra kalkan sefer; ör. '10 days', '-2 days', '1 hour'
    private Integer sefer(String aralik) {
        Integer id = jdbc.queryForObject("""
                INSERT INTO sefer (guzergah_id, otobus_id, muavin_id, kalkis_zamani, taban_fiyat)
                SELECT 1, 1, (SELECT MIN(kullanici_id) FROM muavin),
                       date_trunc('minute', now() AT TIME ZONE 'Europe/Istanbul') + ?::interval, 500
                RETURNING sefer_id
                """, Integer.class, aralik);
        testSeferleri.add(id);
        return id;
    }

    // Tek siparişte verilen (sefer, koltuk) çiftleri için bilet + ödeme; bilet id'lerini döner
    private List<Integer> siparis(Integer musteriId, int... seferKoltuk) {
        Integer siparisId = jdbc.queryForObject(
                "INSERT INTO siparis (musteri_id) VALUES (?) RETURNING siparis_id", Integer.class, musteriId);
        List<Integer> biletler = new ArrayList<>();
        for (int i = 0; i < seferKoltuk.length; i += 2) {
            biletler.add(jdbc.queryForObject("""
                    INSERT INTO bilet (siparis_id, sefer_id, koltuk_no, yolcu_ad_soyad, yolcu_tc, cinsiyet,
                                       bilet_fiyati, satis_kanali)
                    VALUES (?, ?, ?, 'Test Yolcu', ?, 'K', 500, 'ONLINE')
                    RETURNING bilet_id
                    """, Integer.class, siparisId, seferKoltuk[i], seferKoltuk[i + 1], TEST_TC));
        }
        jdbc.update("INSERT INTO odeme (siparis_id, tutar, odeme_yontemi) VALUES (?, ?, 'KREDI_KARTI')",
                siparisId, 500 * biletler.size());
        return biletler;
    }

    private Map<String, Object> siparisDurumu(Integer biletId) {
        return jdbc.queryForMap("""
                SELECT sp.siparis_durumu, sp.iptal_tarihi, od.odeme_durumu, od.iade_tarihi,
                       (SELECT COUNT(*) FROM bilet x WHERE x.siparis_id = sp.siparis_id AND x.bilet_durumu = 'AKTIF') AS aktif
                FROM bilet b
                JOIN siparis sp ON sp.siparis_id = b.siparis_id
                JOIN odeme od   ON od.siparis_id = sp.siparis_id
                WHERE b.bilet_id = ?
                """, biletId);
    }

    private static HttpStatus durum(ResponseStatusException e) {
        return HttpStatus.valueOf(e.getStatusCode().value());
    }

    // ------------------------------------------------------------ İptal

    @Test
    void cokKoltukluSiparis_kompleIptalEdilir_veIadeKaydiTutulur() {
        Integer s = sefer("10 days");
        List<Integer> biletler = siparis(musteri, s, 1, s, 2);

        IptalSonucu sonuc = biletService.iptalEt(musteri, biletler.get(0));

        assertEquals(2, sonuc.iptalEdilenBilet());
        assertEquals(0, new BigDecimal("1000").compareTo(sonuc.iadeTutari()));
        Map<String, Object> d = siparisDurumu(biletler.get(1));
        assertEquals("IPTAL", d.get("siparis_durumu"));
        assertEquals("IADE_EDILDI", d.get("odeme_durumu"));
        assertEquals(0L, ((Number) d.get("aktif")).longValue());
        assertNotNull(d.get("iptal_tarihi"), "iptal tarihi trigger ile yazılmalı");
        assertNotNull(d.get("iade_tarihi"), "iade tarihi trigger ile yazılmalı");
    }

    @Test
    void gidisDonus_tekBiletIptaliIkiAyagiBirlikteIptalEder() {
        Integer gidis = sefer("5 days");
        Integer donus = sefer("8 days");
        List<Integer> biletler = siparis(musteri, gidis, 3, donus, 3);

        // Dönüş biletinden iptal istenir; gidiş de iptal olmalı
        IptalSonucu sonuc = biletService.iptalEt(musteri, biletler.get(1));

        assertEquals(2, sonuc.iptalEdilenBilet());
        String gidisDurumu = jdbc.queryForObject(
                "SELECT bilet_durumu FROM bilet WHERE bilet_id = ?", String.class, biletler.get(0));
        assertEquals("IPTAL", gidisDurumu);
    }

    @Test
    void zatenIptalEdilmisSiparis_tekrarIptalEdilemez() {
        Integer s = sefer("10 days");
        Integer bilet = siparis(musteri, s, 4).get(0);
        biletService.iptalEt(musteri, bilet);

        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> biletService.iptalEt(musteri, bilet));
        assertEquals(HttpStatus.CONFLICT, durum(e));
    }

    @Test
    void baskasininBileti_bulunamadiDoner_veDegismez() {
        Integer s = sefer("10 days");
        Integer bilet = siparis(musteri, s, 5).get(0);

        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> biletService.iptalEt(digerMusteri, bilet));
        assertEquals(HttpStatus.NOT_FOUND, durum(e));
        assertEquals("AKTIF", siparisDurumu(bilet).get("siparis_durumu"));
    }

    @Test
    void kalkisaIptalSuresindenAzKalmissa_iptalEdilemez() {
        Integer yakin = sefer("1 hour"); // varsayılan kural: kalkıştan 3 saat önceye kadar
        Integer bilet = siparis(musteri, yakin, 6).get(0);

        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> biletService.iptalEt(musteri, bilet));
        assertEquals(HttpStatus.CONFLICT, durum(e));
        assertEquals("AKTIF", siparisDurumu(bilet).get("siparis_durumu"));
        assertFalse(biletService.detay(musteri, bilet).iptalEdilebilir());
    }

    @Test
    void gidisDonusteGidisYaklastiysa_donusIleri_olsaBileIptalEdilemez() {
        Integer gidis = sefer("1 hour");
        Integer donus = sefer("5 days");
        List<Integer> biletler = siparis(musteri, gidis, 7, donus, 7);

        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> biletService.iptalEt(musteri, biletler.get(1)));
        assertEquals(HttpStatus.CONFLICT, durum(e));
    }

    @Test
    void detay_iptalBilgisiniDoner() {
        Integer s = sefer("10 days");
        Integer bilet = siparis(musteri, s, 8).get(0);

        BiletDetay d = biletService.detay(musteri, bilet);
        assertTrue(d.iptalEdilebilir());
        assertEquals(d.kalkisZamani().minusHours(3), d.iptalSonZamani());
        assertFalse(d.degerlendirilebilir(), "Gelecek sefer değerlendirilemez");
    }

    @Test
    void yoneticininSeferIptali_iptalVeIadeTarihleriniDeYazar() {
        Integer s = sefer("10 days");
        Integer bilet = siparis(musteri, s, 9).get(0);

        seferYonetimService.seferIptal(s);

        Map<String, Object> d = siparisDurumu(bilet);
        assertEquals("IPTAL", d.get("siparis_durumu"));
        assertNotNull(d.get("iptal_tarihi"));
        assertNotNull(d.get("iade_tarihi"));
    }

    // ------------------------------------------------------------ Değerlendirme

    @Test
    void seyahatEdilenSefer_degerlendirilir_veTekrarGonderilinceGuncellenir() {
        Integer gecmis = sefer("-2 days");
        Integer bilet = siparis(musteri, gecmis, 10).get(0);
        assertTrue(biletService.detay(musteri, bilet).degerlendirilebilir());

        degerlendirmeService.kaydet(musteri, gecmis, new DegerlendirmeIstegi(3, "  Fena değil  "));
        DegerlendirmeResponse guncel = degerlendirmeService.kaydet(musteri, gecmis, new DegerlendirmeIstegi(5, ""));

        assertEquals(5, guncel.puan());
        assertEquals(null, guncel.yorum(), "Boş yorum NULL kaydedilir");
        assertEquals(1, jdbc.queryForObject(
                "SELECT COUNT(*) FROM degerlendirme WHERE musteri_id = ? AND sefer_id = ?", Integer.class, musteri, gecmis));
        assertEquals(5, biletService.detay(musteri, bilet).puan());
    }

    @Test
    void henuzKalkmamisSefer_degerlendirilemez() {
        Integer gelecek = sefer("10 days");
        siparis(musteri, gelecek, 11);

        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> degerlendirmeService.kaydet(musteri, gelecek, new DegerlendirmeIstegi(4, null)));
        assertEquals(HttpStatus.CONFLICT, durum(e));
    }

    @Test
    void biletiOlmayanMusteri_degerlendiremez() {
        Integer gecmis = sefer("-2 days");
        siparis(musteri, gecmis, 12);

        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> degerlendirmeService.kaydet(digerMusteri, gecmis, new DegerlendirmeIstegi(4, null)));
        assertEquals(HttpStatus.NOT_FOUND, durum(e));
    }

    @Test
    void trigger_uygulamaAtlansaBileKuraliKorur() {
        Integer gecmis = sefer("-2 days");
        siparis(musteri, gecmis, 13);

        assertThrows(DataAccessException.class, () -> jdbc.update(
                "INSERT INTO degerlendirme (musteri_id, sefer_id, puan) VALUES (?, ?, 5)", digerMusteri, gecmis));
    }
}
