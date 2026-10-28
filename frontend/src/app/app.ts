import { Component } from '@angular/core';
import { RouterOutlet } from '@angular/router';

// Kök bileşen yalnızca route'a göre sayfayı gösterir (bkz. app.routes.ts)
@Component({
  selector: 'app-root',
  imports: [RouterOutlet],
  template: '<router-outlet />',
})
export class App {}
