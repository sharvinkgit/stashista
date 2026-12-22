# Stashista design specification

> **The current design is [docs/REDESIGN.md](../REDESIGN.md).** This file describes the old look (Stashista, palettes, custom accent) and is kept for reference only. Where they differ, REDESIGN.md wins.

**Chosen on 15 December 2026: look B Shelf, default palette Harbour, logo C1 Magpie.** Build only the B column;
the A and C columns below are kept for reference. Built in `:core:designsystem` (task P1-09). Two differences there:
the icons are the app's own set (`StashistaIcons`), not Material Symbols, and a custom accent uses the surfaces of the
built-in palette with the nearest hue.

Open `mockups.html` next to this file to see all three looks.

| | A Index | B Shelf | C Tabs |
|---|---|---|---|
| Idea | Library catalogue | Things on a shelf | Folder tabs |
| Surface | One flat plane, 1 dp lines, no cards | Tinted background, cards without lines | Colour block on top, tinted tab blocks |
| Home tiles | 3 across, bare image and text | 3 across, inset image in a card | 2 across, tab on top, colour by kind |
| Corners | 2 to 4 dp | 12 to 24 dp | 8 dp, square image |
| Type | System font, compact | Figtree, roomy | Barlow Semi Condensed, large titles |
| Where the accent shows | Links, current tab, slider | Selection, buttons, icons | Header, current tab, slider |
| Signature | Ruler slider | Price strip like a shelf label | Folder tab naming the kind |
| Default palette | Cobalt | Harbour | Marigold |

Rules for Regular in every look: no gradients, glows, emoji, all-capital labels or stock art. The accent marks
actions, selection and state only. Colour is never the only signal: pair it with a word, icon or shape.

## 1. Colour

Token names and where they go in the Material 3 `ColorScheme`:

| Token | Material role | Use |
|---|---|---|
| bg | background, surface | Screen |
| surface | surfaceContainerLow | Cards, fields, menus, sheets |
| high | surfaceContainerHigh | Price strip, progress track, quiet buttons |
| line | outlineVariant | Dividers only; never the only edge of a control |
| outline | outline | Edges of fields, switches, outlined buttons |
| text, text2 | onSurface, onSurfaceVariant | Main and secondary text |
| primary, onPrimary | primary, onPrimary | Main action, links |
| container, onContainer | primaryContainer, secondaryContainer and their "on" roles | Selection, tonal buttons |
| ok | extended colour | "In stock", "Working" |
| error, errorContainer | same | Errors, "Sold out", delete |
| header, onHeader, fill, onFill, kind* | extended colours, look C only | Header, current tab, slider, tiles |
| lav, onLav | extended colours, Girly on B only | Light `#E7DBFB` / `#37215C`, dark `#4A3870` / `#EADFFF` |

Do not use Material's automatic tonal tint. Surfaces come from the tables. Dynamic wallpaper colour stays off.

### Accents, shared by all three looks

| Palette | Mode | primary | onPrimary | container | onContainer |
|---|---|---|---|---|---|
| Harbour | light | `#026071` | `#FFFFFF` | `#C9E6ED` | `#02343E` |
| Harbour | dark | `#80D3E7` | `#011F26` | `#084551` | `#CBEFF9` |
| Cobalt | light | `#1C4CC8` | `#FFFFFF` | `#D5E0F6` | `#1B2C51` |
| Cobalt | dark | `#9FBDFC` | `#0E1A32` | `#2D3C5D` | `#DDE8FE` |
| Moss | light | `#2F5F32` | `#FFFFFF` | `#D3E6D3` | `#133716` |
| Moss | dark | `#A0D4A0` | `#09200B` | `#284529` | `#D8EFD8` |
| Marigold | light | `#7C5503` | `#FFFFFF` | `#ECDEC9` | `#3F2901` |
| Marigold | dark | `#F9BF60` | `#261700` | `#4E3914` | `#F7E5CB` |
| Brick | light | `#973E16` | `#FFFFFF` | `#F3D9CF` | `#4A200E` |
| Brick | dark | `#F9AC8E` | `#2D1106` | `#573223` | `#FEE1D6` |
| Graphite | light | `#32353C` | `#FFFFFF` | `#DCE0E8` | `#2B2E34` |
| Graphite | dark | `#D5D7DD` | `#181B20` | `#3A3D44` | `#E4E8F0` |
| Girly | light | `#AD2C64` | `#FFFFFF` | `#FFD7E5` | `#4A0A29` |
| Girly | dark | `#FFB0CC` | `#55102F` | `#6D2748` | `#FFDCE8` |

### Status colours, shared

| Mode | ok | error | errorContainer | onErrorContainer |
|---|---|---|---|---|
| light | `#1C6238` | `#A8201A` | `#FBE3E0` | `#5E0F0B` |
| dark | `#8FD6A6` | `#FFB3AB` | `#5C1A15` | `#FFDAD5` |

### Surfaces, look A

| Set | Mode | bg | surface | high | line | outline | text | text2 |
|---|---|---|---|---|---|---|---|---|
| All Regular palettes | light | `#FFFFFF` | `#FFFFFF` | `#F2F3F4` | `#D9DCDF` | `#7B8187` | `#15181B` | `#565C62` |
| All Regular palettes | dark | `#101214` | `#101214` | `#1E2124` | `#33383C` | `#868D94` | `#ECEEF0` | `#A9AFB5` |
| Girly | light | `#FFFBFC` | `#FFFBFC` | `#FCE6EE` | `#EDC6D5` | `#A06C82` | `#321622` | `#71485A` |
| Girly | dark | `#21121A` | `#21121A` | `#3C2431` | `#5A3949` | `#B0808F` | `#FCE7EE` | `#DDB8C7` |

### Surfaces, look B

Tinted from the palette, very lightly.

| Palette | Mode | bg | surface | high | line | outline | text | text2 |
|---|---|---|---|---|---|---|---|---|
| Harbour | light | `#E6EEF1` | `#FAFDFE` | `#D8E6EA` | `#C6D8DC` | `#617980` | `#111D20` | `#3E5156` |
| Harbour | dark | `#0D1416` | `#192225` | `#243033` | `#344346` | `#7C9096` | `#E9F0F2` | `#ADBEC3` |
| Cobalt | light | `#EAEDF3` | `#FBFCFE` | `#DDE3EE` | `#CED4E2` | `#6C7587` | `#161B23` | `#464D5B` |
| Cobalt | dark | `#101318` | `#1D2027` | `#292E37` | `#3A404B` | `#848C9C` | `#ECEEF4` | `#B4BBC8` |
| Moss | light | `#E9EEE9` | `#FBFDFB` | `#DDE6DD` | `#CCD8CC` | `#6A796A` | `#151D15` | `#455145` |
| Moss | dark | `#0F140F` | `#1C221C` | `#283028` | `#394339` | `#839083` | `#EBF0EB` | `#B3BEB3` |
| Marigold | light | `#F0ECE6` | `#FDFCFA` | `#E9E2D7` | `#DCD3C6` | `#7E7361` | `#1F1A11` | `#554C3E` |
| Marigold | dark | `#16120D` | `#242019` | `#332D24` | `#463F34` | `#958B7C` | `#F1EEE9` | `#C2B9AD` |
| Brick | light | `#F2EBE8` | `#FEFCFB` | `#EDE0DB` | `#E1D0CA` | `#856F67` | `#221814` | `#594942` |
| Brick | dark | `#17110F` | `#261E1B` | `#362B27` | `#493C38` | `#9A8880` | `#F3EDEA` | `#C6B7B1` |
| Graphite | light | `#ECEDEF` | `#FCFCFD` | `#E1E3E7` | `#D2D4D9` | `#71747B` | `#191B1E` | `#4B4D52` |
| Graphite | dark | `#121315` | `#1F2023` | `#2C2E31` | `#3E4044` | `#898C92` | `#EDEEF0` | `#B8BABF` |
| Girly | light | `#FFF6F9` | `#FFFFFF` | `#FCE6EE` | `#EDC6D5` | `#A06C82` | `#321622` | `#71485A` |
| Girly | dark | `#21121A` | `#2E1A25` | `#3C2431` | `#5A3949` | `#B0808F` | `#FCE7EE` | `#DDB8C7` |

### Surfaces, look C

| Set | Mode | bg | surface | high | line | outline | text | text2 |
|---|---|---|---|---|---|---|---|---|
| All Regular palettes | light | `#FBFAF8` | `#FFFFFF` | `#EDEBE6` | `#D8D5CE` | `#7C7870` | `#1A1917` | `#545049` |
| All Regular palettes | dark | `#141312` | `#1D1C1A` | `#2A2826` | `#3B3936` | `#8E8A83` | `#F3F1ED` | `#BDB9B1` |
| Girly | light | `#FFF6F9` | `#FFFFFF` | `#FCE6EE` | `#EDC6D5` | `#A06C82` | `#321622` | `#71485A` |
| Girly | dark | `#21121A` | `#2E1A25` | `#3C2431` | `#5A3949` | `#B0808F` | `#FCE7EE` | `#DDB8C7` |

| Palette | Mode | header | onHeader | fill | onFill |
|---|---|---|---|---|---|
| Harbour | light | `#02515F` | `#FFFFFF` | `#02515F` | `#FFFFFF` |
| Harbour | dark | `#2A2826` | `#80D3E7` | `#80D3E7` | `#011F26` |
| Cobalt | light | `#1442BE` | `#FFFFFF` | `#1442BE` | `#FFFFFF` |
| Cobalt | dark | `#2A2826` | `#9FBDFC` | `#9FBDFC` | `#0E1A32` |
| Moss | light | `#265029` | `#FFFFFF` | `#265029` | `#FFFFFF` |
| Moss | dark | `#2A2826` | `#A0D4A0` | `#A0D4A0` | `#09200B` |
| Marigold | light | `#FFB937` | `#1B1813` | `#FFB937` | `#1B1813` |
| Marigold | dark | `#2A2826` | `#F9BF60` | `#F9BF60` | `#261700` |
| Brick | light | `#993D10` | `#FFFFFF` | `#993D10` | `#FFFFFF` |
| Brick | dark | `#2A2826` | `#F9AC8E` | `#F9AC8E` | `#2D1106` |
| Graphite | light | `#24262B` | `#FFFFFF` | `#24262B` | `#FFFFFF` |
| Graphite | dark | `#2A2826` | `#D5D7DD` | `#D5D7DD` | `#181B20` |
| Girly | light | `#F9B8D0` | `#4A0A29` | `#F9B8D0` | `#4A0A29` |
| Girly | dark | `#5A1F3C` | `#FFDCE8` | `#FFB0CC` | `#55102F` |

Tile and folder colours in C do not change with the palette. "Own" is for folders the user made.

| Set | Mode | kindSocial | kindProduct | kindSite | kindOwn |
|---|---|---|---|---|---|
| Regular | light | `#D6E0FB` | `#FCE3B4` | `#CFE8D8` | `#E9E5DD` |
| Regular | dark | `#2A3A62` | `#544010` | `#1F4030` | `#383531` |
| Girly | light | `#FFE3D8` | `#FFDCE8` | `#E9DEFB` | `#F6E3F3` |
| Girly | dark | `#5E3327` | `#5C2A42` | `#43335F` | `#4C2C48` |

### Custom accent

Convert the picked colour to OKLCH and keep its hue.

1. Light `primary`: cap lightness at 0.48, then lower it in steps of 0.01 until it reaches 4.5:1 on bg, surface and high, and white reaches 4.5:1 on it.
2. Dark `primary`: raise lightness to at least 0.80, chroma at most 0.13, then raise until 4.5:1 on bg, surface and high.
3. `container`: light L 0.905, C 0.032; dark L 0.36, C 0.06. `onContainer`: light L 0.30, C 0.07; dark L 0.93, C 0.04. `onPrimary` dark: L 0.22, C 0.05.
4. If the picked colour has chroma under 0.02, use the Graphite surfaces. In B, use the surface recipe of the nearest hue.
5. Show the adjusted colour in the picker with "Adjusted so text stays readable".

## 2. Contrast, computed

Method: WCAG 2.x relative luminance, `(L1 + 0.05) / (L2 + 0.05)`, calculated by script from the exact hex values
in this file. Limits: 4.5:1 for all text, including large text, and 3:1 for control edges and slider parts.
Result: **1292 checks over 3 looks, 7 palettes and 2 modes, 0 failures.** Port this as the palette unit test.

Lowest value found for each pair:

| Pair | Needs | A lowest | B lowest | C lowest |
|---|---|---|---|---|
| text on bg | 4.5:1 | 15.27 (Girly, dark) | 14.64 (Harbour, light) | 15.27 (Girly, dark) |
| text on surface | 4.5:1 | 15.27 (Girly, dark) | 13.79 (Girly, dark) | 13.79 (Girly, dark) |
| text on high | 4.5:1 | 11.96 (Girly, dark) | 11.73 (Graphite, dark) | 11.96 (Girly, dark) |
| text on container | 4.5:1 | 8.75 (Girly, dark) | 8.75 (Girly, dark) | 8.75 (Girly, dark) |
| text2 on bg | 4.5:1 | 6.77 (Harbour, light) | 7.10 (Harbour, light) | 7.13 (Girly, light) |
| text2 on surface | 4.5:1 | 6.77 (Harbour, light) | 7.56 (Girly, light) | 7.56 (Girly, light) |
| text2 on high | 4.5:1 | 6.09 (Harbour, light) | 6.37 (Girly, light) | 6.37 (Girly, light) |
| primary on bg | 4.5:1 | 6.16 (Girly, light) | 5.65 (Marigold, light) | 5.96 (Girly, light) |
| primary on surface | 4.5:1 | 6.16 (Girly, light) | 6.32 (Girly, light) | 6.32 (Girly, light) |
| primary on high | 4.5:1 | 5.33 (Girly, light) | 5.17 (Marigold, light) | 5.33 (Girly, light) |
| onPrimary on primary | 4.5:1 | 6.32 (Girly, light) | 6.32 (Girly, light) | 6.32 (Girly, light) |
| onContainer on container | 4.5:1 | 8.19 (Girly, dark) | 8.19 (Girly, dark) | 8.19 (Girly, dark) |
| onHeader on header | 4.5:1 | not used | not used | 6.93 (Brick, light) |
| error on bg | 4.5:1 | 7.09 (Girly, light) | 6.17 (Brick, light) | 6.86 (Girly, light) |
| error on surface | 4.5:1 | 7.09 (Girly, light) | 7.09 (Cobalt, light) | 7.28 (Harbour, light) |
| onErrorContainer on errorContainer | 4.5:1 | 10.07 (Harbour, dark) | 10.07 (Harbour, dark) | 10.07 (Harbour, dark) |
| ok on high | 4.5:1 | 6.20 (Girly, light) | 5.71 (Brick, light) | 6.18 (Harbour, light) |
| error on high | 4.5:1 | 6.13 (Girly, light) | 5.64 (Brick, light) | 6.11 (Harbour, light) |
| ok on bg | 4.5:1 | 7.17 (Girly, light) | 6.25 (Brick, light) | 6.94 (Girly, light) |
| ok on surface | 4.5:1 | 7.17 (Girly, light) | 7.17 (Cobalt, light) | 7.36 (Harbour, light) |
| bg on text | 4.5:1 | 15.27 (Girly, dark) | 14.64 (Harbour, light) | 15.27 (Girly, dark) |
| outline on bg | 3:1 | 3.94 (Harbour, light) | 3.92 (Harbour, light) | 3.99 (Girly, light) |
| outline on surface | 3:1 | 3.94 (Harbour, light) | 4.23 (Girly, light) | 4.23 (Girly, light) |
| primary on container | 3:1 | 4.85 (Girly, light) | 4.85 (Girly, light) | 4.85 (Girly, light) |
| ok on kindProduct | 4.5:1 | not used | not used | 5.83 (Harbour, dark) |
| error on kindProduct | 4.5:1 | not used | not used | 5.77 (Girly, light) |
| text on kindProduct | 4.5:1 | not used | not used | 8.79 (Harbour, dark) |
| text on kindSite | 4.5:1 | not used | not used | 9.48 (Girly, dark) |
| text on kindSocial | 4.5:1 | not used | not used | 9.00 (Girly, dark) |
| text on kindOwn | 4.5:1 | not used | not used | 10.11 (Girly, dark) |
| text2 on kindProduct | 4.5:1 | not used | not used | 5.07 (Harbour, dark) |
| text2 on kindSite | 4.5:1 | not used | not used | 5.85 (Harbour, dark) |
| text2 on kindSocial | 4.5:1 | not used | not used | 5.71 (Harbour, dark) |
| text2 on kindOwn | 4.5:1 | not used | not used | 6.19 (Girly, light) |
| onLav on lav | 4.5:1 | not used | 7.89 (Girly, dark) | not used |
| onFill on fill | 4.5:1 | not used | not used | 6.93 (Brick, light) |

Values for each palette:

| Look | Palette | Mode | text/bg | text2/bg | text2/high | primary/bg | onPrimary/primary | onContainer/container | outline/bg (3:1) |
|---|---|---|---|---|---|---|---|---|---|
| A | Harbour | light | 17.8 | 6.8 | 6.1 | 7.2 | 7.2 | 10.3 | 3.9 |
| A | Harbour | dark | 16.1 | 8.5 | 7.3 | 11.1 | 10.1 | 8.7 | 5.6 |
| A | Cobalt | light | 17.8 | 6.8 | 6.1 | 7.2 | 7.2 | 10.4 | 3.9 |
| A | Cobalt | dark | 16.1 | 8.5 | 7.3 | 10.0 | 9.2 | 8.9 | 5.6 |
| A | Moss | light | 17.8 | 6.8 | 6.1 | 7.5 | 7.5 | 10.1 | 3.9 |
| A | Moss | dark | 16.1 | 8.5 | 7.3 | 11.1 | 10.2 | 8.7 | 5.6 |
| A | Marigold | light | 17.8 | 6.8 | 6.1 | 6.7 | 6.7 | 10.4 | 3.9 |
| A | Marigold | dark | 16.1 | 8.5 | 7.3 | 11.3 | 10.5 | 8.9 | 5.6 |
| A | Brick | light | 17.8 | 6.8 | 6.1 | 7.0 | 7.0 | 10.4 | 3.9 |
| A | Brick | dark | 16.1 | 8.5 | 7.3 | 10.1 | 9.5 | 9.0 | 5.6 |
| A | Graphite | light | 17.8 | 6.8 | 6.1 | 12.3 | 12.3 | 10.3 | 3.9 |
| A | Graphite | dark | 16.1 | 8.5 | 7.3 | 13.0 | 12.0 | 8.9 | 5.6 |
| A | Girly | light | 16.1 | 7.4 | 6.4 | 6.2 | 6.3 | 11.8 | 4.1 |
| A | Girly | dark | 15.3 | 10.1 | 7.9 | 10.6 | 8.2 | 8.2 | 5.4 |
| B | Harbour | light | 14.6 | 7.1 | 6.5 | 6.1 | 7.2 | 10.3 | 3.9 |
| B | Harbour | dark | 16.1 | 9.7 | 7.1 | 11.0 | 10.1 | 8.7 | 5.6 |
| B | Cobalt | light | 14.7 | 7.2 | 6.6 | 6.1 | 7.2 | 10.4 | 4.0 |
| B | Cobalt | dark | 16.0 | 9.6 | 7.1 | 9.9 | 9.2 | 8.9 | 5.5 |
| B | Moss | light | 14.7 | 7.1 | 6.5 | 6.4 | 7.5 | 10.1 | 3.9 |
| B | Moss | dark | 16.1 | 9.7 | 7.1 | 11.0 | 10.2 | 8.7 | 5.6 |
| B | Marigold | light | 14.7 | 7.2 | 6.6 | 5.7 | 6.7 | 10.4 | 4.0 |
| B | Marigold | dark | 16.1 | 9.6 | 7.0 | 11.2 | 10.5 | 8.9 | 5.6 |
| B | Brick | light | 14.7 | 7.3 | 6.6 | 5.9 | 7.0 | 10.4 | 4.0 |
| B | Brick | dark | 16.1 | 9.6 | 7.1 | 10.1 | 9.5 | 9.0 | 5.5 |
| B | Graphite | light | 14.7 | 7.2 | 6.6 | 10.5 | 12.3 | 10.3 | 4.0 |
| B | Graphite | dark | 16.0 | 9.6 | 7.0 | 12.9 | 12.0 | 8.9 | 5.5 |
| B | Girly | light | 15.5 | 7.1 | 6.4 | 6.0 | 6.3 | 11.8 | 4.0 |
| B | Girly | dark | 15.3 | 10.1 | 7.9 | 10.6 | 8.2 | 8.2 | 5.4 |
| C | Harbour | light | 16.8 | 7.7 | 6.7 | 6.9 | 7.2 | 10.3 | 4.2 |
| C | Harbour | dark | 16.5 | 9.5 | 7.5 | 10.9 | 10.1 | 8.7 | 5.4 |
| C | Cobalt | light | 16.8 | 7.7 | 6.7 | 6.9 | 7.2 | 10.4 | 4.2 |
| C | Cobalt | dark | 16.5 | 9.5 | 7.5 | 9.9 | 9.2 | 8.9 | 5.4 |
| C | Moss | light | 16.8 | 7.7 | 6.7 | 7.2 | 7.5 | 10.1 | 4.2 |
| C | Moss | dark | 16.5 | 9.5 | 7.5 | 11.0 | 10.2 | 8.7 | 5.4 |
| C | Marigold | light | 16.8 | 7.7 | 6.7 | 6.4 | 6.7 | 10.4 | 4.2 |
| C | Marigold | dark | 16.5 | 9.5 | 7.5 | 11.2 | 10.5 | 8.9 | 5.4 |
| C | Brick | light | 16.8 | 7.7 | 6.7 | 6.7 | 7.0 | 10.4 | 4.2 |
| C | Brick | dark | 16.5 | 9.5 | 7.5 | 10.0 | 9.5 | 9.0 | 5.4 |
| C | Graphite | light | 16.8 | 7.7 | 6.7 | 11.8 | 12.3 | 10.3 | 4.2 |
| C | Graphite | dark | 16.5 | 9.5 | 7.5 | 12.9 | 12.0 | 8.9 | 5.4 |
| C | Girly | light | 15.5 | 7.1 | 6.4 | 6.0 | 6.3 | 11.8 | 4.0 |
| C | Girly | dark | 15.3 | 10.1 | 7.9 | 10.6 | 8.2 | 8.2 | 5.4 |

One known limit: in look C the light Marigold and light Girly slider fill is pale against white (about 1.7:1). The
handles carry the position there: they use `text` (Girly: `onFill`) with a 3 dp gap, at 13:1 or more on the panel, and the range is also
written above them. Coloured tabs are also soft against the page, so each one carries its word.

Not covered by these numbers: text over a web image (never allowed without a solid badge), disabled controls
(exempt, but keep them visible at 60%), and Girly hearts, which use `high`, so text on them is the `text2/high` column.

## 3. Type

Sizes in sp, line height in sp, weight. Map once in `Typography`; screens never set sizes.

| Role | Material slot | A system font | B Figtree | C Barlow Semi Condensed |
|---|---|---|---|---|
| Screen title | headlineSmall | 20 / 26 / 600 | 26 / 32 / 600 | 34 / 40 / 600 |
| Section, card title, price | titleMedium | 16 / 22 / 600 | 18 / 24 / 600 | 21 / 28 / 600 |
| Body | bodyLarge | 15 / 21 / 400 | 16 / 23 / 400 | 16 / 23 / 400 |
| Button, control | labelLarge | 14 / 19 / 500 | 15 / 21 / 600 | 16 / 22 / 500 |
| Tile title | titleSmall | 13.5 / 18 / 500 | 14 / 17 / 600 | 16 / 20 / 500 |
| Secondary | bodySmall | 12.5 / 17 / 400 | 14 / 19 / 400 | 14 / 19 / 400 |
| Bottom bar label | labelMedium | 12.5 / 16 / 500 | 12.5 / 16 / 500 | 12.5 / 16 / 500 |

- A uses the phone's font (`FontFamily.Default`); nothing to bundle. Figtree and Barlow Semi Condensed are SIL Open Font License 1.1: bundle the files, keep the licence text in `assets` and list them in About, Licences. Do not download fonts at run time.
- Check that the bundled files draw ₹, €, £ and accented Latin. Other scripts fall back to the phone's font; test Hindi and Telugu titles for clipped marks.
- Prices and counts use tabular, lining figures (`fontFeatureSettings = "tnum, lnum"`).
- Sentence case. No letter spacing changes below 20 sp.
- A title that does not fit goes one step smaller (C 34 to 27, B 26 to 23), then wraps to two lines. Profile names too: the mockup cuts them on very narrow screens.

## 4. Shape, spacing, elevation

| | A | B | C |
|---|---|---|---|
| Button | 4 | 16 | 8 |
| Field, icon button | 4 | 24 (full) | 8 |
| Card, panel | 0 | 20 | 0 top start, 8 others, plus tab 8 top corners |
| Home tile / its image | none / 2 | 17 / 12 | same as card / 0 |
| Product image | 2, ratio 4:3 | 14, ratio 1:1 | 0, ratio 1:1 |
| Add button | 4 | 20 | 12 |
| Menu | 4 | 16 | 8 |
| Grid gap, across / down | 8 / 16 | 8 / 8 (Products 12 / 12) | 12 / 14 |

Girly adds: fields, buttons 24, add button 28, menu 20.

- Spacing steps: 4, 8, 12, 16, 20, 24, 32. Screen edge 16. Image-to-title 6 to 8. Nothing else.
- Elevation: 0 everywhere. Only two things float: the add button (B, C: 3 dp, neutral) and menus, sheets and dialogs (B, C: 6 dp). In A they use a 1 dp `outline` edge instead. Dark mode separates layers by surface colour.
- Every touch target is at least 48 by 48 dp, with the icon drawn at 24 dp.
- Icons: Material Symbols Outlined, weight 400, 24 dp (Apache 2.0). One set only. In Girly, Home's selected icon and the add button use a heart.

## 5. Shared components

**Top bar.** Title, then current selection, then actions. The list button is always last at the far right.
Home: browser, save waiting links, list. Products: cart, more, list. Websites: list. Folders: more. Open folder: back, more, list. Profile: back, share, more.
Selection style: A "Home / All links" in text2; B a tonal label; C smaller type on the same line.
Title never shrinks to make room; the selection shortens first.

**List button.** Opens a menu 264 dp wide, rows 48 dp, count aligned right, check mark on the current row, groups
"Social apps" and "Folders" separated by lines. Rows with zero links are not shown. Spoken: "Choose a list, All links selected".
Choosing "All" clears the filter. If a list disappears, fall back to All.

**Home tile.** Square image, title 2 lines, site name 1 line, play mark 24 dp for video. No price, ever. Long press opens the link menu.
Site name follows section 5 of the master prompt ("Instagram", never "instagram.com"). C also shows a tab: Reel, Post, Video, Pin, Product, Website.

**Folder link tile.** The same tile without the site line, in the Folders tab, open folders and profiles. Title 2 lines.

**Product card.** Image, "26% off" badge, title 2 lines, price and struck-through old price, stock and folder, site name, button 48 dp.
"~" before an approximate price, spoken "about". Missing price: "Price not found". Sold out: word in `error`, image at 62% opacity.
A uses an outlined button and cells split by lines. B puts the price in a `high` strip, radius 8. C puts the folder name in the tab.
In cart: tonal button "In cart" with a check. Ordered: "Ordered", disabled.

**Folder row.** Name, "7 folders", count at the right, three dots, arrow. Children indent 24 dp per level; row 56 dp.
A: lines and indent guides. B: white card, children in an inset panel. C: tab block coloured by kind.
Order stays Social, Shopping, Websites, then the user's own by name.

**Profile.** Picture 76 dp, description, "By sana.k, 26 links", then the folder browser. Received profile: "From sana.k, saved 12 Dec 2026", a "Read only" label, and no add or rename actions.

**Settings, AI.** Order: Use AI, Sort new links automatically; Provider; keys; Today with limit; Model for each job.
Groq shows "In use". Others are disabled rows with "Coming soon", spoken "Gemini, coming soon, unavailable".
Key row: nickname, "Ends in DEMO" (last 4 only), state: Working, Resting with minutes left, Not working, Off.
Model section starts closed. Arrow turns 180 degrees; spoken "Model for each job, collapsed".
Job rows show the model in use, from the live list.

**Bottom bar.** Five items, 64 dp plus the system inset. A: 3 dp line on top and accent colour. B: 60 by 32 dp tonal pill. C: the whole cell filled.

**Saving banner.** Under the search field: "Saving 3 of 7" with a 4 dp bar. Announced once at start and end, not at each step.

**States for every control.** Pressed: 12% of the content colour on top. Focus: 3 dp `primary` ring, 2 dp gap. Disabled: 60% opacity. Selected: `container`. Error: `error` text plus an icon.

## 6. Two-way slider

One composable in `:core:ui`, built on Material `RangeSlider` with custom handles and track.

- **Stops:** 0, then steps of 10 up to 100, 100 up to 1,000, 1,000 up to 10,000, 10,000 up to 100,000, then 50,000. The last stop is the real maximum. Port `StepScale.steps`.
- The slider moves over stop **numbers** (`0..lastIndex`), so all stops are equally far apart. Round to the nearest. Do not use the `steps` parameter; it draws dots.
- **Opens** at first and last stop: nothing is hidden. Keeps its values until the user leaves the tab or taps Reset. It does not change the sort.
- **Cannot cross:** handles stay at least one stop apart. The moving handle stops; it does not push the other.
- **Touch:** each handle has a 48 by 48 dp target. A tap on the track moves the nearer handle. Vertical movement scrolls the page.
- **Haptic:** one light tick (`SegmentFrequentTick`, falling back to `TextHandleMove`) per stop, none while code changes the value.
- **Value labels** sit above each handle, stay inside the panel, and keep 12 dp apart when the handles are close.
- **Kept label:** "All, ₹0 – ₹64,990" at full range, then "₹500 – ₹2,000". Followers: "Any number of followers", then "10K – 1M followers". Short numbers: 950, 1.2K, 48K, 1.2M, always rounded down.
- **Count line:** "3 products", and under it what happened to the rest.

| Handles | Unknown value | Other currency |
|---|---|---|
| Full range | Listed last | Listed, before unknown |
| Lower at zero, upper moved | Listed last | Hidden, counted in the note |
| Lower raised | Hidden, counted in the note | Hidden, counted in the note |

- **Currency:** starts with the most common. A 48 dp button ("₹ INR") switches and resets the range. Hidden when there is only one.
- **Reset** is always visible and disabled at full range. **Done** closes the panel and leaves the filter on. The Price button then shows the range and is filled.
- **No values at all:** do not open the panel. Say "No prices yet. Use Refresh missing prices in the menu."

| | Track | Handle |
|---|---|---|
| A | 1 dp `outline`, 3 dp `primary` between handles, ruler ticks 7 dp, 14 dp at 0, 100, 1K, 10K, 100K and the maximum | Bar 6 x 34, 3 dp gap |
| B | 16 dp `container`, filled `primary`, radius 8 | Circle 30, `surface` with 5 dp `primary` ring |
| C | 44 dp `high`, filled `fill`, radius 8 | Grip 16 x 56 in `text`, 3 dp gap |
| Girly | As above in rose | Heart 40, 1.5 dp `surface` edge |

**TalkBack**
- Two separate stops for focus, lower first: "Lowest price, ₹500, slider". Followers: "Fewest followers, 10,000 followers".
- At either end add "no limit". Never speak the stop number or a percentage. Set `stateDescription`.
- Swipe up or down, or the volume keys, move one stop (`setProgress`). Custom actions on both handles: "Move by five steps up", "Move by five steps down", "Reset".
- After 500 ms without a change, announce the count politely: "3 products".
- The panel title is a heading. Ticks and value labels are hidden from TalkBack because the handle already says them.
- Keyboard: arrows one stop, Page Up and Down five, Home and End to the limit.

## 7. Motion

| What | Time | Curve | Reduced motion |
|---|---|---|---|
| Press, switch, select | 100 ms | linear colour | same |
| Menu, panel opens | 200 ms, closes 150 | `(0.2, 0, 0, 1)`, fade and 6 dp rise | instant |
| Price panel, model section height | 250 ms, closes 200 | same | instant |
| Change tab | 200 ms fade through | same | instant |
| Open or leave a folder or profile | 300 ms shared axis X, 30 dp | same | instant |
| Filter by list or subfolder | 150 ms out, 350 ms in with 12 dp slide | same | 100 ms fade |
| Slider handle | follows the finger, no easing | none | same |
| Loading placeholder | static `high` blocks, no shimmer | none | same |

The filter change keeps v1.2's half-second feel, so it runs past the 350 ms norm on purpose. Only tiles on screen move.
Reduced motion is on when the phone's animator scale is 0 or the in-app switch is on. Put all values in `:core:designsystem` and call them from there.

## 8. Words for empty, loading and error

Format: title, one or two sentences, one button. Never show an empty screen without a next step. Loading shows grey tiles in the final layout after 150 ms. Errors stay inside their own tab.

| Place | Empty | Nothing matches | Error |
|---|---|---|---|
| Home | **Nothing saved yet.** In any app, tap Share and pick Stashista. The link lands here, already sorted. [Add your first link] | **No results in Instagram.** Nothing matches "rasam". [Search all links] | **Links could not be loaded.** They are still on your phone. [Try again] |
| Products | **No products yet.** Share a page from any shop and it is kept here with its price. [Add link] | **No products in this range.** Move a handle or tap Reset. [Reset] | **Products could not be loaded.** [Try again] |
| Websites | **No websites yet.** Articles and pages you save appear here. [Add link] | **No site called "flat".** Try part of the name. [Clear search] | **Websites could not be loaded.** [Try again] |
| Folders | **No folders yet.** They appear as you save links, or make your own. [New folder] | **No folder called "flat".** [Create "flat"] | **Folders could not be loaded.** Your links are safe. [Try again] |
| Open folder | **This folder is empty.** Long-press any link and choose Add to folder. | **Nothing in Cooking.** [Show all 31 links] | **This folder could not be opened.** [Go back] |
| Creators | **No creators yet.** Save a post and the person who made it appears here. | **No creators in this range.** [Reset] | **Profiles could not be refreshed.** Showing what was saved on 12 Dec. [Try again] |
| My profiles | **No profiles yet.** A profile is a set of links you can send to someone. You can have 3. [Create profile] | not needed | **This profile could not be opened.** [Try again] |
| Saved profiles | **No saved profiles.** When someone sends you one, open the file to keep it here. | not needed | **This file is damaged or incomplete.** Ask them to send it again. / **Made by a newer Stashista.** Update the app to open it. |
| Cart | **Your cart is empty.** Tap Add to cart on any product. [See products] | not needed | **Cart could not be loaded.** [Try again] |
| Settings, AI | **No key added.** Sorting still works with built-in rules. [Add key] | not needed | **Groq did not accept "Spare".** Check it or delete it. [Open key] / **All keys are resting.** 5 links will be sorted by AI at about 4:20 pm. |
| No internet | not needed | not needed | **You are offline.** Links are saved now and filled in later. (One line under the search field) |

Regular never blames, never uses an exclamation mark, and always says if the data is safe.
Girly may play with titles and success messages ("Your stash is waiting 💕"). Errors, warnings, backup, shred and anything about money or privacy use the Regular words.

## 9. Girly

Style and mode are separate choices: Girly light and Girly dark. It keeps the chosen look's layout.

| On | What changes |
|---|---|
| A | Dashed "stitched" lines 1.5 dp, hearts spaced 112 dp, image corners 10 |
| B | Hearts spaced 64 dp behind cards, lavender selection, tile corners 22 |
| C | Rose header with a 12 dp scalloped edge, peach, rose and lavender tabs, card corners 18 |

Hearts are one flat vector in `high`, drawn once into a tile and repeated. They do not move. They sit behind content and are hidden from TalkBack.
Emoji: at most one on a section title or button; hide them from TalkBack. No gradients here either.

## 10. Text at 200%

- Use `sp` everywhere and let Android 14 and later scale large titles less than small text. On older versions the same cap applies to screen titles only: at most 1.6 times.
- Nothing has a fixed height. Targets grow; text never clips. Titles in tiles get 3 lines from 1.3 up.
- From **1.3**: the sort and filter row drops below the count. The Price button drops below search.
- From **1.5**: 3 columns become 2, 2 become 1. The add button becomes a 56 dp icon with its spoken name. Top bar actions move to their own line, still right-aligned. The profile picture sits above its text. "Coming soon" goes under the provider name. Ruler labels show only the two ends.
- Bottom bar labels stop at 1.2 times, because the same word is the screen title.
- Try it with the "200% text" switch in the mockups.

## 11. Tablet and landscape

| Window | Navigation | Home, folders | Products | Folders and Settings |
|---|---|---|---|---|
| Under 600 dp wide | Bottom bar | As designed | 2 across | One pane |
| 600 to 839 dp | Rail, 80 dp, left | Adaptive, at least 120 dp (C 160) | Adaptive, at least 200 dp | One pane |
| 840 dp and up | Rail | Adaptive, at least 140 dp (C 180) | Adaptive, at least 220 dp | Two panes: 360 dp list, then content |
| Under 480 dp high | Rail; title and search on one line and scroll away | Same rules by width | Same | Same |

- Reading text, forms and the slider panel are at most 640 dp wide. Menus stay attached to their button.
- "Grid density" in Settings moves the minimum tile size by 20 dp either way. Default phone columns: A 3, B 3, C 2.
- Edge to edge: content scrolls under the system bars; controls stay inside the insets, cut-outs included. Rotation keeps the list, search, slider and scroll position.

## 12. Logo

Every mark is one path in a 48 by 48 box, one flat colour, no gradient or outline.

- **A1 Stacked S**: `M7 6h28l6 6v4H17v5h24v21H7v-10h24v-5H7Z`
- **A2 Index card** (even-odd fill): `M5 8h16l4 5h18v28H5ZM13 20v4h22v-4ZM24 29.500a3.500 3.500 0 1 0 .01 0Z`
- **B1 Two pockets**: `M5 22.500a15 15 0 0 1 30 0ZM13 25.500h30a15 15 0 0 1-30 0Z`
- **B2 Shelf**: `M7 35.500h34a2.750 2.750 0 0 1 0 5.500H7a2.750 2.750 0 0 1 0-5.500ZM8 8h6a1.500 1.500 0 0 1 1.500 1.500v21.500a1.500 1.500 0 0 1-1.500 1.500H8a1.500 1.500 0 0 1-1.500-1.500V9.500A1.500 1.500 0 0 1 8 8ZM20 15h5a1.500 1.500 0 0 1 1.500 1.500v14.500a1.500 1.500 0 0 1-1.500 1.500h-5a1.500 1.500 0 0 1-1.500-1.500V16.500A1.500 1.500 0 0 1 20 15ZM28.500 12.800l5-1.800a1.500 1.500 0 0 1 1.900.9l6.300 17.500a1.500 1.500 0 0 1-.9 1.900l-3.400 1.200h-2.300a1.500 1.500 0 0 1-1.400-1L27.600 14.700a1.500 1.500 0 0 1 .9-1.900Z`
- **C1 Magpie** (even-odd fill): `M27 7a11 11 0 0 1 10.600 8L46 19l-8 3c0 10-7 17-17 17h-5L6 45l-4-5 14-14v-8A11 11 0 0 1 27 7ZM29.500 14a2.500 2.500 0 1 0 .01 0ZM20 24v9c7 0 11-3.500 11-9Z`
- **C2 Put away**: `M5 12h9v21h20V12h9v30H5ZM18 6h12v23H18Z`

- **Adaptive icon:** 108 dp canvas. Scale the mark to 46 dp (40 looked small in the round mask) and centre it by eye, inside the 66 dp safe circle. Background is one flat colour: B Harbour `#02515F` with a white mark, A Cobalt and C Marigold from the header table in section 1.
- **Themed icon:** the same path as `<monochrome>`. Holes must stay see-through.
- **Notification:** 24 dp, white on transparent. **Smallest size:** 20 dp. At 24 px the magpie's eye is about 2.5 px and must stay open.
- **Clear space:** a quarter of the mark's width. Do not rotate, outline or recolour parts.
- **Word mark:** "Stashista" in the look's own font at 600, capital S only, mark to the left, gap a third of the mark.
- The icon stays the same in Girly. B2 is close to common "library" symbols and A2 to a folder, so A1, B1, C1 and C2 are the safer choices. No trademark search has been done; do one before release.
