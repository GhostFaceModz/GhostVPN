# GhostVPN design

Dark, quiet, and a bit friendly. Same family as GhostFlix and GhostGames: near-black ink, warm off-white type, and a mint glow instead of a warning red.

## Tokens

`tokens.css` is the source of truth.

| Token | Value | Use |
| --- | --- | --- |
| Ink | `#08090d` | Background |
| Cream | `#f6f3ec` | Text |
| Mute | `#9b97a6` | Secondary text |
| Mint | `#9af7d9` | Connected state, primary button |
| Periwinkle | `#a8b0ff` | Connecting ring |
| Card | `#171a22` | Settings rows |

Type is Outfit. The connect control is a round button: it scales down on press, spins a ring while connecting, and fills with mint once the tunnel is up.

## Screens

`mockups/gallery.html` is the live mock. Open it with `?layout=desktop|folded|unfolded&screen=connect|connected|settings|add`.

`mockups/png/` holds the exported stills:

- Desktop: connect, connected, settings, add server
- Phone, folded (cover, about 390×844): the same four
- Phone, unfolded (inner display, about 820×984): the same four, with the button on the left and the details on the right

Regenerate them with `node design/export-mockups.mjs` (needs Chrome).

## Logo

`logo.svg`, plus PNGs in `brand/` and `apps/desktop/build/icon.ico`.
