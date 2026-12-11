import { Injectable, signal } from '@angular/core';

export interface ToastMessage {
  id: number;
  text: string;
  tone: 'default' | 'success' | 'error';
}

@Injectable({ providedIn: 'root' })
export class ToastService {
  private nextId = 1;
  private readonly _messages = signal<ToastMessage[]>([]);
  readonly messages = this._messages.asReadonly();

  show(text: string, tone: 'default' | 'success' | 'error' = 'default', durationMs = 2000): void {
    const id = this.nextId++;
    this._messages.update((curr) => [...curr.slice(-2), { id, text, tone }]);
    setTimeout(() => {
      this._messages.update((curr) => curr.filter((m) => m.id !== id));
    }, durationMs);
  }
}
