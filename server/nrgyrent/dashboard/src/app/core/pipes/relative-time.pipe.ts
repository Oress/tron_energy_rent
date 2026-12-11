import { Pipe, PipeTransform } from '@angular/core';

@Pipe({ name: 'relativeTime', standalone: true })
export class RelativeTimePipe implements PipeTransform {
  transform(iso: string | null | undefined, style: 'ago' | 'age' = 'ago'): string {
    if (!iso) {
      return '—';
    }
    const ms = Date.now() - new Date(iso).getTime();
    if (Number.isNaN(ms) || ms < 0) {
      return style === 'ago' ? 'только что' : '0м';
    }
    const mins = Math.floor(ms / 60_000);
    const hours = Math.floor(mins / 60);
    const days = Math.floor(hours / 24);

    if (style === 'age') {
      if (days > 0) return `${days}д ${hours % 24}ч`;
      if (hours > 0) return `${hours}ч ${mins % 60}м`;
      return `${Math.max(1, mins)}м`;
    }

    if (mins < 1) return 'только что';
    if (mins < 60) return `${mins} мин. назад`;
    if (hours < 24) return `${hours} ч. назад`;
    return `${days} дн. назад`;
  }
}
