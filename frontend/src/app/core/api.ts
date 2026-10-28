import { HttpErrorResponse } from '@angular/common/http';

export const API_URL = 'http://localhost:8080/api';

// Backend hataları { mesaj: "..." } biçiminde döner (HataYoneticisi.java)
export function hataMesaji(hata: unknown): string {
  if (hata instanceof HttpErrorResponse) {
    if (hata.status === 0) return 'Sunucuya ulaşılamadı. Backend çalışıyor mu?';
    if (hata.error?.mesaj) return hata.error.mesaj;
  }
  return 'Beklenmeyen bir hata oluştu';
}
