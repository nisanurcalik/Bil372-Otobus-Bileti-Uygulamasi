package com.otobusbileti.backend.service;

/*Bileti PDF olarak üretir (OpenPDF): sefer, koltuk, yolcu ve ödeme bilgileri.
PDF'in standart fontları (Helvetica vb.) Türkçe karakterleri (ş, ğ, ı, İ) güvenle göstermediği için
openpdf-fonts-extra içindeki Liberation Sans fontu PDF'e gömülür (IDENTITY_H = Unicode).*/

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import org.springframework.stereotype.Service;

import com.lowagie.text.Document;
import com.lowagie.text.Element;
import com.lowagie.text.Font;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.Rectangle;
import com.lowagie.text.pdf.BaseFont;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import com.otobusbileti.backend.dto.BiletDetay;

@Service
public class BiletPdfService {

    private static final Locale TR = Locale.forLanguageTag("tr-TR");
    private static final DateTimeFormatter TARIH_SAAT = DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm", TR);
    private static final DateTimeFormatter TARIH_GUN = DateTimeFormatter.ofPattern("d MMMM yyyy EEEE", TR);
    private static final DateTimeFormatter SAAT = DateTimeFormatter.ofPattern("HH:mm", TR);

    private static final Color TURUNCU = new Color(0xE6, 0x7E, 0x22);
    private static final Color KOYU = new Color(0x2C, 0x3E, 0x50);
    private static final Color GRI = new Color(0x71, 0x80, 0x96);
    private static final Color ACIK = new Color(0xF7, 0xF9, 0xFB);
    private static final Color KIRMIZI = new Color(0xC0, 0x39, 0x2B);

    private final BaseFont normal;
    private final BaseFont kalin;

    public BiletPdfService() {
        this.normal = fontYukle("liberation/LiberationSans-Regular.ttf");
        this.kalin = fontYukle("liberation/LiberationSans-Bold.ttf");
    }

    public byte[] olustur(BiletDetay b) {
        ByteArrayOutputStream cikti = new ByteArrayOutputStream();
        Document doc = new Document(PageSize.A4, 48, 48, 48, 48);
        PdfWriter.getInstance(doc, cikti);
        doc.addTitle("Bilet " + b.biletId());
        doc.addCreator("Otobüs Bileti Sistemi");
        doc.open();

        // Başlık
        PdfPTable ust = new PdfPTable(new float[] { 3, 2 });
        ust.setWidthPercentage(100);
        ust.addCell(hucre(new Phrase("Otobüs Bileti", font(kalin, 22, TURUNCU)), Element.ALIGN_LEFT));
        Phrase no = new Phrase();
        no.add(new Phrase("Bilet No\n", font(normal, 9, GRI)));
        no.add(new Phrase(String.valueOf(b.biletId()), font(kalin, 16, KOYU)));
        ust.addCell(hucre(no, Element.ALIGN_RIGHT));
        doc.add(ust);

        Paragraph alt = new Paragraph(
                "Sipariş No " + b.siparisId() + "  ·  " + seyahatTipi(b) + "  ·  Satış: " + kanal(b),
                font(normal, 10, GRI));
        alt.setSpacingAfter(14);
        doc.add(alt);

        // İptal uyarısı
        if ("IPTAL".equals(b.biletDurumu()) || "IPTAL".equals(b.seferDurumu())) {
            Paragraph iptal = new Paragraph(
                    "IPTAL".equals(b.seferDurumu()) ? "SEFER İPTAL EDİLDİ" : "BU BİLET İPTAL EDİLMİŞTİR",
                    font(kalin, 14, KIRMIZI));
            iptal.setSpacingAfter(12);
            doc.add(iptal);
        }

        // Güzergah kutusu: kalkış → varış
        PdfPTable rota = new PdfPTable(new float[] { 5, 1, 5 });
        rota.setWidthPercentage(100);
        rota.addCell(kutu(nokta("KALKIŞ", b.kalkisSehri(), b.kalkisTerminali(),
                b.kalkisZamani().format(SAAT)), Element.ALIGN_LEFT));
        rota.addCell(kutu(new Phrase("→", font(kalin, 20, TURUNCU)), Element.ALIGN_CENTER));
        rota.addCell(kutu(nokta("VARIŞ (tahmini)", b.varisSehri(), b.varisTerminali(),
                b.tahminiVarisZamani().format(SAAT)), Element.ALIGN_RIGHT));
        doc.add(rota);

        Paragraph gun = new Paragraph(b.kalkisZamani().format(TARIH_GUN) + "  ·  " + b.guzergahAdi()
                + "  ·  " + sure(b.tahminiSureDakika()) + "  ·  " + b.mesafeKm() + " km",
                font(normal, 10, GRI));
        gun.setSpacingBefore(6);
        gun.setSpacingAfter(16);
        doc.add(gun);

        // Bilgi bölümleri
        doc.add(bolum("Sefer", new String[][] {
                { "Sefer No", String.valueOf(b.seferId()) },
                { "Kalkış", b.kalkisZamani().format(TARIH_SAAT) },
                { "Tahmini varış", b.tahminiVarisZamani().format(TARIH_SAAT) },
                { "Otobüs", b.plaka() + " · " + b.otobusModeli() + " (" + b.koltukDuzeni() + ")" },
        }));
        doc.add(bolum("Koltuk ve Yolcu", new String[][] {
                { "Koltuk", b.koltukNo() + " (" + ("TEKLI".equals(b.koltukTipi()) ? "tekli" : "çiftli") + ")" },
                { "Yolcu", b.yolcuAdSoyad() },
                { "T.C. Kimlik No", b.yolcuTc() },
                { "Cinsiyet", "K".equals(b.cinsiyet()) ? "Kadın" : "Erkek" },
        }));
        doc.add(bolum("Ödeme", new String[][] {
                { "Bilet fiyatı", para(b.biletFiyati()) },
                { "Sipariş toplamı", para(b.odemeTutari()) + (b.siparisBiletleri().isEmpty() ? ""
                        : "  (" + (b.siparisBiletleri().size() + 1) + " bilet)") },
                { "Ödeme yöntemi", "NAKIT".equals(b.odemeYontemi()) ? "Nakit" : "Kredi kartı" },
                { "Ödeme durumu", "IADE_EDILDI".equals(b.odemeDurumu()) ? "İade edildi" : "Başarılı" },
                { "Sipariş tarihi", b.siparisTarihi().format(TARIH_SAAT) },
        }));

        Paragraph not = new Paragraph(
                "Lütfen kalkıştan en az 15 dakika önce terminalde olunuz ve kimliğinizi yanınızda bulundurunuz. "
                        + "Varış saati tahminidir.",
                font(normal, 9, GRI));
        not.setSpacingBefore(10);
        doc.add(not);

        doc.close();
        return cikti.toByteArray();
    }

    // ---- Yardımcılar

    private Phrase nokta(String etiket, String sehir, String terminal, String saat) {
        Phrase p = new Phrase();
        p.add(new Phrase(etiket + "\n", font(normal, 8, GRI)));
        p.add(new Phrase(sehir + "\n", font(kalin, 16, KOYU)));
        p.add(new Phrase(terminal + "\n", font(normal, 10, GRI)));
        p.add(new Phrase(saat, font(kalin, 18, KOYU)));
        return p;
    }

    private PdfPTable bolum(String baslik, String[][] satirlar) {
        PdfPTable t = new PdfPTable(new float[] { 2, 5 });
        t.setWidthPercentage(100);
        t.setSpacingAfter(12);

        PdfPCell b = new PdfPCell(new Phrase(baslik, font(kalin, 11, TURUNCU)));
        b.setColspan(2);
        b.setBorder(Rectangle.BOTTOM);
        b.setBorderColor(TURUNCU);
        b.setPaddingBottom(5);
        t.addCell(b);

        for (String[] s : satirlar) {
            PdfPCell e = new PdfPCell(new Phrase(s[0], font(normal, 10, GRI)));
            PdfPCell d = new PdfPCell(new Phrase(s[1] == null ? "-" : s[1], font(normal, 10, KOYU)));
            for (PdfPCell c : new PdfPCell[] { e, d }) {
                c.setBorder(Rectangle.BOTTOM);
                c.setBorderColor(new Color(0xE2, 0xE8, 0xF0));
                c.setPadding(5);
            }
            t.addCell(e);
            t.addCell(d);
        }
        return t;
    }

    private static PdfPCell hucre(Phrase p, int hiza) {
        PdfPCell c = new PdfPCell(p);
        c.setBorder(Rectangle.NO_BORDER);
        c.setHorizontalAlignment(hiza);
        c.setVerticalAlignment(Element.ALIGN_BOTTOM);
        c.setPaddingLeft(0);
        c.setPaddingRight(0);
        return c;
    }

    private static PdfPCell kutu(Phrase p, int hiza) {
        PdfPCell c = new PdfPCell(p);
        c.setBorder(Rectangle.NO_BORDER);
        c.setBackgroundColor(ACIK);
        c.setHorizontalAlignment(hiza);
        c.setVerticalAlignment(Element.ALIGN_MIDDLE);
        c.setPadding(12);
        c.setLeading(0, 1.3f); // farklı boyuttaki satırlar üst üste binmesin
        return c;
    }

    private static Font font(BaseFont bf, float boyut, Color renk) {
        return new Font(bf, boyut, Font.NORMAL, renk);
    }

    private static String seyahatTipi(BiletDetay b) {
        return switch (b.yon()) {
            case "GIDIS" -> "Gidiş-dönüş (gidiş)";
            case "DONUS" -> "Gidiş-dönüş (dönüş)";
            default -> "Tek yön";
        };
    }

    private static String kanal(BiletDetay b) {
        return "GISE".equals(b.satisKanali())
                ? "Gişe" + (b.subeAdi() == null ? "" : " – " + b.subeAdi())
                : "Online";
    }

    private static String sure(Integer dakika) {
        int s = dakika / 60, d = dakika % 60;
        return s + " sa" + (d > 0 ? " " + d + " dk" : "");
    }

    private static String para(BigDecimal tutar) {
        if (tutar == null) return "-";
        NumberFormat nf = NumberFormat.getNumberInstance(TR);
        nf.setMinimumFractionDigits(2);
        nf.setMaximumFractionDigits(2);
        return nf.format(tutar) + " TL";
    }

    private static BaseFont fontYukle(String yol) {
        try (InputStream in = BiletPdfService.class.getClassLoader().getResourceAsStream(yol)) {
            if (in == null) throw new IllegalStateException("PDF fontu bulunamadı: " + yol);
            return BaseFont.createFont(yol, BaseFont.IDENTITY_H, BaseFont.EMBEDDED, true, in.readAllBytes(), null);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
