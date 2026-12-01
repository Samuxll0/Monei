export interface ApiError {
  code: string;
  message: string;
  details: string[];
}

export class ApiRequestError extends Error {
  readonly status: number;
  readonly apiError?: ApiError;

  constructor(status: number, message: string, apiError?: ApiError) {
    super(message);
    this.name = 'ApiRequestError';
    this.status = status;
    this.apiError = apiError;
  }
}

export interface HttpRequestOptions extends RequestInit {
  skipAuthRefresh?: boolean;
}

type AuthRefreshHandler = () => Promise<string | null>;

// El access token vive únicamente en memoria (nunca en localStorage ni sessionStorage).
let accessToken: string | null = null;
let authRefreshHandler: AuthRefreshHandler | null = null;
let pendingRefreshPromise: Promise<string | null> | null = null;

export function getAccessToken(): string | null {
  return accessToken;
}

export function setAccessToken(token: string | null): void {
  accessToken = token;
}

export function setAuthRefreshHandler(handler: AuthRefreshHandler | null): void {
  authRefreshHandler = handler;
}

export function clearAuthSessionState(): void {
  accessToken = null;
  authRefreshHandler = null;
  pendingRefreshPromise = null;
}

function shouldAttemptRefresh(path: string, skipAuthRefresh: boolean): boolean {
  if (skipAuthRefresh || !authRefreshHandler) {
    return false;
  }
  return (
    path !== '/api/v1/auth/refresh' &&
    path !== '/api/v1/auth/login' &&
    path !== '/api/v1/auth/logout'
  );
}

function buildHeaders(customHeaders?: HeadersInit, tokenOverride?: string | null): Headers {
  const headers = new Headers(customHeaders);
  if (!headers.has('Accept')) {
    headers.set('Accept', 'application/json');
  }
  const tokenToUse = tokenOverride ?? accessToken;
  if (tokenToUse && !headers.has('Authorization')) {
    headers.set('Authorization', `Bearer ${tokenToUse}`);
  }
  return headers;
}

async function runSingleRefresh(): Promise<string | null> {
  if (!authRefreshHandler) {
    return null;
  }
  if (!pendingRefreshPromise) {
    pendingRefreshPromise = authRefreshHandler().finally(() => {
      pendingRefreshPromise = null;
    });
  }
  return pendingRefreshPromise;
}

export async function apiFetch<T>(path: string, init?: HttpRequestOptions): Promise<T> {
  const { skipAuthRefresh = false, headers: customHeaders, ...fetchInit } = init ?? {};
  const response = await fetch(path, {
    ...fetchInit,
    credentials: 'same-origin',
    headers: buildHeaders(customHeaders),
  });

  if (response.status === 401 && shouldAttemptRefresh(path, skipAuthRefresh)) {
    const newToken = await runSingleRefresh();
    if (newToken) {
      const retryHeaders = new Headers(customHeaders);
      retryHeaders.set('Authorization', `Bearer ${newToken}`);
      return apiFetch<T>(path, {
        ...fetchInit,
        headers: retryHeaders,
        skipAuthRefresh: true,
      });
    }
    accessToken = null;
  }

  if (!response.ok) {
    let parsedError: ApiError | undefined;
    try {
      parsedError = (await response.json()) as ApiError;
    } catch {
      parsedError = undefined;
    }
    throw new ApiRequestError(
      response.status,
      parsedError?.message ?? 'No pudimos completar la solicitud.',
      parsedError,
    );
  }

  if (response.status === 204 || response.headers.get('content-length') === '0') {
    return undefined as T;
  }

  return (await response.json()) as T;
}
