package com.otobusbileti.backend.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/*Sipariş iptalinin sonucu (müşteri ve gişe iptali).
iptalEdilenBilet: siparişte iptal edilen bilet sayısı (gidiş-dönüşte iki ayak, çok koltukta bütün koltuklar)
iadeTutari: IADE_EDILDI yapılan ödemenin tutarı (yalnızca kayıt, gerçek iade yapılmaz)*/
public record IptalSonucu(
        Integer siparisId,
        Integer iptalEdilenBilet,
        BigDecimal iadeTutari,
        LocalDateTime iptalTarihi
) {}
