package com.otobusbileti.backend.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

// Yönetici: yeni sefer planlama. sofor2Id isteğe bağlıdır (bir sefere en fazla 2 şoför).
public record SeferPlanIstegi(
        @NotNull(message = "Güzergah seçilmeli")
        Integer guzergahId,

        @NotNull(message = "Otobüs seçilmeli")
        Integer otobusId,

        @NotNull(message = "Kalkış zamanı girilmeli")
        LocalDateTime kalkisZamani,

        @NotNull(message = "Taban fiyat girilmeli")
        @DecimalMin(value = "1.00", message = "Taban fiyat en az 1 TL olmalı")
        @DecimalMax(value = "99999.99", message = "Taban fiyat çok yüksek")
        @Digits(integer = 5, fraction = 2, message = "Fiyat en fazla 2 ondalık basamaklı olmalı")
        BigDecimal tabanFiyat,

        @NotNull(message = "Muavin seçilmeli")
        Integer muavinId,

        @NotNull(message = "1. şoför seçilmeli")
        Integer sofor1Id,

        Integer sofor2Id
) {}
