interface LoadingSkeletonProps {
  variant?: "scoreboard" | "cards";
  count?: number;
  label?: string;
}

export default function LoadingSkeleton({
  variant = "cards",
  count = 2,
  label = "Loading content",
}: LoadingSkeletonProps) {
  return (
    <div className="stack" aria-label={label}>
      {variant === "scoreboard" && <div className="skeleton-scoreboard" />}
      {Array.from({ length: count }, (_, idx) => (
        <div key={idx} className="skeleton-box" />
      ))}
    </div>
  );
}
