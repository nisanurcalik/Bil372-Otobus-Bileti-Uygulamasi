package com.otobusbileti.backend.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record SatinAlmaResponse(
        Integer siparisId,
        Integer odemeId,
        Long seferId,
        BigDecimal toplamTutar,
        String odemeDurumu,
        LocalDateTime islemZamani,
        List<KesilenBiletOzeti> biletler
) {
    public record KesilenBiletOzeti(
            Integer biletId,
            Integer koltukNo,
            String yolcuAdSoyad,
            String yolcuTc,
            String cinsiyet,
            BigDecimal biletFiyati
    ) {}
}