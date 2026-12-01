package com.otobusbileti.backend.service;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.dao.DataIntegrityViolationException;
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
     */
    @Transactional
    public SatinAlmaResponse gisedenBiletSatinAl(Integer subeId, SatinAlmaRequest request) {
        if (subeId == null) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Şube bilgisi bulunamadı.");
        }
        Integer uyeMusteriId = null;
        if (request != null && request.uyeTc() != null && !request.uyeTc().isBlank()) {
            String temizTc = request.uyeTc().trim();
            if (!temizTc.matches("^[0-9]{11}$")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Üye T.C. Kimlik No 11 haneli rakam olmalıdır.");
            }
            List<Integer> bulunan = jdbcTemplate.queryForList(
                    """
                    SELECT m.kullanici_id
                    FROM musteri m
                    JOIN kullanici k ON k.kullanici_id = m.kullanici_id
                    WHERE k.tc_kimlik_no = ? AND k.aktif = TRUE
                    """,
                    Integer.class,
                    temizTc
            );
            if (bulunan.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Bu T.C. Kimlik Numarasına kayıtlı aktif üye bulunamadı.");
            }
            uyeMusteriId = bulunan.get(0);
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

        //Gidiş seferini kilitleyerek (FOR UPDATE) fiyat ve durum bilgisini oku
        Map<String, Object> gidisSefer = seferiKilitleVeDogrula(request.seferId(), "Gidiş seferi");
        LocalDateTime gidisKalkis = ((Timestamp) gidisSefer.get("kalkis_zamani")).toLocalDateTime();
        LocalDateTime gidisTahminiVaris = ((Timestamp) gidisSefer.get("tahmini_varis")).toLocalDateTime();

        //Gidiş-dönüş ise dönüş seferini de kilitle ve kalkış/varış saatlerini doğrula
        Map<String, Object> donusSefer = null;
        if (gidisDonusMu) {
            donusSefer = seferiKilitleVeDogrula(request.donusSeferId(), "Dönüş seferi");
            LocalDateTime donusKalkis = ((Timestamp) donusSefer.get("kalkis_zamani")).toLocalDateTime();
            if (!donusKalkis.isAfter(gidisKalkis)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dönüş seferi gidiş seferinden sonra olmalıdır.");
            }
            if (donusKalkis.isBefore(gidisTahminiVaris)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Dönüş seferinin kalkış saati gidiş seferinin tahmini varışından önce olamaz.");
            }
        }

        //Sipariş kaydını oluştur ve oluşan siparis_id'yi al
        LocalDateTime simdi = LocalDateTime.now();
        Integer siparisId = jdbcTemplate.queryForObject(
                """
                INSERT INTO siparis (musteri_id, siparis_tarihi, siparis_durumu)
                VALUES (?, ?, 'AKTIF')
                RETURNING siparis_id
                """,
                Integer.class,
                musteriId,
                Timestamp.valueOf(simdi)
        );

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
        String odemeYontemi = (request.odemeYontemi() == null || request.odemeYontemi().isBlank())
                ? "KREDI_KARTI"
                : request.odemeYontemi();
        if (!"KREDI_KARTI".equals(odemeYontemi) && !"NAKIT".equals(odemeYontemi)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Geçersiz ödeme yöntemi. KREDI_KARTI veya NAKIT olmalıdır.");
        }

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
                           s.kalkis_zamani <= %s AS kalkti
                    FROM sefer s
                    JOIN guzergah g ON g.guzergah_id = s.guzergah_id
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
            } catch (DataIntegrityViolationException ex) {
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