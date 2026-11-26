package com.otobusbileti.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// Giriş yapmış kullanıcının şifre değiştirmesi: mevcut şifre doğrulanmadan yenisi yazılmaz
public record SifreDegistirmeIstegi(
        @NotBlank(message = "Mevcut şifre boş olamaz")
        String mevcutSifre,

        @NotBlank(message = "Yeni şifre boş olamaz")
        @Size(min = 8, max = 72, message = "Yeni şifre 8-72 karakter olmalı")
        String yeniSifre
) {}
