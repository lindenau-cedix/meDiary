import { Router } from 'express';

/**
 * Cloudflare Access login handoff for the Android app.
 *
 * The app cannot read the `CF_Authorization` cookie a browser login leaves
 * behind (it is HttpOnly and lives in the browser's jar). So the app opens
 * this URL in a Custom Tab: Cloudflare Access authenticates the user, the
 * edge attaches the JWT, and this route hands it to the app through a deep
 * link. The app then sends it as `Cookie: CF_Authorization=…` on every
 * request (native HTTP and widgets), exactly like the browser does.
 *
 * The route only ever returns the caller's own token, so it does not verify
 * the signature again — the edge has already validated it.
 */
export const authRouter = Router();

/** Deep link the Android app listens on (see `web/android-native-src`). */
const CALLBACK = 'mediary://access-callback';

/** The Access JWT the edge attached: assertion header first, cookie second. */
function accessToken(req: { header(name: string): string | undefined; headers: { cookie?: string } }): string | null {
  const assertion = req.header('cf-access-jwt-assertion');
  if (assertion && assertion.trim()) return assertion.trim();
  const cookie = req.headers.cookie ?? '';
  const match = /(?:^|;\s*)CF_Authorization=([^;]+)/.exec(cookie);
  if (!match) return null;
  try {
    const value = decodeURIComponent(match[1]).trim();
    return value || null;
  } catch {
    return match[1].trim() || null;
  }
}

/** Decodes the JWT payload without verifying the signature. */
function decodePayload(jwt: string): Record<string, unknown> | null {
  const parts = jwt.split('.');
  if (parts.length !== 3) return null;
  try {
    const json = Buffer.from(parts[1], 'base64url').toString('utf8');
    const payload: unknown = JSON.parse(json);
    if (!payload || typeof payload !== 'object' || Array.isArray(payload)) return null;
    return payload as Record<string, unknown>;
  } catch {
    return null;
  }
}

authRouter.get('/access/handoff', (req, res) => {
  const state = typeof req.query.state === 'string' ? req.query.state : '';
  if (state && !/^[A-Za-z0-9_-]{8,128}$/.test(state)) {
    res.status(400).json({ error: 'Invalid state' });
    return;
  }

  const token = accessToken(req);
  if (!token) {
    res.status(401).json({
      error: 'No Cloudflare Access session on this request. Is this server behind Cloudflare Access?',
    });
    return;
  }

  const payload = decodePayload(token);
  if (!payload) {
    res.status(400).json({ error: 'Malformed Cloudflare Access token' });
    return;
  }

  const target = new URL(CALLBACK);
  target.searchParams.set('token', token);
  if (typeof payload.exp === 'number') target.searchParams.set('exp', String(Math.round(payload.exp * 1000)));
  if (typeof payload.email === 'string' && payload.email) target.searchParams.set('email', payload.email);
  if (state) target.searchParams.set('state', state);

  res.setHeader('Cache-Control', 'no-store');
  res.setHeader('Referrer-Policy', 'no-referrer');
  res.redirect(302, target.toString());
});
