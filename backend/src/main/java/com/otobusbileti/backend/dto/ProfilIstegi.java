package com.otobusbileti.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// Giriş yapmış kullanıcının kendi profilini güncellemesi. E-posta değiştirilemez.
public record ProfilIstegi(
        @NotBlank(message = "Ad boş olamaz")
        @Size(max = 50, message = "Ad en fazla 50 karakter olabilir")
        String ad,

        @NotBlank(message = "Soyad boş olamaz")
        @Size(max = 50, message = "Soyad en fazla 50 karakter olabilir")
        String soyad,

        @Pattern(regexp = "^$|^0[0-9]{10}$", message = "Telefon 0 ile başlayan 11 haneli olmalı")
        String telefon,

        // İsteğe bağlı: hesapta TC yoksa bir kez eklenir; kayıtlı TC değiştirilemez
        @Pattern(regexp = "^$|^[0-9]{11}$", message = "T.C. Kimlik No 11 haneli rakam olmalı")
        String tcKimlikNo,

        // İsteğe bağlı: boş gelirse mevcut değer korunur
        @Pattern(regexp = "^$|^[EK]$", message = "Cinsiyet 'E' veya 'K' olmalı")
        String cinsiyet
) {}
