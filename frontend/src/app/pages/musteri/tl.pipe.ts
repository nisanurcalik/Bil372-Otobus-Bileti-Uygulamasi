import { Pipe, PipeTransform } from '@angular/core';

const BICIM = new Intl.NumberFormat('tr-TR', { minimumFractionDigits: 2, maximumFractionDigits: 2 });

// 1250 → "1.250,00 TL"
@Pipe({ name: 'tl' })
export class TlPipe implements PipeTransform {
  transform(tutar: number | null | undefined): string {
    return tutar == null ? '-' : `${BICIM.format(tutar)} TL`;
  }
}
