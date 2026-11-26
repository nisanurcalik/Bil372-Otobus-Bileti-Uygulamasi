package com.otobusbileti.backend.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

// Yönetici sefer listesindeki bir satır. tahminiVaris, satilanKoltuk ve toplamKoltuk saklanmaz, sorguda hesaplanır.
public record YonetimSeferResponse(
        Integer seferId,
        Integer guzergahId,
        String guzergahAdi,
        Integer otobusId,
        String plaka,
        LocalDateTime kalkisZamani,
        LocalDateTime tahminiVaris,
        BigDecimal tabanFiyat,
        String seferDurumu,
        boolean kalkti,
        Integer muavinId,
        String muavinAdi,
        Integer sofor1Id,
        String sofor1Adi,
        Integer sofor2Id,
        String sofor2Adi,
        Integer satilanKoltuk,
        Integer toplamKoltuk
) {}
