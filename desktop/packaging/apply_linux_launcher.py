#!/usr/bin/env python3

import hashlib
import shutil
import subprocess
import sys
from pathlib import Path

from PIL import Image, ImageDraw

DESKTOP = """[Desktop Entry]
Name=tvtp-node
Comment=TV Torrent Player home node
Exec=/opt/tvtp-node/bin/tvtp-node
Icon=/opt/tvtp-node/lib/tvtp-node.png
Terminal=false
Type=Application
Categories=Utility;
StartupWMClass=org-tvtorrentplayer-desktop-DesktopAppKt
"""

ICON_CACHE = (
    "if [ -x /usr/bin/gtk-update-icon-cache ]; then\n"
    "    gtk-update-icon-cache -q -t -f /usr/share/icons/hicolor || true\n"
    "fi\n"
)

WHITE = (255, 255, 255, 255)
BLACK = (0, 0, 0, 255)
CLEAR = (0, 0, 0, 0)


def rounded(size: int, radius: int) -> Image.Image:
    image = Image.new("RGBA", (size, size), CLEAR)
    draw = ImageDraw.Draw(image)
    draw.rounded_rectangle([0, 0, size - 1, size - 1], radius=radius, fill=WHITE)
    return image


def paint_triangle(image: Image.Image, top: int, left: int, widths: list[int]) -> None:
    pixels = image.load()
    for index, width in enumerate(widths):
        y = top + index
        for x in range(left, left + width):
            if pixels[x, y][3] > 0:
                pixels[x, y] = BLACK


def icon_24() -> Image.Image:

    image = rounded(24, radius=4)
    paint_triangle(image, 6, 6, [2, 4, 6, 8, 10, 12, 12, 10, 8, 6, 4, 2])
    return image


def themed_icons(resources: Path) -> dict[int, Image.Image]:
    icons = {
        16: Image.open(resources / "tray.png").convert("RGBA"),
        22: Image.open(resources / "tray-22.png").convert("RGBA"),
        24: icon_24(),
        32: Image.open(resources / "tray-32.png").convert("RGBA"),
    }
    source = Image.open(resources / "icon.png").convert("RGBA")
    for size in (48, 64, 128, 256, 512):
        icons[size] = source if size == source.width else source.resize((size, size), Image.Resampling.LANCZOS)
    return icons


def rewrite_maintainer(path: Path, after_line: str | None) -> None:
    text = path.read_text()
    if "gtk-update-icon-cache" in text:
        return
    if after_line and after_line in text:
        text = text.replace(after_line, after_line + ICON_CACHE, 1)
    else:
        text = text.replace("exit 0\n", ICON_CACHE + "exit 0\n", 1)
    path.write_text(text)


def md5sums(root: Path) -> None:
    lines = []
    for path in sorted(root.rglob("*")):
        if not path.is_file() or "DEBIAN" in path.relative_to(root).parts:
            continue
        digest = hashlib.md5(path.read_bytes()).hexdigest()
        lines.append(f"{digest}  {path.relative_to(root).as_posix()}")
    (root / "DEBIAN" / "md5sums").write_text("\n".join(lines) + "\n")


def install_service(work: Path) -> None:
    packaging = Path(__file__).resolve().parent
    node = packaging.parents[1] / "services/node"
    library = node / "build/install/tvtp-node/lib"
    if not (library / "tvtp-node-1.0.0.jar").is_file():
        raise RuntimeError("Run services/node/gradlew installDist from services/node first")
    app = work / "opt/tvtp-node"
    server = app / "lib/server"
    (server / "lib").mkdir(parents=True)
    (server / "config").mkdir()
    shutil.copyfile(node / "config/video-forum-ids.txt", server / "config/video-forum-ids.txt")
    for name in ("LICENSE", "NOTICE"):
        shutil.copyfile(node / "vendor/flow" / name, server / name)
    config = ["[Application]", "app.mainclass=tvtp.node.ApplicationKt"]
    for jar in sorted(library.glob("*.jar")):
        if not jar.is_file() or jar.is_symlink():
            raise ValueError("Invalid dependency")
        shutil.copyfile(jar, server / "lib" / jar.name)
        config.append(f"app.classpath=$APPDIR/../server/lib/{jar.name}")
    config += ["", "[JavaOptions]", "java-options=-Dfile.encoding=UTF-8"]
    (app / "lib/app/tvtp-service.cfg").write_text("\n".join(config) + "\n")
    shutil.copy(app / "bin/tvtp-node", app / "bin/tvtp-service")
    shutil.copyfile(packaging / "tvtp-server", app / "bin/tvtp-server")
    (app / "bin/tvtp-server").chmod(0o755)


def apply(deb: Path) -> None:
    resources = Path(__file__).resolve().parents[1] / "src" / "main" / "resources"
    work = deb.parent / "linux-launcher"
    if work.exists():
        shutil.rmtree(work)
    work.mkdir(parents=True)
    subprocess.run(["dpkg-deb", "--raw-extract", str(deb), str(work)], check=True)

    desktop = work / "opt" / "tvtp-node" / "lib" / "tvtp-node-tvtp-node.desktop"
    desktop.write_text(DESKTOP)
    desktop.chmod(0o644)

    for size, image in themed_icons(resources).items():
        folder = work / "usr" / "share" / "icons" / "hicolor" / f"{size}x{size}" / "apps"
        folder.mkdir(parents=True, exist_ok=True)
        target = folder / "tvtp-node.png"
        image.save(target)
        target.chmod(0o644)

    rewrite_maintainer(
        work / "DEBIAN" / "postinst",
        "xdg-desktop-menu install /opt/tvtp-node/lib/tvtp-node-tvtp-node.desktop\n",
    )
    rewrite_maintainer(work / "DEBIAN" / "postrm", None)
    install_service(work)
    control = work / "DEBIAN/control"
    contents = control.read_text().replace("Maintainer: TV Torrent Player <Unknown>",
                                         "Maintainer: vpntor <375474428+vpntor@users.noreply.github.com>")
    contents = "\n".join(row for row in contents.splitlines() if not row.startswith("Installed-Size:"))
    size = sum((p.stat().st_size + 1023) // 1024 for p in work.rglob("*")
               if p.is_file() and "DEBIAN" not in p.relative_to(work).parts)
    control.write_text(f"Installed-Size: {size}\n" + contents.rstrip() + "\n")
    md5sums(work)

    built = deb.with_suffix(".repacked.deb")
    build = ["dpkg-deb", "--root-owner-group", "--build", str(work), str(built)]
    subprocess.run(build, check=True)
    built.replace(deb)
    shutil.rmtree(work)


if __name__ == "__main__":
    apply(Path(sys.argv[1]))
