export const FILE_LIMITS = 'Attach at most 5 files of up to 10 MB each';

/** Checked before uploading; the service enforces the same limits. */
export function overLimits(files: File[]): boolean {
  return files.length > 5 || files.some((file) => file.size > 10 * 1024 * 1024);
}
