package com.otobusbileti.backend.service;

/*Yönetici modülü: şehir, terminal ve şube tanımları.
Hiyerarşi: sehir 1─N terminal 1─N sube. FK'ler ON DELETE RESTRICT olduğundan
altında kayıt bulunan bir üst kayıt silinemez; veritabanının verdiği hata
burada yakalanıp kullanıcıya anlaşılır bir mesaja çevrilir.*/

import java.util.List;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.otobusbileti.backend.dto.SehirIstegi;
import com.otobusbileti.backend.dto.SehirResponse;
import com.otobusbileti.backend.dto.SubeIstegi;
import com.otobusbileti.backend.dto.SubeResponse;
import com.otobusbileti.backend.dto.TerminalIstegi;
import com.otobusbileti.backend.dto.TerminalResponse;

@Service
public class TanimService {

    private static final String TERMINAL_SORGUSU = """
            SELECT t.terminal_id, t.sehir_id, s.sehir_adi, t.terminal_adi
            FROM terminal t
            JOIN sehir s ON s.sehir_id = t.sehir_id
            """;

    private static final String SUBE_SORGUSU = """
            SELECT sb.sube_id, sb.terminal_id, t.terminal_adi, s.sehir_adi, sb.sube_adi, sb.telefon
            FROM sube sb
            JOIN terminal t ON t.terminal_id = sb.terminal_id
            JOIN sehir s ON s.sehir_id = t.sehir_id
            """;

    private final JdbcTemplate jdbcTemplate;

    public TanimService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    // ---------------------------------------------------------------- Şehir

    public List<SehirResponse> sehirler() {
        return jdbcTemplate.query("SELECT sehir_id, sehir_adi FROM sehir ORDER BY sehir_adi",
                (rs, i) -> new SehirResponse(rs.getInt("sehir_id"), rs.getString("sehir_adi")));
    }

    public SehirResponse sehirEkle(SehirIstegi istek) {
        String ad = istek.sehirAdi().trim();
        try {
            Integer id = jdbcTemplate.queryForObject(
                    "INSERT INTO sehir (sehir_adi) VALUES (?) RETURNING sehir_id", Integer.class, ad);
            return new SehirResponse(id, ad);
        } catch (DuplicateKeyException e) {
            throw cakisma("Bu adla kayıtlı bir şehir var");
        }
    }

    public SehirResponse sehirGuncelle(Integer id, SehirIstegi istek) {
        String ad = istek.sehirAdi().trim();
        try {
            int sayi = jdbcTemplate.update("UPDATE sehir SET sehir_adi = ? WHERE sehir_id = ?", ad, id);
            bulunduMu(sayi, "Şehir bulunamadı");
            return new SehirResponse(id, ad);
        } catch (DuplicateKeyException e) {
            throw cakisma("Bu adla kayıtlı bir şehir var");
        }
    }

    public void sehirSil(Integer id) {
        try {
            bulunduMu(jdbcTemplate.update("DELETE FROM sehir WHERE sehir_id = ?", id), "Şehir bulunamadı");
        } catch (DataIntegrityViolationException e) {
            throw jdbcTemplate.queryForObject("""
                    SELECT s.sehir_adi,
                           (SELECT COUNT(*) FROM terminal t WHERE t.sehir_id = s.sehir_id) AS terminal_sayisi,
                           (SELECT COUNT(*) FROM sube sb JOIN terminal t ON t.terminal_id = sb.terminal_id
                             WHERE t.sehir_id = s.sehir_id) AS sube_sayisi
                    FROM sehir s WHERE s.sehir_id = ?
                    """, (rs, i) -> {
                        var bagli = SilmeMesaji.sirali();
                        bagli.put("terminal", rs.getInt("terminal_sayisi"));
                        bagli.put("şube", rs.getInt("sube_sayisi"));
                        return SilmeMesaji.olustur(rs.getString("sehir_adi"), bagli, "Önce bunları silin.");
                    }, id);
        }
    }

    // ------------------------------------------------------------- Terminal

    public List<TerminalResponse> terminaller(Integer sehirId) {
        if (sehirId != null) {
            return jdbcTemplate.query(TERMINAL_SORGUSU + " WHERE t.sehir_id = ? ORDER BY t.terminal_adi",
                    this::terminalOku, sehirId);
        }
        return jdbcTemplate.query(TERMINAL_SORGUSU + " ORDER BY s.sehir_adi, t.terminal_adi", this::terminalOku);
    }

    public TerminalResponse terminalEkle(TerminalIstegi istek) {
        try {
            Integer id = jdbcTemplate.queryForObject(
                    "INSERT INTO terminal (sehir_id, terminal_adi) VALUES (?, ?) RETURNING terminal_id",
                    Integer.class, istek.sehirId(), istek.terminalAdi().trim());
            return terminal(id);
        } catch (DuplicateKeyException e) {
            throw cakisma("Bu şehirde aynı adlı bir terminal var");
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Seçilen şehir bulunamadı");
        }
    }

    public TerminalResponse terminalGuncelle(Integer id, TerminalIstegi istek) {
        try {
            int sayi = jdbcTemplate.update(
                    "UPDATE terminal SET sehir_id = ?, terminal_adi = ? WHERE terminal_id = ?",
                    istek.sehirId(), istek.terminalAdi().trim(), id);
            bulunduMu(sayi, "Terminal bulunamadı");
            return terminal(id);
        } catch (DuplicateKeyException e) {
            throw cakisma("Bu şehirde aynı adlı bir terminal var");
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Seçilen şehir bulunamadı");
        }
    }

    public void terminalSil(Integer id) {
        try {
            bulunduMu(jdbcTemplate.update("DELETE FROM terminal WHERE terminal_id = ?", id), "Terminal bulunamadı");
        } catch (DataIntegrityViolationException e) {
            throw jdbcTemplate.queryForObject("""
                    SELECT t.terminal_adi,
                           (SELECT COUNT(*) FROM sube sb WHERE sb.terminal_id = t.terminal_id) AS sube_sayisi,
                           (SELECT COUNT(*) FROM guzergah g
                             WHERE t.terminal_id IN (g.kalkis_terminal_id, g.varis_terminal_id)) AS guzergah_sayisi
                    FROM terminal t WHERE t.terminal_id = ?
                    """, (rs, i) -> {
                        var bagli = SilmeMesaji.sirali();
                        bagli.put("şube", rs.getInt("sube_sayisi"));
                        bagli.put("güzergah", rs.getInt("guzergah_sayisi"));
                        return SilmeMesaji.olustur(rs.getString("terminal_adi"), bagli, "Önce bunları silin.");
                    }, id);
        }
    }

    private TerminalResponse terminal(Integer id) {
        return jdbcTemplate.queryForObject(TERMINAL_SORGUSU + " WHERE t.terminal_id = ?", this::terminalOku, id);
    }

    private TerminalResponse terminalOku(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new TerminalResponse(
                rs.getInt("terminal_id"),
                rs.getInt("sehir_id"),
                rs.getString("sehir_adi"),
                rs.getString("terminal_adi"));
    }

    // ----------------------------------------------------------------- Şube

    public List<SubeResponse> subeler() {
        return jdbcTemplate.query(SUBE_SORGUSU + " ORDER BY s.sehir_adi, t.terminal_adi, sb.sube_adi", this::subeOku);
    }

    public SubeResponse subeEkle(SubeIstegi istek) {
        try {
            Integer id = jdbcTemplate.queryForObject(
                    "INSERT INTO sube (terminal_id, sube_adi, telefon) VALUES (?, ?, ?) RETURNING sube_id",
                    Integer.class, istek.terminalId(), istek.subeAdi().trim(), bosIseNull(istek.telefon()));
            return sube(id);
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Seçilen terminal bulunamadı");
        }
    }

    public SubeResponse subeGuncelle(Integer id, SubeIstegi istek) {
        try {
            int sayi = jdbcTemplate.update(
                    "UPDATE sube SET terminal_id = ?, sube_adi = ?, telefon = ? WHERE sube_id = ?",
                    istek.terminalId(), istek.subeAdi().trim(), bosIseNull(istek.telefon()), id);
            bulunduMu(sayi, "Şube bulunamadı");
            return sube(id);
        } catch (DataIntegrityViolationException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Seçilen terminal bulunamadı");
        }
    }

    public void subeSil(Integer id) {
        try {
            bulunduMu(jdbcTemplate.update("DELETE FROM sube WHERE sube_id = ?", id), "Şube bulunamadı");
        } catch (DataIntegrityViolationException e) {
            // Biletler satış geçmişidir, silinmez; bu yüzden "önce silin" denmez
            throw jdbcTemplate.queryForObject("""
                    SELECT sb.sube_adi,
                           (SELECT COUNT(*) FROM gise_gorevlisi g WHERE g.sube_id = sb.sube_id) AS gorevli_sayisi,
                           (SELECT COUNT(*) FROM bilet b WHERE b.sube_id = sb.sube_id) AS bilet_sayisi
                    FROM sube sb WHERE sb.sube_id = ?
                    """, (rs, i) -> {
                        var bagli = SilmeMesaji.sirali();
                        bagli.put("gişe görevlisi", rs.getInt("gorevli_sayisi"));
                        bagli.put("satılmış bilet", rs.getInt("bilet_sayisi"));
                        return SilmeMesaji.olustur(rs.getString("sube_adi"), bagli,
                                "Satış geçmişi olan şube silinemez; görevliler başka şubeye aktarılabilir.");
                    }, id);
        }
    }

    private SubeResponse sube(Integer id) {
        return jdbcTemplate.queryForObject(SUBE_SORGUSU + " WHERE sb.sube_id = ?", this::subeOku, id);
    }

    private SubeResponse subeOku(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new SubeResponse(
                rs.getInt("sube_id"),
                rs.getInt("terminal_id"),
                rs.getString("terminal_adi"),
                rs.getString("sehir_adi"),
                rs.getString("sube_adi"),
                rs.getString("telefon"));
    }

    // -------------------------------------------------------------- Yardımcı

    private static void bulunduMu(int etkilenenSatir, String mesaj) {
        if (etkilenenSatir == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, mesaj);
        }
    }

    private static ResponseStatusException cakisma(String mesaj) {
        return new ResponseStatusException(HttpStatus.CONFLICT, mesaj);
    }

    private static String bosIseNull(String deger) {
        return (deger == null || deger.isBlank()) ? null : deger.trim();
    }
}
