package com.otobusbileti.backend.dto;

// Frontend token'ı saklar ve sonraki isteklerde "Authorization: Bearer <token>" olarak gönderir
public record GirisYaniti(String token, KullaniciBilgisi kullanici) {}
