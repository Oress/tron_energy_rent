import { Pipe, PipeTransform } from '@angular/core';

@Pipe({ name: 'shortHash', standalone: true })
export class ShortHashPipe implements PipeTransform {
  transform(value: string | null | undefined, head = 4, tail = 4): string {
    if (!value) {
      return '—';
    }
    if (value.length <= head + tail + 3) {
      return value;
    }
    return `${value.slice(0, head)}...${value.slice(-tail)}`;
  }
}
