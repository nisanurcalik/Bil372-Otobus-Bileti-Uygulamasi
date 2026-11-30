package com.otobusbileti.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.server.ResponseStatusException;

import com.otobusbileti.backend.dto.SatinAlmaRequest;
import com.otobusbileti.backend.dto.SatinAlmaResponse;
import com.otobusbileti.backend.dto.YolcuBiletIstegi;
import com.otobusbileti.backend.service.SatinAlmaService;

@SpringBootTest(properties = "spring.datasource.hikari.data-source-properties.prepareThreshold=0")
class SatinAlmaConcurrencyTest {

    @Autowired
    private SatinAlmaService satinAlmaService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private static final String TEST_TC_1 = "99999999901";
    private static final String TEST_TC_2 = "99999999902";
    private Long aktifSeferId;
    private Integer bosKoltuk1;
    private Integer bosKoltuk2;

    @BeforeEach
    void hazirlik() {
        temizle();
        // En az 2 boş koltuğu bulunan, kalkışı gelecekte olan aktif bir seferi bul
        aktifSeferId = jdbcTemplate.queryForObject(
                """
                SELECT s.sefer_id
                FROM sefer s
                JOIN koltuk k ON s.otobus_id = k.otobus_id
                LEFT JOIN bilet b ON s.sefer_id = b.sefer_id AND k.koltuk_no = b.koltuk_no AND b.bilet_durumu <> 'IPTAL'
                WHERE s.sefer_durumu = 'AKTIF' AND b.bilet_id IS NULL
                  AND s.kalkis_zamani > (now() AT TIME ZONE 'Europe/Istanbul')
                GROUP BY s.sefer_id
                HAVING COUNT(*) >= 2
                LIMIT 1
                """,
                Long.class
        );

        List<Integer> bosKoltuklar = jdbcTemplate.queryForList(
                """
                SELECT k.koltuk_no
                FROM sefer s
                JOIN koltuk k ON s.otobus_id = k.otobus_id
                LEFT JOIN bilet b ON s.sefer_id = b.sefer_id AND k.koltuk_no = b.koltuk_no AND b.bilet_durumu <> 'IPTAL'
                WHERE s.sefer_id = ? AND b.bilet_id IS NULL
                ORDER BY k.koltuk_no ASC
                LIMIT 2
                """,
                Integer.class, aktifSeferId
        );
        bosKoltuk1 = bosKoltuklar.get(0);
        bosKoltuk2 = bosKoltuklar.get(1);
    }

    @AfterEach
    void temizle() {
        List<Integer> testSiparisIds = jdbcTemplate.queryForList(
                "SELECT DISTINCT siparis_id FROM bilet WHERE yolcu_tc IN (?, ?)",
                Integer.class, TEST_TC_1, TEST_TC_2
        );
        jdbcTemplate.update("DELETE FROM bilet WHERE yolcu_tc IN (?, ?)", TEST_TC_1, TEST_TC_2);
        for (Integer siparisId : testSiparisIds) {
            jdbcTemplate.update("DELETE FROM odeme WHERE siparis_id = ?", siparisId);
            jdbcTemplate.update("DELETE FROM siparis WHERE siparis_id = ?", siparisId);
        }
    }

    @Test
    void ayniKoltugaEszamanliSatinAlma_sadeceBiriBasariliOlmali() throws Exception {
        int hedefKoltuk = bosKoltuk1;
        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch baslangicSinyali = new CountDownLatch(1);

        List<SatinAlmaResponse> basariliSonuclar = Collections.synchronizedList(new ArrayList<>());
        List<Throwable> hatalar = Collections.synchronizedList(new ArrayList<>());

        Runnable kullanici1 = () -> {
            try {
                baslangicSinyali.await();
                SatinAlmaRequest req = new SatinAlmaRequest(
                        aktifSeferId, "KREDI_KARTI",
                        List.of(new YolcuBiletIstegi(hedefKoltuk, "Test Yolcu Bir", TEST_TC_1, "K"))
                );
                basariliSonuclar.add(satinAlmaService.biletSatinAl(null, req));
            } catch (Throwable t) {
                hatalar.add(t);
            }
        };

        Runnable kullanici2 = () -> {
            try {
                baslangicSinyali.await();
                SatinAlmaRequest req = new SatinAlmaRequest(
                        aktifSeferId, "KREDI_KARTI",
                        List.of(new YolcuBiletIstegi(hedefKoltuk, "Test Yolcu Iki", TEST_TC_2, "E"))
                );
                basariliSonuclar.add(satinAlmaService.biletSatinAl(null, req));
            } catch (Throwable t) {
                hatalar.add(t);
            }
        };

        Future<?> f1 = executor.submit(kullanici1);
        Future<?> f2 = executor.submit(kullanici2);

        // İki thread'i aynı anda ateşle
        baslangicSinyali.countDown();
        f1.get();
        f2.get();
        executor.shutdown();

        // 1. Sadece 1 kullanıcı başarılı olmalı, diğeri 409 CONFLICT almalı
        assertEquals(1, basariliSonuclar.size(), "Aynı koltuğu yalnızca 1 kişi alabilmeli");
        assertEquals(1, hatalar.size(), "İkinci kullanıcı engellenmeli");
        assertTrue(hatalar.get(0) instanceof ResponseStatusException);
        assertEquals(HttpStatus.CONFLICT, ((ResponseStatusException) hatalar.get(0)).getStatusCode());

        // 2. Veritabanında o koltuk için yalnızca 1 aktif bilet olmalı
        Integer biletSayisi = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM bilet WHERE sefer_id = ? AND koltuk_no = ? AND bilet_durumu = 'AKTIF'",
                Integer.class, aktifSeferId, hedefKoltuk
        );
        assertEquals(1, biletSayisi);
    }

    @Test
    void ikinciKoltukDoluysa_tumSiparisRollbackOlmali() {
        // Önce bosKoltuk1'i 1. kullanıcıya sat
        satinAlmaService.biletSatinAl(null, new SatinAlmaRequest(
                aktifSeferId, "KREDI_KARTI",
                List.of(new YolcuBiletIstegi(bosKoltuk1, "Test Yolcu Bir", TEST_TC_1, "K"))
        ));

        // 2. kullanıcı [bosKoltuk2, bosKoltuk1] koltuklarını tek siparişte almaya çalışsın (bosKoltuk2 boş, bosKoltuk1 dolu)
        SatinAlmaRequest cokluIstek = new SatinAlmaRequest(
                aktifSeferId, "KREDI_KARTI",
                List.of(
                        new YolcuBiletIstegi(bosKoltuk2, "Test Yolcu Iki", TEST_TC_2, "E"),
                        new YolcuBiletIstegi(bosKoltuk1, "Test Yolcu Iki", TEST_TC_2, "E")
                )
        );

        ResponseStatusException ex = assertThrows(
                ResponseStatusException.class,
                () -> satinAlmaService.biletSatinAl(null, cokluIstek)
        );
        assertEquals(HttpStatus.CONFLICT, ex.getStatusCode());

        // Rollback kanıtı: bosKoltuk2 de satılmamış olmalı ve TEST_TC_2 için hiç kayıt kalmamalı
        Integer ikinciKullaniciBiletSayisi = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM bilet WHERE yolcu_tc = ?",
                Integer.class, TEST_TC_2
        );
        assertEquals(0, ikinciKullaniciBiletSayisi, "Hata anında önceki biletler ROLLBACK edilmeli");
    }
}