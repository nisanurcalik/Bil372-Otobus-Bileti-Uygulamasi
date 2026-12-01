import { Directive, ElementRef, inject } from '@angular/core';
import { NgControl } from '@angular/forms';

/*T.C. Kimlik No alanı: yalnızca rakam yazılabilir, en fazla 11 hane.
Harf vb. girilirse alana (ve modele) hiç yansımaz. 11 hane kontrolü formun/sayfanın kendi doğrulamasındadır.*/
@Directive({
  selector: 'input[appTc]',
  host: {
    inputmode: 'numeric',
    maxlength: '11',
    '(input)': 'duzenle()',
  },
})
export class TcDirective {
  private el = inject<ElementRef<HTMLInputElement>>(ElementRef);
  private ngControl = inject(NgControl, { self: true, optional: true });

  duzenle() {
    const input = this.el.nativeElement;
    const temiz = input.value.replace(/\D/g, '').slice(0, 11);
    if (temiz === input.value) return;
    input.value = temiz;
    this.ngControl?.control?.setValue(temiz, { emitModelToViewChange: false });
    this.ngControl?.viewToModelUpdate(temiz);
  }
}
