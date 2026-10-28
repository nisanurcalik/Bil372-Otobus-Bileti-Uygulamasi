package com.otobusbileti.backend.dto;

import jakarta.validation.constraints.NotBlank;

public record GirisIstegi(
        @NotBlank(message = "E-posta boş olamaz") String eposta,
        @NotBlank(message = "Şifre boş olamaz") String sifre
) {}
