package com.otobusbileti.backend.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/*Gişe görevlisi ekranlarının (bilet iptali, günlük satışlar) yanıtları.
Hepsi v_bilet_detay'dan okunur; yolcu TC'si maskeli döner.*/
public final class GiseDtolari {

    private GiseDtolari() {}

    // Görevlinin çalıştığı şube (token'daki kullanıcıdan bulunur)
    public record Sube(Integer subeId, String subeAdi, String terminalAdi, String sehirAdi) {}

    // Siparişteki bir bilet
    public record SiparisBileti(
            Integer biletId,
            Integer seferId,
            String guzergahAdi,
            String kalkisSehri,
            String varisSehri,
            LocalDateTime kalkisZamani,
            String yon,
            Integer koltukNo,
            String yolcuAdSoyad,
            String yolcuTc,
            BigDecimal biletFiyati,
            String biletDurumu,
            String seferDurumu
    ) {}

    // Bilet ya da sipariş numarasıyla bulunan sipariş (iptal ekranı)
    public record Siparis(
            Integer siparisId,
            LocalDateTime siparisTarihi,
            String siparisDurumu,
            String seyahatTipi,
            String satisKanali,
            String subeAdi,
            boolean uyeMusteri,
            BigDecimal odemeTutari,
            String odemeYontemi,
            String odemeDurumu,
            LocalDateTime iptalTarihi,
            LocalDateTime iptalSonZamani,
            boolean iptalEdilebilir,
            List<SiparisBileti> biletler
    ) {}

    // Günlük satış listesindeki bir bilet
    public record SatisSatiri(
            Integer biletId,
            Integer siparisId,
            LocalDateTime siparisTarihi,
            String guzergahAdi,
            LocalDateTime kalkisZamani,
            Integer koltukNo,
            String yolcuAdSoyad,
            BigDecimal biletFiyati,
            String odemeYontemi,
            String biletDurumu
    ) {}

    // Şubenin bir günlük satışları ve özeti
    public record GunlukSatis(
            Sube sube,
            LocalDate tarih,
            int siparisSayisi,
            int biletSayisi,        // aktif
            int iptalBiletSayisi,
            BigDecimal ciro,        // aktif biletlerin toplamı
            BigDecimal nakit,
            BigDecimal krediKarti,
            List<SatisSatiri> satislar
    ) {}
}
