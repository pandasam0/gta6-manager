# Map embed test (2026-12-15, Playwright Chromium, 390px viewport)

| Source | X-Frame-Options | CSP frame-ancestors | iframe renders | Decision |
|---|---|---|---|---|
| gta6.city | SAMEORIGIN | none | no (blocked) | reject |
| gtamap.io | SAMEORIGIN | 'self' | no (blocked) | reject |
| gta6info.com | SAMEORIGIN | none | not tested | reject |
| thegta6map.com | none | none | yes (loads, text content) | fallback 2 |
| vice-map.com | none | none | yes, map visible with 2431 pins (img/map-vice-map.png) | **primary embed** |

Console errors: only ERR_TUNNEL_CONNECTION_FAILED for ad/analytics hosts (googletagmanager, googlesyndication, cloudflareinsights) blocked by the test sandbox network; no app errors.

Decision: embed vice-map.com in an iframe with `loading="lazy"`, always paired with an "open full map" external link and the local reference/map.jpg for user pins. Third-party sites can add frame headers at any time: the UI must degrade to the link if the iframe fails to load.
