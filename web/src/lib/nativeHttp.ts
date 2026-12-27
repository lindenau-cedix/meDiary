import { Capacitor, registerPlugin } from '@capacitor/core';

/**
 * `fetch` replacement for the Android app.
 *
 * The WebView runs the app from `https://localhost`, so every API call is
 * cross-origin and carries no cookies — Cloudflare Access rejects it. The
 * native plugin `MediaryHttp` performs the request itself and attaches the
 * Access token the app got from the browser sign-in (see `accessAuth.ts`).
 *
 * In the browser nothing changes: `hasNativeHttp()` is false and `api.ts`
 * keeps using `fetch`.
 */

interface NativeResult {
  status: number;
  statusText?: string;
  headers?: Record<string, string>;
  body?: string;
  bodyBase64?: string;
  id?: string;
}

interface NativeOptions {
  url: string;
  method?: string;
  headers?: Record<string, string>;
  contentType?: string;
  body?: string;
  bodyBase64?: string;
  responseType?: 'text' | 'base64';
  id?: string;
}

interface StreamEvent {
  id: string;
  line?: string;
  error?: string;
  cancelled?: boolean;
}

interface MediaryHttpPlugin {
  request(options: NativeOptions): Promise<NativeResult>;
  stream(options: NativeOptions): Promise<NativeResult>;
  cancel(options: { id: string }): Promise<void>;
  addListener(
    event: 'streamChunk' | 'streamEnd' | 'streamError',
    listener: (event: StreamEvent) => void,
  ): Promise<{ remove: () => Promise<void> }>;
}

const native = Capacitor.isNativePlatform() ? registerPlugin<MediaryHttpPlugin>('MediaryHttp') : null;

export function hasNativeHttp(): boolean {
  return native !== null;
}

export interface NativeFetchInit extends RequestInit {
  /** Ask for the body as base64 (used for downloads; plain `fetch` ignores it). */
  responseType?: 'text' | 'base64';
  /** Read the body as a stream of lines (SSE) instead of buffering it. */
  stream?: boolean;
}

export async function nativeFetch(input: string, init: NativeFetchInit = {}): Promise<Response> {
  if (!native) throw new TypeError('Native HTTP is not available');
  const { responseType = 'text', stream = false, ...rest } = init;
  if (rest.signal?.aborted) throw new DOMException('Aborted', 'AbortError');

  const headers = new Headers(rest.headers);
  const headerRecord: Record<string, string> = {};
  headers.forEach((value, key) => {
    headerRecord[key] = value;
  });
  const method = (rest.method ?? 'GET').toUpperCase();
  const encoded = await encodeBody(rest.body, headers.get('content-type') ?? undefined);
  if (encoded.body == null && encoded.bodyBase64 == null && method !== 'GET' && method !== 'HEAD') {
    // OkHttp wants a body for POST/PUT/PATCH.
    encoded.body = '';
  }
  const base = { url: input, method, headers: headerRecord, ...encoded };

  if (!stream) {
    const result = await native.request({ ...base, responseType });
    return toResponse(result, responseType === 'base64');
  }

  // SSE: register the listeners first, so no line is lost between the
  // response headers and the first read.
  const id = `${Date.now().toString(36)}-${Math.random().toString(36).slice(2, 10)}`;
  const queue = new ChunkQueue();
  const encoder = new TextEncoder();
  const onChunk = (e: StreamEvent) => {
    if (e.id === id) queue.push(encoder.encode(`${e.line ?? ''}\n`));
  };
  const onEnd = (e: StreamEvent) => {
    if (e.id === id) queue.end();
  };
  const onError = (e: StreamEvent) => {
    if (e.id !== id) return;
    if (e.cancelled) queue.end();
    else queue.fail(new Error(e.error ?? 'stream failed'));
  };
  const onAbort = () => {
    void native.cancel({ id }).catch(() => undefined);
  };
  const subs = await Promise.all([
    native.addListener('streamChunk', onChunk),
    native.addListener('streamEnd', onEnd),
    native.addListener('streamError', onError),
  ]);
  const cleanup = () => {
    subs.forEach((s) => void s.remove());
    rest.signal?.removeEventListener('abort', onAbort);
  };

  let info: NativeResult;
  try {
    info = await native.stream({ ...base, id });
  } catch (e) {
    cleanup();
    throw e;
  }
  if (info.status < 200 || info.status >= 300) {
    cleanup();
    return toResponse(info, false);
  }

  rest.signal?.addEventListener('abort', onAbort);
  const body = new ReadableStream<Uint8Array>({
    async pull(controller) {
      try {
        const { done, value } = await queue.read();
        if (done || !value) {
          controller.close();
          cleanup();
        } else {
          controller.enqueue(value);
        }
      } catch (e) {
        controller.error(e);
        cleanup();
      }
    },
    cancel() {
      onAbort();
      cleanup();
    },
  });
  return new Response(body, {
    status: info.status,
    statusText: info.statusText || undefined,
    headers: new Headers(info.headers ?? {}),
  });
}

async function encodeBody(
  body: BodyInit | null | undefined,
  contentType?: string,
): Promise<{ body?: string; bodyBase64?: string; contentType?: string }> {
  if (body == null) return { contentType };
  if (typeof body === 'string') return { body, contentType };
  if (typeof Blob !== 'undefined' && body instanceof Blob) {
    const bytes = new Uint8Array(await body.arrayBuffer());
    return { bodyBase64: bytesToBase64(bytes), contentType: body.type || contentType };
  }
  throw new TypeError('Unsupported request body');
}

function toResponse(result: NativeResult, binary: boolean): Response {
  // Cloudflare Access redirects an unauthenticated request to its login
  // page; the native side does not follow it, so report it as "sign in".
  if (result.status >= 300 && result.status < 400) {
    return new Response(JSON.stringify({ error: 'Cloudflare Access: sign-in required' }), {
      status: 401,
      headers: { 'Content-Type': 'application/json' },
    });
  }
  const status = result.status || 200;
  const init: ResponseInit = { status, headers: new Headers(result.headers ?? {}) };
  if (result.statusText) init.statusText = result.statusText;
  let body: BodyInit | null;
  if (status === 204 || status === 205) body = null;
  else if (binary && result.bodyBase64 != null) body = base64ToBytes(result.bodyBase64) as unknown as BodyInit;
  else body = result.body ?? '';
  return new Response(body, init);
}

function bytesToBase64(bytes: Uint8Array): string {
  let binary = '';
  const chunk = 0x8000;
  for (let i = 0; i < bytes.length; i += chunk) {
    binary += String.fromCharCode(...bytes.subarray(i, i + chunk));
  }
  return btoa(binary);
}

function base64ToBytes(base64: string): Uint8Array {
  const binary = atob(base64);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) bytes[i] = binary.charCodeAt(i);
  return bytes;
}

/** Buffers the native stream events until the consumer reads them. */
class ChunkQueue {
  private chunks: Uint8Array[] = [];
  private waiting: ((result: { done: boolean; value?: Uint8Array }) => void)[] = [];
  private ended = false;
  private failure: Error | null = null;

  push(chunk: Uint8Array): void {
    const waiter = this.waiting.shift();
    if (waiter) waiter({ done: false, value: chunk });
    else this.chunks.push(chunk);
  }

  end(): void {
    this.ended = true;
    while (this.waiting.length) this.waiting.shift()?.({ done: true });
  }

  fail(error: Error): void {
    this.failure = error;
    while (this.waiting.length) this.waiting.shift()?.({ done: true });
  }

  read(): Promise<{ done: boolean; value?: Uint8Array }> {
    const chunk = this.chunks.shift();
    if (chunk) return Promise.resolve({ done: false, value: chunk });
    if (this.failure) return Promise.reject(this.failure);
    if (this.ended) return Promise.resolve({ done: true });
    return new Promise((resolve) => this.waiting.push(resolve));
  }
}
