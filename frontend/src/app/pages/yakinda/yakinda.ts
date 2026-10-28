import { Component, inject } from '@angular/core';
import { ActivatedRoute } from '@angular/router';

// Henüz yapılmamış ekranlar için yer tutucu; ekran yapılınca route'taki component değiştirilir
@Component({
  selector: 'app-yakinda',
  template: `
    <div class="yakinda">
      <h2>{{ baslik }}</h2>
      <p>Bu ekran henüz hazır değil.</p>
    </div>
  `,
  styles: `
    .yakinda {
      padding: 40px;
      background: white;
      border: 1px dashed #cbd5e0;
      border-radius: 12px;
      text-align: center;
      color: #718096;
      h2 { margin: 0 0 8px; color: #2c3e50; }
    }
  `,
})
export class Yakinda {
  protected baslik: string = inject(ActivatedRoute).snapshot.data['baslik'];
}
