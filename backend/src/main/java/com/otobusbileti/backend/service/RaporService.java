package com.otobusbileti.backend.service;

/*Yönetici raporları. Hesaplamaların hepsi V307'deki view'larda yapılır; burada yalnızca filtre,
sıralama ve satır sınırı uygulanır. Rapor ekranları Hafta 6'da bu endpoint'leri kullanacak.*/

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.springframework.jdbc.core.DataClassRowMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import com.otobusbileti.backend.dto.RaporDtolari.AylikCiro;
import com.otobusbileti.backend.dto.RaporDtolari.PopulerGuzergah;
import com.otobusbileti.backend.dto.RaporDtolari.SeferDoluluk;
import com.otobusbileti.backend.dto.RaporDtolari.SeferPuan;
import com.otobusbileti.backend.dto.RaporDtolari.SubeSatis;

@Service
public class RaporService {

    private static final int EN_FAZLA_SATIR = 500;

    private final JdbcTemplate jdbcTemplate;

    public RaporService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    // Kalkış tarihi [baslangic, bitis] aralığındaki seferlerin doluluğu; guzergahId verilirse yalnızca o güzergah
    public List<SeferDoluluk> seferDoluluk(LocalDate baslangic, LocalDate bitis, Integer guzergahId) {
        List<Object> p = new ArrayList<>(List.of(baslangic.atStartOfDay(), bitis.plusDays(1).atStartOfDay()));
        String sql = "SELECT * FROM v_rapor_sefer_doluluk WHERE kalkis_zamani >= ? AND kalkis_zamani < ?";
        if (guzergahId != null) {
            sql += " AND guzergah_id = ?";
            p.add(guzergahId);
        }
        sql += " ORDER BY kalkis_zamani, guzergah_adi LIMIT " + EN_FAZLA_SATIR;
        return jdbcTemplate.query(sql, new DataClassRowMapper<>(SeferDoluluk.class), p.toArray());
    }

    // En yeni ay başta
    public List<AylikCiro> aylikCiro() {
        return jdbcTemplate.query("SELECT * FROM v_rapor_aylik_ciro ORDER BY ay DESC",
                new DataClassRowMapper<>(AylikCiro.class));
    }

    public List<PopulerGuzergah> populerGuzergahlar(int limit) {
        return jdbcTemplate.query("SELECT * FROM v_rapor_populer_guzergah ORDER BY sira, guzergah_adi LIMIT ?",
                new DataClassRowMapper<>(PopulerGuzergah.class), sinirla(limit));
    }

    public List<SubeSatis> subeSatislari() {
        return jdbcTemplate.query("SELECT * FROM v_rapor_sube_satis ORDER BY ciro DESC, sube_adi",
                new DataClassRowMapper<>(SubeSatis.class));
    }

    // Puanı yüksekten düşüğe; eşitlikte daha çok değerlendirilen önce
    public List<SeferPuan> seferPuanlari(Integer guzergahId, int limit) {
        List<Object> p = new ArrayList<>();
        String sql = "SELECT * FROM v_rapor_sefer_puan";
        if (guzergahId != null) {
            sql += " WHERE guzergah_id = ?";
            p.add(guzergahId);
        }
        sql += " ORDER BY ortalama_puan DESC, degerlendirme_sayisi DESC, kalkis_zamani DESC LIMIT ?";
        p.add(sinirla(limit));
        return jdbcTemplate.query(sql, new DataClassRowMapper<>(SeferPuan.class), p.toArray());
    }

    private static int sinirla(int limit) {
        return Math.max(1, Math.min(limit, EN_FAZLA_SATIR));
    }
}
