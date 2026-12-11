import { Pipe, PipeTransform } from '@angular/core';

@Pipe({ name: 'trx', standalone: true })
export class TrxPipe implements PipeTransform {
  transform(sun: number | null | undefined, signed = false, decimals = 3): string {
    if (sun === null || sun === undefined || Number.isNaN(sun)) {
      return '0.000';
    }
    const trx = sun / 1_000_000;
    const absFormatted = Math.abs(trx).toLocaleString('en-US', {
      minimumFractionDigits: decimals,
      maximumFractionDigits: decimals,
    });
    if (trx < 0) {
      return `-${absFormatted}`;
    }
    if (signed && trx > 0) {
      return `+${absFormatted}`;
    }
    return absFormatted;
  }
}
