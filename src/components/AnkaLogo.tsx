import React from 'react';

interface AnkaLogoProps {
  className?: string;
  size?: number;
  glow?: boolean;
}

export const AnkaLogo: React.FC<AnkaLogoProps> = ({
  className = '',
  size = 24,
  glow = false,
}) => {
  return (
    <div
      className={`relative inline-flex items-center justify-center shrink-0 ${className}`}
      style={{ width: size, height: size }}
    >
      {glow && (
        <div
          className="absolute inset-0 rounded-full blur-md opacity-40 bg-gradient-to-tr from-amber-500 via-rose-500 to-orange-500 animate-pulse"
        />
      )}
      <svg
        viewBox="0 0 64 64"
        fill="none"
        xmlns="http://www.w3.org/2000/svg"
        className="w-full h-full relative drop-shadow-sm"
      >
        <defs>
          <linearGradient id="ankaGrad" x1="8" y1="56" x2="56" y2="8" gradientUnits="userSpaceOnUse">
            <stop offset="0%" stopColor="#EA4335" />
            <stop offset="45%" stopColor="#FBBC04" />
            <stop offset="100%" stopColor="#FF6D00" />
          </linearGradient>
          <linearGradient id="ankaWingGrad" x1="16" y1="48" x2="48" y2="16" gradientUnits="userSpaceOnUse">
            <stop offset="0%" stopColor="#D93025" />
            <stop offset="100%" stopColor="#F29900" />
          </linearGradient>
        </defs>

        {/* Outer Ring / Aura */}
        <circle cx="32" cy="32" r="28" fill="url(#ankaGrad)" opacity="0.15" />

        {/* Stylized Phoenix (Anka) Body & Wings */}
        {/* Left Wing */}
        <path
          d="M 32 46 C 24 44 14 36 12 24 C 18 27 24 28 30 25 C 22 21 16 14 18 8 C 24 16 30 22 34 26 Z"
          fill="url(#ankaWingGrad)"
        />
        {/* Right Wing */}
        <path
          d="M 32 46 C 40 44 50 36 52 24 C 46 27 40 28 34 25 C 42 21 48 14 46 8 C 40 16 34 22 30 26 Z"
          fill="url(#ankaGrad)"
        />
        {/* Phoenix Head and Crown Flame */}
        <path
          d="M 32 8 C 30 13 31 17 32 20 C 33 17 34 13 32 8 Z"
          fill="#FFE082"
        />
        <circle cx="32" cy="22" r="3.5" fill="#FFE082" />
        {/* Tail Feather Flourish */}
        <path
          d="M 32 44 C 30 48 27 54 22 57 C 28 54 31 51 32 48 C 33 51 36 54 42 57 C 37 54 34 48 32 44 Z"
          fill="url(#ankaWingGrad)"
        />
      </svg>
    </div>
  );
};
