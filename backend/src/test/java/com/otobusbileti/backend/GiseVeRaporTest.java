package com.otobusbileti.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import com.otobusbileti.backend.dto.GiseDtolari.GunlukSatis;
import com.otobusbileti.backend.dto.GiseDtolari.Siparis;
import com.otobusbileti.backend.dto.IptalSonucu;
import com.otobusbileti.backend.dto.RaporDtolari.SeferDoluluk;
import com.otobusbileti.backend.dto.RaporDtolari.SubeSatis;
import com.otobusbileti.backend.service.GiseService;
import com.otobusbileti.backend.service.RaporService;

/*Hafta 5: gişeden iptal, şubenin günlük satış listesi ve rapor view'ları.
Test kendi seferini ve gişe satışlarını oluşturur, sonunda siler.*/
@SpringBootTest(properties = "spring.datasource.hikari.data-source-properties.prepareThreshold=0")
class GiseVeRaporTest {

    private static final String TEST_TC = "99999999922";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private GiseService giseService;
    @Autowired private RaporService raporService;

    private final List<Integer> testSeferleri = new ArrayList<>();
    private Integer gorevli;
    private Integer subeId;

    @BeforeEach
    void hazirlik() {
        gorevli = jdbc.queryForObject("SELECT MIN(kullanici_id) FROM gise_gorevlisi", Integer.class);
        subeId = jdbc.queryForObject("SELECT sube_id FROM gise_gorevlisi WHERE kullanici_id = ?", Integer.class, gorevli);
    }

    @AfterEach
    void temizle() {
        for (Integer s : testSeferleri) {
            List<Integer> siparisler = jdbc.queryForList(
                    "SELECT DISTINCT siparis_id FROM bilet WHERE sefer_id = ?", Integer.class, s);
            jdbc.update("DELETE FROM bilet WHERE sefer_id = ?", s);
            for (Integer sp : siparisler) {
                jdbc.update("DELETE FROM odeme WHERE siparis_id = ?", sp);
                jdbc.update("DELETE FROM siparis WHERE siparis_id = ?", sp);
            }
            jdbc.update("DELETE FROM sefer WHERE sefer_id = ?", s);
        }
        testSeferleri.clear();
    }

    private Integer sefer(String aralik) {
        Integer id = jdbc.queryForObject("""
                INSERT INTO sefer (guzergah_id, otobus_id, muavin_id, kalkis_zamani, taban_fiyat)
                SELECT 1, 1, (SELECT MIN(kullanici_id) FROM muavin),
                       date_trunc('minute', now() AT TIME ZONE 'Europe/Istanbul') + ?::interval, 400
                RETURNING sefer_id
                """, Integer.class, aralik);
        testSeferleri.add(id);
        return id;
    }

    // Bugün (Türkiye saati) görevlinin şubesinde yapılmış, üye olmayan yolcuya gişe satışı
    private Integer giseSatisi(Integer seferId, String odemeYontemi, int... koltuklar) {
        Integer siparisId = jdbc.queryForObject("""
                INSERT INTO siparis (musteri_id, siparis_tarihi)
                VALUES (NULL, now() AT TIME ZONE 'Europe/Istanbul')
                RETURNING siparis_id
                """, Integer.class);
        for (int k : koltuklar) {
            jdbc.update("""
                    INSERT INTO bilet (siparis_id, sefer_id, koltuk_no, sube_id, yolcu_ad_soyad, yolcu_tc, cinsiyet,
                                       bilet_fiyati, satis_kanali)
                    VALUES (?, ?, ?, ?, 'Gişe Yolcusu', ?, 'E', 400, 'GISE')
                    """, siparisId, seferId, k, subeId, TEST_TC);
        }
        jdbc.update("INSERT INTO odeme (siparis_id, tutar, odeme_yontemi) VALUES (?, ?, ?)",
                siparisId, 400 * koltuklar.length, odemeYontemi);
        return siparisId;
    }

    private Integer ilkBilet(Integer siparisId) {
        return jdbc.queryForObject("SELECT MIN(bilet_id) FROM bilet WHERE siparis_id = ?", Integer.class, siparisId);
    }

    // ------------------------------------------------------------ Gişe iptali

    @Test
    void biletNumarasiylaSiparisBulunur_TcMaskelidir() {
        Integer s = sefer("10 days");
        Integer siparisId = giseSatisi(s, "NAKIT", 1, 2);

        Siparis sp = giseService.biletleSiparisBul(gorevli, ilkBilet(siparisId));

        assertEquals(siparisId, sp.siparisId());
        assertEquals(2, sp.biletler().size());
        assertFalse(sp.uyeMusteri());
        assertTrue(sp.iptalEdilebilir());
        assertEquals("999******22", sp.biletler().get(0).yolcuTc());
    }

    @Test
    void giseIptali_siparisiKompleIptalEder_veIadeKaydiTutar() {
        Integer s = sefer("10 days");
        Integer siparisId = giseSatisi(s, "NAKIT", 3, 4);

        IptalSonucu sonuc = giseService.iptalEt(gorevli, siparisId);

        assertEquals(2, sonuc.iptalEdilenBilet());
        assertEquals(0, new BigDecimal("800").compareTo(sonuc.iadeTutari()));
        Siparis sp = giseService.siparisBul(gorevli, siparisId);
        assertEquals("IPTAL", sp.siparisDurumu());
        assertEquals("IADE_EDILDI", sp.odemeDurumu());
        assertFalse(sp.iptalEdilebilir());

        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> giseService.iptalEt(gorevli, siparisId));
        assertEquals(HttpStatus.CONFLICT.value(), e.getStatusCode().value());
    }

    @Test
    void giseIptali_sureKuralinaUyar() {
        Integer yakin = sefer("1 hour");
        Integer siparisId = giseSatisi(yakin, "NAKIT", 5);

        ResponseStatusException e = assertThrows(ResponseStatusException.class, () -> giseService.iptalEt(gorevli, siparisId));
        assertEquals(HttpStatus.CONFLICT.value(), e.getStatusCode().value());
    }

    @Test
    void olmayanSiparis_bulunamaz() {
        ResponseStatusException e = assertThrows(ResponseStatusException.class,
                () -> giseService.siparisBul(gorevli, Integer.MAX_VALUE));
        assertEquals(HttpStatus.NOT_FOUND.value(), e.getStatusCode().value());
    }

    // ------------------------------------------------------------ Günlük satışlar

    @Test
    void gunlukSatis_bugunkuSatislariListeler_iptalCiroyaKatilmaz() {
        GunlukSatis once = giseService.gunlukSatislar(gorevli, null);

        Integer s = sefer("10 days");
        giseSatisi(s, "NAKIT", 6, 7);                         // +800 nakit
        giseSatisi(s, "KREDI_KARTI", 8);                      // +400 kart
        Integer iptal = giseSatisi(s, "NAKIT", 9);            // iptal edilecek
        giseService.iptalEt(gorevli, iptal);

        GunlukSatis sonra = giseService.gunlukSatislar(gorevli, null);

        assertEquals(subeId, sonra.sube().subeId());
        assertEquals(once.satislar().size() + 4, sonra.satislar().size());
        assertEquals(once.biletSayisi() + 3, sonra.biletSayisi());
        assertEquals(once.iptalBiletSayisi() + 1, sonra.iptalBiletSayisi());
        assertEquals(once.siparisSayisi() + 2, sonra.siparisSayisi());
        assertEquals(0, once.ciro().add(new BigDecimal("1200")).compareTo(sonra.ciro()));
        assertEquals(0, once.nakit().add(new BigDecimal("800")).compareTo(sonra.nakit()));
        assertEquals(0, once.krediKarti().add(new BigDecimal("400")).compareTo(sonra.krediKarti()));

        // Dünkü liste bugünkü satışları içermez
        GunlukSatis dun = giseService.gunlukSatislar(gorevli, sonra.tarih().minusDays(1));
        assertTrue(dun.satislar().stream().noneMatch(x -> "Gişe Yolcusu".equals(x.yolcuAdSoyad())));
    }

    // ------------------------------------------------------------ Raporlar

    @Test
    void dolulukRaporu_satilanVeToplamKoltuktanHesaplanir() {
        Integer s = sefer("10 days");
        giseSatisi(s, "NAKIT", 10, 11, 12);
        giseService.iptalEt(gorevli, giseSatisi(s, "NAKIT", 13)); // iptal edilen sayılmaz

        LocalDate gun = jdbc.queryForObject("SELECT kalkis_zamani::date FROM sefer WHERE sefer_id = ?", LocalDate.class, s);
        SeferDoluluk d = raporService.seferDoluluk(gun, gun, 1).stream()
                .filter(x -> x.seferId().equals(s)).findFirst().orElseThrow();

        int toplam = jdbc.queryForObject("SELECT COUNT(*) FROM koltuk WHERE otobus_id = 1", Integer.class);
        assertEquals(3, d.satilanKoltuk());
        assertEquals(toplam, d.toplamKoltuk());
        assertEquals(0, BigDecimal.valueOf(Math.round(1000.0 * 3 / toplam) / 10.0).compareTo(d.dolulukOrani()));
    }

    @Test
    void subeSatisRaporu_satisYapmayanSubeyiDeListeler() {
        List<SubeSatis> rapor = raporService.subeSatislari();
        int subeSayisi = jdbc.queryForObject("SELECT COUNT(*) FROM sube", Integer.class);
        assertEquals(subeSayisi, rapor.size());
    }

    @Test
    void digerRaporlar_calisir() {
        assertFalse(raporService.aylikCiro().isEmpty());
        assertEquals(1, raporService.populerGuzergahlar(10).get(0).sira());
        raporService.seferPuanlari(null, 10).forEach(p ->
                assertTrue(p.ortalamaPuan().compareTo(BigDecimal.ONE) >= 0 && p.ortalamaPuan().compareTo(new BigDecimal("5")) <= 0));
    }
}
