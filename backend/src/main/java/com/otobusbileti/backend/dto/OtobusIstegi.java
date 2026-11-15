package com.otobusbileti.backend.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// Yönetici: otobüs ekleme. Koltuklar bu bilgilere göre otomatik oluşturulur.
public record OtobusIstegi(
        @NotBlank(message = "Plaka boş olamaz")
        @Size(max = 15, message = "Plaka en fazla 15 karakter olabilir")
        String plaka,

        @NotBlank(message = "Model boş olamaz")
        @Size(max = 50, message = "Model en fazla 50 karakter olabilir")
        String model,

        @NotNull(message = "Koltuk düzeni seçilmeli")
        @Pattern(regexp = "2\\+1|2\\+2", message = "Koltuk düzeni 2+1 veya 2+2 olmalı")
        String koltukDuzeni,

        @NotNull(message = "Koltuk sayısı girilmeli")
        @Min(value = 9, message = "Koltuk sayısı en az 9 olmalı")
        @Max(value = 60, message = "Koltuk sayısı en fazla 60 olabilir")
        Integer koltukSayisi
) {}
