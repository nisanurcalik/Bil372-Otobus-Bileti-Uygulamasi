package com.otobusbileti.backend.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record SatinAlmaResponse(
        Integer siparisId,
        Integer odemeId,
        Long seferId,
        Long donusSeferId,
        String seyahatTipi,
        BigDecimal toplamTutar,
        String odemeDurumu,
        LocalDateTime islemZamani,
        List<KesilenBiletOzeti> biletler
) {
    // Mevcut tek yön / test çağrılarıyla tam geriye dönük uyumluluk
    public SatinAlmaResponse(
            Integer siparisId,
            Integer odemeId,
            Long seferId,
            BigDecimal toplamTutar,
            String odemeDurumu,
            LocalDateTime islemZamani,
            List<KesilenBiletOzeti> biletler
    ) {
        this(siparisId, odemeId, seferId, null, "TEK_YON", toplamTutar, odemeDurumu, islemZamani, biletler);
    }

    public record KesilenBiletOzeti(
            Integer biletId,
            Long seferId,
            String yon,
            Integer koltukNo,
            String yolcuAdSoyad,
            String yolcuTc,
            String cinsiyet,
            BigDecimal biletFiyati
    ) {
        // Mevcut 6 parametreli çağrılarla geriye dönük uyumluluk
        public KesilenBiletOzeti(
                Integer biletId,
                Integer koltukNo,
                String yolcuAdSoyad,
                String yolcuTc,
                String cinsiyet,
                BigDecimal biletFiyati
        ) {
            this(biletId, null, "TEK_YON", koltukNo, yolcuAdSoyad, yolcuTc, cinsiyet, biletFiyati);
        }
    }
}