export function LogoMark({ size = 20, className }: { size?: number; className?: string }) {
  return (
    <img
      aria-hidden="true"
      alt=""
      className={className}
      src="/favicon.svg"
      style={{ display: 'block', width: size, height: size }}
    />
  );
}
