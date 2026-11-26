package com.otobusbileti.backend.service;

/*Yönetici modülü: sefer planlama, şoför/muavin atama ve sefer iptali.

Kurallar
  - Sefer ileri bir tarihe planlanır; kalkmış ya da iptal edilmiş seferin ataması değiştirilemez, iptal edilemez.
  - Her seferin tam bir muavini (sefer.muavin_id NOT NULL) ve 1–2 şoförü (sefer_sofor.surus_sirasi IN (1,2)) olur.
  - Çakışma: aynı otobüs, muavin ya da şoför zaman aralığı çakışan iki AKTIF seferde olamaz.
    Seferin aralığı [kalkis_zamani, kalkis_zamani + guzergah.tahmini_sure) olarak hesaplanır.
  - Seferin otobüsü, güzergahı ve saati planlandıktan sonra değiştirilmez (satılmış biletler koltuğa bağlı);
    yanlış planlanan sefer iptal edilip yeniden planlanır.

Eşzamanlılık
  Çakışma kontrolü "oku → kontrol et → yaz" biçiminde olduğu için iki yönetici aynı anda aynı otobüse/personele
  sefer planlarsa ikisi de kontrolden geçebilirdi. Bunu önlemek için kullanılan otobüs ve personel satırları
  kontrol öncesinde SELECT ... FOR UPDATE ile kilitlenir; ikinci işlem birincinin commit'ini bekler ve kontrolü
  güncel veriyle yapar. Kilitler hep aynı sırayla alınır (otobüs → personel, personel kullanici_id sırasıyla),
  böylece deadlock oluşmaz.
  Sefer iptali, satın almanın da kullandığı sefer satırı kilidini (FOR UPDATE) alır: iptal sürerken o sefere
  bilet satılamaz, satış sürerken de sefer iptal edilemez.*/

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import com.otobusbileti.backend.dto.PersonelOzeti;
import com.otobusbileti.backend.dto.SeferAtamaIstegi;
import com.otobusbileti.backend.dto.SeferIptalResponse;
import com.otobusbileti.backend.dto.SeferPlanIstegi;
import com.otobusbileti.backend.dto.YonetimSeferResponse;

@Service
public class SeferYonetimService {

    private static final DateTimeFormatter GOSTERIM = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");

    // Satılan ve toplam koltuk sayısı, tahmini varış saklanmaz; sorguda hesaplanır
    private static final String SEFER_SORGUSU = """
            SELECT s.sefer_id, s.guzergah_id, g.guzergah_adi, s.otobus_id, o.plaka,
                   s.kalkis_zamani,
                   s.kalkis_zamani + g.tahmini_sure * INTERVAL '1 minute' AS tahmini_varis,
                   s.taban_fiyat, s.sefer_durumu,
                   s.muavin_id,      mk.ad || ' ' || mk.soyad AS muavin_adi,
                   ss1.sofor_id AS sofor1_id, k1.ad || ' ' || k1.soyad AS sofor1_adi,
                   ss2.sofor_id AS sofor2_id, k2.ad || ' ' || k2.soyad AS sofor2_adi,
                   (SELECT COUNT(*) FROM bilet b
                     WHERE b.sefer_id = s.sefer_id AND b.bilet_durumu <> 'IPTAL')::int AS satilan_koltuk,
                   (SELECT COUNT(*) FROM koltuk k WHERE k.otobus_id = s.otobus_id)::int AS toplam_koltuk
            FROM sefer s
            JOIN guzergah  g  ON g.guzergah_id  = s.guzergah_id
            JOIN otobus    o  ON o.otobus_id    = s.otobus_id
            JOIN kullanici mk ON mk.kullanici_id = s.muavin_id
            LEFT JOIN sefer_sofor ss1 ON ss1.sefer_id = s.sefer_id AND ss1.surus_sirasi = 1
            LEFT JOIN kullanici   k1  ON k1.kullanici_id = ss1.sofor_id
            LEFT JOIN sefer_sofor ss2 ON ss2.sefer_id = s.sefer_id AND ss2.surus_sirasi = 2
            LEFT JOIN kullanici   k2  ON k2.kullanici_id = ss2.sofor_id
            """;

    // Zaman aralığı [kalkış, kalkış + tahmini süre) yeni seferin aralığıyla kesişen AKTIF seferler
    private static final String CAKISMA_SORGUSU = """
            SELECT g.guzergah_adi, s.kalkis_zamani
            FROM sefer s
            JOIN guzergah g ON g.guzergah_id = s.guzergah_id
            WHERE s.sefer_durumu = 'AKTIF'
              AND s.sefer_id <> ?
              AND s.kalkis_zamani < ?
              AND s.kalkis_zamani + g.tahmini_sure * INTERVAL '1 minute' > ?
              AND %s
            ORDER BY s.kalkis_zamani
            LIMIT 1
            """;

    private final JdbcTemplate jdbcTemplate;

    public SeferYonetimService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    // ------------------------------------------------------------ Listeleme

    public List<YonetimSeferResponse> seferler(LocalDate tarih, Integer guzergahId) {
        LocalDate gun = tarih != null ? tarih : LocalDate.now();
        LocalDateTime simdi = LocalDateTime.now();
        List<Object> parametreler = new ArrayList<>(List.of(gun.atStartOfDay(), gun.plusDays(1).atStartOfDay()));
        String sql = SEFER_SORGUSU + " WHERE s.kalkis_zamani >= ? AND s.kalkis_zamani < ?";
        if (guzergahId != null) {
            sql += " AND s.guzergah_id = ?";
            parametreler.add(guzergahId);
        }
        sql += " ORDER BY s.kalkis_zamani, g.guzergah_adi";
        return jdbcTemplate.query(sql, (rs, i) -> seferOku(rs, simdi), parametreler.toArray());
    }

    public List<PersonelOzeti> soforler() {
        return personelListesi("sofor");
    }

    public List<PersonelOzeti> muavinler() {
        return personelListesi("muavin");
    }

    // ------------------------------------------------------------ Planlama

    @Transactional
    public YonetimSeferResponse seferPlanla(SeferPlanIstegi istek) {
        soforlerFarkliMi(istek.sofor1Id(), istek.sofor2Id());
        LocalDateTime kalkis = istek.kalkisZamani().withSecond(0).withNano(0);
        LocalDateTime simdi = LocalDateTime.now();
        if (!kalkis.isAfter(simdi)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Kalkış zamanı ileri bir tarih olmalı");
        }
        if (kalkis.isAfter(simdi.plusYears(1))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Sefer en fazla bir yıl sonrasına planlanabilir");
        }

        List<Integer> sureler = jdbcTemplate.queryForList(
                "SELECT tahmini_sure FROM guzergah WHERE guzergah_id = ? FOR SHARE", Integer.class, istek.guzergahId());
        if (sureler.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Seçilen güzergah bulunamadı");
        }
        LocalDateTime varis = kalkis.plusMinutes(sureler.get(0));

        // Kilit sırası: önce otobüs, sonra personel
        List<String> plakalar = jdbcTemplate.queryForList(
                "SELECT plaka FROM otobus WHERE otobus_id = ? FOR UPDATE", String.class, istek.otobusId());
        if (plakalar.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Seçilen otobüs bulunamadı");
        }
        Map<Integer, Personel> personel = personeliKilitleVeDogrula(istek.muavinId(), istek.sofor1Id(), istek.sofor2Id());

        cakismaKontrol(0, kalkis, varis, "s.otobus_id = ?", istek.otobusId(),
                plakalar.get(0) + " plakalı otobüs");
        personelCakismaKontrol(0, kalkis, varis, personel, istek.muavinId(), istek.sofor1Id(), istek.sofor2Id());

        Integer seferId = jdbcTemplate.queryForObject("""
                INSERT INTO sefer (guzergah_id, otobus_id, muavin_id, kalkis_zamani, taban_fiyat)
                VALUES (?, ?, ?, ?, ?)
                RETURNING sefer_id
                """, Integer.class,
                istek.guzergahId(), istek.otobusId(), istek.muavinId(), kalkis, istek.tabanFiyat());
        soforleriYaz(seferId, istek.sofor1Id(), istek.sofor2Id());

        return sefer(seferId);
    }

    // --------------------------------------------------------- Atama değişimi

    @Transactional
    public YonetimSeferResponse atamaGuncelle(Integer seferId, SeferAtamaIstegi istek) {
        soforlerFarkliMi(istek.sofor1Id(), istek.sofor2Id());

        // Kilit sırası: önce sefer, sonra personel
        Map<String, Object> s = seferiKilitle(seferId);
        degistirilebilirMi(s, "İptal edilmiş seferin ataması değiştirilemez",
                "Kalkış saati geçmiş seferin ataması değiştirilemez");
        LocalDateTime kalkis = (LocalDateTime) s.get("kalkis");
        LocalDateTime varis = kalkis.plusMinutes((Integer) s.get("sure"));

        Map<Integer, Personel> personel = personeliKilitleVeDogrula(istek.muavinId(), istek.sofor1Id(), istek.sofor2Id());
        personelCakismaKontrol(seferId, kalkis, varis, personel, istek.muavinId(), istek.sofor1Id(), istek.sofor2Id());

        jdbcTemplate.update("UPDATE sefer SET muavin_id = ? WHERE sefer_id = ?", istek.muavinId(), seferId);
        jdbcTemplate.update("DELETE FROM sefer_sofor WHERE sefer_id = ?", seferId);
        soforleriYaz(seferId, istek.sofor1Id(), istek.sofor2Id());

        return sefer(seferId);
    }

    // ---------------------------------------------------------------- İptal

    /*Sefer IPTAL yapılır ve o seferde bileti olan her sipariş komple iptal edilir:
    siparişin tüm biletleri (gidiş-dönüşte diğer ayak da) IPTAL, sipariş IPTAL, ödeme IADE_EDILDI.
    Ödeme siparişle 1:1 ve kısmi iade durumu olmadığı için yarım iptal yapılmaz.
    Üç UPDATE tek bir ifadede (data-modifying CTE) çalışır; hepsi aynı "etkilenen" listesini görür.*/
    @Transactional
    public SeferIptalResponse seferIptal(Integer seferId) {
        Map<String, Object> s = seferiKilitle(seferId);
        degistirilebilirMi(s, "Sefer zaten iptal edilmiş", "Kalkış saati geçmiş sefer iptal edilemez");

        jdbcTemplate.update("UPDATE sefer SET sefer_durumu = 'IPTAL' WHERE sefer_id = ?", seferId);

        return jdbcTemplate.queryForObject("""
                WITH etkilenen AS (
                    SELECT DISTINCT siparis_id
                    FROM bilet
                    WHERE sefer_id = ? AND bilet_durumu <> 'IPTAL'
                ),
                biletler AS (
                    UPDATE bilet SET bilet_durumu = 'IPTAL'
                    WHERE siparis_id IN (SELECT siparis_id FROM etkilenen) AND bilet_durumu <> 'IPTAL'
                    RETURNING bilet_id
                ),
                siparisler AS (
                    UPDATE siparis SET siparis_durumu = 'IPTAL'
                    WHERE siparis_id IN (SELECT siparis_id FROM etkilenen) AND siparis_durumu <> 'IPTAL'
                    RETURNING siparis_id
                ),
                odemeler AS (
                    UPDATE odeme SET odeme_durumu = 'IADE_EDILDI'
                    WHERE siparis_id IN (SELECT siparis_id FROM etkilenen) AND odeme_durumu = 'BASARILI'
                    RETURNING odeme_id
                )
                SELECT (SELECT COUNT(*) FROM biletler)::int   AS bilet_sayisi,
                       (SELECT COUNT(*) FROM siparisler)::int AS siparis_sayisi,
                       (SELECT COUNT(*) FROM odemeler)::int   AS odeme_sayisi
                """, (rs, i) -> new SeferIptalResponse(
                        seferId, rs.getInt("bilet_sayisi"), rs.getInt("siparis_sayisi")), seferId);
    }

    // -------------------------------------------------------------- Yardımcı

    private record Personel(int id, String adSoyad, boolean muavinMi, boolean soforMu) {}

    private List<PersonelOzeti> personelListesi(String altTablo) {
        // altTablo sabit bir değerdir ("sofor" / "muavin"), kullanıcıdan gelmez
        return jdbcTemplate.query("""
                SELECT k.kullanici_id, k.ad || ' ' || k.soyad AS ad_soyad, p.sicil_no
                FROM %s x
                JOIN personel  p ON p.kullanici_id = x.kullanici_id
                JOIN kullanici k ON k.kullanici_id = x.kullanici_id
                ORDER BY k.ad, k.soyad
                """.formatted(altTablo),
                (rs, i) -> new PersonelOzeti(rs.getInt("kullanici_id"), rs.getString("ad_soyad"), rs.getString("sicil_no")));
    }

    private static void soforlerFarkliMi(Integer sofor1Id, Integer sofor2Id) {
        if (sofor2Id != null && sofor2Id.equals(sofor1Id)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "1. ve 2. şoför aynı kişi olamaz");
        }
    }

    // Personel satırlarını kullanici_id sırasıyla kilitler; muavin/şoför olup olmadıklarını alt sınıf tablolarından doğrular
    private Map<Integer, Personel> personeliKilitleVeDogrula(Integer muavinId, Integer sofor1Id, Integer sofor2Id) {
        List<Integer> idler = new ArrayList<>(List.of(muavinId, sofor1Id));
        if (sofor2Id != null) idler.add(sofor2Id);
        Collections.sort(idler);

        String yerTutucular = idler.stream().map(id -> "?").collect(Collectors.joining(", "));
        Map<Integer, Personel> bulunan = jdbcTemplate.query("""
                SELECT p.kullanici_id, k.ad || ' ' || k.soyad AS ad_soyad,
                       (m.kullanici_id  IS NOT NULL) AS muavin_mi,
                       (so.kullanici_id IS NOT NULL) AS sofor_mu
                FROM personel p
                JOIN kullanici k ON k.kullanici_id = p.kullanici_id
                LEFT JOIN muavin m  ON m.kullanici_id  = p.kullanici_id
                LEFT JOIN sofor  so ON so.kullanici_id = p.kullanici_id
                WHERE p.kullanici_id IN (%s)
                ORDER BY p.kullanici_id
                FOR UPDATE OF p
                """.formatted(yerTutucular),
                (rs, i) -> new Personel(rs.getInt("kullanici_id"), rs.getString("ad_soyad"),
                        rs.getBoolean("muavin_mi"), rs.getBoolean("sofor_mu")),
                idler.toArray())
                .stream().collect(Collectors.toMap(Personel::id, Function.identity()));

        Personel muavin = bulunan.get(muavinId);
        if (muavin == null || !muavin.muavinMi()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Seçilen muavin bulunamadı");
        }
        for (Integer soforId : new Integer[] { sofor1Id, sofor2Id }) {
            if (soforId == null) continue;
            Personel sofor = bulunan.get(soforId);
            if (sofor == null || !sofor.soforMu()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Seçilen şoför bulunamadı");
            }
        }
        return bulunan;
    }

    private void personelCakismaKontrol(int haricSeferId, LocalDateTime kalkis, LocalDateTime varis,
            Map<Integer, Personel> personel, Integer muavinId, Integer sofor1Id, Integer sofor2Id) {
        cakismaKontrol(haricSeferId, kalkis, varis, "s.muavin_id = ?", muavinId,
                "Muavin " + personel.get(muavinId).adSoyad());
        for (Integer soforId : new Integer[] { sofor1Id, sofor2Id }) {
            if (soforId == null) continue;
            cakismaKontrol(haricSeferId, kalkis, varis,
                    "EXISTS (SELECT 1 FROM sefer_sofor ss WHERE ss.sefer_id = s.sefer_id AND ss.sofor_id = ?)",
                    soforId, "Şoför " + personel.get(soforId).adSoyad());
        }
    }

    private void cakismaKontrol(int haricSeferId, LocalDateTime kalkis, LocalDateTime varis,
            String kosul, Object deger, String kim) {
        List<String> cakisan = jdbcTemplate.query(CAKISMA_SORGUSU.formatted(kosul),
                (rs, i) -> rs.getString("guzergah_adi") + " ("
                        + rs.getTimestamp("kalkis_zamani").toLocalDateTime().format(GOSTERIM) + ")",
                haricSeferId, varis, kalkis, deger);
        if (!cakisan.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    kim + " bu saatlerde başka bir seferde: " + cakisan.get(0));
        }
    }

    private Map<String, Object> seferiKilitle(Integer seferId) {
        List<Map<String, Object>> satir = jdbcTemplate.query("""
                SELECT s.sefer_durumu, s.kalkis_zamani, g.tahmini_sure
                FROM sefer s
                JOIN guzergah g ON g.guzergah_id = s.guzergah_id
                WHERE s.sefer_id = ?
                FOR UPDATE OF s
                """, (rs, i) -> Map.<String, Object>of(
                        "durum", rs.getString("sefer_durumu"),
                        "kalkis", rs.getTimestamp("kalkis_zamani").toLocalDateTime(),
                        "sure", rs.getInt("tahmini_sure")),
                seferId);
        if (satir.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Sefer bulunamadı");
        }
        return satir.get(0);
    }

    private static void degistirilebilirMi(Map<String, Object> sefer, String iptalMesaji, String gecmisMesaji) {
        if ("IPTAL".equals(sefer.get("durum"))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, iptalMesaji);
        }
        if (!((LocalDateTime) sefer.get("kalkis")).isAfter(LocalDateTime.now())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, gecmisMesaji);
        }
    }

    private void soforleriYaz(Integer seferId, Integer sofor1Id, Integer sofor2Id) {
        jdbcTemplate.update("INSERT INTO sefer_sofor (sefer_id, sofor_id, surus_sirasi) VALUES (?, ?, 1)",
                seferId, sofor1Id);
        if (sofor2Id != null) {
            jdbcTemplate.update("INSERT INTO sefer_sofor (sefer_id, sofor_id, surus_sirasi) VALUES (?, ?, 2)",
                    seferId, sofor2Id);
        }
    }

    private YonetimSeferResponse sefer(Integer seferId) {
        LocalDateTime simdi = LocalDateTime.now();
        return jdbcTemplate.queryForObject(SEFER_SORGUSU + " WHERE s.sefer_id = ?",
                (rs, i) -> seferOku(rs, simdi), seferId);
    }

    private YonetimSeferResponse seferOku(java.sql.ResultSet rs, LocalDateTime simdi) throws java.sql.SQLException {
        LocalDateTime kalkis = rs.getTimestamp("kalkis_zamani").toLocalDateTime();
        return new YonetimSeferResponse(
                rs.getInt("sefer_id"),
                rs.getInt("guzergah_id"),
                rs.getString("guzergah_adi"),
                rs.getInt("otobus_id"),
                rs.getString("plaka"),
                kalkis,
                rs.getTimestamp("tahmini_varis").toLocalDateTime(),
                rs.getBigDecimal("taban_fiyat"),
                rs.getString("sefer_durumu"),
                !kalkis.isAfter(simdi),
                rs.getInt("muavin_id"),
                rs.getString("muavin_adi"),
                rs.getObject("sofor1_id", Integer.class),
                rs.getString("sofor1_adi"),
                rs.getObject("sofor2_id", Integer.class),
                rs.getString("sofor2_adi"),
                rs.getInt("satilan_koltuk"),
                rs.getInt("toplam_koltuk"));
    }
}
