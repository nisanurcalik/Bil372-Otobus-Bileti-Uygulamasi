package com.otobusbileti.backend.service;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.otobusbileti.backend.dto.SatinAlmaRequest;
import com.otobusbileti.backend.dto.SatinAlmaResponse;
import com.otobusbileti.backend.dto.YolcuBiletIstegi;

@Service
public class SatinAlmaService {

    private final JdbcTemplate jdbcTemplate;

    public SatinAlmaService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * Sipariş, Bilet(ler) ve Ödeme kayıtlarını TEK BİR TRANSACTION içinde oluşturur.
     * Herhangi bir adımda (örneğin ikinci koltuk veya dönüş koltuğu kapılmışsa)
     * hata oluştuğunda Spring @Transactional tüm veritabanı işlemlerini ROLLBACK eder.
     *
     * musteriId istek gövdesinden değil çağıran controller'dan gelir: online satışta token'daki müşteri.
     */
    @Transactional
    public SatinAlmaResponse biletSatinAl(Integer musteriId, SatinAlmaRequest request) {
        return islemYap(musteriId, null, "ONLINE", request);
    }

    /**
     * Gişe satışı: satis_kanali = 'GISE', sube_id = görevlinin şubesi,
     * musteri_id = üye yolcu bulunursa kullanıcı id'si, üye olmayan yolcu için null.
     * Üye çözümlemesi çağıran tarafta (GiseService.biletSat -> uyeBul) yapılır.
     */
    @Transactional
    public SatinAlmaResponse gisedenBiletSatinAl(Integer subeId, Integer uyeMusteriId, SatinAlmaRequest request) {
        if (subeId == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Şube bilgisi bulunamadı.");
        }
        return islemYap(uyeMusteriId, subeId, "GISE", request);
    }

    private SatinAlmaResponse islemYap(Integer musteriId, Integer subeId, String satisKanali, SatinAlmaRequest request) {
        //Temel doğrulamalar
        if (request == null || request.seferId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Sefer bilgisi zorunludur.");
        }
        yolcuListesiDogrula(request.yolcular(), "Gidiş");

        boolean gidisDonusMu = request.donusSeferId() != null;
        if (gidisDonusMu) {
            if (request.seferId().equals(request.donusSeferId())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Gidiş ve dönüş seferi aynı olamaz.");
            }
            yolcuListesiDogrula(request.donusYolcular(), "Dönüş");
        }

        //Ödeme yöntemi doğrulaması (INSERT öncesinde yapılarak gereksiz kilit/sequence tüketimi önlenir)
        String odemeYontemi = (request.odemeYontemi() == null || request.odemeYontemi().isBlank())
                ? "KREDI_KARTI"
                : request.odemeYontemi().trim();
        if (!"KREDI_KARTI".equals(odemeYontemi) && !"NAKIT".equals(odemeYontemi)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Geçersiz ödeme yöntemi. KREDI_KARTI veya NAKIT olmalıdır.");
        }
        if ("ONLINE".equals(satisKanali) && "NAKIT".equals(odemeYontemi)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Online satışlarda nakit ödeme yapılamaz; KREDI_KARTI kullanılmalıdır.");
        }

        //Seferleri kilitleyerek (FOR UPDATE) fiyat ve durum bilgisini oku.
        //Gidiş-dönüşte deadlock önlemek için kilitler daima küçük sefer_id'den büyük sefer_id'ye doğru alınır.
        Map<String, Object> gidisSefer;
        Map<String, Object> donusSefer = null;
        if (!gidisDonusMu) {
            gidisSefer = seferiKilitleVeDogrula(request.seferId(), "Gidiş seferi");
        } else if (request.seferId() < request.donusSeferId()) {
            gidisSefer = seferiKilitleVeDogrula(request.seferId(), "Gidiş seferi");
            donusSefer = seferiKilitleVeDogrula(request.donusSeferId(), "Dönüş seferi");
        } else {
            donusSefer = seferiKilitleVeDogrula(request.donusSeferId(), "Dönüş seferi");
            gidisSefer = seferiKilitleVeDogrula(request.seferId(), "Gidiş seferi");
        }

        LocalDateTime gidisKalkis = ((Timestamp) gidisSefer.get("kalkis_zamani")).toLocalDateTime();
        LocalDateTime gidisTahminiVaris = ((Timestamp) gidisSefer.get("tahmini_varis")).toLocalDateTime();

        if (gidisDonusMu) {
            //Dönüş, gidişin ters yönü olmalı. Şehir düzeyinde bakılır: aynı şehirde birden fazla terminal olabilir
            //(ör. Esenler → AŞTİ gidip AŞTİ → Alibeyköy dönmek geçerlidir).
            boolean tersYon = java.util.Objects.equals(donusSefer.get("kalkis_sehir_id"), gidisSefer.get("varis_sehir_id"))
                    && java.util.Objects.equals(donusSefer.get("varis_sehir_id"), gidisSefer.get("kalkis_sehir_id"));
            if (!tersYon) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dönüş seferi gidiş seferinin ters yönünde olmalıdır.");
            }
            LocalDateTime donusKalkis = ((Timestamp) donusSefer.get("kalkis_zamani")).toLocalDateTime();
            if (!donusKalkis.isAfter(gidisKalkis)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dönüş seferi gidiş seferinden sonra olmalıdır.");
            }
            if (donusKalkis.isBefore(gidisTahminiVaris)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dönüş seferinin kalkış saati gidiş seferinin tahmini varışından önce olamaz.");
            }
        }

        //Sipariş kaydını Türkiye saatiyle (veritabanı Europe/Istanbul) oluştur ve siparis_id + siparis_tarihi al
        Map<String, Object> siparisKaydi = jdbcTemplate.queryForMap(
                """
                INSERT INTO siparis (musteri_id, siparis_tarihi, siparis_durumu)
                VALUES (?, %s, 'AKTIF')
                RETURNING siparis_id, siparis_tarihi
                """.formatted(IptalService.SIMDI),
                musteriId
        );
        Integer siparisId = ((Number) siparisKaydi.get("siparis_id")).intValue();
        LocalDateTime simdi = ((Timestamp) siparisKaydi.get("siparis_tarihi")).toLocalDateTime();

        //Her yolcu için koltuk geçerliliğini kontrol edip bilet kes
        List<SatinAlmaResponse.KesilenBiletOzeti> kesilenBiletler = new ArrayList<>();
        BigDecimal toplamTutar = BigDecimal.ZERO;

        String gidisYonu = gidisDonusMu ? "GIDIS" : "TEK_YON";
        toplamTutar = toplamTutar.add(
                biletleriKes(siparisId, request.seferId(), gidisSefer, gidisYonu, subeId, satisKanali, request.yolcular(), kesilenBiletler)
        );

        if (gidisDonusMu) {
            toplamTutar = toplamTutar.add(
                    biletleriKes(siparisId, request.donusSeferId(), donusSefer, "DONUS", subeId, satisKanali, request.donusYolcular(), kesilenBiletler)
            );
        }

        //Ödeme kaydını oluştur
        Integer odemeId = jdbcTemplate.queryForObject(
                """
                INSERT INTO odeme (siparis_id, tutar, odeme_yontemi, odeme_durumu)
                VALUES (?, ?, ?, 'BASARILI')
                RETURNING odeme_id
                """,
                Integer.class,
                siparisId,
                toplamTutar,
                odemeYontemi
        );

        return new SatinAlmaResponse(
                siparisId,
                odemeId,
                request.seferId(),
                request.donusSeferId(),
                gidisDonusMu ? "GIDIS_DONUS" : "TEK_YON",
                toplamTutar,
                "BASARILI",
                simdi,
                kesilenBiletler
        );
    }

    private void yolcuListesiDogrula(List<YolcuBiletIstegi> yolcular, String etiket) {
        if (yolcular == null || yolcular.isEmpty() || yolcular.size() > 4) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, etiket + " için en az 1, en fazla 4 koltuk seçilebilir.");
        }
        Set<Integer> kontrolEdilenKoltuklar = new HashSet<>();
        for (YolcuBiletIstegi y : yolcular) {
            if (y.koltukNo() == null || !kontrolEdilenKoltuklar.add(y.koltukNo())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, etiket + " isteğinde mükerrer koltuk numarası var.");
            }
            if (y.yolcuAdSoyad() == null || y.yolcuAdSoyad().trim().length() < 3) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, etiket + " için geçerli bir yolcu ad soyad giriniz.");
            }
            if (y.yolcuTc() == null || !y.yolcuTc().matches("^[0-9]{11}$")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, etiket + " için TC Kimlik No 11 haneli rakam olmalıdır.");
            }
            if (y.cinsiyet() == null || (!y.cinsiyet().equals("E") && !y.cinsiyet().equals("K"))) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, etiket + " için cinsiyet 'E' veya 'K' olmalıdır.");
            }
        }
    }

    private Map<String, Object> seferiKilitleVeDogrula(Long seferId, String etiket) {
        Map<String, Object> seferBilgi;
        try {
            seferBilgi = jdbcTemplate.queryForMap(
                    """
                    SELECT s.taban_fiyat, s.sefer_durumu, s.otobus_id,
                           s.kalkis_zamani,
                           s.kalkis_zamani + make_interval(mins => g.tahmini_sure) AS tahmini_varis,
                           s.kalkis_zamani <= %s AS kalkti,
                           kt.sehir_id AS kalkis_sehir_id,
                           vt.sehir_id AS varis_sehir_id
                    FROM sefer s
                    JOIN guzergah g ON g.guzergah_id = s.guzergah_id
                    JOIN terminal kt ON kt.terminal_id = g.kalkis_terminal_id
                    JOIN terminal vt ON vt.terminal_id = g.varis_terminal_id
                    WHERE s.sefer_id = ?
                    FOR UPDATE OF s
                    """.formatted(IptalService.SIMDI),
                    seferId
            );
        } catch (EmptyResultDataAccessException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, etiket + " bulunamadı.");
        }

        String seferDurumu = (String) seferBilgi.get("sefer_durumu");
        if (!"AKTIF".equals(seferDurumu)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, etiket + " satışa kapalıdır.");
        }
        if (Boolean.TRUE.equals(seferBilgi.get("kalkti"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Kalkış saati geçmiş seferlere bilet satılamaz.");
        }
        return seferBilgi;
    }

    private BigDecimal biletleriKes(
            Integer siparisId,
            Long seferId,
            Map<String, Object> seferBilgi,
            String yon,
            Integer subeId,
            String satisKanali,
            List<YolcuBiletIstegi> yolcular,
            List<SatinAlmaResponse.KesilenBiletOzeti> kesilenBiletler
    ) {
        BigDecimal birimFiyat = (BigDecimal) seferBilgi.get("taban_fiyat");
        Integer otobusId = ((Number) seferBilgi.get("otobus_id")).intValue();

        for (YolcuBiletIstegi yolcu : yolcular) {
            //Koltuk gerçekten bu otobüste var mı? kontrolü
            Integer koltukVarMi = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM koltuk WHERE otobus_id = ? AND koltuk_no = ?",
                    Integer.class,
                    otobusId,
                    yolcu.koltukNo()
            );
            if (koltukVarMi == null || koltukVarMi == 0) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        yolcu.koltukNo() + " numaralı koltuk bu otobüste mevcut değil."
                );
            }

            //Aktif bilet kontrolü + Veritabanı UNIQUE index (ux_bilet_sefer_koltuk_aktif) koruması
            try {
                Integer biletId = jdbcTemplate.queryForObject(
                        """
                        INSERT INTO bilet (
                            siparis_id, sefer_id, koltuk_no, sube_id,
                            yolcu_ad_soyad, yolcu_tc, cinsiyet,
                            bilet_fiyati, satis_kanali, bilet_durumu
                        )
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'AKTIF')
                        RETURNING bilet_id
                        """,
                        Integer.class,
                        siparisId,
                        seferId,
                        yolcu.koltukNo(),
                        subeId,
                        yolcu.yolcuAdSoyad().trim(),
                        yolcu.yolcuTc(),
                        yolcu.cinsiyet(),
                        birimFiyat,
                        satisKanali
                );

                kesilenBiletler.add(new SatinAlmaResponse.KesilenBiletOzeti(
                        biletId,
                        seferId,
                        yon,
                        yolcu.koltukNo(),
                        yolcu.yolcuAdSoyad().trim(),
                        yolcu.yolcuTc(),
                        yolcu.cinsiyet(),
                        birimFiyat
                ));
            } catch (DuplicateKeyException ex) {
                //Eşzamanlı başka bir kullanıcı aynı koltuğu saniyeler/milisaniyeler önce aldıysa:
                //RuntimeException fırlatıldığı an @Transactional tüm siparişi ve önceki biletleri ROLLBACK etcek
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        yolcu.koltukNo() + " numaralı koltuk az önce başka bir yolcu tarafından satın alındı. İşlem iptal edildi."
                );
            }
        }

        return birimFiyat.multiply(BigDecimal.valueOf(yolcular.size()));
    }
}