package com.otobusbileti.backend.service;

/*Yönetici modülü: güzergah tanımlama.
Güzergah terminal'e iki rolle bağlanır (kalkar / varır); kalkış ve varış terminali aynı olamaz
(chk_guzergah_terminal). Seferi olan güzergah silinemez (sefer.guzergah_id ON DELETE RESTRICT),
terminalleri de değiştirilemez: satılmış biletlerin kalkış/varış yeri değişmiş olurdu.*/

import java.util.List;
import java.util.Objects;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.otobusbileti.backend.dto.GuzergahIstegi;
import com.otobusbileti.backend.dto.GuzergahResponse;

@Service
public class GuzergahService {

    private static final String GUZERGAH_SORGUSU = """
            SELECT g.guzergah_id, g.guzergah_adi,
                   g.kalkis_terminal_id, kt.terminal_adi AS kalkis_terminal_adi, ks.sehir_adi AS kalkis_sehir_adi,
                   g.varis_terminal_id,  vt.terminal_adi AS varis_terminal_adi,  vs.sehir_adi AS varis_sehir_adi,
                   g.tahmini_sure, g.mesafe_km,
                   (SELECT COUNT(*) FROM sefer s WHERE s.guzergah_id = g.guzergah_id)::int AS sefer_sayisi
            FROM guzergah g
            JOIN terminal kt ON kt.terminal_id = g.kalkis_terminal_id
            JOIN sehir    ks ON ks.sehir_id    = kt.sehir_id
            JOIN terminal vt ON vt.terminal_id = g.varis_terminal_id
            JOIN sehir    vs ON vs.sehir_id    = vt.sehir_id
            """;

    private final JdbcTemplate jdbcTemplate;

    public GuzergahService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<GuzergahResponse> guzergahlar() {
        return jdbcTemplate.query(GUZERGAH_SORGUSU + " ORDER BY g.guzergah_adi, g.guzergah_id", this::guzergahOku);
    }

    public GuzergahResponse guzergahEkle(GuzergahIstegi istek) {
        String ad = adBelirle(istek);
        try {
            Integer id = jdbcTemplate.queryForObject("""
                    INSERT INTO guzergah (guzergah_adi, kalkis_terminal_id, varis_terminal_id, tahmini_sure, mesafe_km)
                    VALUES (?, ?, ?, ?, ?)
                    RETURNING guzergah_id
                    """, Integer.class,
                    ad, istek.kalkisTerminalId(), istek.varisTerminalId(), istek.tahminiSure(), istek.mesafeKm());
            return guzergah(id);
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Güzergah bilgileri geçersiz");
        }
    }

    @Transactional
    public GuzergahResponse guzergahGuncelle(Integer id, GuzergahIstegi istek) {
        // Satır kilitlenir: kontrol ile güncelleme arasında bu güzergaha sefer eklenemez
        // (sefer INSERT'i FK kontrolü için güzergah satırında KEY SHARE kilidi ister)
        List<int[]> mevcut = jdbcTemplate.query(
                "SELECT kalkis_terminal_id, varis_terminal_id FROM guzergah WHERE guzergah_id = ? FOR UPDATE",
                (rs, i) -> new int[] { rs.getInt(1), rs.getInt(2) }, id);
        if (mevcut.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Güzergah bulunamadı");
        }

        boolean terminalDegisti = mevcut.get(0)[0] != istek.kalkisTerminalId()
                || mevcut.get(0)[1] != istek.varisTerminalId();
        if (terminalDegisti) {
            Integer seferSayisi = jdbcTemplate.queryForObject(
                    "SELECT COUNT(*) FROM sefer WHERE guzergah_id = ?", Integer.class, id);
            if (seferSayisi != null && seferSayisi > 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Bu güzergahın " + seferSayisi + " seferi var; kalkış/varış terminali değiştirilemez. "
                                + "Yalnızca ad, süre ve mesafe güncellenebilir.");
            }
        }

        String ad = adBelirle(istek);
        try {
            jdbcTemplate.update("""
                    UPDATE guzergah
                    SET guzergah_adi = ?, kalkis_terminal_id = ?, varis_terminal_id = ?, tahmini_sure = ?, mesafe_km = ?
                    WHERE guzergah_id = ?
                    """, ad, istek.kalkisTerminalId(), istek.varisTerminalId(), istek.tahminiSure(), istek.mesafeKm(), id);
            return guzergah(id);
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Güzergah bilgileri geçersiz");
        }
    }

    public void guzergahSil(Integer id) {
        try {
            int sayi = jdbcTemplate.update("DELETE FROM guzergah WHERE guzergah_id = ?", id);
            if (sayi == 0) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Güzergah bulunamadı");
            }
        } catch (DataIntegrityViolationException e) {
            // Seferler silinmez (iptal edilir), bu yüzden "önce silin" denmez
            throw jdbcTemplate.queryForObject("""
                    SELECT g.guzergah_adi,
                           (SELECT COUNT(*) FROM sefer s WHERE s.guzergah_id = g.guzergah_id) AS sefer_sayisi
                    FROM guzergah g WHERE g.guzergah_id = ?
                    """, (rs, i) -> {
                        var bagli = SilmeMesaji.sirali();
                        bagli.put("sefer", rs.getInt("sefer_sayisi"));
                        return SilmeMesaji.olustur(rs.getString("guzergah_adi"), bagli,
                                "Seferi olan güzergah silinemez.");
                    }, id);
        }
    }

    // Terminalleri doğrular; ad boşsa "Kalkış şehri - Varış şehri" üretir
    private String adBelirle(GuzergahIstegi istek) {
        if (Objects.equals(istek.kalkisTerminalId(), istek.varisTerminalId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Kalkış ve varış terminali aynı olamaz");
        }
        String varsayilanAd;
        try {
            varsayilanAd = jdbcTemplate.queryForObject("""
                    SELECT ks.sehir_adi || ' - ' || vs.sehir_adi
                    FROM terminal kt JOIN sehir ks ON ks.sehir_id = kt.sehir_id,
                         terminal vt JOIN sehir vs ON vs.sehir_id = vt.sehir_id
                    WHERE kt.terminal_id = ? AND vt.terminal_id = ?
                    """, String.class, istek.kalkisTerminalId(), istek.varisTerminalId());
        } catch (EmptyResultDataAccessException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Seçilen terminal bulunamadı");
        }
        String ad = istek.guzergahAdi();
        return (ad == null || ad.isBlank()) ? varsayilanAd : ad.trim();
    }

    private GuzergahResponse guzergah(Integer id) {
        return jdbcTemplate.queryForObject(GUZERGAH_SORGUSU + " WHERE g.guzergah_id = ?", this::guzergahOku, id);
    }

    private GuzergahResponse guzergahOku(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new GuzergahResponse(
                rs.getInt("guzergah_id"),
                rs.getString("guzergah_adi"),
                rs.getInt("kalkis_terminal_id"),
                rs.getString("kalkis_terminal_adi"),
                rs.getString("kalkis_sehir_adi"),
                rs.getInt("varis_terminal_id"),
                rs.getString("varis_terminal_adi"),
                rs.getString("varis_sehir_adi"),
                rs.getInt("tahmini_sure"),
                rs.getInt("mesafe_km"),
                rs.getInt("sefer_sayisi"));
    }
}
