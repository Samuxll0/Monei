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

export async function apiFetch<T>(path: string, init?: RequestInit): Promise<T> {
  const response = await fetch(path, {
    ...init,
    credentials: 'same-origin',
    headers: {
      Accept: 'application/json',
      ...init?.headers,
    },
  });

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

  return (await response.json()) as T;
}
