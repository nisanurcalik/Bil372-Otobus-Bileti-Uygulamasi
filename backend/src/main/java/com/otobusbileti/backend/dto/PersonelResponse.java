package com.otobusbileti.backend.dto;

import java.time.LocalDate;

/*Personel listesi / detayı. Tipe özel alanlar ilgili tip dışında null'dır.*/
public record PersonelResponse(
        Integer kullaniciId,
        String ad,
        String soyad,
        String eposta,
        String telefon,
        String sicilNo,
        LocalDate iseGirisTarihi,
        String personelTipi,
        String ehliyetSinifi,
        String srcBelgeNo,
        Integer subeId,
        String subeAdi,
        Integer yetkiSeviyesi
) {}
