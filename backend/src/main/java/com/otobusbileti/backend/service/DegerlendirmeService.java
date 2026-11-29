package com.otobusbileti.backend.service;

/*Müşteri: seyahat ettiği sefere puan (1–5) ve yorum verme.

Kural (V306'daki trigger da aynı kuralı veritabanında uygular):
  müşterinin kendi siparişinde o sefere ait iptal edilmemiş bir bileti olmalı,
  sefer iptal edilmemiş olmalı ve kalkış zamanı geçmiş olmalı.
Her müşteri bir sefere tek değerlendirme yapar (PK: musteri_id, sefer_id); tekrar gönderirse
puan ve yorumu güncellenir (INSERT ... ON CONFLICT DO UPDATE).*/

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.otobusbileti.backend.dto.DegerlendirmeIstegi;
import com.otobusbileti.backend.dto.DegerlendirmeResponse;

@Service
public class DegerlendirmeService {

    private final JdbcTemplate jdbcTemplate;

    public DegerlendirmeService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public DegerlendirmeResponse kaydet(Integer musteriId, Integer seferId, DegerlendirmeIstegi istek) {
        // Kuralın hangi kısmının sağlanmadığını ayırt edip anlaşılır mesaj vermek için tek sorgu
        Map<String, Object> durum = jdbcTemplate.queryForMap("""
                SELECT COUNT(*)                                          AS bilet_sayisi,
                       COUNT(*) FILTER (WHERE b.bilet_durumu = 'AKTIF')  AS aktif_bilet,
                       BOOL_OR(s.sefer_durumu = 'IPTAL')                 AS sefer_iptal,
                       BOOL_OR(s.kalkis_zamani <= %s)                    AS kalkti
                FROM bilet b
                JOIN siparis sp ON sp.siparis_id = b.siparis_id
                JOIN sefer s    ON s.sefer_id    = b.sefer_id
                WHERE sp.musteri_id = ? AND b.sefer_id = ?
                """.formatted(IptalService.SIMDI), musteriId, seferId);

        if (((Number) durum.get("bilet_sayisi")).intValue() == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Bu sefere ait biletiniz bulunamadı");
        }
        if (Boolean.TRUE.equals(durum.get("sefer_iptal"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "İptal edilen sefer değerlendirilemez");
        }
        if (((Number) durum.get("aktif_bilet")).intValue() == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "İptal ettiğiniz yolculuk değerlendirilemez");
        }
        if (!Boolean.TRUE.equals(durum.get("kalkti"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Sefer henüz gerçekleşmedi; yolculuktan sonra değerlendirebilirsiniz");
        }

        String yorum = istek.yorum() == null || istek.yorum().isBlank() ? null : istek.yorum().trim();

        return jdbcTemplate.queryForObject("""
                INSERT INTO degerlendirme (musteri_id, sefer_id, puan, yorum, degerlendirme_tarihi)
                VALUES (?, ?, ?, ?, %s)
                ON CONFLICT (musteri_id, sefer_id) DO UPDATE
                    SET puan = EXCLUDED.puan,
                        yorum = EXCLUDED.yorum,
                        degerlendirme_tarihi = EXCLUDED.degerlendirme_tarihi
                RETURNING sefer_id, puan, yorum, degerlendirme_tarihi
                """.formatted(IptalService.SIMDI),
                (rs, i) -> new DegerlendirmeResponse(
                        rs.getInt("sefer_id"),
                        rs.getInt("puan"),
                        rs.getString("yorum"),
                        rs.getTimestamp("degerlendirme_tarihi").toLocalDateTime()),
                musteriId, seferId, istek.puan(), yorum);
    }

    // Müşterinin bir sefere verdiği değerlendirme (yoksa null)
    public DegerlendirmeResponse getir(Integer musteriId, Integer seferId) {
        List<DegerlendirmeResponse> sonuc = jdbcTemplate.query("""
                SELECT sefer_id, puan, yorum, degerlendirme_tarihi
                FROM degerlendirme
                WHERE musteri_id = ? AND sefer_id = ?
                """,
                (rs, i) -> new DegerlendirmeResponse(
                        rs.getInt("sefer_id"),
                        rs.getInt("puan"),
                        rs.getString("yorum"),
                        rs.getTimestamp("degerlendirme_tarihi").toLocalDateTime()),
                musteriId, seferId);
        return sonuc.isEmpty() ? null : sonuc.get(0);
    }
}
