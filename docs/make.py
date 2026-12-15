"""Writes docs/index.html from the list below: python3 docs/make.py. App sizes come from the APKs."""
import html, os, pathlib
H = pathlib.Path.home(); D = pathlib.Path(__file__).parent; R = "https://github.com/apotheon369-lang/sith-os/releases/latest/download/"; G = "https://github.com/apotheon369-lang/"
APPS = [  # id, name, file, source apk, Android, what it does, what it asks for, repo
 ("sanctum", "Sith Sanctum", "SITH-SANCTUM.apk", "sith-sanctum", "7", "Notes with boards and canvases. They are plain text files in your Documents folder, so they stay yours.", "Access to files, to keep your notes in Documents.", "sith-sanctum"),
 ("music", "Sith Music", "SITH-MUSIC.apk", "sith-music", "8", "Plays the MP3s on your phone, with a five band equalizer, bass boost and lock screen controls.", "Access to files, to find your music.", None),
 ("panels", "Sith Panels", "SITH-PANELS.apk", "sith-panels", "8", "A glowing edge you swipe from any app: pinned apps, torch, ad blocking DNS and quick switches.", "Display over other apps. A few switches also need a one-time setup with wireless debugging.", "sith-panels"),
 ("hub", "Sith Hub", "SITH-HUB.apk", "sith-hub", "7", "Photo editor. Tune a picture by hand. Editing by description needs its helper program and an AI account.", "Your photos, and internet for the AI part.", "sith-hub"),
 ("net", "SithNet", "SITHNET.apk", "sith-net", "7", "A small, quick web browser with bookmarks and quick links.", "Internet.", "sith-net"),
 ("legends", "Sith Legends", "Sith-Legends.apk", "sith-legends", "7", "Your people on one screen: call or text them from there.", "Contacts, calls and texts. It can read and send texts, so only allow it if you want that.", "sith-legends"),
 ("phantom", "Sith Phantom", "SITH-PHANTOM.apk", "sith-phantom", "7", "Taps Skip buttons for you and expands text shortcuts in any app.", "Accessibility access, which lets it see and tap what is on your screen.", "sith-phantom"),
 ("xray", "Sith X-Ray", "Sith-X-Ray.apk", "sith-xray", "7", "Copies text that can't be selected and dims the screen below its minimum. Freezing apps needs a rooted phone.", "Accessibility access, which lets it read what is on your screen.", "sith-xray")]
def size(p): n = os.path.getsize(H / p / "dist" / next(f for f in os.listdir(H / p / "dist") if f.endswith(".apk"))); return f"{n / 1e6:.1f} MB" if n > 9.5e5 else f"{round(n / 1000)} KB"
e = html.escape
rows = "".join(f'''
<li class="app" id="{i}"><img src="icons/{i}.png" alt="" width="84" height="84" loading="lazy"><div class="what"><h3>{e(n)}</h3><p>{e(w)}</p><p class="asks">Asks for: {e(a)}</p></div>
<div class="get"><a class="btn small" href="{R}{f}">Download<span class="vh"> {e(n)}</span></a><span class="meta">{size(p)}, Android {v} or newer</span>{f'<a class="src" href="{G}{g}">Source code<span class="vh"> of {e(n)}</span></a>' if g else ''}</div></li>''' for i, n, f, p, v, w, a, g in APPS)
ring = "".join(f'<a href="#{i}" draggable="false" aria-label="{e(n)}"><img src="icons/{"empire" if i == "top" else i}.png" alt="" width="104" height="104" draggable="false"></a>' for i, n in [("top", "Sith OS"), ("synthia", "Synthia")] + [(a[0], a[1]) for a in APPS])
page = (D / "page.html").read_text().replace("{{ROWS}}", rows).replace("{{RING}}", ring).replace("{{OS}}", R + "SITH-OS.apk").replace("{{ZIP}}", R + "SITH-APPS.zip").replace("{{SUMS}}", R + "SHA256SUMS.txt").replace("{{OSSIZE}}", size("sith-os")).replace("{{VER}}", os.environ.get("VNAME", "0.22"))
(D / "index.html").write_text(page); print(len(page), "bytes")
