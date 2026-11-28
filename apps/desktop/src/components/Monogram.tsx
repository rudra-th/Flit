/** A device's initials in a quiet circle. It is recognition, not proof: the
 * fingerprint is the proof. */
export function Monogram({
  name,
  size = 36,
}: {
  name: string;
  size?: number;
}) {
  return (
    <span
      className="monogram"
      style={{
        width: size,
        height: size,
        fontSize: Math.max(11, Math.round(size * 0.36)),
      }}
      aria-hidden
    >
      {initials(name)}
    </span>
  );
}

/** Up to two letters, one per word, from any script. */
export function initials(name: string): string {
  const words = name.trim().split(/\s+/).filter(Boolean);
  if (words.length === 0) return "?";
  const take = (word: string) => Array.from(word)[0] ?? "";
  const first = take(words[0]);
  const last = words.length > 1 ? take(words[words.length - 1]) : "";
  return `${first}${last}`.toUpperCase();
}
