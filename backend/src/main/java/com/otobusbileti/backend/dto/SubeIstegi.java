package com.otobusbileti.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// Yönetici: şube ekleme / güncelleme
public record SubeIstegi(
        @NotNull(message = "Terminal seçilmeli")
        Integer terminalId,

        @NotBlank(message = "Şube adı boş olamaz")
        @Size(max = 100, message = "Şube adı en fazla 100 karakter olabilir")
        String subeAdi,

        // İsteğe bağlı; girilirse yalnızca rakam (başta + olabilir)
        @Pattern(regexp = "^$|^\\+?[0-9]{10,14}$", message = "Telefon 10-14 haneli olmalı")
        String telefon
) {}
