package com.otobusbileti.backend.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/*Bilet detayı ve PDF içeriği: sefer, koltuk, yolcu ve ödeme bilgileri.
yolcuTc maskelenmiş döner (ör. 182******90); tam TC yalnızca PDF'te yer alır.
siparisBiletleri: aynı siparişteki diğer biletler (gidiş-dönüş / çoklu koltuk).*/
public record BiletDetay(
        Integer biletId,
        Integer siparisId,
        LocalDateTime siparisTarihi,
        String seyahatTipi,
        String yon,
        boolean gecmis,

        // Sefer
        Integer seferId,
        String guzergahAdi,
        String kalkisSehri,
        String kalkisTerminali,
        String varisSehri,
        String varisTerminali,
        LocalDateTime kalkisZamani,
        LocalDateTime tahminiVarisZamani,
        Integer tahminiSureDakika,
        Integer mesafeKm,
        String seferDurumu,

        // Otobüs ve koltuk
        String plaka,
        String otobusModeli,
        String koltukDuzeni,
        Integer koltukNo,
        String koltukTipi,

        // Yolcu
        String yolcuAdSoyad,
        String yolcuTc,
        String cinsiyet,

        // Bilet ve ödeme
        BigDecimal biletFiyati,
        String biletDurumu,
        String satisKanali,
        String subeAdi,
        BigDecimal odemeTutari,
        String odemeYontemi,
        String odemeDurumu,

        // İptal ve iade (Hafta 4)
        LocalDateTime iptalTarihi,
        LocalDateTime iadeTarihi,
        LocalDateTime iptalSonZamani,   // siparişin ilk kalkışı - iptal süresi
        boolean iptalEdilebilir,        // sipariş aktif ve iptal süresi geçmemiş

        // Değerlendirme (Hafta 4): müşterinin bu sefere verdiği puan/yorum (yoksa null)
        boolean degerlendirilebilir,    // bilet ve sefer aktif, sefer kalkmış
        Integer puan,
        String yorum,

        List<BiletOzeti> siparisBiletleri
) {
    public BiletDetay siparisBiletleriyle(List<BiletOzeti> liste) {
        return new BiletDetay(biletId, siparisId, siparisTarihi, seyahatTipi, yon, gecmis,
                seferId, guzergahAdi, kalkisSehri, kalkisTerminali, varisSehri, varisTerminali,
                kalkisZamani, tahminiVarisZamani, tahminiSureDakika, mesafeKm, seferDurumu,
                plaka, otobusModeli, koltukDuzeni, koltukNo, koltukTipi,
                yolcuAdSoyad, yolcuTc, cinsiyet,
                biletFiyati, biletDurumu, satisKanali, subeAdi, odemeTutari, odemeYontemi, odemeDurumu,
                iptalTarihi, iadeTarihi, iptalSonZamani, iptalEdilebilir,
                degerlendirilebilir, puan, yorum,
                liste);
    }
}
