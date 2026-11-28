package com.otobusbileti.backend.service;

/*Müşteri modülü: Biletlerim (geçmiş/gelecek), bilet detayı ve PDF verisi.
Bütün sorgular v_bilet_detay view'ından okur (V304).

Sahiplik: müşteri yalnızca kendi siparişlerindeki biletleri görür
(musteri_id = token'daki kullanıcı). Başkasının bileti istenirse "bulunamadı" denir;
bilet numarasının var olup olmadığı belli edilmez.

Geçmiş/gelecek: kalkis_zamani TIMESTAMP (saat dilimsiz, Türkiye saati) tutulur.
Supabase sunucusu UTC çalıştığı için şimdiki zaman Europe/Istanbul'a çevrilerek karşılaştırılır.

Hafta 4: detay, iptal edilebilirliği (IptalService'teki süre kuralı) ve müşterinin bu sefere verdiği
değerlendirmeyi de döner. Bilet iptali sipariş bazında IptalService'e devredilir.*/

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.otobusbileti.backend.dto.BiletDetay;
import com.otobusbileti.backend.dto.BiletOzeti;
import com.otobusbileti.backend.dto.IptalSonucu;

@Service
public class BiletService {

    private static final String SIMDI = "(now() AT TIME ZONE 'Europe/Istanbul')";

    private static final String OZET_SORGUSU = """
            SELECT bilet_id, siparis_id, sefer_id, guzergah_adi,
                   kalkis_sehri, kalkis_terminali, varis_sehri, varis_terminali,
                   kalkis_zamani, tahmini_varis_zamani, koltuk_no, yolcu_ad_soyad,
                   bilet_fiyati, bilet_durumu, sefer_durumu, seyahat_tipi, yon,
                   kalkis_zamani < %s AS gecmis
            FROM v_bilet_detay
            """.formatted(SIMDI);

    // İptal süresi (saat) iki kez parametre olarak verilir; değerlendirme müşterinin kendi kaydıdır
    private static final String DETAY_SORGUSU = """
            SELECT v.*, v.kalkis_zamani < %1$s AS gecmis,
                   v.siparis_ilk_kalkis - make_interval(hours => ?) AS iptal_son_zamani,
                   (v.siparis_durumu = 'AKTIF'
                    AND v.siparis_ilk_kalkis - make_interval(hours => ?) > %1$s) AS iptal_edilebilir,
                   (v.bilet_durumu = 'AKTIF' AND v.sefer_durumu = 'AKTIF'
                    AND v.kalkis_zamani <= %1$s) AS degerlendirilebilir,
                   d.puan, d.yorum
            FROM v_bilet_detay v
            LEFT JOIN degerlendirme d ON d.musteri_id = v.musteri_id AND d.sefer_id = v.sefer_id
            WHERE v.bilet_id = ? AND v.musteri_id = ?
            """.formatted(SIMDI);

    private final JdbcTemplate jdbcTemplate;
    private final IptalService iptalService;

    public BiletService(JdbcTemplate jdbcTemplate, IptalService iptalService) {
        this.jdbcTemplate = jdbcTemplate;
        this.iptalService = iptalService;
    }

    /*Müşterinin bileti üzerinden siparişini komple iptal eder (gidiş-dönüşte iki ayak, çok koltukta tüm koltuklar).
    Bilet başka bir müşterininse "bulunamadı" denir.*/
    public IptalSonucu iptalEt(Integer musteriId, Integer biletId) {
        List<Integer> siparis = jdbcTemplate.queryForList("""
                SELECT b.siparis_id
                FROM bilet b
                JOIN siparis sp ON sp.siparis_id = b.siparis_id
                WHERE b.bilet_id = ? AND sp.musteri_id = ?
                """, Integer.class, biletId, musteriId);
        if (siparis.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Bilet bulunamadı");
        }
        return iptalService.siparisIptal(siparis.get(0), musteriId);
    }

    // Biletlerim: müşterinin bütün biletleri (iptal edilenler dahil), en yeni kalkış başta
    public List<BiletOzeti> biletlerim(Integer musteriId) {
        return jdbcTemplate.query(
                OZET_SORGUSU + " WHERE musteri_id = ? ORDER BY kalkis_zamani DESC, siparis_id, koltuk_no",
                this::ozetOku, musteriId);
    }

    // Ekranda gösterilen detay: TC maskelenir
    public BiletDetay detay(Integer musteriId, Integer biletId) {
        return detayOku(musteriId, biletId, true);
    }

    // PDF'te bilet yolcunun kimliğiyle eşleşmeli: TC tam yazılır
    public BiletDetay pdfIcinDetay(Integer musteriId, Integer biletId) {
        return detayOku(musteriId, biletId, false);
    }

    private BiletDetay detayOku(Integer musteriId, Integer biletId, boolean tcMaskele) {
        List<BiletDetay> sonuc = jdbcTemplate.query(DETAY_SORGUSU, (rs, i) -> {
            String tc = rs.getString("yolcu_tc");
            return new BiletDetay(
                    rs.getInt("bilet_id"),
                    rs.getInt("siparis_id"),
                    rs.getTimestamp("siparis_tarihi").toLocalDateTime(),
                    rs.getString("seyahat_tipi"),
                    rs.getString("yon"),
                    rs.getBoolean("gecmis"),
                    rs.getInt("sefer_id"),
                    rs.getString("guzergah_adi"),
                    rs.getString("kalkis_sehri"),
                    rs.getString("kalkis_terminali"),
                    rs.getString("varis_sehri"),
                    rs.getString("varis_terminali"),
                    rs.getTimestamp("kalkis_zamani").toLocalDateTime(),
                    rs.getTimestamp("tahmini_varis_zamani").toLocalDateTime(),
                    rs.getInt("tahmini_sure"),
                    rs.getInt("mesafe_km"),
                    rs.getString("sefer_durumu"),
                    rs.getString("plaka"),
                    rs.getString("otobus_modeli"),
                    rs.getString("koltuk_duzeni"),
                    rs.getInt("koltuk_no"),
                    rs.getString("koltuk_tipi"),
                    rs.getString("yolcu_ad_soyad"),
                    tcMaskele ? tcMaskele(tc) : tc,
                    rs.getString("cinsiyet"),
                    rs.getBigDecimal("bilet_fiyati"),
                    rs.getString("bilet_durumu"),
                    rs.getString("satis_kanali"),
                    rs.getString("sube_adi"),
                    rs.getBigDecimal("odeme_tutari"),
                    rs.getString("odeme_yontemi"),
                    rs.getString("odeme_durumu"),
                    zaman(rs, "iptal_tarihi"),
                    zaman(rs, "iade_tarihi"),
                    zaman(rs, "iptal_son_zamani"),
                    rs.getBoolean("iptal_edilebilir"),
                    rs.getBoolean("degerlendirilebilir"),
                    rs.getObject("puan", Integer.class),
                    rs.getString("yorum"),
                    null);
        }, iptalService.iptalSonSaat(), iptalService.iptalSonSaat(), biletId, musteriId);

        if (sonuc.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Bilet bulunamadı");
        }
        BiletDetay d = sonuc.get(0);

        // Aynı siparişin diğer biletleri (gidiş-dönüş eşi, aynı siparişteki diğer koltuklar)
        List<BiletOzeti> digerleri = jdbcTemplate.query(
                OZET_SORGUSU + " WHERE siparis_id = ? AND bilet_id <> ? ORDER BY kalkis_zamani, koltuk_no",
                this::ozetOku, d.siparisId(), biletId);

        return d.siparisBiletleriyle(digerleri);
    }

    private static LocalDateTime zaman(ResultSet rs, String sutun) throws SQLException {
        Timestamp t = rs.getTimestamp(sutun);
        return t == null ? null : t.toLocalDateTime();
    }

    // 18274635290 → 182******90
    static String tcMaskele(String tc) {
        if (tc == null || tc.length() != 11) return tc;
        return tc.substring(0, 3) + "******" + tc.substring(9);
    }

    private BiletOzeti ozetOku(java.sql.ResultSet rs, int i) throws java.sql.SQLException {
        return new BiletOzeti(
                rs.getInt("bilet_id"),
                rs.getInt("siparis_id"),
                rs.getInt("sefer_id"),
                rs.getString("guzergah_adi"),
                rs.getString("kalkis_sehri"),
                rs.getString("kalkis_terminali"),
                rs.getString("varis_sehri"),
                rs.getString("varis_terminali"),
                rs.getTimestamp("kalkis_zamani").toLocalDateTime(),
                rs.getTimestamp("tahmini_varis_zamani").toLocalDateTime(),
                rs.getInt("koltuk_no"),
                rs.getString("yolcu_ad_soyad"),
                rs.getBigDecimal("bilet_fiyati"),
                rs.getString("bilet_durumu"),
                rs.getString("sefer_durumu"),
                rs.getString("seyahat_tipi"),
                rs.getString("yon"),
                rs.getBoolean("gecmis"));
    }
}
