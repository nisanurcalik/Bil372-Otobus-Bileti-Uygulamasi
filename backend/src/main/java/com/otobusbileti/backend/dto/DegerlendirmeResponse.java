package com.otobusbileti.backend.dto;

import java.time.LocalDateTime;

// Müşterinin bir sefere verdiği değerlendirme (degerlendirme tablosu, PK: musteri_id + sefer_id)
public record DegerlendirmeResponse(
        Integer seferId,
        Integer puan,
        String yorum,
        LocalDateTime degerlendirmeTarihi
) {}
