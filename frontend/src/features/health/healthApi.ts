import { apiFetch } from '../../shared/api/httpClient';

export interface HealthResponse {
  status?: string;
}

export function getHealthStatus(): Promise<HealthResponse> {
  return apiFetch<HealthResponse>('/health');
}
