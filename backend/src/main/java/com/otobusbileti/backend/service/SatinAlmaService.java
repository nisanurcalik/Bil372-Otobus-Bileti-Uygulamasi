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
     * Herhangi bir adımda (örneğin ikinci koltuk başka biri tarafından kapılmışsa)
     * hata oluştuğunda Spring @Transactional tüm veritabanı işlemlerini ROLLBACK eder.
     *
     * musteriId istek gövdesinden değil çağıran controller'dan gelir: online satışta token'daki müşteri,
     * gişe satışında (hafta 5) üye yolcunun müşteri id'si ya da üye olmayan yolcu için null.
     */
    @Transactional
    public SatinAlmaResponse biletSatinAl(Integer musteriId, SatinAlmaRequest request) {
        //Temel doğrulamalar
        if (request == null || request.seferId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Sefer bilgisi zorunludur.");
        }
        if (request.yolcular() == null || request.yolcular().isEmpty() || request.yolcular().size() > 4) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "En az 1, en fazla 4 koltuk seçilebilir.");
        }

        Set<Integer> kontrolEdilenKoltuklar = new HashSet<>();
        for (YolcuBiletIstegi y : request.yolcular()) {
            if (y.koltukNo() == null || !kontrolEdilenKoltuklar.add(y.koltukNo())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Aynı istekte mükerrer koltuk numarası var.");
            }
            if (y.yolcuAdSoyad() == null || y.yolcuAdSoyad().trim().length() < 3) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Geçerli bir yolcu ad soyad giriniz.");
            }
            if (y.yolcuTc() == null || !y.yolcuTc().matches("^[0-9]{11}$")) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "TC Kimlik No 11 haneli rakam olmalıdır.");
            }
            if (y.cinsiyet() == null || (!y.cinsiyet().equals("E") && !y.cinsiyet().equals("K"))) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Cinsiyet 'E' veya 'K' olmalıdır.");
            }
        }

        //Seferi kilitleyerek (FOR UPDATE) fiyat ve durum bilgisini oku
        Map<String, Object> seferBilgi;
        try {
            seferBilgi = jdbcTemplate.queryForMap(
                    """
                    SELECT taban_fiyat, sefer_durumu, otobus_id, kalkis_zamani <= %s AS kalkti
                    FROM sefer WHERE sefer_id = ? FOR UPDATE
                    """.formatted(IptalService.SIMDI),
                    request.seferId()
            );
        } catch (EmptyResultDataAccessException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sefer bulunamadı.");
        }

        String seferDurumu = (String) seferBilgi.get("sefer_durumu");
        if (!"AKTIF".equals(seferDurumu)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Bu sefer satışa kapalıdır.");
        }
        if (Boolean.TRUE.equals(seferBilgi.get("kalkti"))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Kalkış saati geçmiş seferlere bilet satılamaz.");
        }

        BigDecimal birimFiyat = (BigDecimal) seferBilgi.get("taban_fiyat");
        Integer otobusId = ((Number) seferBilgi.get("otobus_id")).intValue();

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

        for (YolcuBiletIstegi yolcu : request.yolcular()) {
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
                        VALUES (?, ?, ?, NULL, ?, ?, ?, ?, 'ONLINE', 'AKTIF')
                        RETURNING bilet_id
                        """,
                        Integer.class,
                        siparisId,
                        request.seferId(),
                        yolcu.koltukNo(),
                        yolcu.yolcuAdSoyad().trim(),
                        yolcu.yolcuTc(),
                        yolcu.cinsiyet(),
                        birimFiyat
                );

                kesilenBiletler.add(new SatinAlmaResponse.KesilenBiletOzeti(
                        biletId,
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

        //Ödeme kaydını oluştur
        BigDecimal toplamTutar = birimFiyat.multiply(BigDecimal.valueOf(request.yolcular().size()));
        String odemeYontemi = (request.odemeYontemi() == null || request.odemeYontemi().isBlank())
                ? "KREDI_KARTI"
                : request.odemeYontemi();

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
                toplamTutar,
                "BASARILI",
                simdi,
                kesilenBiletler
        );
    }
}