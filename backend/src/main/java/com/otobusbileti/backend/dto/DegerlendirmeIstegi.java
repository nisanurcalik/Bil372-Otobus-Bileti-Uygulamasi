package com.otobusbileti.backend.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// Müşteri: seyahat ettiği sefere puan (1–5) ve isteğe bağlı yorum
public record DegerlendirmeIstegi(
        @NotNull(message = "Puan seçilmeli")
        @Min(value = 1, message = "Puan 1 ile 5 arasında olmalı")
        @Max(value = 5, message = "Puan 1 ile 5 arasında olmalı")
        Integer puan,

        @Size(max = 500, message = "Yorum en fazla 500 karakter olabilir")
        String yorum
) {}
