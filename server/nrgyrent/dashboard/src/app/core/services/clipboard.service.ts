import { Injectable } from '@angular/core';

@Injectable({ providedIn: 'root' })
export class ClipboardService {
  async copy(text: string): Promise<boolean> {
    if (!text) {
      return false;
    }

    if (this.canUseAsyncClipboardWrite()) {
      try {
        await navigator.clipboard.writeText(text);
        return true;
      } catch {
        // Fall back to synchronous execCommand copy when Clipboard API rejects
        // (e.g. denied permission, iframe policy, or browser focus quirk).
      }
    }

    return this.legacyCopy(text);
  }

  async readText(): Promise<string | null> {
    if (!this.canUseAsyncClipboardRead()) {
      return null;
    }

    try {
      return await navigator.clipboard.readText();
    } catch {
      return null;
    }
  }

  private canUseAsyncClipboardWrite(): boolean {
    return (
      typeof navigator !== 'undefined' &&
      typeof navigator.clipboard?.writeText === 'function' &&
      (typeof window === 'undefined' || window.isSecureContext !== false)
    );
  }

  private canUseAsyncClipboardRead(): boolean {
    return (
      typeof navigator !== 'undefined' &&
      typeof navigator.clipboard?.readText === 'function' &&
      (typeof window === 'undefined' || window.isSecureContext !== false)
    );
  }

  legacyCopy(text: string): boolean {
    if (typeof document === 'undefined' || !document.body || typeof document.execCommand !== 'function') {
      return false;
    }

    const previousFocus = document.activeElement;
    const field = document.createElement('textarea');
    field.value = text;
    field.textContent = text;
    field.setAttribute('readonly', '');
    field.setAttribute('aria-hidden', 'true');
    field.tabIndex = -1;
    field.style.cssText =
      'position:fixed;inset-block-start:0;inset-inline-start:0;width:2em;height:2em;padding:0;border:0;outline:0;box-shadow:none;background:transparent;opacity:0;font-size:16px;user-select:text;-webkit-user-select:text;';

    const modalContainer =
      previousFocus instanceof HTMLElement ? previousFocus.closest('dialog') : null;
    (modalContainer ?? document.body).append(field);

    try {
      field.focus({ preventScroll: true });
      field.select();
      field.setSelectionRange(0, field.value.length);

      let copied = document.execCommand('copy');
      if (!copied && typeof document.createRange === 'function') {
        // iOS WebKit fallback when readonly textarea selection is ignored
        field.contentEditable = 'true';
        field.readOnly = false;
        const range = document.createRange();
        range.selectNodeContents(field);
        const selection = window.getSelection();
        selection?.removeAllRanges();
        selection?.addRange(range);
        field.setSelectionRange(0, field.value.length);
        copied = document.execCommand('copy');
        selection?.removeAllRanges();
      }
      return copied;
    } catch {
      return false;
    } finally {
      field.remove();
      if (previousFocus instanceof HTMLElement) {
        previousFocus.focus({ preventScroll: true });
      }
    }
  }
}
