package com.otobusbileti.backend.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

 /*Kullanıcı web sitesinde kalkış-varış şehri ve tarih seçip "Sefer Bul" butonuna bastığında, tarayıcının ekrana bir otobüs kartı çizebilmesi için ihtiyaç duyduğu tüm bilgileri tek bir nesnede topluyorum*/

public class SeferAramaResponse {
    private Long seferId; //hangi sefer olduğunu bilicez
    private String guzergahAdi; //Ankara-İstanbul gibi
    private String kalkisTerminali; 
    private String varisTerminali;
    private LocalDateTime kalkisZamani;
    private BigDecimal tabanFiyat;
    private String otobusModeli; //yöneticiyi ilgilendiriyo, yolcuyu değil
    private Integer bosKoltukSayisi;
    private Integer tahminiSureDakika;

    public SeferAramaResponse() {}

    public SeferAramaResponse(Long seferId, String guzergahAdi, String kalkisTerminali, 
                              String varisTerminali, LocalDateTime kalkisZamani, 
                              BigDecimal tabanFiyat, String otobusModeli, Integer bosKoltukSayisi) {
        this(seferId, guzergahAdi, kalkisTerminali, varisTerminali, kalkisZamani,
                tabanFiyat, otobusModeli, bosKoltukSayisi, null);
    }

    public SeferAramaResponse(Long seferId, String guzergahAdi, String kalkisTerminali, 
                              String varisTerminali, LocalDateTime kalkisZamani, 
                              BigDecimal tabanFiyat, String otobusModeli, Integer bosKoltukSayisi,
                              Integer tahminiSureDakika) {
        this.seferId = seferId;
        this.guzergahAdi = guzergahAdi;
        this.kalkisTerminali = kalkisTerminali;
        this.varisTerminali = varisTerminali;
        this.kalkisZamani = kalkisZamani;
        this.tabanFiyat = tabanFiyat;
        this.otobusModeli = otobusModeli;
        this.bosKoltukSayisi = bosKoltukSayisi;
        this.tahminiSureDakika = tahminiSureDakika;
    }

    public Long getSeferId() { return seferId; }
    public void setSeferId(Long seferId) { this.seferId = seferId; }

    public String getGuzergahAdi() { return guzergahAdi; }
    public void setGuzergahAdi(String guzergahAdi) { this.guzergahAdi = guzergahAdi; }

    public String getKalkisTerminali() { return kalkisTerminali; }
    public void setKalkisTerminali(String kalkisTerminali) { this.kalkisTerminali = kalkisTerminali; }

    public String getVarisTerminali() { return varisTerminali; }
    public void setVarisTerminali(String varisTerminali) { this.varisTerminali = varisTerminali; }

    public LocalDateTime getKalkisZamani() { return kalkisZamani; }
    public void setKalkisZamani(LocalDateTime kalkisZamani) { this.kalkisZamani = kalkisZamani; }

    public BigDecimal getTabanFiyat() { return tabanFiyat; }
    public void setTabanFiyat(BigDecimal tabanFiyat) { this.tabanFiyat = tabanFiyat; }

    public String getOtobusModeli() { return otobusModeli; }
    public void setOtobusModeli(String otobusModeli) { this.otobusModeli = otobusModeli; }

    public Integer getBosKoltukSayisi() { return bosKoltukSayisi; }
    public void setBosKoltukSayisi(Integer bosKoltukSayisi) { this.bosKoltukSayisi = bosKoltukSayisi; }

    public Integer getTahminiSureDakika() { return tahminiSureDakika; }
    public void setTahminiSureDakika(Integer tahminiSureDakika) { this.tahminiSureDakika = tahminiSureDakika; }
}
