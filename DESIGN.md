# Smart TV — design system

## Product context
Android landscape media player with local front-camera analysis. The UI overlays a playing video and must remain legible at viewing distance. Arabic (Egyptian), RTL, dark-only.

## Visual direction
A calm, restrained control surface rather than a decorative dashboard. Keep the video visible; controls should be compact and disappear during idle playback.

## Tokens
- Ink Night: `#070B14`, background and screen-off state.
- Glass Slate: `#0E1626` at approximately 80% opacity, panels.
- Hairline: white at 15%, separators and panel outlines.
- Mint Signal: `#5EEAD4`, safe state and selected mode.
- Amber Warning: `#FFB020`, dimming and low-light warnings.
- Coral Alert: `#FF6B6B`, screen-off warning.
- Cloud: `#F8FAFC`, primary text.
- Mist: `#B6C2D4`, secondary text.

## Typography and layout
- Status 34sp bold; distance 40sp bold; detail 19sp; buttons 20sp; brand 24sp.
- Keep primary status and distance readable at 1–3 m.
- RTL layout: brand at the right, controls at the left, status dock anchored at the bottom.
- On narrow landscape screens, stack status and gauge; settings actions must wrap rather than overflow.
- Minimum text target 16sp except intentionally compact utility labels.

## Components
- Distance gauge: 270-degree ring, 14dp stroke, approximate centimetres at centre.
- Status dock: wide translucent panel, rounded 36dp corners; gauge on RTL start with status and mode beside it.
- Mode selector: two pill buttons; selected mode uses mint fill with dark text.
- Header: compact Smart TV wordmark and one menu button.
- Screen-off view: Ink Night background, Coral Alert ring and a clear move-back instruction.
- Dark fades protect header/footer legibility over varied video frames.

## Accessibility and interaction
- Preserve logical RTL focus order and descriptive labels for icon-only controls.
- Touch targets should be comfortably usable on tablets; avoid placing controls close to system gestures.
- Colour is never the only indicator of state: retain text labels and symbols.
- Respect Android font scaling and test narrow landscape configurations.

## Image assets
- `docs/brand/banner.svg`: vector brand banner; decorative only, not a screenshot of the running app.
- `docs/brand/icon.png`: brand illustration; Android launcher artwork remains in `app/src/main/res`.
- `docs/screenshots/`: Paparazzi-rendered UI fixtures, not camera recordings or physical-device screenshots.
