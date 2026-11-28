package com.otobusbileti.backend.service;

/*Sipariş iptali ve iade kaydı. Müşterinin online iptali (Hafta 4) ve gişeden iptal (Hafta 5) aynı metodu kullanır.

Kurallar
  - İptal sipariş bazındadır: siparişin bütün biletleri birlikte iptal edilir. Gidiş-dönüş siparişinde gidiş ve
    dönüş birlikte, çok koltuklu siparişte bütün koltuklar birlikte iptal olur. Ödeme siparişle 1:1 olduğu ve
    kısmi iade durumu bulunmadığı için yarım iptal yapılmaz (yöneticinin sefer iptaliyle aynı kural).
  - Süre kuralı: siparişteki ilk kalkıştan en geç bilet.iptal-son-saat saat öncesine kadar iptal edilebilir.
    Gidiş-dönüşte ilk kalkış gidiş seferidir; gidiş yaklaştıysa ya da kalktıysa sipariş artık iptal edilemez.
  - İade kaydı: bilet → IPTAL, sipariş → IPTAL, ödeme → IADE_EDILDI. Gerçek para iadesi yapılmaz (kapsam dışı).
    İptal ve iade zamanlarını V306'daki trigger'lar yazar.

Eşzamanlılık
  Sipariş satırı SELECT ... FOR UPDATE ile kilitlenir; aynı siparişe gelen ikinci iptal isteği (çift tıklama,
  müşteri ve gişe aynı anda) ilkinin commit'ini bekler, sonra siparişi IPTAL görür ve "zaten iptal" hatası alır.
  Yöneticinin sefer iptali de bu siparişin satırlarını UPDATE ettiği için aynı kilitte sıraya girer.*/

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.otobusbileti.backend.dto.IptalSonucu;

@Service
public class IptalService {

    static final String SIMDI = "(now() AT TIME ZONE 'Europe/Istanbul')";
    private static final DateTimeFormatter GOSTERIM = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");

    private final JdbcTemplate jdbcTemplate;
    private final int iptalSonSaat;

    public IptalService(JdbcTemplate jdbcTemplate, @Value("${bilet.iptal-son-saat:3}") int iptalSonSaat) {
        this.jdbcTemplate = jdbcTemplate;
        this.iptalSonSaat = iptalSonSaat;
    }

    // Kalkıştan kaç saat öncesine kadar iptal edilebilir (ekranlarda gösterilir)
    public int iptalSonSaat() {
        return iptalSonSaat;
    }

    /*Siparişi komple iptal eder.
    musteriId verilirse (online iptal) sipariş o müşteriye ait olmalı; başkasınınki "bulunamadı" sayılır.
    musteriId null ise (gişe) sahiplik kontrolü yapılmaz.*/
    @Transactional
    public IptalSonucu siparisIptal(Integer siparisId, Integer musteriId) {
        List<Map<String, Object>> satir = jdbcTemplate.queryForList(
                "SELECT musteri_id, siparis_durumu FROM siparis WHERE siparis_id = ? FOR UPDATE", siparisId);
        if (satir.isEmpty() || (musteriId != null && !musteriId.equals(satir.get(0).get("musteri_id")))) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sipariş bulunamadı");
        }
        if ("IPTAL".equals(satir.get(0).get("siparis_durumu"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Bu sipariş zaten iptal edilmiş");
        }

        // Siparişin ilk kalkışı ve iptal için son zaman (Türkiye saatiyle karşılaştırılır)
        Map<String, Object> zaman = jdbcTemplate.queryForMap("""
                SELECT MIN(s.kalkis_zamani)                                   AS ilk_kalkis,
                       MIN(s.kalkis_zamani) - make_interval(hours => ?) > %s  AS suresi_var
                FROM bilet b
                JOIN sefer s ON s.sefer_id = b.sefer_id
                WHERE b.siparis_id = ? AND b.bilet_durumu = 'AKTIF'
                """.formatted(SIMDI), iptalSonSaat, siparisId);
        if (zaman.get("ilk_kalkis") == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Siparişte iptal edilecek aktif bilet yok");
        }
        if (!Boolean.TRUE.equals(zaman.get("suresi_var"))) {
            LocalDateTime ilkKalkis = ((java.sql.Timestamp) zaman.get("ilk_kalkis")).toLocalDateTime();
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Bilet kalkıştan en geç " + iptalSonSaat + " saat önce iptal edilebilir (son iptal zamanı: "
                            + ilkKalkis.minusHours(iptalSonSaat).format(GOSTERIM) + ")");
        }

        int iptalEdilenBilet = jdbcTemplate.update(
                "UPDATE bilet SET bilet_durumu = 'IPTAL' WHERE siparis_id = ? AND bilet_durumu = 'AKTIF'", siparisId);

        LocalDateTime iptalTarihi = jdbcTemplate.queryForObject(
                "UPDATE siparis SET siparis_durumu = 'IPTAL' WHERE siparis_id = ? RETURNING iptal_tarihi",
                LocalDateTime.class, siparisId);

        // Ödemesi olmayan sipariş beklenmez (satın alma ödemeyle aynı transaction'da yazılır); yine de boş dönebilir
        List<BigDecimal> iade = jdbcTemplate.queryForList("""
                UPDATE odeme SET odeme_durumu = 'IADE_EDILDI'
                WHERE siparis_id = ? AND odeme_durumu <> 'IADE_EDILDI'
                RETURNING tutar
                """, BigDecimal.class, siparisId);

        return new IptalSonucu(siparisId, iptalEdilenBilet, iade.isEmpty() ? BigDecimal.ZERO : iade.get(0), iptalTarihi);
    }
}
