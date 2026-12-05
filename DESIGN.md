# DESIGN.md - Smart TV Safety (design-md format, written following the Google Stitch skills method)

Platform: Android tablet, landscape 1280x800 dp, read from 1-3 m away. RTL Arabic (Egyptian). Dark only, because it sits over video.
Vibe: calm control-room instrument. Big gauge, big words, one accent per state, glass panels over the video, nothing small.

Colors (name, hex, role)
- Ink Night (#070B14): off screen, base
- Glass Slate (#0E1626 at 80%): panels over video
- Hairline (#FFFFFF at 15%): panel edges
- Mint Signal (#5EEAD4): safe state, selected mode
- Amber Warning (#FFB020): dimming state
- Coral Alert (#FF6B6B): screen off, too close
- Cloud (#F8FAFC): primary text. Mist (#B6C2D4): secondary text

Type (sans, medium/bold): status 34sp bold, gauge number 40sp bold, details 19sp, buttons 20sp, brand 24sp. Minimum text 16sp.

Components
- Distance gauge: 270 degree ring, 14dp stroke, fills as the face gets closer, colour = state, centre shows the distance in cm.
- Status dock: wide glass panel bottom centre, 36dp corners. Gauge on the right (RTL start), status word + detail line + mode switch beside it.
- Mode switch: two pill buttons in the dock, selected = Mint Signal fill with Ink text.
- Header: brand left-free text with logo on the right, settings pill on the left. No box behind the brand.
- Off screen: Ink Night, glowing Coral ring with power icon, 48sp title, hint 28sp, distance.
- Top and bottom dark fades keep text readable on any video.
