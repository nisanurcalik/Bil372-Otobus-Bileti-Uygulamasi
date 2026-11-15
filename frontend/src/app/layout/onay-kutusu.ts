import { Component, ElementRef, effect, inject, viewChild } from '@angular/core';

import { OnayService } from '../core/onay.service';

/*OnayService'teki soruyu gösteren modal. Yerleşik <dialog> kullanılır:
odak kutunun içinde kalır, Esc ile ya da dışarı tıklanarak kapatılabilir (ikisi de "vazgeç" sayılır).*/
@Component({
  selector: 'app-onay-kutusu',
  template: `
    <dialog #kutu class="onay" (close)="kapandi()" (click)="disariTiklandi($event)">
      @if (onay.istek(); as istek) {
        <h3>{{ istek.baslik }}</h3>
        <p>{{ istek.mesaj }}</p>
        <div class="butonlar">
          <button type="button" class="vazgec" (click)="onay.yanitla(false)" autofocus>Vazgeç</button>
          <button type="button" class="onayla" (click)="onay.yanitla(true)">{{ istek.onayEtiketi }}</button>
        </div>
      }
    </dialog>
  `,
  styles: `
    .onay {
      width: min(400px, calc(100vw - 32px));
      box-sizing: border-box;
      padding: 22px 22px 18px;
      border: none;
      border-radius: 12px;
      box-shadow: 0 12px 40px rgba(0, 0, 0, 0.18);
      color: #2c3e50;
      font-family: inherit;

      &::backdrop { background: rgba(26, 37, 47, 0.45); }
    }

    h3 { margin: 0 0 8px; font-size: 17px; color: #1a252f; }
    p { margin: 0 0 20px; font-size: 14.5px; line-height: 1.5; color: #4a5568; }

    .butonlar { display: flex; justify-content: flex-end; gap: 8px; }

    button {
      padding: 9px 18px;
      border: none;
      border-radius: 8px;
      font-size: 14px;
      font-weight: 600;
      cursor: pointer;
      transition: background 0.2s;
    }
    .vazgec { background: #edf2f7; color: #4a5568; &:hover { background: #e2e8f0; } }
    .onayla { background: #c0392b; color: white; &:hover { background: #a93226; } }
  `,
})
export class OnayKutusu {
  protected onay = inject(OnayService);
  private kutu = viewChild.required<ElementRef<HTMLDialogElement>>('kutu');

  constructor() {
    // Soru gelince modal açılır, yanıtlanınca kapanır
    effect(() => {
      const dialog = this.kutu().nativeElement;
      if (this.onay.istek()) {
        if (!dialog.open) dialog.showModal();
      } else if (dialog.open) {
        dialog.close();
      }
    });
  }

  // Esc ile kapatıldıysa soru hâlâ açıktır → vazgeç
  protected kapandi() {
    this.onay.yanitla(false);
  }

  // Tıklama kutunun kendisine (içerik dışındaki gri alana) geldiyse → vazgeç
  protected disariTiklandi(olay: MouseEvent) {
    if (olay.target === this.kutu().nativeElement) {
      this.onay.yanitla(false);
    }
  }
}
