package com.otobusbileti.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

// Yönetici: terminal ekleme / güncelleme
public record TerminalIstegi(
        @NotNull(message = "Şehir seçilmeli")
        Integer sehirId,

        @NotBlank(message = "Terminal adı boş olamaz")
        @Size(max = 100, message = "Terminal adı en fazla 100 karakter olabilir")
        String terminalAdi
) {}
