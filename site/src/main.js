// Flit landing page — light progressive enhancement.
// With JavaScript off, or with reduced motion requested, every element is
// simply present at its final state; the live graphics keep their static frame.

const head = document.getElementById("site-head");

if (head) {
  const syncHead = () => {
    head.classList.toggle("is-stuck", window.scrollY > 8);
  };
  syncHead();
  window.addEventListener("scroll", syncHead, { passive: true });
}

/* ---------------------------------------------------------------- accordion */

for (const item of document.querySelectorAll(".qa-item")) {
  const button = item.querySelector(".qa-q");
  const panel = item.querySelector(".qa-panel");
  if (!button || !panel) continue;

  const setOpen = (open) => {
    item.classList.toggle("is-open", open);
    button.setAttribute("aria-expanded", String(open));
    if (open) {
      panel.removeAttribute("inert");
    } else {
      panel.setAttribute("inert", "");
    }
  };

  // Trust the markup's initial state.
  setOpen(item.classList.contains("is-open"));

  button.addEventListener("click", () => {
    setOpen(!item.classList.contains("is-open"));
  });
}

/* ------------------------------------------------------------------ anchors */
// Smooth scrolling is attached to in-page links only, never to html itself:
// a global scroll-behavior also animates the scroll that Tab-focus performs,
// which leaves keyboard focus off screen while the page is still travelling.

const reduced = window.matchMedia("(prefers-reduced-motion: reduce)").matches;

document.addEventListener("click", (event) => {
  if (event.defaultPrevented || event.button !== 0 || event.metaKey || event.ctrlKey || event.shiftKey || event.altKey) {
    return;
  }
  const link = event.target instanceof Element ? event.target.closest('a[href^="#"]') : null;
  if (!link || link.classList.contains("skip")) return;
  const hash = link.getAttribute("href");
  if (!hash || hash.length < 2) return;
  const target = document.getElementById(decodeURIComponent(hash.slice(1)));
  if (!target) return;

  event.preventDefault();
  target.scrollIntoView({ behavior: reduced ? "auto" : "smooth", block: "start" });
  history.pushState(null, "", hash);
});

/* ------------------------------------------------------------ scroll motion */
const revealables = Array.from(document.querySelectorAll("[data-reveal]"));

if (reduced || !("IntersectionObserver" in window)) {
  // Nothing to set up: CSS leaves everything in its resting state.
} else {
  const format = (value, decimals, sep) => {
    const fixed = value.toFixed(decimals);
    if (!sep) return fixed;
    const [whole, fraction] = fixed.split(".");
    const grouped = whole.replace(/\B(?=(\d{3})+(?!\d))/g, sep);
    return fraction ? `${grouped}.${fraction}` : grouped;
  };

  const runCount = (el) => {
    if (el.dataset.counted) return;
    el.dataset.counted = "1";

    const target = Number.parseFloat(el.dataset.count ?? "");
    if (!Number.isFinite(target)) return;

    const decimals = Number.parseInt(el.dataset.decimals ?? "0", 10) || 0;
    const sep = el.dataset.sep ?? "";
    const duration = 1200;
    const start = performance.now();

    const tick = (now) => {
      const t = Math.min(1, (now - start) / duration);
      const eased = 1 - Math.pow(1 - t, 3);
      el.textContent = format(target * eased, decimals, sep);
      if (t < 1) requestAnimationFrame(tick);
    };

    el.textContent = format(0, decimals, sep);
    requestAnimationFrame(tick);
  };

  const observer = new IntersectionObserver(
    (entries) => {
      for (const entry of entries) {
        if (!entry.isIntersecting) continue;
        const el = entry.target;
        el.classList.add("is-in");
        for (const counter of el.querySelectorAll(".count[data-count]")) {
          runCount(counter);
        }
        observer.unobserve(el);
      }
    },
    { threshold: 0.12, rootMargin: "0px 0px -6% 0px" },
  );

  // Only arm the hidden start states once the observer is ready to reveal them.
  document.documentElement.classList.add("js-motion");

  for (const el of revealables) {
    observer.observe(el);
  }

  // Safety net: if something prevents observation (hidden tab, print, odd
  // embedding), never leave content stuck at opacity zero.
  const settle = () => {
    for (const el of revealables) {
      const rect = el.getBoundingClientRect();
      if (rect.top < window.innerHeight && rect.bottom > 0) {
        el.classList.add("is-in");
      }
    }
  };
  window.addEventListener("load", () => {
    if (document.visibilityState === "visible") settle();
  });
}

/* ------------------------------------------------------ pointer light & tilt */
// Fine pointers only: a spotlight follows the cursor across cards, and the hero
// stage leans a couple of degrees toward it. Everything is written as CSS custom
// properties inside one rAF per frame, so compositing stays cheap.

const finePointer = window.matchMedia("(hover: hover) and (pointer: fine)").matches;

if (!reduced && finePointer) {
  const spots = Array.from(document.querySelectorAll("[data-spot]"));
  let spotFrame = 0;
  let pendingSpot = null;

  const paintSpot = () => {
    spotFrame = 0;
    if (!pendingSpot) return;
    const { el, x, y } = pendingSpot;
    pendingSpot = null;
    el.style.setProperty("--mx", `${x}px`);
    el.style.setProperty("--my", `${y}px`);
  };

  for (const el of spots) {
    el.addEventListener("pointermove", (event) => {
      if (event.pointerType !== "mouse") return;
      const rect = el.getBoundingClientRect();
      pendingSpot = { el, x: Math.round(event.clientX - rect.left), y: Math.round(event.clientY - rect.top) };
      if (!spotFrame) spotFrame = requestAnimationFrame(paintSpot);
    });
    el.addEventListener("pointerleave", () => {
      el.style.removeProperty("--mx");
      el.style.removeProperty("--my");
    });
  }

  const stage = document.querySelector(".stage");
  const hero = document.querySelector(".hero");

  if (stage && hero) {
    let tiltFrame = 0;
    let targetX = 0;
    let targetY = 0;
    const paintTilt = () => {
      tiltFrame = 0;
      stage.style.setProperty("--tilt-x", `${targetX.toFixed(2)}deg`);
      stage.style.setProperty("--tilt-y", `${targetY.toFixed(2)}deg`);
    };
    hero.addEventListener("pointermove", (event) => {
      if (event.pointerType !== "mouse") return;
      const rect = stage.getBoundingClientRect();
      const x = (event.clientX - rect.left) / rect.width - 0.5;
      const y = (event.clientY - rect.top) / rect.height - 0.5;
      const clamp = (v) => Math.max(-0.5, Math.min(0.5, v));
      targetX = clamp(x) * 5.5;
      targetY = clamp(-y) * -4;
      if (!tiltFrame) tiltFrame = requestAnimationFrame(paintTilt);
    });
    hero.addEventListener("pointerleave", () => {
      targetX = 0;
      targetY = 0;
      if (!tiltFrame) tiltFrame = requestAnimationFrame(paintTilt);
    });
  }
}
