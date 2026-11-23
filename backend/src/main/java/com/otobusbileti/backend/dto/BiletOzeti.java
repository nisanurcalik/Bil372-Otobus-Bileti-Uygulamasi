package com.otobusbileti.backend.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/*Biletlerim listesindeki bir satır (v_bilet_detay'dan).
gecmis: seferin kalkış zamanı geçtiyse true (Geçmiş sekmesi), değilse Gelecek sekmesi.
yon: TEK_YON | GIDIS | DONUS (gidiş-dönüş siparişleri aynı siparisId ile gelir)*/
public record BiletOzeti(
        Integer biletId,
        Integer siparisId,
        Integer seferId,
        String guzergahAdi,
        String kalkisSehri,
        String kalkisTerminali,
        String varisSehri,
        String varisTerminali,
        LocalDateTime kalkisZamani,
        LocalDateTime tahminiVarisZamani,
        Integer koltukNo,
        String yolcuAdSoyad,
        BigDecimal biletFiyati,
        String biletDurumu,
        String seferDurumu,
        String seyahatTipi,
        String yon,
        boolean gecmis
) {}
