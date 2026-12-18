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
import re
import subprocess
import sys
import threading
import time
import xml.etree.ElementTree as ET
from typing import Any

PACKAGE = "com.yasser.tvdim"
ACTIVITY = "com.yasser.tvdim/.MainActivity"
RELEASE_TAG = os.environ["RELEASE_TAG"]
VERSION_MATCH = re.fullmatch(r"v(\d+\.\d+\.\d+)", RELEASE_TAG)
if not VERSION_MATCH:
    raise SystemExit(f"unsupported release tag format: {RELEASE_TAG!r}")
VERSION = VERSION_MATCH.group(1)
CANDIDATE_VERSION = os.environ.get("CANDIDATE_VERSION", VERSION)
RELEASE_APK = pathlib.Path(os.environ["APK_PATH"])
APK = pathlib.Path(os.environ.get("CANDIDATE_APK_PATH", os.environ["APK_PATH"]))
AVD = "signed-release-api26"
GROUPS = [
    ("PROXIMITY", "proximity", "الإنذار الروبوت"),
    ("CALM", "calm", "تحذير قريب"),
    ("STRONG", "strong", "تحذير أقوى"),
    ("OFF", "off", "صوت الشاشة السوداء"),
    ("PRAISE", "praise", "تشجيع عند الابتعاد"),
    ("BLIND_COVERED", "camera_covered", "الكاميرا متغطية"),
    ("BLIND_PERMISSION", "camera_permission", "إذن الكاميرا"),
]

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
    return command([str(ADB), *args], check=check, timeout=timeout, input_text=input_text)


def save_bytes(path: pathlib.Path, data: bytes) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(data)


def screenshot(name: str) -> pathlib.Path:
    path = ARTIFACT_DIR / name
    proc = subprocess.run([str(ADB), "exec-out", "screencap", "-p"],
                          stdout=subprocess.PIPE, stderr=subprocess.PIPE, check=False, timeout=30)
    if proc.returncode != 0 or not proc.stdout.startswith(b"\x89PNG\r\n\x1a\n"):
        raise TestFailure(f"device screenshot failed: {proc.stderr.decode('utf-8','replace')}")
    save_bytes(path, proc.stdout)
    return path


def ui_tree() -> ET.Element:
    adb("shell", "uiautomator", "dump", "/sdcard/window.xml", timeout=40)
    raw = adb("exec-out", "cat", "/sdcard/window.xml", timeout=20)
    try:
        return ET.fromstring(raw)
    except ET.ParseError as exc:
        raise TestFailure(f"uiautomator returned invalid XML: {exc}; excerpt={raw[:600]}") from exc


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


def scroll_settings(root: ET.Element | None = None, *, toward_bottom: bool = True) -> None:
    root = root or ui_tree()
    scrolls = [n for n in root.iter("node") if n.get("class") == "android.widget.ScrollView" and bounds(n)]
    if not scrolls:
        raise TestFailure("settings scroll container not found in uiautomator tree")
    x1, y1, x2, y2 = bounds(scrolls[0])  # type: ignore[misc]
    if y2 - y1 < 120 or x2 - x1 < 80:
        raise TestFailure("settings scroll container has unusable bounds")
    x = (x1 + x2) // 2
    start_y, end_y = (y2 - 28, y1 + 32) if toward_bottom else (y1 + 32, y2 - 28)
    adb("shell", "input", "swipe", str(x), str(start_y), str(x), str(end_y), "450")
    time.sleep(0.25)


def find_node(label: str, *, allow_scroll: bool = False, toward_bottom: bool = True) -> tuple[ET.Element, ET.Element]:
    width, height = screen_size()
    for attempt in range(9 if allow_scroll else 1):
        root = ui_tree()
        matches = [n for n in root.iter("node") if node_matches(n, label)]
        for target in matches:
            b = bounds(target)
            if (b and target.get("visible-to-user", "true").lower() == "true"
                    and b[0] >= 0 and b[1] >= 0 and b[2] <= width and b[3] <= height):
                return target, root
        if not allow_scroll:
            break
        scroll_settings(root, toward_bottom=toward_bottom)
    raise TestFailure(f"uiautomator did not expose visible control {label!r}")


def _tap_node(label: str, node: ET.Element) -> None:
    b = bounds(node)
    if b is None:
        raise TestFailure(f"control {label!r} has no tap bounds")
    x, y = (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
    adb("shell", "input", "tap", str(x), str(y))
    time.sleep(0.35)


def tap_text(label: str, *, allow_scroll: bool = False, toward_bottom: bool = True) -> None:
    node, _ = find_node(label, allow_scroll=allow_scroll, toward_bottom=toward_bottom)
    _tap_node(label, node)


def switch_for_label(label: str, *, toward_bottom: bool = True) -> tuple[ET.Element, tuple[int, int, int, int]]:
    width, height = screen_size()
    for attempt in range(9):
        root = ui_tree()
        parents = {child: parent for parent in root.iter("node") for child in parent}
        labels = [n for n in root.iter("node") if n.get("text", "") == label]
        for target in labels:
            target_bounds = bounds(target)
            if not target_bounds:
                continue
            ancestor: ET.Element | None = target
            while ancestor is not None:
                switches = [n for n in ancestor.iter("node") if n.get("class") == "android.widget.Switch"]
                if len(switches) == 1:
                    switch = switches[0]
                    b = bounds(switch)
                    if (b and switch.get("visible-to-user", "true").lower() == "true"
                            and b[0] >= 0 and b[1] >= 0 and b[2] <= width and b[3] <= height
                            and abs(((b[1] + b[3]) - (target_bounds[1] + target_bounds[3])) // 2) < 45):
                        return switch, b
                ancestor = parents.get(ancestor)
        if attempt == 8:
            break
        scroll_settings(root, toward_bottom=toward_bottom)
    raise TestFailure(f"no visible Switch was paired with label {label!r}")


def read_preferences() -> dict[str, str]:
    path = "/data/user/0/com.yasser.tvdim/shared_prefs/tvdim.xml"
    raw = adb("exec-out", "cat", path, check=False)
    if not raw.strip() or not raw.lstrip().startswith("<map"):
        if "No such file" in raw or not raw.strip():
            return {}
        raise TestFailure(f"SharedPreferences file was not readable as XML: {raw[:300]}")
    try:
        root = ET.fromstring(raw)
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


def wait_pref(name: str, expected: str, timeout: float = 5.0) -> dict[str, str]:
    deadline = time.time() + timeout
    last: dict[str, str] = {}
    while time.time() < deadline:
        last = read_preferences()
        if last.get(name) == expected:
            return last
        time.sleep(0.2)
    raise TestFailure(f"preference {name!r} did not become {expected!r}; found {last.get(name)!r}")


def wait_for_text(label: str, timeout: float = 30.0) -> ET.Element:
    deadline = time.time() + timeout
    last_error = "not checked"
    while time.time() < deadline:
        try:
            node, _ = find_node(label)
            return node
        except TestFailure as exc:
            last_error = str(exc)
            time.sleep(0.5)
    raise TestFailure(f"timed out waiting for UI text {label!r}: {last_error}")


def _start_reveal_taps() -> subprocess.Popen[bytes]:
    width, height = screen_size()
    x, y = width // 2, height // 2
    # Keep the controls awake through one persistent adb shell instead of
    # spawning a new adb client every two seconds. Concurrent adb clients were
    # saturating the unaccelerated TCG emulator and occasionally timing out.
    return subprocess.Popen(
        [str(ADB), "shell", f"while true; do input tap {x} {y}; sleep 2; done"],
        stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
    )


def _stop_reveal_taps(tap_process: subprocess.Popen[bytes]) -> None:
    tap_process.terminate()
    try:
        tap_process.wait(timeout=5)
    except subprocess.TimeoutExpired:
        tap_process.kill()
        tap_process.wait(timeout=5)


def tap_control_when_visible(label: str, *, timeout: float = 90.0) -> None:
    """Tap a control that may auto-hide while uiautomator is dumping.

    The app hides its playback chrome six seconds after the last interaction. On the
    software-accelerated emulator a single uiautomator dump can take longer than that, so the
    background reveal taps stay alive until the control has been found and tapped. Stopping the
    taps before the fresh lookup caused the 0.4.25 PR UI run to lose the controls mid-dump.
    """
    try:
        node, _ = find_node(label)
    except TestFailure:
        node = None
    if node is not None:
        _tap_node(label, node)
        return
    tap_process = _start_reveal_taps()
    try:
        time.sleep(0.5)
        node = wait_for_text(label, timeout=timeout)
        _tap_node(label, node)
    finally:
        _stop_reveal_taps(tap_process)


SETTINGS_MARKERS = {
    "إنذار القرب", "تشغيل إنذار القرب", "أصوات التنبيهات", "الحساسية",
    "اختبار صوت الإنذار", "افحص التحديثات دلوقتي",
    "شاشة بس", "صوت بس", "الاتنين",
} | {label for _, _, label in GROUPS}


def settings_panel_shown(root: ET.Element) -> bool:
    return any(
        n.get("text", "") in SETTINGS_MARKERS or n.get("class") == "android.widget.Switch"
        for n in root.iter("node")
    )


def open_settings_panel() -> None:
    """Open the header menu and enter settings, retrying if auto-hide closes them in transit."""
    last_error: str = "not attempted"
    for attempt in range(3):
        try:
            try:
                settings_entry, _ = find_node("إعدادات")
            except TestFailure:
                tap_control_when_visible("الإعدادات والوضع")
                # Opening the header menu extends the chrome timeout to 30 seconds.
                settings_entry = wait_for_text("إعدادات", timeout=30)
            _tap_node("إعدادات", settings_entry)
            return
        except TestFailure as exc:
            last_error = str(exc)
            time.sleep(0.5)
    raise TestFailure(f"could not open settings after 3 attempts: {last_error}")


def click_switch(label: str, expected: bool, *, toward_bottom: bool = True) -> None:
    node, b = switch_for_label(label, toward_bottom=toward_bottom)
    current = node.get("checked", "false").lower() == "true"
    if current == expected:
        return
    x, y = (b[0] + b[2]) // 2, (b[1] + b[3]) // 2
    adb("shell", "input", "tap", str(x), str(y))
    deadline = time.time() + 5
    while time.time() < deadline:
        try:
            updated, _ = switch_for_label(label, toward_bottom=toward_bottom)
            if (updated.get("checked", "false").lower() == "true") == expected:
                return
        except TestFailure:
            pass
        time.sleep(0.25)
    raise TestFailure(f"switch {label!r} did not change to {expected}")


def app_uid() -> str:
    text = adb("shell", "dumpsys", "package", PACKAGE)
    match = re.search(r"userId=(\d+)", text)
    if not match:
        match = re.search(r"appId=(\d+)", text)
    if not match:
        raise TestFailure("could not read the signed app's UID from package manager")
    return match.group(1)


def app_pid() -> str:
    return adb("shell", "pidof", PACKAGE, check=False).strip().split(" ")[0]


def audio_snapshot(label: str) -> tuple[str, str]:
    focus = adb("shell", "dumpsys", "audio", timeout=30)
    flinger = adb("shell", "dumpsys", "media.audio_flinger", timeout=30)
    (ARTIFACT_DIR / f"audio-{label}-focus.txt").write_text(focus, encoding="utf-8")
    (ARTIFACT_DIR / f"audio-{label}-flinger.txt").write_text(flinger, encoding="utf-8")
    return focus, flinger


def focus_event_counts(text: str, uid: str) -> tuple[int, int]:
    requests = abandons = 0
    for line in text.splitlines():
        if not (PACKAGE in line or re.search(rf"\b{re.escape(uid)}\b", line)):
            continue
        if re.search(r"requestAudioFocus", line, re.I):
            requests += 1
        if re.search(r"abandonAudioFocus", line, re.I):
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


def launch_emulator(camera: str, *, wipe: bool) -> None:
    global emulator, emulator_log_file
    args = [str(EMULATOR), "-avd", AVD, "-accel", os.environ.get("EMULATOR_ACCEL", "on"),
            "-cores", "2", "-no-window", "-no-boot-anim", "-no-snapshot", "-memory", "2048",
            "-gpu", "swiftshader_indirect", "-no-metrics", "-camera-front", camera, "-camera-back", "none"]
    if wipe:
        args.append("-wipe-data")
    emulator_log_file = (ARTIFACT_DIR / ("emulator-danger.log" if "imagefile:" in camera else "emulator-ui.log")).open("wb")
    emulator = subprocess.Popen(args, stdout=emulator_log_file, stderr=subprocess.STDOUT,
                                env=os.environ.copy())
    wait_timeout = 900 if os.environ.get("EMULATOR_ACCEL", "on") == "off" else 420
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


def stop_emulator() -> None:
    global emulator, emulator_log_file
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
        "failure-display.txt": ("shell", "wm", "size"),
        "failure-density.txt": ("shell", "wm", "density"),
        "failure-window.txt": ("shell", "dumpsys", "window", "windows"),
        "failure-activity.txt": ("shell", "dumpsys", "activity", "activities"),
        "failure-input.txt": ("shell", "dumpsys", "input"),
        "failure-surfaceflinger.txt": ("shell", "dumpsys", "SurfaceFlinger", "--list"),
        "failure-rotation.txt": ("shell", "settings", "get", "system", "user_rotation"),
    }
    for name, args in commands.items():
        try:
            output = adb(*args, check=False, timeout=60)
            (ARTIFACT_DIR / name).write_text(output, encoding="utf-8")
        except Exception as exc:
            (ARTIFACT_DIR / name).write_text(f"diagnostic command failed: {type(exc).__name__}: {exc}\\n", encoding="utf-8")

    try:
        dump_result = adb("shell", "uiautomator", "dump", "/sdcard/failure-window.xml", check=False, timeout=90)
        (ARTIFACT_DIR / "failure-uiautomator-command.txt").write_text(dump_result, encoding="utf-8")
        hierarchy = adb("exec-out", "cat", "/sdcard/failure-window.xml", check=False, timeout=30)
        if hierarchy.lstrip().startswith("<?xml") or hierarchy.lstrip().startswith("<hierarchy"):
            (ARTIFACT_DIR / "failure-ui-hierarchy.xml").write_text(hierarchy, encoding="utf-8")
        else:
            (ARTIFACT_DIR / "failure-ui-hierarchy-unavailable.txt").write_text(hierarchy, encoding="utf-8")
    except Exception as exc:
        (ARTIFACT_DIR / "failure-uiautomator-error.txt").write_text(
            f"{type(exc).__name__}: {exc}\\n", encoding="utf-8"
        )

    try:
        screenshot("failure-screenshot.png")
    except Exception as exc:
        (ARTIFACT_DIR / "failure-screenshot-error.txt").write_text(
            f"{type(exc).__name__}: {exc}\\n", encoding="utf-8"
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
    launch_emulator(f"imagefile:{NEUTRAL}", wipe=True)
    # First verify that the published production-signed release still installs and launches.
    aapt2 = ANDROID_HOME / "build-tools/34.0.0/aapt2"
    release_badging = command([str(aapt2), "dump", "badging", str(RELEASE_APK)])
    if "package: name='com.yasser.tvdim'" not in release_badging or f"versionName='{VERSION}'" not in release_badging:
        raise TestFailure("the downloaded production release APK package/version does not match the selected release")
    adb("install", "-r", str(RELEASE_APK), timeout=180)
    adb("shell", "pm", "clear", PACKAGE, timeout=45)
    adb("shell", "pm", "grant", PACKAGE, "android.permission.CAMERA", timeout=30)
    adb("logcat", "-c", check=False)
    adb("shell", "monkey", "-p", PACKAGE, "1", timeout=30)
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
    adb("shell", "pm", "grant", PACKAGE, "android.permission.CAMERA", timeout=30)
    adb("logcat", "-c", check=False)
    adb("shell", "monkey", "-p", PACKAGE, "1", timeout=30)
    deadline = time.time() + 60
    while time.time() < deadline and not app_pid():
        time.sleep(0.5)
    if not app_pid():
        raise TestFailure("PR candidate app process did not start after launch")
    time.sleep(2)
    uid = app_uid()
    note("PR candidate install and launch", True,
         f"candidate version {CANDIDATE_VERSION} installed and process is running (uid={uid})")

    open_settings_panel()
    for required in ("إنذار القرب", "تشغيل إنذار القرب", "أصوات التنبيهات", "الحساسية"):
        wait_for_text(required, 20)
    settings_path = screenshot(f"settings-candidate-{CANDIDATE_VERSION}.png")
    note("settings screen", True, f"live UI hierarchy contains all four section markers; captured {settings_path.name}")

    # All alert groups begin at their default-on state on a clean installation.
    baseline_raw = read_preferences()
    for enum_name, key_suffix, label in GROUPS:
        pref = f"sound_group_{key_suffix}"
        initial = baseline_raw.get(pref, "true") == "true"
        if not initial:
            raise TestFailure(f"fresh-install default for sound group {enum_name} was unexpectedly off")
        node, _ = switch_for_label(label)
        if node.get("checked", "false").lower() != "true":
            raise TestFailure(f"UI switch {enum_name} did not start checked on a clean install")
        click_switch(label, False)
        off_raw = wait_pref(pref, "false")
        off_effective = {f"sound_group_{k}": off_raw.get(f"sound_group_{k}", "true") for _, k, _ in GROUPS}
        for _, other_key, _ in GROUPS:
            other_pref = f"sound_group_{other_key}"
            expected = baseline_raw.get(other_pref, "true")
            if other_key != key_suffix and off_raw.get(other_pref) != expected:
                raise TestFailure(f"toggling {enum_name} off changed unrelated preference {other_pref}")
        if off_effective[pref] != "false":
            raise TestFailure(f"preference read-back for {enum_name} off was not false")
        click_switch(label, True)
        on_raw = wait_pref(pref, "true")
        for _, other_key, _ in GROUPS:
            other_pref = f"sound_group_{other_key}"
            expected = baseline_raw.get(other_pref, "true")
            if other_key != key_suffix and on_raw.get(other_pref) != expected:
                raise TestFailure(f"toggling {enum_name} on changed unrelated preference {other_pref}")
        ui_switch, _ = switch_for_label(label)
        if ui_switch.get("checked", "false").lower() != "true":
            raise TestFailure(f"UI did not show {enum_name} on after preference write")
        note(f"sound switch {enum_name}", True,
             f"off/on both read back from {pref}; the other seven event-group preferences stayed unchanged")
        baseline_raw = on_raw

    # Verify all three modes persist, then leave BOTH selected for the danger-screen phase.
    for label, value in (("شاشة بس", "screen"), ("صوت بس", "voice"), ("الاتنين", "both")):
        tap_text(label, allow_scroll=True, toward_bottom=False)
        current = wait_pref("proximity_alert_mode", value)
        note(f"output mode {value}", True, f"segmented option {label} saved as {current['proximity_alert_mode']}")

    master_label = "تشغيل إنذار القرب"
    master_node, _ = switch_for_label(master_label, toward_bottom=False)
    if master_node.get("checked", "false").lower() != "false":
        click_switch(master_label, False, toward_bottom=False)
    click_switch(master_label, True, toward_bottom=False)
    current = wait_pref("proximity_alert_enabled", "true")
    note("proximity master switch", True, f"read back proximity_alert_enabled={current['proximity_alert_enabled']}")

    # The test button should enter the real SoundPool playback path. Observe both focus request
    # and an AudioFlinger track for this process, then confirm the player releases focus after
    # the bundled 1.8-second clip's expected completion interval.
    uid = app_uid()
    pid = app_pid()
    if not pid:
        raise TestFailure("app process disappeared before audio test")
    focus_before, flinger_before = audio_snapshot("before")
    before_requests, before_abandons = focus_event_counts(focus_before, uid)
    before_tracks = active_audio_tracks(flinger_before, pid)
    tap_text("اختبار صوت الإنذار", allow_scroll=True, toward_bottom=False)
    audio_started = False
    request_during = before_requests
    track_count_during = len(before_tracks)
    deadline = time.time() + 10
    while time.time() < deadline:
        focus_during, flinger_during = audio_snapshot("during")
        request_during, _ = focus_event_counts(focus_during, uid)
        tracks_during = active_audio_tracks(flinger_during, pid)
        if len(tracks_during) > len(before_tracks):
            audio_started = True
            track_count_during = len(tracks_during)
            break
        time.sleep(0.25)
    if not audio_started:
        raise TestFailure("manual sound button did not produce an active AudioFlinger track owned by the signed app")
    if "استنى الإنذار يخلص وجرب تاني" in " ".join(n.get("text", "") for n in ui_tree().iter("node")):
        raise TestFailure("manual sound button reported that the player was already busy")
    note("manual sound test started", True, f"SoundPool produced an active AudioFlinger track for PID {pid}; focus request delta={request_during - before_requests}")
    completion_deadline = time.time() + 8
    after_tracks = active_audio_tracks(flinger_during, pid)
    requests_after = abandons_after = 0
    focus_after = flinger_after = ""
    while time.time() < completion_deadline:
        focus_after, flinger_after = audio_snapshot("after")
        requests_after, abandons_after = focus_event_counts(focus_after, uid)
        after_tracks = active_audio_tracks(flinger_after, pid)
        if len(after_tracks) <= len(before_tracks):
            break
        time.sleep(0.25)
    track_completed = track_count_during > len(before_tracks) and len(after_tracks) <= len(before_tracks)
    if not track_completed:
        raise TestFailure("the signed app's AudioFlinger track did not return to its pre-test state after the clip interval")
    note("manual sound test completed", True, f"SoundPool track ended; audio focus requests/abandons changed {before_requests}/{before_abandons} -> {requests_after}/{abandons_after}")

    # Background/foreground and verify preference state again through both the file and UI.
    before_lifecycle = read_preferences()
    adb("shell", "input", "keyevent", "3")  # HOME
    time.sleep(1)
    if not app_pid():
        raise TestFailure("app process died when sent to the background")
    adb("shell", "am", "start", "-n", ACTIVITY, timeout=30)
    after_lifecycle = read_preferences()
    for _, key_suffix, _ in GROUPS:
        pref = f"sound_group_{key_suffix}"
        if after_lifecycle.get(pref, "true") != before_lifecycle.get(pref, "true"):
            raise TestFailure(f"sound preference {pref} changed across background/foreground")
    if after_lifecycle.get("proximity_alert_enabled") != "true" or after_lifecycle.get("proximity_alert_mode") != "both":
        raise TestFailure("proximity master/mode did not survive background/foreground")
    tree_after_resume = ui_tree()
    if not settings_panel_shown(tree_after_resume):
        open_settings_panel()
    for _, _, label in GROUPS:
        switch, _ = switch_for_label(label)
        if switch.get("checked", "false").lower() != "true":
            raise TestFailure(f"UI switch {label!r} lost its on state after background/foreground")
    note("background/foreground persistence", True, "all eight sound groups and proximity mode remained on/both after re-opening settings")

    before_rotation = read_preferences()
    adb("shell", "settings", "put", "system", "user_rotation", "3")
    if adb("shell", "settings", "get", "system", "user_rotation").strip() != "3":
        raise TestFailure("emulator did not accept the reverse-landscape rotation request")
    time.sleep(2)
    wait_for_text("الإعدادات والوضع", 15)
    if read_preferences() != before_rotation:
        raise TestFailure("a landscape rotation changed persisted app preferences")
    adb("shell", "settings", "put", "system", "user_rotation", "1")
    time.sleep(2)
    wait_for_text("الإعدادات والوضع", 15)
    note("rotation persistence", True, "reverse-landscape and return rotation requests left app state unchanged and the activity accessible")

    app_logs_and_crash_check("ui-phase")

    # The first AVD run used a neutral imagefile camera. A second boot supplies a pinned face image
    # to the front camera; app data persists because this boot does not wipe the AVD.
    stop_emulator()
    launch_emulator(f"imagefile:{FACE}", wipe=False)
    adb("logcat", "-c", check=False)
    adb("shell", "pm", "grant", PACKAGE, "android.permission.CAMERA", timeout=30)
    adb("shell", "monkey", "-p", PACKAGE, "1", timeout=30)
    danger_deadline = time.time() + 90
    danger_seen = False
    last_xml = ""
    while time.time() < danger_deadline:
        try:
            root = ui_tree()
            last_xml = ET.tostring(root, encoding="unicode")
            if any(n.get("text", "") == "خطر" for n in root.iter("node")):
                danger_seen = True
                break
        except TestFailure:
            pass
        time.sleep(1)
    if not danger_seen:
        screenshot("danger-not-reached.png")
        raise TestFailure("the face-image camera feed did not reach the signed app's danger screen within 90 seconds")
    danger_path = screenshot(f"danger-screen-candidate-{CANDIDATE_VERSION}.png")
    if "تشغيل إنذار القرب" in last_xml:
        raise TestFailure("danger screenshot was captured while settings remained open, not as the danger screen")
    note("danger screen", True, f"static ML Kit test-face feed reached visible Arabic خطر; captured real emulator screenshot {danger_path.name}")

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
