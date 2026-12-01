package com.otobusbileti.backend.service;

/*Gişe görevlisi: gişeden bilet satışı, bilet/sipariş numarasıyla sipariş bulma, gişeden iptal ve şubenin günlük satış listesi.

Şube: görevlinin şubesi istekten değil, her istekte token'daki kullanıcıdan (kullanici_id → gise_gorevlisi.sube_id)
bulunur. Görevli başka şubeye atanırsa yetkisi yeniden giriş gerekmeden yeni şubeye geçer.

Şube kısıtı: görevli yalnızca biletleri kendi şubesinde satılmış (bilet.sube_id) siparişleri görür ve iptal eder.
Online siparişler gişede iptal edilmez (müşteri kendisi iptal eder). Başka şubenin ya da online siparişin
var olduğu da belli edilmez: "bulunamadı" (404) döner.

İptal: müşterinin online iptaliyle aynı kurallar (IptalService): sipariş komple iptal edilir, süre kuralı geçerlidir,
ödeme IADE_EDILDI olur. Ekranda TC maskelidir, görevli yolcunun kimliğini karşıdan kontrol eder.

Günlük satış listesi: şubede o gün (sipariş tarihi, Türkiye saati) satılan biletler; iptal edilenler de listelenir
ama ciroya katılmaz.*/

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.otobusbileti.backend.dto.GiseDtolari.GunlukSatis;
import com.otobusbileti.backend.dto.GiseDtolari.SatisSatiri;
import com.otobusbileti.backend.dto.GiseDtolari.Siparis;
import com.otobusbileti.backend.dto.GiseDtolari.SiparisBileti;
import com.otobusbileti.backend.dto.GiseDtolari.Sube;
import com.otobusbileti.backend.dto.IptalSonucu;
import com.otobusbileti.backend.dto.SatinAlmaRequest;
import com.otobusbileti.backend.dto.SatinAlmaResponse;

@Service
public class GiseService {

    private final JdbcTemplate jdbcTemplate;
    private final IptalService iptalService;
    private final SatinAlmaService satinAlmaService;

    public GiseService(JdbcTemplate jdbcTemplate, IptalService iptalService, SatinAlmaService satinAlmaService) {
        this.jdbcTemplate = jdbcTemplate;
        this.iptalService = iptalService;
        this.satinAlmaService = satinAlmaService;
    }

    public Sube subesi(Integer gorevliId) {
        List<Sube> sonuc = jdbcTemplate.query("""
                SELECT sb.sube_id, sb.sube_adi, t.terminal_adi, sh.sehir_adi
                FROM gise_gorevlisi gg
                JOIN sube     sb ON sb.sube_id     = gg.sube_id
                JOIN terminal t  ON t.terminal_id  = sb.terminal_id
                JOIN sehir    sh ON sh.sehir_id    = t.sehir_id
                WHERE gg.kullanici_id = ?
                """, (rs, i) -> new Sube(rs.getInt("sube_id"), rs.getString("sube_adi"),
                        rs.getString("terminal_adi"), rs.getString("sehir_adi")), gorevliId);
        if (sonuc.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Gişe görevlisi kaydınız bulunamadı");
        }
        return sonuc.get(0);
    }

    // ------------------------------------------------------------ Gişeden satış

    public SatinAlmaResponse biletSat(Integer gorevliId, SatinAlmaRequest request) {
        Sube sube = subesi(gorevliId);
        // Kayıtlı üye satışında üye, "Üye Bul" ile aynı sorguyla çözülür (uyeBul);
        // böylece ekranda bulunan üye satışta da kesin bulunur. Üye yoksa musteri_id = null (misafir).
        Integer uyeMusteriId = null;
        if (request != null && request.uyeTc() != null && !request.uyeTc().isBlank()) {
            uyeMusteriId = ((Number) uyeBul(request.uyeTc()).get("musteri_id")).intValue();
        }
        return satinAlmaService.gisedenBiletSatinAl(sube.subeId(), uyeMusteriId, request);
    }

    public Map<String, Object> uyeBul(String tc) {
        if (tc == null || !tc.trim().matches("^[0-9]{11}$")) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Geçerli 11 haneli T.C. Kimlik Numarası giriniz.");
        }
        // Üye, hesabındaki kendi TC'si ile bulunur (V310). Üyenin başkası adına aldığı biletlerdeki
        // yolcu TC'leri üyeyi getirmez; hiç bilet almamış üye de bulunur. TC benzersiz olduğundan en fazla bir sonuç döner.
        try {
            return jdbcTemplate.queryForMap(
                    """
                    SELECT k.kullanici_id AS musteri_id,
                           (k.ad || ' ' || k.soyad) AS ad_soyad,
                           k.tc_kimlik_no,
                           k.cinsiyet,
                           k.telefon,
                           k.eposta
                    FROM musteri m
                    JOIN kullanici k ON k.kullanici_id = m.kullanici_id
                    WHERE k.tc_kimlik_no = ?
                    """,
                    tc.trim()
            );
        } catch (EmptyResultDataAccessException e) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Bu T.C. Kimlik Numarasına kayıtlı üye bulunamadı. Misafir yolcu olarak devam edebilirsiniz.");
        }
    }

    // ------------------------------------------------------------ Sipariş bulma ve iptal

    public Siparis siparisBul(Integer gorevliId, Integer siparisId) {
        subeKontrolu(gorevliId, siparisId);
        return siparisGetir(siparisId);
    }

    public Siparis biletleSiparisBul(Integer gorevliId, Integer biletId) {
        List<Integer> siparis = jdbcTemplate.queryForList(
                "SELECT siparis_id FROM bilet WHERE bilet_id = ? AND sube_id = ?",
                Integer.class, biletId, subesi(gorevliId).subeId());
        if (siparis.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Şubenizde satılmış böyle bir bilet bulunamadı");
        }
        return siparisGetir(siparis.get(0));
    }

    public IptalSonucu iptalEt(Integer gorevliId, Integer siparisId) {
        subeKontrolu(gorevliId, siparisId);
        return iptalService.siparisIptal(siparisId, null);
    }

    // Sipariş görevlinin güncel şubesinde satılmamışsa (online ya da başka şube) yokmuş gibi davranılır
    private void subeKontrolu(Integer gorevliId, Integer siparisId) {
        Boolean subeninSiparisi = jdbcTemplate.queryForObject(
                "SELECT EXISTS (SELECT 1 FROM bilet WHERE siparis_id = ? AND sube_id = ?)",
                Boolean.class, siparisId, subesi(gorevliId).subeId());
        if (!Boolean.TRUE.equals(subeninSiparisi)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Şubenizde satılmış böyle bir sipariş bulunamadı");
        }
    }

    private Siparis siparisGetir(Integer siparisId) {
        List<SiparisBileti> biletler = jdbcTemplate.query("""
                SELECT * FROM v_bilet_detay WHERE siparis_id = ? ORDER BY kalkis_zamani, koltuk_no
                """, (rs, i) -> new SiparisBileti(
                        rs.getInt("bilet_id"),
                        rs.getInt("sefer_id"),
                        rs.getString("guzergah_adi"),
                        rs.getString("kalkis_sehri"),
                        rs.getString("varis_sehri"),
                        zaman(rs, "kalkis_zamani"),
                        rs.getString("yon"),
                        rs.getInt("koltuk_no"),
                        rs.getString("yolcu_ad_soyad"),
                        BiletService.tcMaskele(rs.getString("yolcu_tc")),
                        rs.getBigDecimal("bilet_fiyati"),
                        rs.getString("bilet_durumu"),
                        rs.getString("sefer_durumu")),
                siparisId);
        if (biletler.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sipariş bulunamadı");
        }

        int saat = iptalService.iptalSonSaat();
        return jdbcTemplate.queryForObject("""
                SELECT v.siparis_id, v.siparis_tarihi, v.siparis_durumu, v.seyahat_tipi, v.satis_kanali,
                       v.sube_adi, v.musteri_id IS NOT NULL AS uye_musteri,
                       v.odeme_tutari, v.odeme_yontemi, v.odeme_durumu, v.iptal_tarihi,
                       v.siparis_ilk_kalkis - make_interval(hours => ?) AS iptal_son_zamani,
                       (v.siparis_durumu = 'AKTIF'
                        AND v.siparis_ilk_kalkis - make_interval(hours => ?) > %s) AS iptal_edilebilir
                FROM v_bilet_detay v
                WHERE v.siparis_id = ?
                LIMIT 1
                """.formatted(IptalService.SIMDI),
                (rs, i) -> new Siparis(
                        rs.getInt("siparis_id"),
                        zaman(rs, "siparis_tarihi"),
                        rs.getString("siparis_durumu"),
                        rs.getString("seyahat_tipi"),
                        rs.getString("satis_kanali"),
                        rs.getString("sube_adi"),
                        rs.getBoolean("uye_musteri"),
                        rs.getBigDecimal("odeme_tutari"),
                        rs.getString("odeme_yontemi"),
                        rs.getString("odeme_durumu"),
                        zaman(rs, "iptal_tarihi"),
                        zaman(rs, "iptal_son_zamani"),
                        rs.getBoolean("iptal_edilebilir"),
                        biletler),
                saat, saat, siparisId);
    }

    // ------------------------------------------------------------ Günlük satışlar

    public GunlukSatis gunlukSatislar(Integer gorevliId, LocalDate tarih) {
        Sube sube = subesi(gorevliId);
        LocalDate gun = tarih != null ? tarih : bugun();

        List<SatisSatiri> satislar = jdbcTemplate.query("""
                SELECT bilet_id, siparis_id, siparis_tarihi, guzergah_adi, kalkis_zamani, koltuk_no,
                       yolcu_ad_soyad, bilet_fiyati, odeme_yontemi, bilet_durumu
                FROM v_bilet_detay
                WHERE sube_id = ? AND siparis_tarihi >= ? AND siparis_tarihi < ?
                ORDER BY siparis_tarihi DESC, siparis_id DESC, koltuk_no
                """, (rs, i) -> new SatisSatiri(
                        rs.getInt("bilet_id"),
                        rs.getInt("siparis_id"),
                        zaman(rs, "siparis_tarihi"),
                        rs.getString("guzergah_adi"),
                        zaman(rs, "kalkis_zamani"),
                        rs.getInt("koltuk_no"),
                        rs.getString("yolcu_ad_soyad"),
                        rs.getBigDecimal("bilet_fiyati"),
                        rs.getString("odeme_yontemi"),
                        rs.getString("bilet_durumu")),
                sube.subeId(), gun.atStartOfDay(), gun.plusDays(1).atStartOfDay());

        // Özet: iptal edilen biletler listede kalır ama ciroya ve sipariş sayısına katılmaz
        int aktif = 0;
        int iptal = 0;
        BigDecimal ciro = BigDecimal.ZERO;
        BigDecimal nakit = BigDecimal.ZERO;
        BigDecimal kart = BigDecimal.ZERO;
        Set<Integer> aktifSiparisler = new HashSet<>();
        for (SatisSatiri s : satislar) {
            if ("IPTAL".equals(s.biletDurumu())) {
                iptal++;
                continue;
            }
            aktif++;
            aktifSiparisler.add(s.siparisId());
            ciro = ciro.add(s.biletFiyati());
            if ("NAKIT".equals(s.odemeYontemi())) nakit = nakit.add(s.biletFiyati());
            else kart = kart.add(s.biletFiyati());
        }
        return new GunlukSatis(sube, gun, aktifSiparisler.size(), aktif, iptal, ciro, nakit, kart, satislar);
    }

    // Supabase UTC çalıştığı için "bugün" Türkiye saatine göre veritabanından alınır
    private LocalDate bugun() {
        return jdbcTemplate.queryForObject("SELECT (%s)::date".formatted(IptalService.SIMDI), LocalDate.class);
    }

    private static LocalDateTime zaman(ResultSet rs, String sutun) throws SQLException {
        Timestamp t = rs.getTimestamp(sutun);
        return t == null ? null : t.toLocalDateTime();
    }
}