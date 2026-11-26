package com.otobusbileti.backend.dto;

// Sefer planlama ekranındaki şoför / muavin seçim listeleri için
public record PersonelOzeti(
        Integer kullaniciId,
        String adSoyad,
        String sicilNo
) {}
