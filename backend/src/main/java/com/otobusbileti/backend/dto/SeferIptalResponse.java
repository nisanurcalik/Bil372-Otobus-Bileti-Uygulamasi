package com.otobusbileti.backend.dto;

/*Sefer iptalinin sonucu.
iptalEdilenBilet: bu seferdeki ve aynı siparişlerin diğer ayaklarındaki (gidiş-dönüş) tüm biletler
iadeEdilenSiparis: tamamı iptal edilip ödemesi IADE_EDILDI yapılan sipariş sayısı*/
public record SeferIptalResponse(
        Integer seferId,
        Integer iptalEdilenBilet,
        Integer iadeEdilenSiparis
) {}
