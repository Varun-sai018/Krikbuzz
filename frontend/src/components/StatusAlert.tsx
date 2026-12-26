interface StatusAlertProps {
  message: string;
  variant?: "error" | "success";
  onRetry?: () => void;
}

export default function StatusAlert({ message, variant = "error", onRetry }: StatusAlertProps) {
  return (
    <div className={`alert alert-${variant}`} role={variant === "error" ? "alert" : "status"}>
      <span>{message}</span>
      {onRetry && (
        <button type="button" className="btn-secondary" onClick={onRetry}>
          Retry
        </button>
      )}
    </div>
  );
}
