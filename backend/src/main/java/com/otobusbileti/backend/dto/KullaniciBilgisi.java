package com.otobusbileti.backend.dto;

/*Giriş yapan kullanıcının ekranda gösterilecek bilgileri.
rol: MUSTERI | GISE_GOREVLISI | YONETICI (frontend menüyü buna göre seçer)*/
public record KullaniciBilgisi(
        Integer kullaniciId,
        String ad,
        String soyad,
        String eposta,
        String telefon,
        String rol
) {}
