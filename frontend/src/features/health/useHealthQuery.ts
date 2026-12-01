import { useQuery } from '@tanstack/react-query';
import { getHealthStatus } from './healthApi';

export function useHealthQuery() {
  return useQuery({
    queryKey: ['health'],
    queryFn: getHealthStatus,
    retry: false,
  });
}
