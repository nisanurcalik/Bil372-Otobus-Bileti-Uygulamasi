package com.otobusbileti.backend;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.otobusbileti.backend.controller.GiseController;
import com.otobusbileti.backend.controller.RaporController;
import com.otobusbileti.backend.dto.KullaniciBilgisi;
import com.otobusbileti.backend.service.TokenService;

/*Hafta 6: endpoint bazlı yetki kontrolleri (docs/yetki-matrisi.md).

1) Rol: token yok → 401, yanlış rol → 403, doğru rol → 200; 401/403 gövdesi { "mesaj": ... }.
2) @PreAuthorize: URL kuralı olmasa da controller metodu yanlış role kapalı.
3) Sahiplik: müşteri başkasının biletine, gişe başka şubenin / online siparişine erişemez (404).
4) Yönetici yetki seviyesi: yalnızca kendinden düşük seviyedeki yöneticiler üzerinde işlem.

İstekler gerçek HTTP zincirinden geçer (MockMvc + TokenService'in ürettiği gerçek JWT).
Test kendi kullanıcılarını, seferini ve siparişlerini oluşturur ve siler; seed hesaplarına yazmaz.*/
@SpringBootTest(properties = "spring.datasource.hikari.data-source-properties.prepareThreshold=0")
@AutoConfigureMockMvc
class YetkiTest {

    private static final String TEST_TC = "99999999933";
    private static final String TEST_EPOSTA = "yetkitest.%s@test.local";

    @Autowired private MockMvc mvc;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TokenService tokenService;
    @Autowired private JwtEncoder jwtEncoder;
    @Autowired private RaporController raporController;
    @Autowired private GiseController giseController;

    private final List<Integer> testSeferleri = new ArrayList<>();

    private Integer musteri;
    private Integer digerMusteri;
    private Integer giseA;          // A şubesinin görevlisi
    private Integer subeA;
    private Integer giseB;          // başka şubenin görevlisi
    private Integer subeB;

    private String musteriToken;
    private String giseToken;
    private String yoneticiToken;

    @BeforeEach
    void hazirlik() {
        List<Integer> musteriler = jdbc.queryForList(
                "SELECT kullanici_id FROM musteri ORDER BY kullanici_id LIMIT 2", Integer.class);
        musteri = musteriler.get(0);
        digerMusteri = musteriler.get(1);

        giseA = jdbc.queryForObject("SELECT MIN(kullanici_id) FROM gise_gorevlisi", Integer.class);
        subeA = jdbc.queryForObject("SELECT sube_id FROM gise_gorevlisi WHERE kullanici_id = ?", Integer.class, giseA);
        Map<String, Object> b = jdbc.queryForMap("""
                SELECT kullanici_id, sube_id FROM gise_gorevlisi WHERE sube_id <> ? ORDER BY kullanici_id LIMIT 1
                """, subeA);
        giseB = (Integer) b.get("kullanici_id");
        subeB = (Integer) b.get("sube_id");

        musteriToken = token(musteri, "MUSTERI");
        giseToken = token(giseA, "GISE_GOREVLISI");
        yoneticiToken = token(yonetici(2), "YONETICI");
    }

    @AfterEach
    void temizle() {
        for (Integer s : testSeferleri) {
            List<Integer> siparisler = jdbc.queryForList(
                    "SELECT DISTINCT siparis_id FROM bilet WHERE sefer_id = ?", Integer.class, s);
            jdbc.update("DELETE FROM bilet WHERE sefer_id = ?", s);
            for (Integer sp : siparisler) {
                jdbc.update("DELETE FROM odeme WHERE siparis_id = ?", sp);
                jdbc.update("DELETE FROM siparis WHERE siparis_id = ?", sp);
            }
            jdbc.update("DELETE FROM sefer WHERE sefer_id = ?", s);
        }
        testSeferleri.clear();
        // Test kullanıcıları: personel/yonetici satırları ON DELETE CASCADE ile gider
        jdbc.update("DELETE FROM kullanici WHERE eposta LIKE 'yetkitest.%@test.local'");
    }

    // ------------------------------------------------------------ Yardımcılar

    private String token(Integer kullaniciId, String rol) {
        return tokenService.uret(new KullaniciBilgisi(kullaniciId, "Test", "Test", "test@test.local", null, rol));
    }

    private ResultActions istek(MockHttpServletRequestBuilder istek, String token) throws Exception {
        if (token != null) istek.header("Authorization", "Bearer " + token);
        return mvc.perform(istek.contentType(MediaType.APPLICATION_JSON));
    }

    // Hata yanıtı ön yüzün gösterebildiği tek biçimde: { "mesaj": "..." }
    private static void mesajli(ResultActions sonuc) throws Exception {
        sonuc.andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
             .andExpect(jsonPath("$.mesaj").isNotEmpty());
    }

    // Doğrudan SQL ile test yöneticisi (seed hesaplarına dokunmamak için)
    private Integer yonetici(int seviye) {
        Integer id = jdbc.queryForObject("""
                INSERT INTO kullanici (ad, soyad, eposta, sifre_hash, kullanici_tipi)
                VALUES ('Yetki', 'Test', ?, 'kullanilmaz', 'PERSONEL')
                RETURNING kullanici_id
                """, Integer.class, TEST_EPOSTA.formatted(UUID.randomUUID()));
        jdbc.update("""
                INSERT INTO personel (kullanici_id, sicil_no, ise_giris_tarihi, personel_tipi)
                VALUES (?, ?, CURRENT_DATE, 'YONETICI')
                """, id, "YT" + id);
        jdbc.update("INSERT INTO yonetici (kullanici_id, yetki_seviyesi) VALUES (?, ?)", id, seviye);
        return id;
    }

    private Integer sefer() {
        Integer id = jdbc.queryForObject("""
                INSERT INTO sefer (guzergah_id, otobus_id, muavin_id, kalkis_zamani, taban_fiyat)
                SELECT 1, 1, (SELECT MIN(kullanici_id) FROM muavin),
                       date_trunc('minute', now() AT TIME ZONE 'Europe/Istanbul') + interval '10 days', 300
                RETURNING sefer_id
                """, Integer.class);
        testSeferleri.add(id);
        return id;
    }

    // musteriId null değilse online, subeId doluysa gişe satışı; ilk bileti döner
    private Integer bilet(Integer seferId, int koltuk, Integer musteriId, Integer subeId) {
        Integer siparisId = jdbc.queryForObject(
                "INSERT INTO siparis (musteri_id) VALUES (?) RETURNING siparis_id", Integer.class, musteriId);
        Integer biletId = jdbc.queryForObject("""
                INSERT INTO bilet (siparis_id, sefer_id, koltuk_no, sube_id, yolcu_ad_soyad, yolcu_tc, cinsiyet,
                                   bilet_fiyati, satis_kanali)
                VALUES (?, ?, ?, ?, 'Yetki Yolcu', ?, 'K', 300, ?)
                RETURNING bilet_id
                """, Integer.class, siparisId, seferId, koltuk, subeId, TEST_TC, subeId == null ? "ONLINE" : "GISE");
        jdbc.update("INSERT INTO odeme (siparis_id, tutar, odeme_yontemi) VALUES (?, 300, 'NAKIT')", siparisId);
        return biletId;
    }

    private Integer siparisi(Integer biletId) {
        return jdbc.queryForObject("SELECT siparis_id FROM bilet WHERE bilet_id = ?", Integer.class, biletId);
    }

    private String siparisDurumu(Integer siparisId) {
        return jdbc.queryForObject("SELECT siparis_durumu FROM siparis WHERE siparis_id = ?", String.class, siparisId);
    }

    // ------------------------------------------------------------ 1) Rol matrisi

    /*Her korumalı endpoint grubundan bir temsilci: misafir 401, diğer iki rol 403, sahibi 200.*/
    private void rolKontrolu(String url, String dogruRol) throws Exception {
        mesajli(istek(get(url), null).andExpect(status().isUnauthorized()));
        Map<String, String> tokenlar = Map.of(
                "MUSTERI", musteriToken, "GISE_GOREVLISI", giseToken, "YONETICI", yoneticiToken);
        for (var e : tokenlar.entrySet()) {
            if (e.getKey().equals(dogruRol)) {
                istek(get(url), e.getValue()).andExpect(status().isOk());
            } else {
                mesajli(istek(get(url), e.getValue()).andExpect(status().isForbidden()));
            }
        }
    }

    @Test
    void musteriEndpointleri_yalnizcaMusteriye() throws Exception {
        rolKontrolu("/api/musteri/biletler", "MUSTERI");
    }

    @Test
    void giseEndpointleri_yalnizcaGiseGorevlisine() throws Exception {
        rolKontrolu("/api/gise/sube", "GISE_GOREVLISI");
        rolKontrolu("/api/gise/gunluk-satislar", "GISE_GOREVLISI");
    }

    @Test
    void yoneticiEndpointleri_yalnizcaYoneticiye() throws Exception {
        rolKontrolu("/api/yonetici/sehirler", "YONETICI");
        rolKontrolu("/api/yonetici/personel", "YONETICI");
        rolKontrolu("/api/yonetici/otobusler", "YONETICI");
    }

    @Test
    void yazmaIstekleri_yanlisRoleKapali() throws Exception {
        mesajli(istek(post("/api/yonetici/sehirler").content("{\"sehirAdi\":\"X\"}"), musteriToken)
                .andExpect(status().isForbidden()));
        mesajli(istek(post("/api/gise/siparisler/1/iptal"), yoneticiToken).andExpect(status().isForbidden()));
        mesajli(istek(post("/api/musteri/satin-al").content("{}"), giseToken).andExpect(status().isForbidden()));
    }

    @Test
    void seferAramaVeKoltuklar_herkeseAcik() throws Exception {
        istek(get("/api/seferler/sehirler"), null).andExpect(status().isOk());
        Integer s = sefer();
        istek(get("/api/seferler/" + s + "/koltuklar"), null).andExpect(status().isOk());
    }

    @Test
    void profilEndpointleri_girisYapmisHerRole() throws Exception {
        mesajli(istek(get("/api/auth/ben"), null).andExpect(status().isUnauthorized()));
        istek(get("/api/auth/ben"), musteriToken).andExpect(status().isOk());
        istek(get("/api/auth/ben"), giseToken).andExpect(status().isOk());
        istek(get("/api/auth/ben"), yoneticiToken).andExpect(status().isOk());
    }

    @Test
    void gecersizVeSuresiDolmusToken_401() throws Exception {
        mesajli(istek(get("/api/musteri/biletler"), "gecersiz.token.degeri").andExpect(status().isUnauthorized()));

        JwtClaimsSet eski = JwtClaimsSet.builder()
                .subject(String.valueOf(musteri))
                .claim("rol", "MUSTERI")
                .issuedAt(Instant.now().minusSeconds(7200))
                .expiresAt(Instant.now().minusSeconds(3600))
                .build();
        String suresiDolmus = jwtEncoder.encode(
                JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), eski)).getTokenValue();
        mesajli(istek(get("/api/musteri/biletler"), suresiDolmus).andExpect(status().isUnauthorized()));
    }

    // ------------------------------------------------------------ 2) @PreAuthorize (ikinci katman)

    // URL kuralları devreye girmeden controller doğrudan çağrılır; metot güvenliği yine reddeder
    @Test
    @WithMockUser(roles = "MUSTERI")
    void preAuthorize_controllerDogrudanCagrilsaBileYanlisRoluReddeder() {
        assertThrows(AccessDeniedException.class, () -> raporController.aylikCiro());
        assertThrows(AccessDeniedException.class, () -> giseController.gunlukSatislar(null, null));
    }

    // ------------------------------------------------------------ 3a) Müşteri sahipliği

    @Test
    void musteri_baskasininBiletineErisemez() throws Exception {
        Integer b = bilet(sefer(), 1, musteri, null);
        String digerToken = token(digerMusteri, "MUSTERI");

        istek(get("/api/musteri/biletler/" + b), musteriToken).andExpect(status().isOk());
        mesajli(istek(get("/api/musteri/biletler/" + b), digerToken).andExpect(status().isNotFound()));
        istek(get("/api/musteri/biletler/" + b + "/pdf"), digerToken).andExpect(status().isNotFound());
        mesajli(istek(post("/api/musteri/biletler/" + b + "/iptal"), digerToken).andExpect(status().isNotFound()));

        assertEquals("AKTIF", siparisDurumu(siparisi(b)));
    }

    // ------------------------------------------------------------ 3b) Gişe şube kısıtı

    @Test
    void gise_kendiSubesininSiparisiniBulur() throws Exception {
        Integer b = bilet(sefer(), 2, null, subeA);
        istek(get("/api/gise/siparisler/" + siparisi(b)), giseToken).andExpect(status().isOk());
        istek(get("/api/gise/biletler/" + b + "/siparis"), giseToken).andExpect(status().isOk());
    }

    @Test
    void gise_baskaSubeninSiparisineErisemez_veIptalEdemez() throws Exception {
        Integer b = bilet(sefer(), 3, null, subeB);
        Integer sp = siparisi(b);

        mesajli(istek(get("/api/gise/siparisler/" + sp), giseToken).andExpect(status().isNotFound()));
        mesajli(istek(get("/api/gise/biletler/" + b + "/siparis"), giseToken).andExpect(status().isNotFound()));
        mesajli(istek(post("/api/gise/siparisler/" + sp + "/iptal"), giseToken).andExpect(status().isNotFound()));

        assertEquals("AKTIF", siparisDurumu(sp));
    }

    @Test
    void gise_onlineSiparisiIptalEdemez() throws Exception {
        Integer b = bilet(sefer(), 4, musteri, null);
        Integer sp = siparisi(b);

        mesajli(istek(get("/api/gise/siparisler/" + sp), giseToken).andExpect(status().isNotFound()));
        mesajli(istek(post("/api/gise/siparisler/" + sp + "/iptal"), giseToken).andExpect(status().isNotFound()));

        assertEquals("AKTIF", siparisDurumu(sp));
    }

    // Şube token'da değil veritabanında: atama değişince aynı token'la yetki yeni şubeye geçer
    @Test
    void gise_subesiDegisinceYetkisiYeniSubeyeGecer() throws Exception {
        Integer b = bilet(sefer(), 5, null, subeA);
        String url = "/api/gise/siparisler/" + siparisi(b);
        String giseBToken = token(giseB, "GISE_GOREVLISI");

        istek(get(url), giseBToken).andExpect(status().isNotFound());
        try {
            jdbc.update("UPDATE gise_gorevlisi SET sube_id = ? WHERE kullanici_id = ?", subeA, giseB);
            istek(get(url), giseBToken).andExpect(status().isOk());
        } finally {
            jdbc.update("UPDATE gise_gorevlisi SET sube_id = ? WHERE kullanici_id = ?", subeB, giseB);
        }
    }

    // ------------------------------------------------------------ 4) Yönetici yetki seviyesi

    private static String yoneticiEkleme(int seviye) {
        return """
                {"ad":"Yetki","soyad":"Test","eposta":"%s","telefon":"","iseGirisTarihi":"2026-01-01",
                 "personelTipi":"YONETICI","sifre":"Test1234!","yetkiSeviyesi":%d}
                """.formatted(TEST_EPOSTA.formatted(UUID.randomUUID()), seviye);
    }

    private static String yoneticiGuncelleme(int seviye) {
        return """
                {"ad":"Yetki","soyad":"Test","telefon":"","iseGirisTarihi":"2026-01-01","yetkiSeviyesi":%d}
                """.formatted(seviye);
    }

    private static final String YENI_SIFRE = "{\"yeniSifre\":\"YeniSifre123!\"}";

    @Test
    void subeYoneticisi_genelYoneticiyeDokunamaz() throws Exception {
        Integer genel = yonetici(2);
        String subeYoneticisi = token(yonetici(1), "YONETICI");

        mesajli(istek(put("/api/yonetici/personel/" + genel).content(yoneticiGuncelleme(2)), subeYoneticisi)
                .andExpect(status().isForbidden()));
        mesajli(istek(put("/api/yonetici/personel/" + genel + "/sifre").content(YENI_SIFRE), subeYoneticisi)
                .andExpect(status().isForbidden()));
        mesajli(istek(delete("/api/yonetici/personel/" + genel), subeYoneticisi)
                .andExpect(status().isForbidden()));
    }

    // Eşit seviye de reddedilir: aynı seviyedeki iki yönetici birbirini sistemden çıkaramaz
    @Test
    void subeYoneticisi_esitSeviyedekiYoneticiyeDokunamaz() throws Exception {
        Integer diger = yonetici(1);
        String subeYoneticisi = token(yonetici(1), "YONETICI");

        mesajli(istek(put("/api/yonetici/personel/" + diger + "/sifre").content(YENI_SIFRE), subeYoneticisi)
                .andExpect(status().isForbidden()));
        mesajli(istek(delete("/api/yonetici/personel/" + diger), subeYoneticisi)
                .andExpect(status().isForbidden()));
    }

    @Test
    void yetkiYukseltmeYapilamaz() throws Exception {
        String subeYoneticisi = token(yonetici(1), "YONETICI");
        Integer hedef = yonetici(1);

        // Şube yöneticisi hiç yönetici ekleyemez; genel yönetici kendi seviyesinde hesap açamaz
        mesajli(istek(post("/api/yonetici/personel").content(yoneticiEkleme(1)), subeYoneticisi)
                .andExpect(status().isForbidden()));
        mesajli(istek(post("/api/yonetici/personel").content(yoneticiEkleme(2)), yoneticiToken)
                .andExpect(status().isForbidden()));
        // Genel yönetici şube yöneticisini kendi seviyesine çıkaramaz
        mesajli(istek(put("/api/yonetici/personel/" + hedef).content(yoneticiGuncelleme(2)), yoneticiToken)
                .andExpect(status().isForbidden()));
        assertEquals(1, jdbc.queryForObject(
                "SELECT yetki_seviyesi FROM yonetici WHERE kullanici_id = ?", Integer.class, hedef));
    }

    @Test
    void gecersizSeviye_400() throws Exception {
        mesajli(istek(post("/api/yonetici/personel").content(yoneticiEkleme(3)), yoneticiToken)
                .andExpect(status().isBadRequest()));
    }

    @Test
    void genelYonetici_subeYoneticisiniYonetir() throws Exception {
        istek(post("/api/yonetici/personel").content(yoneticiEkleme(1)), yoneticiToken)
                .andExpect(status().isCreated());

        Integer hedef = yonetici(1);
        istek(put("/api/yonetici/personel/" + hedef).content(yoneticiGuncelleme(1)), yoneticiToken)
                .andExpect(status().isOk());
        istek(put("/api/yonetici/personel/" + hedef + "/sifre").content(YENI_SIFRE), yoneticiToken)
                .andExpect(status().isNoContent());
        istek(delete("/api/yonetici/personel/" + hedef), yoneticiToken)
                .andExpect(status().isNoContent());
    }

    @Test
    void subeYoneticisi_yoneticiOlmayanPersoneliYonetir() throws Exception {
        String subeYoneticisi = token(yonetici(1), "YONETICI");
        String eposta = TEST_EPOSTA.formatted(UUID.randomUUID());

        istek(post("/api/yonetici/personel").content("""
                {"ad":"Yetki","soyad":"Muavin","eposta":"%s","telefon":"","iseGirisTarihi":"2026-01-01",
                 "personelTipi":"MUAVIN"}
                """.formatted(eposta)), subeYoneticisi).andExpect(status().isCreated());
        Integer muavin = jdbc.queryForObject("SELECT kullanici_id FROM kullanici WHERE eposta = ?", Integer.class, eposta);
        istek(delete("/api/yonetici/personel/" + muavin), subeYoneticisi).andExpect(status().isNoContent());
    }

    @Test
    void yonetici_kendiKaydiniPersonelEkranindanDegistiremez() throws Exception {
        Integer ben = yonetici(2);
        String benimToken = token(ben, "YONETICI");

        mesajli(istek(put("/api/yonetici/personel/" + ben).content(yoneticiGuncelleme(1)), benimToken)
                .andExpect(status().isConflict()));
        mesajli(istek(put("/api/yonetici/personel/" + ben + "/sifre").content(YENI_SIFRE), benimToken)
                .andExpect(status().isConflict()));
        mesajli(istek(delete("/api/yonetici/personel/" + ben), benimToken)
                .andExpect(status().isConflict()));
    }
}
