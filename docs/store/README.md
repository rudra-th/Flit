# Flit store kit

Everything needed to list Flit on the Orion Store. You submit it yourself.

| File | What it is |
| --- | --- |
| `listing.md` | Listing copy: short/full descriptions, feature bullets, catalog fields, privacy/permissions notes, asset table |
| `orion-submission.md` | Ready-to-paste Orion-Data issue (title + body + `apps.json` entry), PR instructions, post-publish checks |
| `flit-icon-512.png` | App icon, 512×512 |
| `banner.png` | Feature graphic, 1200×630 (matches the landing page OG image) |
| `android-*.png` | Six Android phone screenshots, 1200×2652 — light and dark, Send / Received / Settings |
| `desktop-*.png` | Six Windows screenshots, 2240×1560 — light and dark, Send / History / Settings |

## Checklist

- [ ] Push `docs/store/` to `main` so the `raw.githubusercontent.com` URLs resolve
- [ ] Confirm release `v1.0.0` is public and includes `Flit-1.0.0-android.apk`
- [ ] Open the catalog request on `RookieEnough/Orion-Data` with `orion-submission.md` Option A (or open a PR with Option B)
- [ ] After the catalog rebuilds, verify Flit in Orion Store on Android
- [ ] Optional: submit the Windows companion entry (`flit-windows`)

Version stays **1.0.0** until an actual release is cut.
