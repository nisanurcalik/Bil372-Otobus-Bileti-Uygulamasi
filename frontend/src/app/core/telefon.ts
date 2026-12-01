import { Directive, ElementRef, inject } from '@angular/core';
import { NgControl } from '@angular/forms';

/*Telefon alanı: yalnızca rakam, en fazla 11 hane, "0532 123 45 67" biçiminde gösterilir.
Formda boşluklu tutulur; sunucuya telefonTemizle ile yalnızca rakamlar gönderilir.
Geçerlilik için input'a TELEFON_DESENI ile aynı pattern yazılır (0 ile başlayan 11 hane).*/

export function telefonFormatla(deger: string | null | undefined): string {
  const r = (deger ?? '').replace(/\D/g, '').slice(0, 11);
  return [r.slice(0, 4), r.slice(4, 7), r.slice(7, 9), r.slice(9, 11)].filter((p) => p).join(' ');
}

export function telefonTemizle(deger: string | null | undefined): string {
  return (deger ?? '').replace(/\D/g, '');
}

// Kullanım: <input appTelefon name="telefon" [(ngModel)]="telefon" pattern="^0[0-9]{3} [0-9]{3} [0-9]{2} [0-9]{2}$" />
@Directive({
  selector: 'input[appTelefon]',
  host: {
    type: 'tel',
    inputmode: 'numeric',
    maxlength: '14',
    placeholder: '05xx xxx xx xx',
    '(input)': 'duzenle()',
  },
})
export class TelefonDirective {
  private el = inject<ElementRef<HTMLInputElement>>(ElementRef);
  private ngControl = inject(NgControl, { self: true, optional: true });

  duzenle() {
    const input = this.el.nativeElement;
    const formatli = telefonFormatla(input.value);
    if (formatli === input.value) return;
    input.value = formatli;
    // Model de biçimlenmiş değeri alsın (harf vb. modele hiç girmesin)
    this.ngControl?.control?.setValue(formatli, { emitModelToViewChange: false });
    this.ngControl?.viewToModelUpdate(formatli);
  }
}
