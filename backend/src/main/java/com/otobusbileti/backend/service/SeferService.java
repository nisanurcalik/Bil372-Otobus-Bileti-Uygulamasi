package com.otobusbileti.backend.service;

/*kullanııcdan kalkisSehirId, varisSehirId, tarih vs alacak.
supabase SWL sorgusunu hazırlayacak
JdbcTemplate le veritabanına bağlanıp sorguyu çalıştırcak.
Veritabanından satır satır gelen ham sonuçları alır ve SeferAramaResponse kalıbına döküp liste halinde paketler*/

import java.time.LocalDate;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.otobusbileti.backend.dto.SeferAramaResponse;
import com.otobusbileti.backend.dto.SeferKoltukResponse;
import com.otobusbileti.backend.dto.SehirResponse;

@Service
public class SeferService {

    private final JdbcTemplate jdbcTemplate;

    // Spring Boot, veritabanına doğrudan SQL atabilmemiz için JdbcTemplate nesnesini buraya otomatik bağlar.
    public SeferService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<SeferAramaResponse> seferAra(Integer kalkisSehirId, Integer varisSehirId, LocalDate tarih) {
        // Supabase'de test edip çalıştırdığım SQL sorgusu:
        String sql = """
            SELECT 
                s.sefer_id,
                g.guzergah_adi,
                kt.terminal_adi AS kalkis_terminali,
                vt.terminal_adi AS varis_terminali,
                s.kalkis_zamani,
                s.taban_fiyat,
                o.model AS otobus_modeli,
                CAST(COUNT(DISTINCT k.koltuk_no) - COUNT(DISTINCT b.koltuk_no) AS INTEGER) AS bos_koltuk_sayisi,
                g.tahmini_sure AS tahmini_sure_dakika
            FROM sefer s
            JOIN guzergah g ON s.guzergah_id = g.guzergah_id
            JOIN terminal kt ON g.kalkis_terminal_id = kt.terminal_id
            JOIN terminal vt ON g.varis_terminal_id = vt.terminal_id
            JOIN otobus o ON s.otobus_id = o.otobus_id
            LEFT JOIN koltuk k ON o.otobus_id = k.otobus_id
            LEFT JOIN bilet b ON s.sefer_id = b.sefer_id AND b.bilet_durumu <> 'IPTAL'
            WHERE kt.sehir_id = ? 
              AND vt.sehir_id = ? 
              AND DATE(s.kalkis_zamani) = ?
              AND s.sefer_durumu = 'AKTIF'
              AND s.kalkis_zamani > %s
            GROUP BY s.sefer_id, g.guzergah_adi, kt.terminal_adi, vt.terminal_adi, s.kalkis_zamani, s.taban_fiyat, o.model, g.tahmini_sure
            ORDER BY s.kalkis_zamani ASC
        """.formatted(IptalService.SIMDI); // kalkışı geçmiş seferler listelenmez (Türkiye saati)

        //sorgudaki ? yerine parametreleri koyup ve gelen her satırı SeferAramaResponse objesine dönüştürcek
        return jdbcTemplate.query(sql, (rs, rowNum) -> new SeferAramaResponse(
                rs.getLong("sefer_id"),
                rs.getString("guzergah_adi"),
                rs.getString("kalkis_terminali"),
                rs.getString("varis_terminali"),
                rs.getTimestamp("kalkis_zamani").toLocalDateTime(),
                rs.getBigDecimal("taban_fiyat"),
                rs.getString("otobus_modeli"),
                rs.getInt("bos_koltuk_sayisi"),
                rs.getInt("tahmini_sure_dakika")
        ), kalkisSehirId, varisSehirId, java.sql.Date.valueOf(tarih));
    }

    public List<SehirResponse> sehirleriGetir() {
        String sql = "SELECT sehir_id, sehir_adi FROM sehir ORDER BY sehir_adi ASC";
        return jdbcTemplate.query(sql, (rs, rowNum) -> new SehirResponse(
                rs.getInt("sehir_id"),
                rs.getString("sehir_adi")
        ));
    }

    // Seçilen seferin otobüsündeki tüm koltukları, boş/dolu durumunu ve doluysa yolcu cinsiyetini getirir
    public List<SeferKoltukResponse> seferKoltuklariniGetir(Long seferId) {
        Integer seferVar = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sefer WHERE sefer_id = ?", Integer.class, seferId);
        if (seferVar == null || seferVar == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sefer bulunamadı");
        }

        String sql = """
            SELECT 
                k.koltuk_no,
                k.koltuk_tipi,
                o.koltuk_duzeni,
                (b.bilet_id IS NOT NULL) AS dolu,
                b.cinsiyet
            FROM sefer s
            JOIN otobus o ON s.otobus_id = o.otobus_id
            JOIN koltuk k ON o.otobus_id = k.otobus_id
            LEFT JOIN bilet b ON s.sefer_id = b.sefer_id 
                             AND k.koltuk_no = b.koltuk_no 
                             AND b.bilet_durumu <> 'IPTAL'
            WHERE s.sefer_id = ?
            ORDER BY k.koltuk_no ASC
        """;

        return jdbcTemplate.query(sql, (rs, rowNum) -> new SeferKoltukResponse(
                rs.getInt("koltuk_no"),
                rs.getString("koltuk_tipi"),
                rs.getString("koltuk_duzeni"),
                rs.getBoolean("dolu"),
                rs.getString("cinsiyet")
        ), seferId);
    }

}