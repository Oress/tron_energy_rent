import { Pipe, PipeTransform } from '@angular/core';

function p2(n: number): string {
  return String(n).padStart(2, '0');
}

@Pipe({ name: 'localDate', standalone: true })
export class LocalDatePipe implements PipeTransform {
  transform(iso: string | null | undefined, mode: 'full' | 'short' | 'date' = 'full'): string {
    if (!iso) {
      return '—';
    }
    const d = new Date(iso);
    if (Number.isNaN(d.getTime())) {
      return '—';
    }
    const day = p2(d.getDate());
    const month = p2(d.getMonth() + 1);
    const year = d.getFullYear();
    const hours = p2(d.getHours());
    const mins = p2(d.getMinutes());

    if (mode === 'date') {
      return `${day}.${month}.${year}`;
    }
    if (mode === 'short') {
      return `${day}.${month}, ${hours}:${mins}`;
    }
    return `${day}.${month}.${year}, ${hours}:${mins}`;
  }
}
