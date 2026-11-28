package com.otobusbileti.backend.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/*Yönetici raporlarının satırları; her biri bir rapor view'ının (V307) sütunlarıdır.
DataClassRowMapper snake_case sütunları camelCase alanlara eşler (ör. doluluk_orani → dolulukOrani).*/
public final class RaporDtolari {

    private RaporDtolari() {}

    // 29. v_rapor_sefer_doluluk
    public record SeferDoluluk(
            Integer seferId,
            Integer guzergahId,
            String guzergahAdi,
            LocalDateTime kalkisZamani,
            String plaka,
            String seferDurumu,
            Integer toplamKoltuk,
            Integer satilanKoltuk,
            BigDecimal dolulukOrani
    ) {}

    // 30. v_rapor_aylik_ciro
    public record AylikCiro(
            LocalDate ay,
            Integer siparisSayisi,
            Integer biletSayisi,
            Integer iptalBiletSayisi,
            BigDecimal ciro,
            BigDecimal onlineCiro,
            BigDecimal giseCiro,
            BigDecimal iadeTutari
    ) {}

    // 31. v_rapor_populer_guzergah
    public record PopulerGuzergah(
            Integer sira,
            Integer guzergahId,
            String guzergahAdi,
            String kalkisSehri,
            String varisSehri,
            Integer seferSayisi,
            Integer satilanBilet,
            BigDecimal ciro,
            BigDecimal ortalamaDoluluk
    ) {}

    // 32. v_rapor_sube_satis
    public record SubeSatis(
            Integer subeId,
            String subeAdi,
            String terminalAdi,
            String sehirAdi,
            Integer siparisSayisi,
            Integer biletSayisi,
            Integer iptalBiletSayisi,
            BigDecimal ciro,
            LocalDateTime sonSatisTarihi
    ) {}

    // 33. v_rapor_sefer_puan
    public record SeferPuan(
            Integer seferId,
            Integer guzergahId,
            String guzergahAdi,
            LocalDateTime kalkisZamani,
            String plaka,
            Integer degerlendirmeSayisi,
            BigDecimal ortalamaPuan,
            Integer enDusukPuan,
            Integer enYuksekPuan,
            LocalDateTime sonDegerlendirmeTarihi
    ) {}
}
