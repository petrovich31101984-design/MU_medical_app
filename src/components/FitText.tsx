import React, { useLayoutEffect, useRef } from 'react';

interface FitTextProps {
  text: string;
  /** Наибольший размер шрифта, px — длинный текст уменьшается до ширины строки */
  maxFontSize: number;
  className?: string;
}

/**
 * Текст всегда в одну строку: если не помещается по ширине, шрифт уменьшается
 * ровно настолько, чтобы влезть (при любой длине текста и любом экране).
 */
export default function FitText({ text, maxFontSize, className = '' }: FitTextProps) {
  const boxRef = useRef<HTMLDivElement>(null);
  const textRef = useRef<HTMLSpanElement>(null);

  useLayoutEffect(() => {
    const box = boxRef.current;
    const span = textRef.current;
    if (!box || !span) return;

    const fit = () => {
      span.style.fontSize = `${maxFontSize}px`;
      const available = box.clientWidth;
      const needed = span.scrollWidth;
      if (needed > available && needed > 0) {
        // Чуть меньше расчётного, чтобы последняя буква не обрезалась при округлении
        span.style.fontSize = `${(maxFontSize * available / needed) * 0.98}px`;
      }
    };

    fit();
    const observer = new ResizeObserver(fit);
    observer.observe(box);
    document.fonts?.ready.then(fit).catch(() => {});
    return () => observer.disconnect();
  }, [text, maxFontSize]);

  return (
    <div ref={boxRef} className="w-full text-center overflow-hidden">
      <span ref={textRef} className={`inline-block whitespace-nowrap ${className}`} style={{ fontSize: maxFontSize }}>
        {text}
      </span>
    </div>
  );
}
