#!/usr/bin/env python3
"""Verify the published signed release, then black-box test the signed PR candidate.

The production APK is installed and launched first, then removed. A disposable CI-signed build
from the current PR is installed for settings/audio/lifecycle and camera-flow UI tests. The emulator
is started twice from the same AVD: neutral imagefile camera first, pinned face image second.
Only Android's shell UI hierarchy is used to find controls; switch coordinates come from the
live accessibility tree, not a screenshot guess.
"""
from __future__ import annotations

import json
import os
import pathlib
import queue
import re
import subprocess
import sys
import threading
import time
import xml.etree.ElementTree as ET
from typing import Any

PACKAGE = "com.yasser.tvdim"
ACTIVITY = "com.yasser.tvdim/com.smarttvsafety.app.MainActivity"
RELEASE_TAG = os.environ["RELEASE_TAG"]
VERSION_MATCH = re.fullmatch(r"v(\d+\.\d+\.\d+)", RELEASE_TAG)
if not VERSION_MATCH:
    raise SystemExit(f"unsupported release tag format: {RELEASE_TAG!r}")
VERSION = VERSION_MATCH.group(1)
CANDIDATE_VERSION = os.environ.get("CANDIDATE_VERSION", VERSION)
RELEASE_APK = pathlib.Path(os.environ["APK_PATH"])
APK = pathlib.Path(os.environ.get("CANDIDATE_APK_PATH", os.environ["APK_PATH"]))
AVD = "signed-release-api26"
# One entry per AppAlertSound (ProximityAlert.kt): enum name, preference suffix, row label.
GROUPS = [
    ("OFF", "off", "جملة إغلاق الشاشة"),
    ("PRAISE", "praise", "التشجيع"),
    ("BLIND_COVERED", "camera_covered", "تنبيه الكاميرا المتغطية"),
    ("BLIND_PERMISSION", "camera_permission", "تنبيه إذن الكاميرا"),
]
# Measured on the fixed 1920x1080 landscape AVD (app window 1794x1080 beside the right nav bar,
# 420 dpi). The panel occupies x=89..1705, y=168..1028, so x=40 is always outside it.
MENU_BUTTON = (141, 135)
SETTINGS_ENTRY = (404, 244)
OUTSIDE_PANEL = (40, 540)
CENTER = (960, 540)

ANDROID_HOME = pathlib.Path(os.environ["ANDROID_HOME"])
AVD_HOME = pathlib.Path(os.environ["ANDROID_AVD_HOME"])
ARTIFACT_DIR = pathlib.Path(os.environ.get("ARTIFACT_DIR", "artifacts"))
FACE = pathlib.Path(os.environ["FACE_IMAGE"])
NEUTRAL = pathlib.Path(os.environ["NEUTRAL_IMAGE"])
ADB = ANDROID_HOME / "platform-tools" / "adb"
EMULATOR = ANDROID_HOME / "emulator" / "emulator"
AVDMANAGER = ANDROID_HOME / "cmdline-tools" / "latest" / "bin" / "avdmanager"
ARTIFACT_DIR.mkdir(parents=True, exist_ok=True)

steps: list[dict[str, Any]] = []
emulator: subprocess.Popen[bytes] | None = None
emulator_log_file = None
failure: str | None = None


class TestFailure(RuntimeError):
    pass


def note(name: str, passed: bool, detail: str) -> None:
    steps.append({"step": name, "result": "PASS" if passed else "FAIL", "detail": detail})
    print(f"{'PASS' if passed else 'FAIL'}: {name}: {detail}", flush=True)
    if not passed:
        raise TestFailure(f"{name}: {detail}")


def command(argv: list[str], *, check: bool = True, timeout: int = 30, input_text: str | None = None) -> str:
    proc = subprocess.run(argv, input=input_text, text=input_text is not None,
                          stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=timeout,
                          check=False)
    data = proc.stdout or b""
    if isinstance(data, bytes):
        text = data.decode("utf-8", "replace")
    else:
        text = data
    if check and proc.returncode != 0:
        raise TestFailure(f"command failed ({proc.returncode}): {' '.join(argv[:4])}; output={text[-1200:]}")
    return text


def adb(*args: str, check: bool = True, timeout: int = 30, input_text: str | None = None) -> str:
    """Host-side adb commands only (install, logcat, push, boot). Device shell work uses dev()."""
    return command([str(ADB), *args], check=check, timeout=timeout, input_text=input_text)


class DeviceShell:
    """One long-lived `adb shell` session for every device command.

    On the software-accelerated CI emulator each fresh adb client stalled for ~20 s between
    calls, so two commands (dump then tap) could exceed the app's 30 s controls timeout before
    the second one even reached the device. A single interactive shell removes that gap: each
    command ends with a unique marker line and the caller reads until it appears.
    """

    def __init__(self) -> None:
        self._proc: subprocess.Popen[bytes] | None = None
        self._lines: queue.Queue[bytes | None] | None = None
        self._lock = threading.Lock()
        self._seq = 0

    def _start(self) -> None:
        self._proc = subprocess.Popen(
            [str(ADB), "shell"], stdin=subprocess.PIPE, stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT, bufsize=0,
        )
        lines: queue.Queue[bytes | None] = queue.Queue()
        self._lines = lines
        stdout = self._proc.stdout
        assert stdout is not None

        def pump() -> None:
            try:
                for raw in iter(stdout.readline, b""):
                    lines.put(raw)
            finally:
                lines.put(None)

        threading.Thread(target=pump, daemon=True).start()

    def close(self) -> None:
        proc, self._proc, self._lines = self._proc, None, None
        if proc is None:
            return
        try:
            proc.terminate()
        except OSError:
            pass
        try:
            proc.wait(timeout=5)
        except subprocess.TimeoutExpired:
            proc.kill()
            try:
                proc.wait(timeout=5)
            except subprocess.TimeoutExpired:
                pass

    def reset(self) -> None:
        self.close()

    def run(self, cmd: str, *, check: bool = True, timeout: float = 60) -> str:
        with self._lock:
            if self._proc is None or self._proc.poll() is not None or self._lines is None:
                self._start()
            proc, lines = self._proc, self._lines
            assert proc is not None and lines is not None and proc.stdin is not None
            self._seq += 1
            marker = f"__TVSAFETY_DONE_{os.getpid()}_{self._seq}__"
            # Two lines: the command gets its own line so a trailing `&` stays valid, and
            # the marker line echoes its exit status. The leading echo separates the marker.
            payload = f"{cmd}\n__tv_rc=$?; echo; echo {marker} $__tv_rc\n"
            try:
                proc.stdin.write(payload.encode("utf-8"))
                proc.stdin.flush()
            except OSError as exc:
                self.reset()
                raise TestFailure(f"device shell write failed: {exc}") from exc
            collected: list[str] = []
            deadline = time.time() + timeout
            while True:
                remaining = deadline - time.time()
                if remaining <= 0:
                    self.reset()
                    raise TestFailure(f"device command timed out after {timeout:g}s: {cmd[:120]}")
                try:
                    raw = lines.get(timeout=remaining)
                except queue.Empty:
                    self.reset()
                    raise TestFailure(f"device command timed out after {timeout:g}s: {cmd[:120]}")
                if raw is None:
                    self.reset()
                    raise TestFailure(f"device shell exited while running: {cmd[:120]}")
                line = raw.decode("utf-8", "replace")
                if line.startswith(marker + " "):
                    rc = line[len(marker) + 1:].strip()
                    text = "".join(collected)
                    if check and rc != "0":
                        raise TestFailure(f"device command failed ({rc}): {cmd[:120]}; output={text[-1200:]}")
                    return text
                collected.append(line)


_SHELL = DeviceShell()


def dev(cmd: str, *, check: bool = True, timeout: float = 60) -> str:
    return _SHELL.run(cmd, check=check, timeout=timeout)


def reset_shell() -> None:
    global _panel_verified_at
    _SHELL.reset()
    _panel_verified_at = -1.0


def save_bytes(path: pathlib.Path, data: bytes) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)


def screenshot(name: str) -> pathlib.Path:
    path = ARTIFACT_DIR / name
    remote = "/sdcard/tvsafety-shot.png"
    dev(f"screencap -p {remote}")
    proc = subprocess.run([str(ADB), "exec-out", "cat", remote],
                          stdout=subprocess.PIPE, stderr=subprocess.PIPE, check=False, timeout=60)
    if proc.returncode != 0 or not proc.stdout.startswith(b"\x89PNG\r\n\x1a\n"):
        raise TestFailure(f"device screenshot failed: {proc.stderr.decode('utf-8','replace')}")
    save_bytes(path, proc.stdout)
    return path


def ui_tree(attempts: int = 2) -> ET.Element:
    """Dump the live hierarchy, retrying when a running animation briefly blocks idle."""
    last_error = "uiautomator returned no hierarchy"
    for attempt in range(attempts):
        raw = dev(
            "rm -f /sdcard/window.xml; uiautomator dump /sdcard/window.xml >/dev/null 2>&1; "
            "cat /sdcard/window.xml 2>/dev/null",
            check=False, timeout=90,
        ).replace("\r", "")
        start = raw.find("<hierarchy")
        end = raw.rfind("</hierarchy>")
        if start != -1 and end != -1:
            xml = raw[start:end + len("</hierarchy>")]
            try:
                return ET.fromstring(xml)
            except ET.ParseError as exc:
                last_error = f"uiautomator returned invalid XML: {exc}; excerpt={xml[:600]}"
        else:
            last_error = f"uiautomator returned invalid XML; excerpt={raw[:600]!r}"
        if attempt + 1 < attempts:
            time.sleep(0.6)
    raise TestFailure(last_error)


def bounds(node: ET.Element) -> tuple[int, int, int, int] | None:
    match = re.fullmatch(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", node.get("bounds", ""))
    return tuple(map(int, match.groups())) if match else None


def node_matches(node: ET.Element, label: str) -> bool:
    return node.get("text", "") == label or node.get("content-desc", "") == label


def screen_size() -> tuple[int, int]:
    # The test boots this AVD in landscape (user_rotation=1). Its 1080x1920
    # physical panel is therefore exposed to the UI as 1920x1080. Avoid querying
    # WindowManager over adb: on TCG-only runners that service can stall.
    return (1920, 1080)


def is_visible(node: ET.Element) -> bool:
    width, height = screen_size()
    if node.get("visible-to-user", "true").lower() != "true":
        return False
    b = bounds(node)
    if not b:
        return False
    return (b[0] >= 0 and b[1] >= 0 and b[2] <= width and b[3] <= height
            and b[2] > b[0] and b[3] > b[1])


def node_center(node: ET.Element) -> tuple[int, int]:
    b = bounds(node)
    if b is None:
        raise TestFailure("control has no tap bounds")
    return (b[0] + b[2]) // 2, (b[1] + b[3]) // 2


def panel_scroll(root: ET.Element) -> ET.Element | None:
    candidates: list[tuple[int, ET.Element]] = []
    for node in root.iter("node"):
        if node.get("class") != "android.widget.ScrollView":
            continue
        b = bounds(node)
        if b and b[2] - b[0] >= 1200 and b[3] - b[1] >= 600:
            candidates.append(((b[2] - b[0]) * (b[3] - b[1]), node))
    return max(candidates, key=lambda item: item[0])[1] if candidates else None


def inside_panel(root: ET.Element, node: ET.Element) -> bool:
    """True only for a control fully inside the panel while no overlay covers the panel."""
    if not panel_ready(root):
        return False
    panel = panel_scroll(root)
    b = bounds(node)
    pb = bounds(panel) if panel is not None else None
    if b is None or pb is None:
        return False
    return (b[0] >= pb[0] + 4 and b[2] <= pb[2] - 4
            and b[1] >= pb[1] + 4 and b[3] <= pb[3] - 4)


def scroll_bounds(root: ET.Element) -> tuple[int, int, int, int]:
    sized: list[tuple[int, int, int, int]] = []
    for node in root.iter("node"):
        if node.get("class") != "android.widget.ScrollView":
            continue
        b = bounds(node)
        if b and b[2] - b[0] >= 800 and b[3] - b[1] >= 300:
            sized.append(b)
    if not sized:
        raise TestFailure("settings scroll container not found in uiautomator tree")
    return max(sized, key=lambda b: (b[2] - b[0]) * (b[3] - b[1]))


def visible_signature(root: ET.Element) -> tuple[str, ...]:
    items: list[str] = []
    for node in root.iter("node"):
        if not is_visible(node):
            continue
        for attr in ("text", "content-desc"):
            value = node.get(attr, "").strip()
            if value:
                items.append(f"{attr}:{value}")
    return tuple(items)


MENU_BUTTON_DESC = "الإعدادات والوضع"
MENU_ROWS = ("للجميع", "للأطفال فقط")
PANEL_TIMER_SECONDS = 30.0  # MainActivity.kt: onMenuButton and onMenuSettings call pokeControls(30000)
PANEL_FRESH_FOR = 12.0  # refresh before less than 18 s of the verified 30 s timer can remain

_panel_verified_at = -1.0  # time.monotonic() when a verified 30 s poke was sent; -1 = none
ui_notes: list[str] = []


def menu_card_open(root: ET.Element) -> bool:
    """True when the header menu card is visible; its mode rows are unique to that card."""
    return any(is_visible(n) and n.get("text", "") in MENU_ROWS for n in root.iter("node"))


def sheet_close_button(root: ET.Element) -> ET.Element | None:
    for node in root.iter("node"):
        if node.get("text", "") in ("تمام", "بعدين") and is_visible(node):
            return node
    return None


def panel_ready(root: ET.Element) -> bool:
    """The settings panel is up and neither a sheet nor the header menu card covers it."""
    return (panel_scroll(root) is not None and not menu_card_open(root)
            and sheet_close_button(root) is None)


def menu_button_center(root: ET.Element) -> tuple[int, int] | None:
    for node in root.iter("node"):
        if node.get("content-desc", "") == MENU_BUTTON_DESC and is_visible(node):
            return node_center(node)
    return None


def menu_entry_node(root: ET.Element) -> ET.Element | None:
    """The «إعدادات» row of the header menu card, never the danger screen's hold label."""
    if not menu_card_open(root):
        return None
    for node in root.iter("node"):
        if node.get("text", "") == "إعدادات" and is_visible(node):
            return node
    return None


def wait_for_tree(predicate, *, timeout: float = 4.0,
                  interval: float = 0.2) -> tuple[ET.Element, bool]:
    """Poll fresh hierarchy dumps until the predicate holds or the timeout elapses."""
    deadline = time.monotonic() + timeout
    root = ui_tree()
    while True:
        if predicate(root):
            return root, True
        if time.monotonic() >= deadline:
            return root, False
        time.sleep(interval)
        root = ui_tree()


def ensure_panel_open(max_attempts: int = 8) -> ET.Element:
    """Bring the settings panel to the front from the live hierarchy, never from stored flags.

    Handles, in order: the changelog/update sheet, the header menu card over the panel, the
    header menu card alone, controls shown without the panel, and hidden controls. Every tap
    is followed by a poll of the real tree, and no tap is sent blind while the state is unknown.
    """
    global _panel_verified_at
    last_action = "none"
    for _ in range(max_attempts):
        root = ui_tree()
        if panel_ready(root):
            return root
        close = sheet_close_button(root)
        if close is not None:
            x, y = node_center(close)
            dev(f"input tap {x} {y}")
            label = close.get("text", "")
            last_action = f"tapped {label!r} to close the sheet"
            note_text = f"changelog/update sheet appeared and was closed with {label!r}"
            if note_text not in ui_notes:
                ui_notes.append(note_text)
            # onWhatsNewClose / onUpdateProgressLater call pokeControls(): only the 6 s timeout.
            _panel_verified_at = -1.0
            _, dismissed = wait_for_tree(lambda r: sheet_close_button(r) is None, timeout=4.0)
            if not dismissed:
                last_action += " (sheet still visible after the tap)"
            continue
        if menu_card_open(root):
            if panel_scroll(root) is not None:
                # Menu card over the open panel: one menu-button tap closes only the card and
                # restarts the 30 s timer (onMenuButton). Never tap the row here: onMenuSettings
                # calls onSettingsToggle(), which would close the already-open panel.
                pos = menu_button_center(root)
                if pos is None:
                    last_action = "menu card is open over the panel but its button is not in the tree"
                    continue
                tapped_at = time.monotonic()
                dev(f"input tap {pos[0]} {pos[1]}")
                root, ready = wait_for_tree(panel_ready, timeout=5.0)
                if ready:
                    _panel_verified_at = tapped_at
                    return root
                last_action = "menu card over the panel did not close after the menu-button tap"
                continue
            entry = menu_entry_node(root)
            if entry is not None:
                x, y = node_center(entry)
                tapped_at = time.monotonic()
                dev(f"input tap {x} {y}")
                last_action = "chose إعدادات from the header menu"
                root, ready = wait_for_tree(panel_ready, timeout=5.0)
                if ready:
                    _panel_verified_at = tapped_at  # onMenuSettings calls pokeControls(30000)
                    return root
                continue
            pos = menu_button_center(root)
            if pos is not None:
                dev(f"input tap {pos[0]} {pos[1]}")
                last_action = "closed the header menu card with its own button"
                wait_for_tree(lambda r: not menu_card_open(r), timeout=4.0)
                continue
        pos = menu_button_center(root)
        if pos is not None:
            dev(f"input tap {pos[0]} {pos[1]}")
            last_action = "opened the header menu"
            wait_for_tree(menu_card_open, timeout=4.0)
            continue
        # No panel, no menu card and no header button: controls are hidden. A tap on the video
        # calls pokeControls() (6 s) and brings the header back; tap its menu button from the
        # same live dump that proved it is there, so the 6 s window is not spent on another dump.
        cx, cy = CENTER
        dev(f"input tap {cx} {cy}")
        last_action = "tapped the video to wake hidden controls"
        _panel_verified_at = -1.0
        root, woke = wait_for_tree(lambda r: menu_button_center(r) is not None, timeout=4.0)
        if woke:
            pos = menu_button_center(root)
            if pos is not None:
                dev(f"input tap {pos[0]} {pos[1]}")
                last_action = "woke hidden controls and opened the header menu"
                wait_for_tree(menu_card_open, timeout=4.0)
    raise TestFailure(f"could not bring settings panel to the foreground after {max_attempts} attempts; "
                      f"last action: {last_action}")


def refresh_panel_timer(root: ET.Element | None = None) -> ET.Element:
    """Refresh the panel's 30 s controls timer through a read-back menu-button toggle.

    The first tap opens the header card; only after the live tree shows the card is the second
    tap sent to close it. Both taps run onMenuButton → pokeControls(30000). The returned tree
    proves the panel is still in front with the card closed. The timestamp is the moment the
    closing tap was sent (the device cannot post the timer earlier), so the remaining lifetime
    is a lower bound, not a guess.
    """
    global _panel_verified_at
    if root is None or not panel_ready(root):
        root = ensure_panel_open()
    last_state = "unknown"
    for _ in range(3):
        if not panel_ready(root):
            root = ensure_panel_open()
        pos = menu_button_center(root)
        if pos is None:
            last_state = "menu button not in the tree"
            root = ui_tree()
            continue
        dev(f"input tap {pos[0]} {pos[1]}")
        root, opened = wait_for_tree(menu_card_open, timeout=5.0)
        if not opened:
            last_state = "header menu card did not open after the first tap"
            root = ui_tree()
            continue
        pos = menu_button_center(root)
        if pos is None:
            last_state = "menu button missing while the card was open"
            root = ui_tree()
            continue
        closing_tap_at = time.monotonic()
        dev(f"input tap {pos[0]} {pos[1]}")
        root, closed = wait_for_tree(panel_ready, timeout=5.0)
        if not closed:
            last_state = "panel did not return to the clean state after the second tap"
            continue
        _panel_verified_at = closing_tap_at
        return root
    raise TestFailure(f"could not verify the settings controls timer via the header menu: {last_state}")


def panel_tree() -> ET.Element:
    """Live tree of the settings panel, repaired if hidden and with a verified timer window."""
    root = ui_tree()
    if not panel_ready(root):
        root = ensure_panel_open()
    age = (time.monotonic() - _panel_verified_at) if _panel_verified_at >= 0 else float("inf")
    if age > PANEL_FRESH_FOR:
        root = refresh_panel_timer(root)
    return root


def settings_tree() -> ET.Element:
    """A hierarchy dump with the settings panel cleanly in front (repairs it if needed)."""
    return panel_tree()


def keep_panel_alive() -> ET.Element:
    """Read the live panel state and only touch it through verified transitions.

    Replaces the old time-guess helper: there is no stored "menu is open" flag and no
    min_interval. A missing panel is reopened via ensure_panel_open(); a panel whose 30 s
    timer window is stale is refreshed through refresh_panel_timer(), which polls the tree
    after every tap and records the timestamp before the closing tap is sent.
    """
    return panel_tree()


def tree_for(in_panel: bool) -> ET.Element:
    return settings_tree() if in_panel else ui_tree()


def scroll_settings(root: ET.Element | None = None, *, toward_bottom: bool = True,
                    in_panel: bool = True) -> None:
    if in_panel:
        fresh = (root is not None and panel_ready(root) and _panel_verified_at >= 0
                 and time.monotonic() - _panel_verified_at <= PANEL_FRESH_FOR)
        if not fresh:
            root = panel_tree()
    elif root is None:
        root = ui_tree()
    assert root is not None
    x1, y1, x2, y2 = scroll_bounds(root)
    x = (x1 + x2) // 2
    height = y2 - y1
    # A short, slow drag (about 45% of the panel height) moves the list by clearly less than
    # one viewport per step. The old 800 px / 450 ms gesture was a fling that could throw the
    # list past a setting row between two hierarchy dumps, so the row was never seen.
    step = max(260, min(460, int(height * 0.45)))
    if toward_bottom:
        start_y, end_y = y2 - 24, y2 - 24 - step
    else:
        start_y, end_y = y1 + 24, y1 + 24 + step
    dev(f"input swipe {x} {start_y} {x} {end_y} 1100")
    time.sleep(0.35)


def reset_panel_to_top(max_swipes: int = 20) -> ET.Element:
    root = settings_tree()
    for _ in range(max_swipes):
        signature = visible_signature(root)
        scroll_settings(root, toward_bottom=False, in_panel=True)
        root = settings_tree()
        if visible_signature(root) == signature:
            break
    return root


SETTINGS_PAGE_TITLES = {
    "updates": "التحديثات",
    "protection": "الحماية",
    "media": "الصوت والفيديو",
}


def _page_tab_selected(root: ET.Element, title: str) -> bool:
    return any(
        is_visible(n) and n.get("text", "") == title
        and n.get("content-desc", "") == title + "، الصفحة الحالية"
        for n in root.iter("node")
    )


def select_settings_page(key: str) -> ET.Element:
    """Bring the settings panel to its top and tap the live tab for one of the three pages."""
    title = SETTINGS_PAGE_TITLES[key]
    last_state = "page was not checked"
    for _ in range(4):
        root = reset_panel_to_top()
        if _page_tab_selected(root, title):
            return root
        tabs = [
            n for n in root.iter("node")
            if n.get("text", "") == title and is_visible(n) and inside_panel(root, n)
        ]
        if not tabs:
            last_state = f"tab {title!r} is not visible inside the settings panel"
            time.sleep(0.3)
            continue
        x, y = node_center(tabs[0])
        dev(f"input tap {x} {y}")
        root, selected = wait_for_tree(lambda r: _page_tab_selected(r, title), timeout=5.0)
        if selected:
            return root
        last_state = f"tab {title!r} did not report itself as the current page after the tap"
    raise TestFailure(f"could not select settings page {key!r} ({title}): {last_state}")


def check_settings_markers(page_markers: dict[str, list[str]]) -> list[str]:
    """Visit each settings page, scroll it top to bottom and collect its visible markers."""
    seen: list[str] = []
    tab_titles = set(SETTINGS_PAGE_TITLES.values())
    for key, markers in page_markers.items():
        needed = list(dict.fromkeys(markers))
        title = SETTINGS_PAGE_TITLES[key]
        select_settings_page(key)
        reset_panel_to_top()
        page_seen: set[str] = set()
        last_signature: tuple[str, ...] | None = None
        for _ in range(28):
            root = settings_tree()
            for node in root.iter("node"):
                if not is_visible(node):
                    continue
                # The tab strip stays above every page; its titles are not page evidence.
                if node.get("text", "").strip() in tab_titles:
                    continue
                haystack = node.get("text", "") + "\n" + node.get("content-desc", "")
                for marker in needed:
                    if marker in haystack:
                        page_seen.add(marker)
            if len(page_seen) == len(needed):
                break
            signature = visible_signature(root)
            if signature == last_signature:
                break
            last_signature = signature
            scroll_settings(root, toward_bottom=True, in_panel=True)
        missing = [marker for marker in needed if marker not in page_seen]
        if missing:
            raise TestFailure(
                f"settings page {key!r} ({title}) is missing visible marker(s): {missing}; "
                f"saw {sorted(page_seen)}"
            )
        seen.extend(marker for marker in needed if marker in page_seen)
    return seen


def find_node(label: str, *, allow_scroll: bool = False, toward_bottom: bool = True,
              in_panel: bool = False) -> tuple[ET.Element, ET.Element]:
    direction = toward_bottom
    last_signature: tuple[str, ...] | None = None
    stalled = 0
    for attempt in range(20 if allow_scroll else 1):
        root = tree_for(in_panel)
        matches = [n for n in root.iter("node") if node_matches(n, label)]
        for target in matches:
            if is_visible(target) and (not in_panel or inside_panel(root, target)):
                return target, root
        if not allow_scroll:
            break
        signature = visible_signature(root)
        stalled = stalled + 1 if signature == last_signature else 0
        last_signature = signature
        if stalled >= 2:
            direction = not direction
            stalled = 0
            last_signature = None
        scroll_settings(root, toward_bottom=direction, in_panel=in_panel)
    raise TestFailure(f"uiautomator did not expose visible control {label!r}")


def _tap_node(label: str, node: ET.Element) -> None:
    x, y = node_center(node)
    dev(f"input tap {x} {y}")
    time.sleep(0.35)


def tap_text(label: str, *, allow_scroll: bool = False, toward_bottom: bool = True,
             in_panel: bool = False) -> None:
    node, _ = find_node(label, allow_scroll=allow_scroll, toward_bottom=toward_bottom, in_panel=in_panel)
    _tap_node(label, node)


def switch_for_label(label: str, *, toward_bottom: bool = True,
                     in_panel: bool = False) -> tuple[ET.Element, tuple[int, int, int, int]]:
    direction = toward_bottom
    last_signature: tuple[str, ...] | None = None
    stalled = 0
    for attempt in range(20):
        root = tree_for(in_panel)
        parents = {child: parent for parent in root.iter("node") for child in parent}
        labels = [n for n in root.iter("node") if n.get("text", "") == label]
        for target in labels:
            if not is_visible(target) or (in_panel and not inside_panel(root, target)):
                continue
            target_bounds = bounds(target)
            if not target_bounds:
                continue
            ancestor: ET.Element | None = target
            while ancestor is not None:
                switches = [n for n in ancestor.iter("node") if n.get("class") == "android.widget.Switch"]
                if len(switches) == 1:
                    switch = switches[0]
                    b = bounds(switch)
                    if (b and is_visible(switch) and (not in_panel or inside_panel(root, switch))
                            and abs(((b[1] + b[3]) - (target_bounds[1] + target_bounds[3])) // 2) < 45):
                        return switch, b
                ancestor = parents.get(ancestor)
        if attempt == 19:
            break
        signature = visible_signature(root)
        stalled = stalled + 1 if signature == last_signature else 0
        last_signature = signature
        if stalled >= 2:
            # The list did not move: we are already at that end, so sweep the other way.
            direction = not direction
            stalled = 0
            last_signature = None
        scroll_settings(root, toward_bottom=direction, in_panel=in_panel)
    raise TestFailure(f"no visible Switch was paired with label {label!r}")


def read_preferences() -> dict[str, str]:
    raw = dev("cat /data/user/0/com.yasser.tvdim/shared_prefs/tvdim.xml 2>/dev/null",
              check=False).replace("\r", "")
    start = raw.find("<map")
    end = raw.rfind("</map>")
    if not raw.strip():
        return {}
    if start == -1 or end == -1:
        raise TestFailure(f"SharedPreferences file was not readable as XML: {raw[:300]}")
    try:
        root = ET.fromstring(raw[start:end + len("</map>")])
    except ET.ParseError as exc:
        raise TestFailure(f"SharedPreferences XML could not be parsed: {exc}") from exc
    result: dict[str, str] = {}
    for child in root:
        name = child.get("name")
        if not name:
            continue
        if child.tag == "boolean":
            result[name] = child.get("value", "false").lower()
        elif child.tag == "string":
            result[name] = child.text or ""
        elif child.tag in ("int", "long", "float"):
            result[name] = child.get("value", "")
    return result


def wait_pref(name: str, expected: str, timeout: float = 8.0) -> dict[str, str]:
    deadline = time.time() + timeout
    last: dict[str, str] = {}
    while time.time() < deadline:
        last = read_preferences()
        if last.get(name) == expected:
            return last
        time.sleep(0.2)
    raise TestFailure(f"preference {name!r} did not become {expected!r}; found {last.get(name)!r}")


SETTINGS_MARKERS = {
    "updates": [
        "افحص التحديثات دلوقتي", "التحديثات الجديدة", "نزّل التحديثات لوحدها",
    ],
    "protection": [
        "إنذار القرب", "تشغيل إنذار القرب", "اختبار صوت الإنذار",
        "شاشة بس", "صوت بس", "الاتنين",
        "مسافة التحذير", "الشاشة والصورة", "الكاميرا",
    ],
    "media": [
        "تحذير القرب بالكلام", "صوت التنبيهات", "جملة التحذير", "الفيديو",
    ] + [label for _, _, label in GROUPS],
}


def click_switch(label: str, expected: bool, *, pref: str, value: str | None = None,
                 toward_bottom: bool = True, in_panel: bool = False) -> dict[str, str]:
    """Flip one labelled Switch, verify the persisted preference, and confirm the UI shows it."""
    node, b = switch_for_label(label, toward_bottom=toward_bottom, in_panel=in_panel)
    current = node.get("checked", "false").lower() == "true"
    if current == expected:
        return wait_pref(pref, value or ("true" if expected else "false"))
    x, y = (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
    dev(f"input tap {x} {y}")
    updated = wait_pref(pref, value or ("true" if expected else "false"))
    deadline = time.time() + 8
    last_checked: str | None = None
    while time.time() < deadline:
        try:
            updated_node, _ = switch_for_label(label, toward_bottom=toward_bottom, in_panel=in_panel)
            last_checked = updated_node.get("checked", "false")
            if (last_checked.lower() == "true") == expected:
                return updated
        except TestFailure:
            pass
        time.sleep(0.3)
    raise TestFailure(f"switch {label!r} did not show {expected} after preference {pref!r} changed "
                      f"(last checked={last_checked!r})")


def app_uid() -> str:
    text = dev(f"dumpsys package {PACKAGE}")
    match = re.search(r"userId=(\d+)", text)
    if not match:
        match = re.search(r"appId=(\d+)", text)
    if not match:
        raise TestFailure("could not read the signed app's UID from package manager")
    return match.group(1)


def app_pid() -> str:
    return dev(f"pidof {PACKAGE}", check=False).strip().split(" ")[0]


def activity_resumed() -> bool:
    text = dev("dumpsys activity activities")
    return bool(re.search(
        r"(mResumedActivity|topResumedActivity)[^\n]*com\.yasser\.tvdim/com\.smarttvsafety\.app\.MainActivity",
        text))


def audio_snapshot(label: str) -> tuple[str, str]:
    focus = dev("dumpsys audio", timeout=60)
    flinger = dev("dumpsys media.audio_flinger", timeout=60)
    (ARTIFACT_DIR / f"audio-{label}-focus.txt").write_text(focus, encoding="utf-8")
    (ARTIFACT_DIR / f"audio-{label}-flinger.txt").write_text(flinger, encoding="utf-8")
    return focus, flinger


def focus_entries(text: str, package: str, uid: str) -> int:
    """Count lines of the AudioService focus stack owned by the app, not logcat lines."""
    in_section = False
    count = 0
    for line in text.splitlines():
        stripped = line.strip()
        if "Audio Focus stack entries" in line:
            in_section = True
            continue
        if not in_section:
            continue
        if not stripped:
            continue
        if stripped.startswith(("No external focus policy", "External focus policy:",
                                "Notify on duck:", "In ring or call:")):
            break
        if (re.search(rf"-- pack:\s*{re.escape(package)}\b", line)
                or re.search(rf"-- uid:\s*{re.escape(uid)}\b", line)):
            count += 1
    return count


def focus_events_from_logcat(text: str, uid: str, pid: str, *,
                             since: str | None = None) -> tuple[int, int]:
    """Count MediaFocusControl's request/abandon log lines for this uid/pid.

    `since` is the device wall clock "MM-DD HH:MM:SS" read immediately before the test tap;
    when given, only lines stamped at or after it are counted so a request logged at app
    launch can never be mistaken for the test button starting playback. API 26 logs
    requests at info level but may log abandons only in verbose builds, so abandons are
    supporting evidence; completion is judged from dumpsys focus/track baselines.
    """
    requests = 0
    abandons = 0
    for line in text.splitlines():
        stamp = re.match(r"^(\d\d-\d\d \d\d:\d\d:\d\d(?:\.\d+)?)\s", line)
        if since is not None and (stamp is None or stamp.group(1) < since):
            continue
        same_uid_pid = bool(
            re.search(rf"\buid/pid\s+{re.escape(uid)}/{re.escape(pid)}\b", line)
            or (re.search(rf"\buid[=:\s]+{re.escape(uid)}\b", line)
                and re.search(rf"\bpid[=:\s]+{re.escape(pid)}\b", line))
        )
        if not same_uid_pid:
            continue
        if re.search(r"\brequestAudioFocus(?:Request)?\b", line):
            requests += 1
        if re.search(r"\babandonAudioFocus(?:Request)?\b", line):
            abandons += 1
    return requests, abandons


def active_audio_tracks(text: str, pid: str) -> list[str]:
    """Read AudioFlinger's column table, not a guessed `pid:` label.

    API 26 AOSP prints an `Active` column followed by `Client` (the client PID). Normal rows
    can have a blank track-type field and fast-track rows can prepend a token, so parse the
    header-aligned columns with only those one-token shifts. Require active=yes and exact PID.
    """
    lines = text.splitlines()
    active_index: int | None = None
    client_index: int | None = None
    hits: list[str] = []
    for line in lines:
        columns = line.split()
        lowered = [value.lower().strip(":") for value in columns]
        if "active" in lowered and "client" in lowered:
            active_index = lowered.index("active")
            client_index = lowered.index("client")
            continue
        if active_index is None or client_index is None:
            continue
        for shift in (-1, 0, 1):
            active_column = active_index + shift
            client_column = client_index + shift
            if max(active_column, client_column) >= len(columns):
                continue
            if (columns[active_column].lower() == "yes" and columns[client_column] == pid):
                hits.append(line.strip())
                break
        # A new section without an Active/Client header must not inherit the previous table.
        if line.strip().startswith(("Input thread", "Record thread", "Mmap thread", "Output thread")):
            active_index = client_index = None
    return hits


def emulator_accel_mode() -> str:
    """Use KVM when the host exposes it, granting the runner user access if needed.

    GitHub-hosted runners ship /dev/kvm but leave the runner user outside the kvm group, so the
    workflow's own probe falls back to software TCG. Under TCG a single uiautomator dump can take
    tens of seconds, longer than the app's 6 s wake window and 30 s panel timer. Passwordless sudo
    is available on those runners, so try a one-off chmod before accepting the TCG fallback.
    """
    kvm = pathlib.Path("/dev/kvm")
    try:
        if kvm.exists() and not os.access(kvm, os.R_OK | os.W_OK):
            subprocess.run(["sudo", "-n", "chmod", "0666", str(kvm)],
                           stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                           check=False, timeout=20)
    except Exception:
        pass
    try:
        probe = subprocess.run([str(EMULATOR), "-accel-check"], stdout=subprocess.PIPE,
                               stderr=subprocess.STDOUT, check=False, timeout=30)
        if probe.returncode == 0:
            return "on"
    except Exception:
        pass
    return "off"


def launch_emulator(camera: str, *, wipe: bool) -> None:
    global emulator, emulator_log_file
    accel = emulator_accel_mode()
    print(f"Emulator acceleration: {accel}", flush=True)
    args = [str(EMULATOR), "-avd", AVD, "-accel", accel,
            "-cores", "4" if accel == "on" else "2", "-no-window", "-no-boot-anim", "-no-snapshot",
            "-memory", "2048", "-gpu", "swiftshader_indirect", "-no-metrics",
            "-camera-front", camera, "-camera-back", "none"]
    if wipe:
        args.append("-wipe-data")
    emulator_log_file = (ARTIFACT_DIR / ("emulator-danger.log" if "imagefile:" in camera else "emulator-ui.log")).open("wb")
    env = os.environ.copy()
    if accel == "on":
        env.pop("ANDROID_I_WANT_MY_TCG", None)
    emulator = subprocess.Popen(args, stdout=emulator_log_file, stderr=subprocess.STDOUT,
                                env=env)
    wait_timeout = 900 if accel == "off" else 420
    adb("wait-for-device", timeout=wait_timeout)
    deadline = time.time() + 1200
    while time.time() < deadline:
        if emulator.poll() is not None:
            raise TestFailure(f"emulator exited early with status {emulator.returncode}")
        if adb("shell", "getprop", "sys.boot_completed", check=False, timeout=10).strip() == "1":
            break
        time.sleep(2)
    else:
        raise TestFailure("Android API 26 emulator did not finish booting within 20 minutes")
    adb("root", timeout=20, check=False)
    adb("wait-for-device", timeout=60)
    uid = adb("shell", "id", "-u").strip()
    if uid != "0":
        raise TestFailure(f"Android emulator did not grant root shell access needed to read app preferences (uid={uid})")
    adb("shell", "settings", "put", "global", "window_animation_scale", "0", check=False)
    adb("shell", "settings", "put", "global", "transition_animation_scale", "0", check=False)
    adb("shell", "settings", "put", "global", "animator_duration_scale", "0", check=False)
    adb("shell", "settings", "put", "system", "accelerometer_rotation", "0", check=False)
    adb("shell", "settings", "put", "system", "user_rotation", "1", check=False)
    reset_shell()


def stop_emulator() -> None:
    global emulator, emulator_log_file
    reset_shell()
    if emulator is not None:
        adb("emu", "kill", check=False, timeout=15)
        try:
            emulator.wait(timeout=20)
        except subprocess.TimeoutExpired:
            emulator.terminate()
            try:
                emulator.wait(timeout=10)
            except subprocess.TimeoutExpired:
                emulator.kill()
                emulator.wait(timeout=10)
        emulator = None
    if emulator_log_file is not None:
        emulator_log_file.close()
        emulator_log_file = None


def app_logs_and_crash_check(label: str) -> None:
    text = adb("logcat", "-d", "-v", "threadtime", "-b", "all", timeout=60, check=False)
    (ARTIFACT_DIR / f"logcat-{label}.txt").write_text(text, encoding="utf-8")
    fatal_patterns = [r"FATAL EXCEPTION", r"Fatal signal \d+", r"Fatal error in", r"uncaught exception"]
    matches = [line for line in text.splitlines() if any(re.search(pattern, line, re.I) for pattern in fatal_patterns)]
    if matches:
        raise TestFailure("logcat contains fatal/unhandled exception marker(s): " + " | ".join(matches[:8]))
    note("logcat crash scan", True, "no FATAL, fatal signal, or uncaught-exception markers in the captured test log")


def capture_failure_diagnostics() -> None:
    """Persist enough device state to distinguish missing controls from rendering/input failures."""
    commands = {
        "failure-display.txt": "wm size",
        "failure-density.txt": "wm density",
        "failure-window.txt": "dumpsys window windows",
        "failure-activity.txt": "dumpsys activity activities",
        "failure-input.txt": "dumpsys input",
        "failure-surfaceflinger.txt": "dumpsys SurfaceFlinger --list",
        "failure-rotation.txt": "settings get system user_rotation",
    }
    for name, cmd in commands.items():
        try:
            output = dev(cmd, check=False, timeout=60)
            (ARTIFACT_DIR / name).write_text(output, encoding="utf-8")
        except Exception as exc:
            (ARTIFACT_DIR / name).write_text(f"diagnostic command failed: {type(exc).__name__}: {exc}\n", encoding="utf-8")

    try:
        dump_result = dev("uiautomator dump /sdcard/failure-window.xml", check=False, timeout=90)
        (ARTIFACT_DIR / "failure-uiautomator-command.txt").write_text(dump_result, encoding="utf-8")
        hierarchy = dev("cat /sdcard/failure-window.xml", check=False, timeout=30)
        if hierarchy.lstrip().startswith("<?xml") or hierarchy.lstrip().startswith("<hierarchy"):
            (ARTIFACT_DIR / "failure-ui-hierarchy.xml").write_text(hierarchy, encoding="utf-8")
        else:
            (ARTIFACT_DIR / "failure-ui-hierarchy-unavailable.txt").write_text(hierarchy, encoding="utf-8")
    except Exception as exc:
        (ARTIFACT_DIR / "failure-uiautomator-error.txt").write_text(
            f"{type(exc).__name__}: {exc}\n", encoding="utf-8"
        )

    try:
        screenshot("failure-screenshot.png")
    except Exception as exc:
        (ARTIFACT_DIR / "failure-screenshot-error.txt").write_text(
            f"{type(exc).__name__}: {exc}\n", encoding="utf-8"
        )


def save_report(status: str, error: str | None = None) -> None:
    payload = {
        "status": status,
        "release_tag": RELEASE_TAG,
        "apk": APK.name,
        "production_release_apk": RELEASE_APK.name,
        "candidate_version": CANDIDATE_VERSION,
        "steps": steps,
        "error": error,
        "limitations": [
            "Camera input is a static sample image fed through the emulator's imagefile camera; this exercises ML Kit and the proximity threshold but does not test a physical sensor, camera optics, or real-distance calibration.",
            "The emulator audio service and SoundPool path are observable, but TV-speaker loudness, intelligibility, and room acoustics are not tested.",
            "Emulator screenshots are device captures, not photos of a physical TV.",
        ],
    }
    (ARTIFACT_DIR / "ui-test-report.json").write_text(json.dumps(payload, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    lines = [f"# Signed release UI test: {status}", "", f"Release: `{RELEASE_TAG}`", f"APK: `{APK.name}`", "", "## Checks"]
    lines += [f"- {s['result']}: {s['step']} — {s['detail']}" for s in steps]
    if error:
        lines += ["", "## Failure", error]
    lines += ["", "## Emulator limits"] + [f"- {x}" for x in payload["limitations"]]
    (ARTIFACT_DIR / "ui-test-report.md").write_text("\n".join(lines) + "\n", encoding="utf-8")


def run_ui_phase() -> None:
    global _panel_verified_at
    launch_emulator(f"imagefile:{NEUTRAL}", wipe=True)
    # First verify that the published production-signed release still installs and launches.
    aapt2 = ANDROID_HOME / "build-tools/34.0.0/aapt2"
    release_badging = command([str(aapt2), "dump", "badging", str(RELEASE_APK)])
    if "package: name='com.yasser.tvdim'" not in release_badging or f"versionName='{VERSION}'" not in release_badging:
        raise TestFailure("the downloaded production release APK package/version does not match the selected release")
    adb("install", "-r", str(RELEASE_APK), timeout=180)
    dev(f"pm clear {PACKAGE}", timeout=45)
    dev(f"pm grant {PACKAGE} android.permission.CAMERA", timeout=30)
    adb("logcat", "-c", check=False)
    dev(f"monkey -p {PACKAGE} 1", timeout=60)
    deadline = time.time() + 60
    while time.time() < deadline and not app_pid():
        time.sleep(0.5)
    if not app_pid():
        raise TestFailure("production-signed release process did not start after launch")
    note("production signed release install and launch", True,
         f"published version {VERSION} installed and process is running (uid={app_uid()})")

    # The published release predates the PR's playback-control fix. Uninstall it and test the
    # current PR candidate, signed with a disposable CI-only key, so this workflow tests the
    # code under review without claiming that the already-published APK contains those changes.
    adb("uninstall", PACKAGE, timeout=60)
    candidate_badging = command([str(aapt2), "dump", "badging", str(APK)])
    if "package: name='com.yasser.tvdim'" not in candidate_badging or f"versionName='{CANDIDATE_VERSION}'" not in candidate_badging:
        raise TestFailure("the PR candidate APK package/version does not match its build metadata")
    adb("install", "-r", str(APK), timeout=180)
    dev(f"pm grant {PACKAGE} android.permission.CAMERA", timeout=30)
    adb("logcat", "-c", check=False)
    dev(f"monkey -p {PACKAGE} 1", timeout=60)
    deadline = time.time() + 60
    while time.time() < deadline and not app_pid():
        time.sleep(0.5)
    if not app_pid():
        raise TestFailure("PR candidate app process did not start after launch")
    time.sleep(2)
    uid = app_uid()
    note("PR candidate install and launch", True,
         f"candidate version {CANDIDATE_VERSION} installed and process is running (uid={uid})")

    # Stage 1: open settings, capture the real screen, then scan every marker top to bottom.
    ensure_panel_open()
    settings_path = screenshot(f"settings-candidate-{CANDIDATE_VERSION}.png")
    markers_seen = check_settings_markers(SETTINGS_MARKERS)
    note("settings screen", True,
         f"live UI hierarchy exposed all {len(markers_seen)} settings markers across the updates, "
         f"protection and voice/video pages; captured {settings_path.name}")

    # Stage 2: the proximity master switch starts on after a clean install; turn it off and on.
    select_settings_page("protection")
    reset_panel_to_top()
    baseline_raw = read_preferences()
    if baseline_raw.get("proximity_alert_enabled", "true") != "true":
        raise TestFailure("fresh-install default for proximity_alert_enabled was unexpectedly off")
    master_label = "تشغيل إنذار القرب"
    master_node, _ = switch_for_label(master_label, in_panel=True, toward_bottom=True)
    if master_node.get("checked", "false").lower() != "true":
        raise TestFailure("proximity master switch did not start checked on a clean install")
    click_switch(master_label, False, pref="proximity_alert_enabled", in_panel=True)
    on_again = click_switch(master_label, True, pref="proximity_alert_enabled", in_panel=True)
    note("proximity master switch", True,
         f"off/on both read back from proximity_alert_enabled "
         f"(now {on_again['proximity_alert_enabled']})")

    # Stage 3: all three output modes persist; leave BOTH selected for the audio/danger phases.
    for label, value in (("شاشة بس", "screen"), ("صوت بس", "voice"), ("الاتنين", "both")):
        tap_text(label, allow_scroll=True, toward_bottom=True, in_panel=True)
        current = wait_pref("proximity_alert_mode", value)
        note(f"output mode {value}", True,
             f"segmented option {label} saved as {current['proximity_alert_mode']}")

    # Stage 4: «اختبار صوت الإنذار» must enter the real playback path: AudioService grants
    # audio focus to this uid/pid, AudioFlinger carries a track owned by the app, and both return
    # to their pre-test state when the clip ends. The button coordinates are computed only after
    # the baseline snapshot, the push and the sampler start; every tap is followed by read-back
    # checks. A device-side sampler snapshots both services concurrently for ~30 s because a clip
    # lasts 1.4-4.3 s and a single dump can miss it.
    uid = app_uid()
    for attempt in range(1, 3):
        suffix = "" if attempt == 1 else f"-attempt{attempt}"
        pid = app_pid()
        if not pid:
            raise TestFailure("app process disappeared before audio test")
        adb("logcat", "-c", check=False)
        keep_panel_alive()
        select_settings_page("protection")
        focus_before, flinger_before = audio_snapshot(f"before{suffix}")
        base_focus = focus_entries(focus_before, PACKAGE, uid)
        base_tracks = len(active_audio_tracks(flinger_before, pid))
        sampler_script = (
            "start=$(cut -d. -f1 /proc/uptime)\n"
            "end=$((start + 30))\n"
            "i=0\n"
            "while :; do\n"
            "  now=$(cut -d. -f1 /proc/uptime)\n"
            "  [ \"$now\" -ge \"$end\" ] && break\n"
            "  i=$((i+1))\n"
            "  echo \"===SNAP $i $(cat /proc/uptime)\"\n"
            "  dumpsys audio > /data/local/tmp/audio-chunk-focus.$$ 2>&1 &\n"
            "  p1=$!\n"
            "  dumpsys media.audio_flinger > /data/local/tmp/audio-chunk-flinger.$$ 2>&1 &\n"
            "  p2=$!\n"
            "  wait \"$p1\"; wait \"$p2\"\n"
            "  echo \"---FOCUS\"\n"
            "  cat /data/local/tmp/audio-chunk-focus.$$\n"
            "  echo \"---FLINGER\"\n"
            "  cat /data/local/tmp/audio-chunk-flinger.$$\n"
            "  sleep 0.2\n"
            "done\n"
            "echo \"===SAMPLE_DONE\"\n"
        )
        sampler_path = ARTIFACT_DIR / "audio_sample.sh"
        save_bytes(sampler_path, sampler_script.encode("utf-8"))
        adb("push", str(sampler_path), "/data/local/tmp/audio_sample.sh", timeout=60)
        dev("rm -f /data/local/tmp/audio-sample.done /data/local/tmp/audio-sample.txt")
        dev("(sh /data/local/tmp/audio_sample.sh > /data/local/tmp/audio-sample.txt 2>&1 < /dev/null; "
            "echo done > /data/local/tmp/audio-sample.done) < /dev/null > /dev/null 2>&1 &", timeout=15)
        sampler_deadline = time.monotonic() + 20.0
        while True:
            probe = dev("cat /data/local/tmp/audio-sample.txt 2>/dev/null", check=False, timeout=20)
            if "===SNAP 1" in probe:
                break
            if time.monotonic() >= sampler_deadline:
                raise TestFailure("device audio sampler did not emit ===SNAP 1 within 20 s before the test tap")
            time.sleep(0.25)
        # Compute the tap target only now: after the baseline snapshot, the push and the sampler
        # start. A panel repair, scroll or timer refresh in between cannot leave a stale point.
        keep_panel_alive()
        test_button, tap_tree = find_node("اختبار صوت الإنذار", allow_scroll=True,
                                          toward_bottom=True, in_panel=True)
        tx, ty = node_center(test_button)
        (ARTIFACT_DIR / f"audio-tap-tree{suffix}.xml").write_text(
            ET.tostring(tap_tree, encoding="unicode"), encoding="utf-8")
        tap_clock = dev("date '+%m-%d %H:%M:%S'; cut -d' ' -f1 /proc/uptime").splitlines()
        tap_device_wall = tap_clock[0].strip() if tap_clock else ""
        tap_device_uptime = tap_clock[1].strip() if len(tap_clock) > 1 else ""
        if not tap_device_wall:
            raise TestFailure("could not read the device clock for the audio test tap timestamp")
        tap_at = time.monotonic()
        dev(f"input tap {tx} {ty}")
        _panel_verified_at = tap_at  # onProximityAlertTest calls pokeControls(30000)
        (ARTIFACT_DIR / f"audio-tap{suffix}.txt").write_text(
            f"host_monotonic={tap_at:.3f}\ndevice_wall={tap_device_wall}\n"
            f"device_uptime={tap_device_uptime}\ntap=({tx},{ty})\n", encoding="utf-8")
        keep_panel_alive()
        sample_raw = dev("while [ ! -f /data/local/tmp/audio-sample.done ]; do sleep 1; done; "
                         "cat /data/local/tmp/audio-sample.txt", timeout=150)
        (ARTIFACT_DIR / f"audio-sample{suffix}.txt").write_text(sample_raw, encoding="utf-8")
        time.sleep(3.0)
        focus_after, flinger_after = audio_snapshot(f"after{suffix}")
        after_focus = focus_entries(focus_after, PACKAGE, uid)
        after_tracks = len(active_audio_tracks(flinger_after, pid))
        logcat_text = adb("logcat", "-d", "-v", "threadtime", "-b", "all", timeout=60)
        (ARTIFACT_DIR / f"audio-test-logcat{suffix}.txt").write_text(logcat_text, encoding="utf-8")
        requests, abandons = focus_events_from_logcat(logcat_text, uid, pid, since=tap_device_wall)
        peak_focus = base_focus
        peak_tracks = base_tracks
        last_focus = base_focus
        last_tracks = base_tracks
        snapshots = 0
        for chunk in sample_raw.split("===SNAP ")[1:]:
            if "---FOCUS" not in chunk or "---FLINGER" not in chunk:
                continue
            focus_part, flinger_part = chunk.split("---FLINGER", 1)
            focus_part = focus_part.split("---FOCUS", 1)[1]
            flinger_part = flinger_part.split("===SAMPLE_DONE", 1)[0]
            snapshots += 1
            last_focus = focus_entries(focus_part, PACKAGE, uid)
            last_tracks = len(active_audio_tracks(flinger_part, pid))
            peak_focus = max(peak_focus, last_focus)
            peak_tracks = max(peak_tracks, last_tracks)
        started = ((peak_focus > base_focus or peak_tracks > base_tracks)
                   and requests >= 1)
        returned_to_baseline = (last_focus <= base_focus and last_tracks <= base_tracks
                                and after_focus <= base_focus and after_tracks <= base_tracks)
        completed = snapshots > 0 and requests >= 1 and returned_to_baseline
        evidence = (f"focus logcat since {tap_device_wall}: requests={requests} abandons={abandons}; "
                    f"focus-stack entries base={base_focus} peak={peak_focus} last={last_focus} "
                    f"after={after_focus}; active tracks pid={pid} base={base_tracks} "
                    f"peak={peak_tracks} last={last_tracks} after={after_tracks}; "
                    f"snapshots={snapshots}; tap_at={tap_at:.3f} device_uptime={tap_device_uptime}")
        if not started:
            if attempt == 1:
                ensure_panel_open()
                continue
            busy = "no busy notice seen"
            try:
                texts = " ".join(n.get("text", "") for n in ui_tree().iter("node"))
                if "استنى الإنذار يخلص وجرب تاني" in texts:
                    busy = "app showed the 'wait for the alert to finish' busy notice"
                elif "مفيش صوت عربي" in texts:
                    busy = "app showed the missing-Arabic-voice notice (recorded fallback is expected here)"
            except TestFailure as exc:
                busy = f"could not read UI for busy notice: {exc}"
            raise TestFailure(f"manual sound test did not start playback ({busy}); {evidence}")
        if not completed:
            raise TestFailure(f"manual sound test did not release focus/track back to baseline; {evidence}")
        note("manual sound test", True,
             f"SoundPool playback of «اختبار صوت الإنذار» observed for uid/pid {uid}/{pid}; {evidence}")
        break

    # Stage 5: the four sound-group switches under «صوت التنبيهات». Each starts on, turns off
    # and back on, and each toggle must leave the other three preferences untouched.
    ensure_panel_open()
    select_settings_page("media")
    baseline_raw = read_preferences()
    for enum_name, key_suffix, label in GROUPS:
        pref = f"sound_group_{key_suffix}"
        initial = baseline_raw.get(pref, "true") == "true"
        if not initial:
            raise TestFailure(f"fresh-install default for sound group {enum_name} was unexpectedly off")
        node, _ = switch_for_label(label, in_panel=True, toward_bottom=True)
        if node.get("checked", "false").lower() != "true":
            raise TestFailure(f"UI switch {enum_name} did not start checked on a clean install")
        off_raw = click_switch(label, False, pref=pref, in_panel=True, toward_bottom=True)
        for _, other_key, _ in GROUPS:
            other_pref = f"sound_group_{other_key}"
            expected = baseline_raw.get(other_pref, "true")
            if other_key != key_suffix and off_raw.get(other_pref, expected) != expected:
                raise TestFailure(f"toggling {enum_name} off changed unrelated preference {other_pref}")
        on_raw = click_switch(label, True, pref=pref, in_panel=True, toward_bottom=True)
        for _, other_key, _ in GROUPS:
            other_pref = f"sound_group_{other_key}"
            expected = baseline_raw.get(other_pref, "true")
            if other_key != key_suffix and on_raw.get(other_pref, expected) != expected:
                raise TestFailure(f"toggling {enum_name} on changed unrelated preference {other_pref}")
        note(f"sound switch {enum_name}", True,
             f"off/on both read back from {pref}; the other three sound-group preferences stayed unchanged")
        baseline_raw = on_raw

    # Stage 6: background/foreground. HOME must keep the process alive; returning via
    # am start must keep every sound group and proximity mode, both on disk and in the UI.
    before_lifecycle = read_preferences()
    dev("input keyevent 3")  # HOME
    time.sleep(1)
    if not app_pid():
        raise TestFailure("app process died when sent to the background")
    dev(f"am start -n {ACTIVITY}", timeout=30)
    return_deadline = time.time() + 15
    while time.time() < return_deadline and not activity_resumed():
        time.sleep(0.5)
    if not activity_resumed():
        raise TestFailure("app did not return to the foreground after HOME and am start")
    time.sleep(0.5)
    after_lifecycle = read_preferences()
    for _, key_suffix, _ in GROUPS:
        pref = f"sound_group_{key_suffix}"
        if after_lifecycle.get(pref, "true") != before_lifecycle.get(pref, "true"):
            raise TestFailure(f"sound preference {pref} changed across background/foreground")
    if after_lifecycle.get("proximity_alert_enabled") != "true" or after_lifecycle.get("proximity_alert_mode") != "both":
        raise TestFailure("proximity master/mode did not survive background/foreground")
    ui_notes.clear()
    ensure_panel_open()
    select_settings_page("media")
    for _, _, label in GROUPS:
        switch, _ = switch_for_label(label, in_panel=True, toward_bottom=True)
        if switch.get("checked", "false").lower() != "true":
            raise TestFailure(f"UI switch {label!r} lost its on state after background/foreground")
    sheet_note = ("; " + "; ".join(ui_notes)) if ui_notes else ""
    note("background/foreground persistence", True,
         "all four sound groups and proximity mode remained on/both across HOME and return, "
         f"verified on disk and in the re-opened settings UI{sheet_note}")

    # Stage 7: a reverse-landscape rotation request must keep the activity resumed and the
    # persisted preferences unchanged (only the video position may move).
    before_rotation = read_preferences()
    dev("settings put system user_rotation 3")
    if dev("settings get system user_rotation").strip() != "3":
        raise TestFailure("emulator did not accept the reverse-landscape rotation request")
    time.sleep(2)
    rotation_deadline = time.time() + 10
    while time.time() < rotation_deadline and not (app_pid() and activity_resumed()):
        time.sleep(0.5)
    if not app_pid() or not activity_resumed():
        raise TestFailure("activity did not stay resumed after reverse-landscape rotation")
    after_rot = read_preferences()
    rot_diff = {k: (before_rotation.get(k), after_rot.get(k))
                for k in set(before_rotation) | set(after_rot)
                if k != "video_position_ms" and before_rotation.get(k) != after_rot.get(k)}
    if rot_diff:
        raise TestFailure(f"a landscape rotation changed persisted app preferences: {rot_diff}")
    dev("settings put system user_rotation 1")
    time.sleep(2)
    rotation_deadline = time.time() + 10
    while time.time() < rotation_deadline and not (app_pid() and activity_resumed()):
        time.sleep(0.5)
    if not app_pid() or not activity_resumed():
        raise TestFailure("activity did not stay resumed after returning to the original rotation")
    back_rot = read_preferences()
    back_diff = {k: (after_rot.get(k), back_rot.get(k))
                 for k in set(after_rot) | set(back_rot)
                 if k != "video_position_ms" and after_rot.get(k) != back_rot.get(k)}
    if back_diff:
        raise TestFailure(f"returning from reverse landscape changed persisted app preferences: {back_diff}")
    note("rotation persistence", True,
         "reverse-landscape and return rotation requests left app state unchanged and the activity resumed")

    app_logs_and_crash_check("ui-phase")

    # Stage 8: the first AVD run used a neutral imagefile camera. A second boot supplies a pinned
    # face image to the front camera; app data persists because this boot does not wipe the AVD.
    # With the camera feed showing a face the app hides its controls and shows the danger screen,
    # which exposes the danger-exit hold target and the WarningTriangleView.
    stop_emulator()
    launch_emulator(f"imagefile:{FACE}", wipe=False)
    adb("logcat", "-c", check=False)
    dev(f"pm grant {PACKAGE} android.permission.CAMERA", timeout=30)
    dev(f"monkey -p {PACKAGE} 1", timeout=60)
    danger_deadline = time.time() + 120
    danger_seen = False
    last_xml = ""
    last_tree_error = "not checked"
    while time.time() < danger_deadline:
        try:
            root = ui_tree()
            last_xml = ET.tostring(root, encoding="unicode")
            has_exit = any(
                n.get("content-desc", "") == "إعدادات: اضغط واستمر ثانيتين عشان تفتح إعدادات التطبيق"
                for n in root.iter("node"))
            has_triangle = any("WarningTriangleView" in n.get("class", "") for n in root.iter("node"))
            controls_present = ("تشغيل إنذار القرب" in last_xml) or (panel_scroll(root) is not None)
            if (has_exit or has_triangle) and not controls_present:
                danger_seen = True
                break
        except TestFailure as exc:
            last_tree_error = str(exc)
        time.sleep(1.5)
    if not danger_seen:
        try:
            screenshot("danger-not-reached.png")
        except Exception:
            pass
        raise TestFailure("the face-image camera feed did not reach the signed app's danger screen "
                          f"within 120 seconds (last dump error: {last_tree_error})")
    danger_path = screenshot(f"danger-screen-candidate-{CANDIDATE_VERSION}.png")
    if "تشغيل إنذار القرب" in last_xml:
        raise TestFailure("danger screenshot was captured while settings remained open, not as the danger screen")
    note("danger screen", True,
         "static ML Kit test-face feed reached the danger screen (danger-exit hold target and "
         f"WarningTriangleView present, settings panel absent); captured real emulator screenshot {danger_path.name}")

    app_logs_and_crash_check("danger-phase")


def main() -> int:
    global failure
    if not RELEASE_APK.is_file():
        print(f"Production release APK missing: {RELEASE_APK}", file=sys.stderr)
        save_report("FAIL", "production signed release APK file missing")
        return 2
    if not APK.is_file():
        print(f"PR candidate APK missing: {APK}", file=sys.stderr)
        save_report("FAIL", "PR candidate APK file missing")
        return 2
    if not NEUTRAL.is_file():
        print(f"neutral camera fixture missing: {NEUTRAL}", file=sys.stderr)
        save_report("FAIL", "synthetic camera neutral fixture missing")
        return 2
    if not FACE.is_file():
        print(f"face fixture missing: {FACE}", file=sys.stderr)
        save_report("FAIL", "synthetic camera face fixture missing")
        return 2
    verification_path = ARTIFACT_DIR / "release-apk-verification.json"
    if not verification_path.is_file():
        print("signed APK verification report missing", file=sys.stderr)
        save_report("FAIL", "checksum/signature verification did not run")
        return 2
    verification = json.loads(verification_path.read_text(encoding="utf-8"))
    if verification.get("verified") is not True or verification.get("release_tag") != RELEASE_TAG:
        print("signed APK verification report does not match the selected release", file=sys.stderr)
        save_report("FAIL", "checksum/signature verification did not pass")
        return 2
    note("release asset integrity", True,
         f"SHA256SUMS, apksigner certificate, package, and version verified ({verification['sha256']})")
    try:
        if not AVDMANAGER.is_file() or not EMULATOR.is_file():
            raise TestFailure("Android emulator or AVD manager binary is unavailable")
        AVD_HOME.mkdir(parents=True, exist_ok=True)
        command([str(AVDMANAGER), "create", "avd", "--force", "--name", AVD,
                 "--package", "system-images;android-26;default;x86_64", "--device", "pixel"],
                input_text="no\n", timeout=60)
        run_ui_phase()
        save_report("PASS")
        return 0
    except Exception as exc:
        failure = f"{type(exc).__name__}: {exc}"
        print(f"TEST FAILED: {failure}", file=sys.stderr, flush=True)
        try:
            if emulator is not None and emulator.poll() is None:
                capture_failure_diagnostics()
                log = adb("logcat", "-d", "-v", "threadtime", "-b", "all", check=False, timeout=60)
                (ARTIFACT_DIR / "logcat.txt").write_text(log, encoding="utf-8")
                (ARTIFACT_DIR / "adb-devices.txt").write_text(adb("devices", "-l", check=False), encoding="utf-8")
        except Exception as secondary:
            print(f"evidence collection also failed: {secondary}", file=sys.stderr)
        save_report("FAIL", failure)
        return 1
    finally:
        stop_emulator()


if __name__ == "__main__":
    sys.exit(main())
