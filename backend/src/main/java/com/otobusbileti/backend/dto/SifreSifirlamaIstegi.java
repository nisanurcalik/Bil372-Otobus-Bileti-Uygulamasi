package com.otobusbileti.backend.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

// Yönetici: şifresini unutan personele yeni şifre verir (mevcut şifre sorulmaz)
public record SifreSifirlamaIstegi(
        @NotBlank(message = "Yeni şifre boş olamaz")
        @Size(min = 8, max = 72, message = "Yeni şifre 8-72 karakter olmalı")
        String yeniSifre
) {}
