#!/usr/bin/env python3
"""HyperCast Studio Linux Desktop App (GTK3 WebKit2 + Local Server + ADB APK Installer)."""
from __future__ import annotations

import functools
import http.server
import os
import socketserver
import subprocess
import sys
import threading
from pathlib import Path

os.environ.setdefault("WEBKIT_DISABLE_COMPOSITING_MODE", "1")
os.environ.setdefault("WEBKIT_DISABLE_DMABUF_RENDERER", "1")

_APP_DIR = Path(__file__).resolve().parent
_WEB_DIR = _APP_DIR / "web"
_APK_CANDIDATES = (
    _APP_DIR / "HyperCast-Studio-v1.0.0.apk",
    Path("/home/israil/NEXT  GENEARATION/HyperCast-Studio/android/out/HyperCast-Studio-v1.0.0.apk"),
)


class _QuietHandler(http.server.SimpleHTTPRequestHandler):
    def log_message(self, *_a):
        pass


def _start_local_server() -> tuple[socketserver.TCPServer, int]:
    handler = functools.partial(_QuietHandler, directory=str(_WEB_DIR))
    srv = socketserver.ThreadingTCPServer(("127.0.0.1", 0), handler)
    srv.daemon_threads = True
    port = srv.server_address[1]
    threading.Thread(target=srv.serve_forever, daemon=True).start()
    return srv, port


def main() -> int:
    import gi
    for ver in ("4.1", "4.0"):
        try:
            gi.require_version("WebKit2", ver)
            break
        except Exception:
            continue
    gi.require_version("Gtk", "3.0")
    gi.require_version("Gdk", "3.0")
    from gi.repository import Gdk, GLib, Gtk, WebKit2

    srv, port = _start_local_server()
    local_url = f"http://127.0.0.1:{port}/"
    live_url = "https://hypercast-studio.vercel.app/"

    css = Gtk.CssProvider()
    css.load_from_data(b"""
    window, .hc-bar { background-color: #070a12; color: #f1f5f9; }
    button { background-color: #101727; color: #e2e8f0; border: 1px solid #1e3a5f; border-radius: 6px; padding: 4px 10px; }
    button:hover { background-color: #16243d; }
    button.accent { background-color: #22d3ee; color: #04101a; font-weight: bold; }
    """)
    Gtk.StyleContext.add_provider_for_screen(
        Gdk.Screen.get_default(), css, Gtk.STYLE_PROVIDER_PRIORITY_APPLICATION
    )

    win = Gtk.Window(title="HyperCast Studio — Desktop Gaming Console")
    win.set_default_size(1220, 780)
    win.set_position(Gtk.WindowPosition.CENTER)

    vbox = Gtk.Box(orientation=Gtk.Orientation.VERTICAL, spacing=0)
    bar = Gtk.Box(orientation=Gtk.Orientation.HORIZONTAL, spacing=6)
    bar.get_style_context().add_class("hc-bar")
    bar.set_margin_top(4)
    bar.set_margin_bottom(4)
    bar.set_margin_start(8)
    bar.set_margin_end(8)

    lbl = Gtk.Label()
    lbl.set_markup("<b>HyperCast Studio Desktop</b>")
    btn_local = Gtk.Button(label="Local Mode")
    btn_local.get_style_context().add_class("accent")
    btn_live = Gtk.Button(label="Online Vercel")
    btn_reload = Gtk.Button(label="Reload")
    btn_fs = Gtk.Button(label="Fullscreen (F11)")
    btn_adb = Gtk.Button(label="Install APK to Phone (USB ADB)")
    status_lbl = Gtk.Label(label=f"Local Engine Ready ({local_url})")
    status_lbl.set_xalign(1.0)

    bar.pack_start(lbl, False, False, 4)
    bar.pack_start(btn_local, False, False, 0)
    bar.pack_start(btn_live, False, False, 0)
    bar.pack_start(btn_reload, False, False, 0)
    bar.pack_start(btn_fs, False, False, 0)
    bar.pack_start(btn_adb, False, False, 0)
    bar.pack_end(status_lbl, True, True, 4)
    vbox.pack_start(bar, False, False, 0)

    wv = WebKit2.WebView()
    s = wv.get_settings()
    s.set_enable_javascript(True)
    s.set_enable_webgl(False)
    if hasattr(s, "set_enable_media"):
        s.set_enable_media(True)
    if hasattr(s, "set_enable_mediasource"):
        s.set_enable_mediasource(True)
    if hasattr(s, "set_media_playback_requires_user_gesture"):
        s.set_media_playback_requires_user_gesture(False)
    if hasattr(s, "set_enable_media_stream"):
        s.set_enable_media_stream(True)
    if hasattr(s, "set_enable_webrtc"):
        s.set_enable_webrtc(True)
    s.set_enable_smooth_scrolling(False)
    s.set_enable_page_cache(False)
    if hasattr(s, "set_hardware_acceleration_policy"):
        s.set_hardware_acceleration_policy(WebKit2.HardwareAccelerationPolicy.NEVER)
    vbox.pack_start(wv, True, True, 0)

    fs_state = {"fs": False}

    def toggle_fs(*_a):
        fs_state["fs"] = not fs_state["fs"]
        if fs_state["fs"]:
            win.fullscreen()
        else:
            win.unfullscreen()

    def on_key(_w, ev):
        if ev.keyval == Gdk.KEY_F11:
            toggle_fs()
            return True
        return False

    def install_apk_adb(*_a):
        apk = next((p for p in _APK_CANDIDATES if p.is_file()), None)
        if apk is None:
            status_lbl.set_text("APK not found locally.")
            return
        status_lbl.set_text("Installing APK via ADB...")
        def _bg():
            try:
                r = subprocess.run(["adb", "install", "-r", str(apk)], capture_output=True, text=True, timeout=60)
                msg = "APK Installed on Phone!" if r.returncode == 0 else (r.stderr or r.stdout or "Connect USB + Enable USB Debugging").strip()[:70]
            except Exception as exc:
                msg = f"ADB err: {exc}"
            GLib.idle_add(lambda: (status_lbl.set_text(msg), False)[1])
        threading.Thread(target=_bg, daemon=True).start()

    btn_local.connect("clicked", lambda *_: (wv.load_uri(local_url), status_lbl.set_text(f"Local ({local_url})")))
    btn_live.connect("clicked", lambda *_: (wv.load_uri(live_url), status_lbl.set_text("Online Vercel")))
    btn_reload.connect("clicked", lambda *_: wv.reload())
    btn_fs.connect("clicked", toggle_fs)
    btn_adb.connect("clicked", install_apk_adb)
    win.connect("key-press-event", on_key)
    win.connect("destroy", lambda *_: (srv.shutdown(), Gtk.main_quit()))

    win.add(vbox)
    win.show_all()
    wv.load_uri(local_url)
    Gtk.main()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
