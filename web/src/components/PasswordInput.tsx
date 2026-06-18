import { useState } from "react";

type Props = Omit<React.InputHTMLAttributes<HTMLInputElement>, "type">;

// Password field with a show/hide eye toggle. Drop-in replacement for a plain
// <input type="password">; pass className ("input" / "input-lg"), value, etc.
export default function PasswordInput({ className = "input", style, ...rest }: Props) {
  const [show, setShow] = useState(false);
  return (
    <div style={{ position: "relative" }}>
      <input
        {...rest}
        className={className}
        type={show ? "text" : "password"}
        style={{ paddingRight: 38, ...style }}
      />
      <button
        type="button"
        className="pw-toggle"
        tabIndex={-1}
        aria-label={show ? "Hide password" : "Show password"}
        onClick={() => setShow((s) => !s)}
      >
        {show ? <EyeOff /> : <Eye />}
      </button>
    </div>
  );
}

function Eye() {
  return (
    <svg width="16" height="16" viewBox="0 0 16 16" fill="none" stroke="currentColor"
         strokeWidth="1.4" strokeLinecap="round" strokeLinejoin="round">
      <path d="M1 8s2.5-5 7-5 7 5 7 5-2.5 5-7 5-7-5-7-5z" />
      <circle cx="8" cy="8" r="2" />
    </svg>
  );
}

function EyeOff() {
  return (
    <svg width="16" height="16" viewBox="0 0 16 16" fill="none" stroke="currentColor"
         strokeWidth="1.4" strokeLinecap="round" strokeLinejoin="round">
      <path d="M6.5 3.2A6.7 6.7 0 0 1 8 3c4.5 0 7 5 7 5a12.4 12.4 0 0 1-2 2.6M3.4 4.5A12 12 0 0 0 1 8s2.5 5 7 5a6.7 6.7 0 0 0 2.8-.6" />
      <path d="M1 1l14 14" />
    </svg>
  );
}
