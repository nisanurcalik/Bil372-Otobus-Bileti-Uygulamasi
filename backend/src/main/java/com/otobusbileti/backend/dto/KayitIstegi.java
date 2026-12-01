package com.otobusbileti.backend.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// Müşteri kayıt formundan gelen bilgiler. Personel kaydı yönetici modülünden yapılır.
public record KayitIstegi(
        @NotBlank(message = "Ad boş olamaz")
        @Size(max = 50, message = "Ad en fazla 50 karakter olabilir")
        String ad,

        @NotBlank(message = "Soyad boş olamaz")
        @Size(max = 50, message = "Soyad en fazla 50 karakter olabilir")
        String soyad,

        @NotBlank(message = "E-posta boş olamaz")
        @Email(message = "Geçerli bir e-posta adresi girin")
        @Size(max = 100, message = "E-posta en fazla 100 karakter olabilir")
        String eposta,

        @NotBlank(message = "Şifre boş olamaz")
        @Size(min = 8, max = 72, message = "Şifre 8-72 karakter olmalı")
        String sifre,

        // İsteğe bağlı; girilirse 0 ile başlayan 11 hane, yalnızca rakam
        @Pattern(regexp = "^$|^0[0-9]{10}$", message = "Telefon 0 ile başlayan 11 haneli olmalı")
        String telefon,

        // Gişede üye bu TC ile bulunur; bir TC yalnızca bir hesaba bağlanabilir
        @NotBlank(message = "T.C. Kimlik No boş olamaz")
        @Pattern(regexp = "^[0-9]{11}$", message = "T.C. Kimlik No 11 haneli rakam olmalı")
        String tcKimlikNo,

        @NotBlank(message = "Cinsiyet seçiniz")
        @Pattern(regexp = "^[EK]$", message = "Cinsiyet 'E' veya 'K' olmalı")
        String cinsiyet
) {}
