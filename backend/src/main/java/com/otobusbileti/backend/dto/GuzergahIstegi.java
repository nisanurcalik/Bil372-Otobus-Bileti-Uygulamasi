package com.otobusbileti.backend.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// Yönetici: güzergah ekleme / güncelleme. Ad boş bırakılırsa "Kalkış şehri - Varış şehri" yazılır.
public record GuzergahIstegi(
        @Size(max = 100, message = "Güzergah adı en fazla 100 karakter olabilir")
        String guzergahAdi,

        @NotNull(message = "Kalkış terminali seçilmeli")
        Integer kalkisTerminalId,

        @NotNull(message = "Varış terminali seçilmeli")
        Integer varisTerminalId,

        // dakika
        @NotNull(message = "Tahmini süre girilmeli")
        @Min(value = 10, message = "Tahmini süre en az 10 dakika olmalı")
        @Max(value = 2880, message = "Tahmini süre en fazla 48 saat olabilir")
        Integer tahminiSure,

        @NotNull(message = "Mesafe girilmeli")
        @Min(value = 1, message = "Mesafe en az 1 km olmalı")
        @Max(value = 5000, message = "Mesafe en fazla 5000 km olabilir")
        Integer mesafeKm
) {}
