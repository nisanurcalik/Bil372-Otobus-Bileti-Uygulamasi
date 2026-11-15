package com.otobusbileti.backend.service;

/*Yönetici modülü: otobüs ekleme ve koltukların otomatik oluşturulması.
Koltuk bir weak entity'dir (PK: otobus_id + koltuk_no); otobüs olmadan var olamaz.
Otobüs satırı ve tüm koltuk satırları TEK transaction'da eklenir:
koltuklardan biri bile eklenemezse otobüs kaydı da geri alınır (rollback).

Koltuk tipi kuralı (seed data ile aynı):
  2+1 → her sıra 3 koltuk; sıranın 1. koltuğu TEKLI, diğer ikisi CIFTLI (koltuk_no % 3 = 1 → TEKLI)
  2+2 → bütün koltuklar CIFTLI*/

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.otobusbileti.backend.dto.KoltukResponse;
import com.otobusbileti.backend.dto.OtobusIstegi;
import com.otobusbileti.backend.dto.OtobusResponse;

@Service
public class OtobusService {

    // Koltuk sayısı saklanmaz (derived), koltuk satırları sayılarak bulunur
    private static final String OTOBUS_SORGUSU = """
            SELECT o.otobus_id, o.plaka, o.model, o.koltuk_duzeni, COUNT(k.koltuk_no)::int AS koltuk_sayisi
            FROM otobus o
            LEFT JOIN koltuk k ON k.otobus_id = o.otobus_id
            """;
    private static final String GRUPLA = " GROUP BY o.otobus_id, o.plaka, o.model, o.koltuk_duzeni";

    private final JdbcTemplate jdbcTemplate;

    public OtobusService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<OtobusResponse> otobusler() {
        return jdbcTemplate.query(OTOBUS_SORGUSU + GRUPLA + " ORDER BY o.plaka", this::otobusOku);
    }

    @Transactional
    public OtobusResponse otobusEkle(OtobusIstegi istek) {
        String duzen = istek.koltukDuzeni();
        int sayi = istek.koltukSayisi();
        if ("2+1".equals(duzen) && sayi % 3 != 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "2+1 düzende koltuk sayısı 3'ün katı olmalı (her sırada 3 koltuk)");
        }
        String plaka = istek.plaka().trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);

        Integer otobusId;
        try {
            otobusId = jdbcTemplate.queryForObject("""
                    INSERT INTO otobus (plaka, model, koltuk_duzeni)
                    VALUES (?, ?, ?)
                    RETURNING otobus_id
                    """, Integer.class, plaka, istek.model().trim(), duzen);
        } catch (DuplicateKeyException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Bu plakayla kayıtlı bir otobüs var");
        }

        // Koltuklar tek tek değil, tek bir batch olarak gönderilir
        List<Object[]> koltuklar = new ArrayList<>(sayi);
        for (int no = 1; no <= sayi; no++) {
            koltuklar.add(new Object[] { otobusId, no, koltukTipi(duzen, no) });
        }
        jdbcTemplate.batchUpdate(
                "INSERT INTO koltuk (otobus_id, koltuk_no, koltuk_tipi) VALUES (?, ?, ?)", koltuklar);

        return new OtobusResponse(otobusId, plaka, istek.model().trim(), duzen, sayi);
    }

    public List<KoltukResponse> koltuklar(Integer otobusId) {
        Integer var = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM otobus WHERE otobus_id = ?", Integer.class, otobusId);
        if (var == null || var == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Otobüs bulunamadı");
        }
        return jdbcTemplate.query(
                "SELECT koltuk_no, koltuk_tipi FROM koltuk WHERE otobus_id = ? ORDER BY koltuk_no",
                (rs, i) -> new KoltukResponse(rs.getInt("koltuk_no"), rs.getString("koltuk_tipi")),
                otobusId);
    }

    // Koltuklar ON DELETE CASCADE ile birlikte silinir; seferi olan otobüs RESTRICT nedeniyle silinemez
    public void otobusSil(Integer otobusId) {
        try {
            int sayi = jdbcTemplate.update("DELETE FROM otobus WHERE otobus_id = ?", otobusId);
            if (sayi == 0) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Otobüs bulunamadı");
            }
        } catch (DataIntegrityViolationException e) {
            // Seferler silinmez (iptal edilir), bu yüzden "önce silin" denmez
            throw jdbcTemplate.queryForObject("""
                    SELECT o.plaka,
                           (SELECT COUNT(*) FROM sefer s WHERE s.otobus_id = o.otobus_id) AS sefer_sayisi
                    FROM otobus o WHERE o.otobus_id = ?
                    """, (rs, i) -> {
                        var bagli = SilmeMesaji.sirali();
                        bagli.put("sefer", rs.getInt("sefer_sayisi"));
                        return SilmeMesaji.olustur(rs.getString("plaka"), bagli,
                                "Seferi olan otobüs silinemez.");
                    }, otobusId);
        }
    }

    static String koltukTipi(String duzen, int koltukNo) {
        return ("2+1".equals(duzen) && koltukNo % 3 == 1) ? "TEKLI" : "CIFTLI";
    }

    private OtobusResponse otobusOku(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new OtobusResponse(
                rs.getInt("otobus_id"),
                rs.getString("plaka"),
                rs.getString("model"),
                rs.getString("koltuk_duzeni"),
                rs.getInt("koltuk_sayisi"));
    }
}
