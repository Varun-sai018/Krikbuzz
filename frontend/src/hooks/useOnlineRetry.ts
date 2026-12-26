import { useEffect } from "react";

/** Triggers a retry callback when the browser regains connectivity while an error is active. */
export function useOnlineRetry(hasError: boolean, onRetry: () => void) {
  useEffect(() => {
    if (!hasError) return;
    const handleOnline = () => onRetry();
    window.addEventListener("online", handleOnline);
    return () => window.removeEventListener("online", handleOnline);
  }, [hasError, onRetry]);
}
