#!/usr/bin/env python3
"""Build hypercast-studio_1.0.0_all.deb Linux Desktop package."""
import pathlib
import shutil
import subprocess

ROOT = pathlib.Path(__file__).resolve().parent
REPO_ROOT = ROOT.parent
STAGE = ROOT / "pkg_stage"
OUT_DEB = REPO_ROOT.parent / "hypercast-studio_1.0.0_all.deb"

SVG_ICON = """<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 128 128">
  <rect width="128" height="128" rx="28" fill="#070a12"/>
  <circle cx="64" cy="64" r="44" fill="none" stroke="#22d3ee" stroke-width="8" stroke-dasharray="150 40"/>
  <circle cx="64" cy="64" r="28" fill="none" stroke="#ec4899" stroke-width="6" stroke-dasharray="95 30"/>
  <polygon points="55,46 86,64 55,82" fill="#f8fafc"/>
</svg>
"""

DESKTOP_ENTRY = """[Desktop Entry]
Version=1.0
Type=Application
Name=HyperCast Studio
Comment=1080p 60FPS WebRTC Phone Streaming & Multi-Touch Keymapper
Exec=/usr/bin/hypercast-studio
Icon=hypercast-studio
Terminal=false
Categories=Game;Utility;Network;
StartupNotify=true
"""

CONTROL_FILE = """Package: hypercast-studio
Version: 1.0.0
Section: utils
Priority: optional
Architecture: all
Depends: python3, python3-gi, gir1.2-gtk-3.0, gir1.2-webkit2-4.1 | gir1.2-webkit2-4.0
Maintainer: Israil Khan <ik7800239@gmail.com>
Description: HyperCast Studio - 1080p 60FPS WebRTC Android-to-PC Game Streaming & Keymapper
 Standalone GTK3 WebKit2 desktop client with local engine server, FPS Pointer Lock aim,
 simultaneous multi-touch keymapping, and ADB APK quick-installer.
"""


def main() -> int:
    if STAGE.exists():
        shutil.rmtree(STAGE)

    (STAGE / "DEBIAN").mkdir(parents=True)
    (STAGE / "usr" / "bin").mkdir(parents=True)
    app_lib = STAGE / "usr" / "lib" / "hypercast-studio"
    app_lib.mkdir(parents=True)
    (STAGE / "usr" / "share" / "applications").mkdir(parents=True)
    (STAGE / "usr" / "share" / "icons" / "hicolor" / "scalable" / "apps").mkdir(parents=True)

    (STAGE / "DEBIAN" / "control").write_text(CONTROL_FILE, encoding="utf-8")
    shutil.copy2(ROOT / "hypercast_desktop.py", app_lib / "hypercast_desktop.py")
    (app_lib / "hypercast_desktop.py").chmod(0o755)
    shutil.copytree(REPO_ROOT / "web", app_lib / "web")

    launcher = STAGE / "usr" / "bin" / "hypercast-studio"
    launcher.write_text("#!/usr/bin/env bash\nexec python3 /usr/lib/hypercast-studio/hypercast_desktop.py \"$@\"\n", encoding="utf-8")
    launcher.chmod(0o755)

    (STAGE / "usr" / "share" / "applications" / "hypercast-studio.desktop").write_text(DESKTOP_ENTRY, encoding="utf-8")
    (STAGE / "usr" / "share" / "icons" / "hicolor" / "scalable" / "apps" / "hypercast-studio.svg").write_text(SVG_ICON, encoding="utf-8")

    subprocess.run(["dpkg-deb", "--build", "--root-owner-group", str(STAGE), str(OUT_DEB)], check=True)
    shutil.rmtree(STAGE)
    print(f"BUILT_DEB_OK: {OUT_DEB} ({OUT_DEB.stat().st_size} bytes)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
