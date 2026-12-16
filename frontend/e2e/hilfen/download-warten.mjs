import { once } from 'node:events';

export async function downloadWarten(downloads, ereignisse, signal) {
  return downloads[0] ?? (await once(ereignisse, 'download', { signal }))[0];
}
