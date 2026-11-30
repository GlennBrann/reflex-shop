#!/usr/bin/env python3
"""Records the README demo: the same CLI commands driving the iOS and Android apps at once.

What it does:
  1. Relaunches both apps fresh (empty cart) and waits until each debug socket answers.
  2. Starts screen recordings of the iOS simulator and the Android emulator.
  3. Sends each command in COMMANDS to BOTH apps, noting when it was sent and what each
     answered.
  4. Draws a terminal panel showing each command and both answers, marked "identical"
     when the two answers match exactly.
  5. Stitches terminal | iPhone | Android side by side into docs/images/demo.gif and
     docs/images/demo.mp4.

Needs: the iOS app installed on a booted simulator (make ios-run), the Android app on a
running emulator (make android-emulator android-run), ffmpeg, and Pillow.

Usage:  make demo                     (or: python3 scripts/record-demo.py [simulator-udid])
"""

import json
import os
import signal
import socket
import subprocess
import sys
import tempfile
import time
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "docs" / "images"
ADB = os.path.expanduser(os.environ.get("ADB", "~/Library/Android/sdk/platform-tools/adb"))
APP_ID = "dev.reflexarch.shop"
IOS_PORT, ANDROID_PORT = 9876, 9877

# The story the demo tells. Each command goes to both apps; the pause is the time on screen.
COMMANDS = [
    ("ls", 2.2),
    ('do selectProduct {"id":"hoodie"}', 2.4),
    ("do increment", 1.6),
    ("do increment", 1.6),
    ("do addToCart", 2.6),
    ('do selectTab {"tab":"cart"}', 2.6),
    ("do checkout", 2.8),
    ('do selectTab {"tab":"products"}', 1.8),
    ("do goBack", 2.0),
    ('do openURL {"url":"reflexshop://product/mug"}', 3.0),
]

PANEL_H = 660          # height of every panel in the final video, in pixels
TERM_W = 620           # terminal panel width
HEADER_H = 44          # label strip above the panels
FPS = 10

# Colours match the README's explainer pages.
BG = (16, 21, 42)
FG = (215, 220, 236)
DIM = (124, 134, 166)
KEY = (147, 168, 255)
OK = (139, 224, 164)
SWIFT = (255, 122, 86)
KOTLIN = (169, 139, 255)


def run(*args, check=True, **kwargs):
    return subprocess.run(args, check=check, text=True, capture_output=True, **kwargs)


# ---------------------------------------------------------------- talking to the apps

class AppSocket:
    """One line in, one JSON line out: the same protocol as `reflex --connect`."""

    def __init__(self, port):
        self.sock = socket.create_connection(("127.0.0.1", port), timeout=10)
        self.reader = self.sock.makefile("r", encoding="utf-8")

    def send(self, line):
        self.sock.sendall((line + "\n").encode("utf-8"))
        reply = self.reader.readline()
        if not reply:
            raise ConnectionError("the app closed the connection")
        return json.loads(reply)


def wait_until_answering(port, timeout=30):
    deadline = time.time() + timeout
    while time.time() < deadline:
        try:
            app = AppSocket(port)
            if app.send("help").get("ok"):
                return app
        except (OSError, ValueError, ConnectionError):
            pass
        time.sleep(0.3)
    sys.exit(f"No app answered on port {port}. Is it installed and running (Debug build)?")


def relaunch_fresh(udid):
    run(ADB, "shell", "am", "force-stop", APP_ID)
    run(ADB, "shell", "am", "start", "-W", "-n", f"{APP_ID}/.MainActivity", "--ez", "reset_state", "true")
    run(ADB, "forward", f"tcp:{ANDROID_PORT}", "tcp:9876")
    run("xcrun", "simctl", "launch", "--terminate-running-process", udid, APP_ID, "--reset-state")
    ios, android = wait_until_answering(IOS_PORT), wait_until_answering(ANDROID_PORT)
    # Wait for the catalog to load on both, so the demo starts on a full product list.
    for app in (ios, android):
        for _ in range(50):
            if not app.send("ls")["state"].get("isLoading"):
                break
            time.sleep(0.2)
    return ios, android


def summarize(reply):
    """One readable line for an answer: the screen, plus the state that matters there."""
    if not reply.get("ok"):
        return reply.get("error", "error")
    s, screen = reply.get("state", {}), reply.get("screen")
    if screen == "ProductList":
        return f"ProductList · {len(s.get('rows', []))} products"
    if screen == "ProductDetail":
        text = f"ProductDetail · {s['title']} · qty {s['quantity']}"
        return text + (f"\n{s['confirmation']}" if s.get("confirmation") else "")
    if screen == "Cart":
        if s.get("orderConfirmation"):
            return f"Cart · {s['orderConfirmation']}"
        return f"Cart · {s.get('itemCount', 0)} items · {s.get('total')}"
    return screen or "?"


# ---------------------------------------------------------------- recording

def record(udid, workdir):
    ios, android = relaunch_fresh(udid)
    ios_video, android_video = workdir / "ios.mov", workdir / "android.mp4"

    ios_rec = subprocess.Popen(
        ["xcrun", "simctl", "io", udid, "recordVideo", "--codec=h264", "--force", str(ios_video)],
        stderr=subprocess.PIPE, text=True,
    )
    # simctl prints "Recording started" once frames are really being captured.
    for line in ios_rec.stderr:
        if "Recording started" in line:
            break
    t0 = time.time()
    android_rec = subprocess.Popen([ADB, "shell", "screenrecord", "--bit-rate", "8000000", "/sdcard/reflex-demo.mp4"])
    android_start = time.time() - t0
    time.sleep(1.5)  # a moment on the starting screen

    events = []
    for command, pause in COMMANDS:
        sent = time.time() - t0
        a, b = ios.send(command), android.send(command)
        events.append({
            "t": sent,
            "command": command,
            "ios": summarize(a),
            "android": summarize(b),
            "identical": a == b,
        })
        time.sleep(pause)
    end = time.time() - t0

    run(ADB, "shell", "pkill", "-INT", "screenrecord", check=False)
    android_rec.wait(timeout=15)
    time.sleep(1)  # let screenrecord finish writing the file
    run(ADB, "pull", "/sdcard/reflex-demo.mp4", str(android_video))
    run(ADB, "shell", "rm", "/sdcard/reflex-demo.mp4", check=False)
    ios_rec.send_signal(signal.SIGINT)
    ios_rec.wait(timeout=15)
    return ios_video, android_video, android_start, events, end


# ---------------------------------------------------------------- drawing

def font(size, bold=False):
    for path in ("/System/Library/Fonts/SFNSMono.ttf", "/System/Library/Fonts/Menlo.ttc"):
        if os.path.exists(path):
            return ImageFont.truetype(path, size, index=1 if bold and path.endswith(".ttc") else 0)
    return ImageFont.load_default()


def terminal_frame(events, upto):
    """The terminal panel after the first `upto` commands. Newest at the bottom."""
    img = Image.new("RGB", (TERM_W, PANEL_H), BG)
    d = ImageDraw.Draw(img)
    mono, small = font(15), font(13)
    d.text((18, 14), "reflex CLI · one command, both apps", font=small, fill=DIM)

    # Each command becomes a block of rows: the command, one answer per app, and a verdict.
    rows = []
    for e in events[:upto]:
        rows.append(("command", "$ " + e["command"]))
        for label, colour, text in (("iOS", SWIFT, e["ios"]), ("Android", KOTLIN, e["android"])):
            first, *rest = text.split("\n")
            rows.append(("answer", label, colour, "→ " + first))
            rows += [("answer", "", colour, "  " + extra) for extra in rest]
        rows.append(("verdict", "✓ identical answers" if e["identical"] else "✗ answers differ",
                     OK if e["identical"] else SWIFT))
        rows.append(("gap",))

    line_h, y_top, y_bottom = 21, 44, PANEL_H - 14
    visible = rows[-((y_bottom - y_top) // line_h):]   # scroll: keep the newest rows
    y = y_top
    for row in visible:
        kind = row[0]
        if kind == "command":
            d.text((18, y), row[1], font=mono, fill=KEY)
        elif kind == "answer":
            _, label, colour, text = row
            d.text((30, y), label, font=small, fill=colour)
            d.text((102, y), text, font=small, fill=FG)
        elif kind == "verdict":
            d.text((30, y), row[1], font=small, fill=row[2])
        y += line_h if kind != "gap" else line_h // 2
    return img


def header_strip(width, ios_w, android_w):
    img = Image.new("RGB", (width, HEADER_H), BG)
    d = ImageDraw.Draw(img)
    f = font(15, bold=True)
    d.text((18, 13), "Terminal", font=f, fill=DIM)
    d.text((TERM_W + 14, 13), "iOS · SwiftUI", font=f, fill=SWIFT)
    d.text((TERM_W + ios_w + 14, 13), "Android · Compose", font=f, fill=KOTLIN)
    return img


def probe_size(video):
    out = run("ffprobe", "-v", "error", "-select_streams", "v:0", "-show_entries", "stream=width,height",
              "-of", "csv=p=0", str(video)).stdout.strip().split(",")
    return int(out[0]), int(out[1])


def compose(ios_video, android_video, android_start, events, end, workdir):
    # 1. The terminal as a video: one still per state, held until the next command.
    concat = workdir / "terminal.txt"
    times = [0.0] + [e["t"] + 0.35 for e in events] + [end + 1.0]   # answers appear just after sending
    with concat.open("w") as f:
        for i in range(len(times) - 1):
            frame = workdir / f"term-{i:02d}.png"
            terminal_frame(events, i).save(frame)
            f.write(f"file '{frame}'\nduration {times[i + 1] - times[i]:.3f}\n")
        f.write(f"file '{frame}'\n")
    terminal_video = workdir / "terminal.mp4"
    run("ffmpeg", "-y", "-f", "concat", "-safe", "0", "-i", str(concat), "-vf", f"fps={FPS},format=yuv420p",
        str(terminal_video))

    # 2. Device panels scaled to the same height; the header labels sit on top.
    iw, ih = probe_size(ios_video)
    aw, ah = probe_size(android_video)
    ios_w = round(PANEL_H * iw / ih / 2) * 2
    android_w = round(PANEL_H * aw / ah / 2) * 2
    width = TERM_W + ios_w + android_w
    header = workdir / "header.png"
    header_strip(width, ios_w, android_w).save(header)

    duration = end + 1.0
    graph = (
        f"[1:v]fps={FPS},scale={ios_w}:{PANEL_H},setpts=PTS-STARTPTS,trim=duration={duration}[ios];"
        f"[2:v]fps={FPS},scale={android_w}:{PANEL_H},setpts=PTS-STARTPTS,trim=duration={duration}[android];"
        f"[0:v]trim=duration={duration}[term];"
        f"[term][ios][android]hstack=inputs=3[row];"
        f"[3:v][row]vstack=inputs=2,fps={FPS}[out]"
    )
    mp4 = OUT / "demo.mp4"
    run("ffmpeg", "-y", "-i", str(terminal_video), "-i", str(ios_video),
        "-itsoffset", f"{android_start:.3f}", "-i", str(android_video), "-loop", "1", "-i", str(header),
        "-filter_complex", graph, "-map", "[out]", "-t", f"{duration:.3f}",
        "-c:v", "libx264", "-pix_fmt", "yuv420p", "-crf", "28", "-movflags", "+faststart", str(mp4))

    gif = OUT / "demo.gif"
    palette = workdir / "palette.png"
    run("ffmpeg", "-y", "-i", str(mp4), "-vf", "palettegen=max_colors=128:stats_mode=diff", str(palette))
    run("ffmpeg", "-y", "-i", str(mp4), "-i", str(palette),
        "-lavfi", "paletteuse=dither=bayer:bayer_scale=4:diff_mode=rectangle", str(gif))
    return mp4, gif


def main():
    udid = sys.argv[1] if len(sys.argv) > 1 else "booted"
    with tempfile.TemporaryDirectory() as tmp:
        workdir = Path(tmp)
        ios_video, android_video, android_start, events, end = record(udid, workdir)
        for e in events:
            print(f"{e['t']:5.1f}s  {e['command']:<48} {'identical' if e['identical'] else 'DIFFERENT'}")
        mp4, gif = compose(ios_video, android_video, android_start, events, end, workdir)
    for path in (gif, mp4):
        print(f"{path.relative_to(ROOT)}  {path.stat().st_size / 1_000_000:.1f} MB")


if __name__ == "__main__":
    main()
