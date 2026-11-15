package com.otobusbileti.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// Yönetici: şehir ekleme / güncelleme
public record SehirIstegi(
        @NotBlank(message = "Şehir adı boş olamaz")
        @Size(max = 50, message = "Şehir adı en fazla 50 karakter olabilir")
        String sehirAdi
) {}
