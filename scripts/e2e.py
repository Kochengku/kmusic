#!/usr/bin/env python3
"""Black-box test of the installed release APK on an emulator or phone, through adb only.

    python3 scripts/e2e.py core|sources|youtube|studio|system

Each group is independent, so CI runs them on separate emulators at the same time.
Results, screenshots and logs go to e2e-out/<group>/.
"""
import json, math, os, re, struct, subprocess, sys, time, traceback, wave
import xml.etree.ElementTree as ET

PKG = "com.kmusic.app"
GROUP = sys.argv[1]
LIVE = os.environ.get("KMUSIC_LIVE_YOUTUBE") == "true"
JAMENDO = os.environ.get("KMUSIC_LIVE_JAMENDO") == "true"
TOP = "Trending Indonesia" if LIVE else "Trending global"  # the first section of the home page
SKIP = "skipped: "
OUT = f"e2e-out/{GROUP}"
os.makedirs(OUT, exist_ok=True)
results = []


def adb(*args, binary=False, timeout=60):
    r = subprocess.run(["adb", *args], capture_output=True, timeout=timeout)
    return r.stdout if binary else r.stdout.decode(errors="replace")


def sh(cmd, **kw):
    return adb("shell", cmd, **kw)


SDK = int(sh("getprop ro.build.version.sdk").strip())


def shot(name):
    with open(f"{OUT}/{name}.png", "wb") as f:
        f.write(adb("exec-out", "screencap", "-p", binary=True))


def nodes():
    for _ in range(4):
        sh("rm -f /sdcard/ui.xml; uiautomator dump /sdcard/ui.xml")
        xml = sh("cat /sdcard/ui.xml")
        if xml.startswith("<?xml"):
            out = []
            for n in ET.fromstring(xml).iter("node"):
                x1, y1, x2, y2 = map(int, re.findall(r"-?\d+", n.get("bounds")))
                if x2 > x1 and y2 > y1:
                    out.append((n.get("text") or "", n.get("content-desc") or "", (x1, y1, x2, y2), n.get("class"), n.get("checked")))
            frozen = next((n[0] for n in out if n[0].endswith("isn't responding")), None)
            button = next((n[2] for n in out if n[0] == "Wait"), None)
            if frozen and button and not frozen.startswith("Kmusic"):
                print("closed a dialog of the emulator:", frozen, flush=True)
                sh(f"input tap {(button[0] + button[2]) // 2} {(button[1] + button[3]) // 2}")
                time.sleep(2)
                continue
            return out
        time.sleep(1)
    return []


def find(label, exact=True, near_bottom=False):
    hits = [n for n in nodes() if any((s == label) if exact else (label.lower() in s.lower()) for s in n[:2])]
    if not hits:
        return None
    return max(hits, key=lambda n: n[2][1]) if near_bottom else hits[0]


def wait(label, seconds=25, **kw):
    end = time.time() + seconds
    while time.time() < end:
        n = find(label, **kw)
        if n:
            return n
        time.sleep(0.7)
    shot("missing_" + re.sub(r"\W+", "_", label)[:30])
    raise AssertionError(f'"{label}" not on screen; saw {[t or d for t, d, *_ in nodes() if t or d][:40]}')


def tap(label, **kw):
    x1, y1, x2, y2 = wait(label, **kw)[2]
    sh(f"input tap {(x1 + x2) // 2} {(y1 + y2) // 2}")
    time.sleep(1)


def size():
    w, h = map(int, re.findall(r"(\d+)x(\d+)", sh("wm size"))[-1])
    return w, h


def hide_keyboard():
    if "mInputShown=true" in sh("dumpsys input_method"):
        sh("input keyevent KEYCODE_BACK")
        time.sleep(1)


def swipe(up=0.45):
    w, h = size()
    sh(f"input swipe {w // 2} {int(h * 0.7)} {w // 2} {int(h * min(0.97, 0.7 - up))} 350")
    sh("cmd statusbar collapse")  # on a slow machine a swipe down can open the notifications
    time.sleep(0.8)


def scroll_to(label, tries=14, **kw):
    _, h = size()
    for _ in range(tries):
        n = find(label, **kw)
        if n and n[2][3] < h * (0.78 if find("Berikutnya") else 0.84):  # clear of the dock, which is lower without a song
            return n
        swipe()
    raise AssertionError(f'"{label}" not found by scrolling')


def tab(name):
    tap(name, near_bottom=True)


def session():
    """State, position and title of our media session as Android sees it."""
    text = sh("dumpsys media_session")
    part = text[text.find(f"package={PKG}"):] if f"package={PKG}" in text else ""
    state = re.search(r"state=PlaybackState \{state=(?:(\w+)\()?(\d+)\)?, position=(-?\d+).*?updated=(\d+)", part)
    title = re.search(r"description=(.*)", part)
    if not state:
        return None, 0, ""
    return int(state.group(2)), int(state.group(3)), (title.group(1).strip() if title else "")


def audible():
    """The audio system itself says one of our players is started."""
    uid = re.search(r"userId=(\d+)|uid[=:](\d+)", sh(f"dumpsys package {PKG}"))
    uid = uid.group(1) or uid.group(2)
    return any(f"/{uid}/" in line or f"u/pid:{uid}" in line for line in sh("dumpsys audio").splitlines() if "state:started" in line)


def wait_playing(seconds=40):
    end = time.time() + seconds
    while time.time() < end:
        if session()[0] == 3 and audible():
            return
        time.sleep(1)
    shot("not_playing")
    with open(f"{OUT}/not_playing.txt", "w") as f:
        f.write(sh("dumpsys audio") + adb("logcat", "-d", "--pid=" + sh(f"pidof {PKG}").strip(), timeout=120)[-60000:])
    raise AssertionError(f"not playing: session {session()}, audible {audible()}")


def state_is(value, seconds=10):
    end = time.time() + seconds
    while time.time() < end:
        if session()[0] == value:
            return True
        time.sleep(0.5)
    raise AssertionError(f"session state {session()} instead of {value}")


def media(key):
    """Press a media key the way a headset or the lock screen does."""
    sh(("media" if SDK < 29 else "cmd media_session") + " dispatch " + key)


def ensure_playing():
    start()
    if session()[0] != 3:
        tap("Putar", near_bottom=True)
    wait_playing()


def start():
    sh(f"am start -W -n {PKG}/.MainActivity")
    time.sleep(1)


def fresh(welcome=False):
    sh(f"am force-stop {PKG}")
    sh(f"pm clear {PKG}")
    start()
    wait("Mulai dengarkan", 40)
    if welcome:
        return
    tap("Mulai dengarkan")
    time.sleep(2)  # the welcome page is still leaving, and a tap would reach what lies below


def crashes():
    log = adb("logcat", "-d", "-b", "crash")
    frozen = [l for l in adb("logcat", "-d", "-b", "events").splitlines() if "am_anr" in l]
    return [l for l in log.splitlines() + frozen if PKG in l]


def first_song(seconds=40):
    """The menu button of the first song that is clear of the dock."""
    _, h = size()
    end = time.time() + seconds
    while time.time() < end:
        n = next((n for n in nodes() if n[1].startswith("Pilihan untuk") and n[2][3] < h * 0.78), None)
        if n:
            return n
        hide_keyboard()  # it can come late, and a swipe over it types
        swipe(0.25)
    raise AssertionError(f"no song on screen; saw {[t or d for t, d, *_ in nodes() if t or d][:40]}")


def tap_song(row):
    b = row[2]
    sh(f"input tap {b[0] - 300} {(b[1] + b[3]) // 2}")


def search(query):
    tab("Cari")
    for _ in range(8):  # the field scrolls away with the results
        if any(n[3] == "android.widget.EditText" for n in nodes()):
            break
        swipe(-0.25)
    if find("Hapus teks"):
        tap("Hapus teks")
    box = next(n for n in nodes() if n[3] == "android.widget.EditText")[2]
    sh(f"input tap {(box[0] + box[2]) // 2} {(box[1] + box[3]) // 2}")
    time.sleep(1)
    sh(f"input text '{query.replace(' ', '%s')}'")
    sh("input keyevent 66")
    time.sleep(2)
    # A key event, unlike a finger, gives the field its focus back, and with it the keyboard.
    if "mInputShown=true" in sh("dumpsys input_method"):
        sh("input keyevent KEYCODE_BACK")
        time.sleep(1)


def lyrics_looked_up():
    for _ in range(20):
        if not find("Mencari lirik"):
            break
        time.sleep(1)


def change_song(way):
    old = session()[2]
    media(way)
    for _ in range(20):
        time.sleep(1)
        if session()[2] not in ("", old):
            time.sleep(2)
            lyrics_looked_up()
            return
    raise AssertionError(f"{way}: still {old}")


def lyrics_by_tapping():
    ensure_playing()
    title = next(n for n in nodes() if n[1] == "Berikutnya")[2]
    sh(f"input tap {title[0] - 400} {(title[1] + title[3]) // 2}")
    wait("Tutup pemutar")
    media("pause")  # typing is slow here, and the song must not run out before its lines are timed
    w, h = size()
    songs = 1
    for _ in range(12):
        if find("Tambah lirik"):
            break
        if find("Ubah"):
            if songs == 5:
                shot("lyrics")
                sh("input keyevent KEYCODE_BACK")
                return "five songs already have lyrics from the open collection"
            songs += 1
            change_song("next")
            continue
        sh(f"input swipe {w // 2} {int(h * 0.86)} {w // 2} {int(h * 0.55)} 400")
        time.sleep(1)
        lyrics_looked_up()
    tap("Tambah lirik")
    wait("Tempel lirik di sini")
    type_lines("Tempel lirik di sini", "Baris satu", "Baris dua")
    hide_keyboard()  # only when it is there: Back would close the editor otherwise
    # The song may end while its words are being typed. They stay, and belong to the song they were typed for.
    change_song("next")
    assert find("dua", exact=False), "the next song threw the typed words away"
    tap("Simpan")
    time.sleep(2)
    assert not find("dua", exact=False), "the words went to the wrong song"
    change_song("previous")
    wait("Cocokkan waktu", 15)
    media("play"); wait_playing()
    tap("Cocokkan waktu")
    wait("Baris ini mulai"); time.sleep(2)
    tap("Baris ini mulai"); time.sleep(2); tap("Baris ini mulai")
    time.sleep(2)
    if not find("dua", exact=False):
        swipe(0.2)
    # The keyboard may "correct" a word, so only the end of the line is certain.
    assert not find("Cocokkan waktu") and find("dua", exact=False), "the tapped times were not saved"
    shot("lyrics")
    sh("input keyevent KEYCODE_BACK")
    return "words kept while the song changed, two lines timed by tapping"


def test(fn):
    begin = time.time()
    adb("logcat", "-b", "crash", "-b", "events", "-c")
    try:
        note = fn() or ""
        assert not crashes(), "crash: " + " | ".join(crashes()[:4])
        ok = True
    except Exception as e:  # noqa: BLE001 - one failed test must not stop the others
        ok, note = False, f"{type(e).__name__}: {e}"
        if not isinstance(e, AssertionError):
            traceback.print_exc()
        shot("FAIL_" + fn.__name__)
        with open(f"{OUT}/FAIL_{fn.__name__}.log", "w") as f:
            log = adb("logcat", "-d", timeout=120).splitlines()
            ours = [l for l in log if re.search(r" (Kmusic|chromium|AndroidRuntime|cr_\w+) *:|ANR in", l)]
            # A process that the system ended leaves no crash behind, only its reason here.
            ended = sh(f"dumpsys activity exit-info {PKG}; dumpsys meminfo {PKG}; cat /proc/meminfo") + adb("logcat", "-d", "-b", "crash", "-b", "events", timeout=120)[-60000:]
            f.write("\n".join(ours[-300:] + ["=" * 40] + log[-1500:] + ["=" * 40, ended]))
        if find("isn't responding", exact=False):
            adb("root")
            time.sleep(2)
            adb("wait-for-device")
            adb("pull", "/data/anr", f"{OUT}/anr_{fn.__name__}")
        # The next test starts from the app's own first page, whatever this one left behind.
        sh(f"input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard; cmd statusbar collapse; am force-stop com.google.android.documentsui; am force-stop com.android.documentsui; am force-stop {PKG}")
        start()
    results.append(dict(test=fn.__name__, ok=ok, note=str(note)[:900], seconds=round(time.time() - begin)))
    print(("PASS " if ok else "FAIL ") + fn.__name__, note, flush=True)


# core: start, home, playback in the background, controls, playlist, restore

def launch_cold():
    fresh()
    wait(TOP, 40, exact=False)
    shot("home_top")
    sh(f"am force-stop {PKG}")
    times = []
    for _ in range(3):
        sh("sleep 1")
        times.append(int(re.search(r"TotalTime: (\d+)", sh(f"am start -W -n {PKG}/.MainActivity")).group(1)))
        sh(f"am force-stop {PKG}")
    start()
    return f"cold start {sorted(times)[1]} ms (median of 3)"


def home_sections_have_real_music():
    seen, want = set(), ["Indie Indonesia", "Trending global", "Rilisan baru", "Artis populer", "Playlist populer", "Jelajahi musik", "Belum banyak didengar", "Rilisan netlabel Indonesia"]
    for i in range(18):
        seen |= {t for t, *_ in nodes()} & set(want)
        if len(seen) == len(want):
            break
        shot(f"home_{i}")
        swipe()
    assert len(seen) == len(want), f"missing {set(want) - seen}"
    return f"{len(seen)} sections"


def play_from_home_and_background():
    tab("Beranda")
    for _ in range(40):
        if find("Mau dengar apa?"):
            break
        swipe(-0.25)
    scroll_to("Trending global")
    tap_song(first_song())
    wait_playing()
    title = session()[2]
    shot("mini_player")
    sh("input keyevent KEYCODE_HOME")
    time.sleep(6)
    state_is(3)
    assert audible(), "silent after leaving the app"
    fg = sh(f"dumpsys activity services {PKG}")
    assert "isForeground=true" in fg, "service is not in the foreground"
    return title


def pause_button():
    """uiautomator only reads a still screen, and the system's media panel moves; without animations it holds still."""
    sh("settings put global animator_duration_scale 0")
    try:
        return next((n for n in nodes() if re.search(r"^(pause|jeda)", n[1], re.I)), None)
    finally:
        sh("settings put global animator_duration_scale 1")


def screen_off():
    sh("locksettings set-disabled false")
    sh("input keyevent KEYCODE_SLEEP")
    time.sleep(15)
    assert "Awake" not in re.search(r"mWakefulness=(\w+)", sh("dumpsys power")).group(1), "screen still on"
    state_is(3)
    assert audible(), "silent with the screen off"
    sh("input keyevent KEYCODE_WAKEUP")
    time.sleep(3)
    locked = re.search(r"(mShowingLockscreen|isStatusBarKeyguard|mKeyguardShowing|showing)=true", sh("dumpsys window policy; dumpsys window"))
    shot("lock_screen")
    assert locked, "the lock screen never appeared"
    press_pause((0.857, 0.371) if SDK > 26 else (0.62, 0.388))
    media("play")
    state_is(3)
    sh("wm dismiss-keyguard")
    time.sleep(2)
    return "still playing after 15 s with the screen off; the pause button on the lock screen works"


def press_pause(spot):
    """Presses the pause button of the system's music panel. uiautomator often cannot read that moving panel;
    the button is then pressed where a pixel_4 screen draws it. Only a real pause passes."""
    w, h = size()
    button = pause_button()
    x, y = ((button[2][0] + button[2][2]) // 2, (button[2][1] + button[2][3]) // 2) if button else (int(w * spot[0]), int(h * spot[1]))
    sh(f"input tap {x} {y}")
    state_is(2)


def notification_controls():
    ensure_playing()
    sh("input keyevent KEYCODE_HOME")
    time.sleep(2)
    note = sh("dumpsys notification --noredact")
    mine = note[note.find(f"pkg={PKG}"):][:6000]
    assert "MediaStyle" in mine or "mediaSession" in mine, "no media notification"
    sh("cmd statusbar expand-notifications")
    time.sleep(2)
    button = pause_button()
    if not button:
        w, h = size()
        sh(f"input swipe {w // 2} 5 {w // 2} {int(h * 0.7)} 400")
        time.sleep(2)
        button = pause_button()
    shot("notification")
    press_pause((0.857, 0.839) if SDK > 26 else (0.207, 0.268))
    sh("cmd statusbar collapse")
    first = session()[2]
    media("play")
    state_is(3)
    media("next")
    time.sleep(4)
    second = session()[2]
    assert second != first, "next did not change the song"
    media("previous")
    time.sleep(3)
    return f"the pause button in the shade works; next: {second[:60]}"


def audio_focus():
    if SDK < 28:
        return SKIP + "this Android has no shell command to start a call-like interruption"
    ensure_playing()
    adb("emu", "gsm", "call", "5551234")
    # A busy emulator needs a while before the phone rings; without a pause the state stays 3 and the test fails.
    end = time.time() + 25
    while (during := session()[0]) == 3 and time.time() < end:
        time.sleep(1)
    focus = re.findall(r"-- pack: (\S+).*?-- gain: (\S+)", sh("dumpsys audio"))
    adb("emu", "gsm", "cancel", "5551234")
    assert during == 2, f"kept playing during a phone call (state {during}, audio focus {focus})"
    time.sleep(6)
    after = session()[0]
    if after != 3:
        media("play")
        state_is(3)
    return "paused for the call" + (", resumed by itself" if after == 3 else ", did not resume by itself")


def now_playing_and_queue():
    ensure_playing()
    tap("Jeda", near_bottom=True)
    tap("Putar", near_bottom=True)
    title = next(n for n in nodes() if n[1] == "Berikutnya")[2]
    sh(f"input tap {title[0] - 400} {(title[1] + title[3]) // 2}")
    wait("Tutup pemutar")
    time.sleep(1)
    shot("now_playing")
    tap("Acak"); wait("Matikan acak"); tap("Matikan acak")
    tap("Ulangi semua"); wait("Ulangi satu lagu"); tap("Ulangi satu lagu"); tap("Matikan ulangi")
    tap("Suka"); wait("Batal suka")
    tap("Antrean")
    wait("Kosongkan")
    down = next(n for n in nodes() if n[1].startswith("Turunkan"))
    sh(f"input tap {(down[2][0] + down[2][2]) // 2} {(down[2][1] + down[2][3]) // 2}")
    time.sleep(1)
    shot("queue")
    sh("input keyevent KEYCODE_BACK")
    time.sleep(1)
    tap("Tutup pemutar")


def playlist():
    tab("Koleksi")
    wait("Disukai")
    assert find("Pilihan untuk", exact=False), "liked song is not in the library"
    tap("Pilihan untuk", exact=False)
    tap("Tambah ke playlist"); tap("Playlist baru"); time.sleep(1)
    box = next(n for n in nodes() if n[3] == "android.widget.EditText")[2]
    sh(f"input tap {(box[0] + box[2]) // 2} {(box[1] + box[3]) // 2}; input text Malam")
    tap("Simpan")
    time.sleep(1)
    tap("Playlist"); wait("Malam"); wait("1 lagu", exact=False)
    shot("playlists")
    tap("Malam"); wait("Putar semua"); shot("playlist")
    tap("Kembali")


def restore_after_kill():
    ensure_playing()
    before = session()[2]
    media("pause")
    time.sleep(2)
    position = session()[1]
    sh("input keyevent KEYCODE_HOME")
    time.sleep(1)
    sh(f"am force-stop {PKG}")
    start()
    wait("Putar", 15, near_bottom=True)
    tap("Putar", near_bottom=True)
    wait_playing()
    after = session()
    assert after[2] == before, f"{before} became {after[2]}"
    assert after[1] >= position - 1500, f"position {position} became {after[1]}"
    return f"same song, from {position // 1000} s"


def recents_and_recommendations():
    time.sleep(8)
    tab("Beranda")
    for _ in range(9):
        swipe(-0.25)
    wait("Baru diputar")
    shot("home_recent")
    scroll_to("Untukmu")
    shot("home_foryou")


def rests_when_idle():
    """Without music a still page must not be drawn again and again: that heats the phone."""
    fresh()
    wait(TOP, 40, exact=False)
    time.sleep(15)  # covers arrive, the opening movement ends
    sh(f"dumpsys gfxinfo {PKG} reset")
    time.sleep(10)
    frames = int(re.search(r"Total frames rendered: (\d+)", sh(f"dumpsys gfxinfo {PKG}")).group(1))
    assert frames < 40, f"{frames} frames in 10 s without music"
    return f"{frames} frames in 10 s without music"


def memory_and_cpu():
    ensure_playing()
    def pss():
        m = re.search(r"TOTAL PSS:\s+(\d+)|TOTAL\s+(\d+)", sh(f"dumpsys meminfo {PKG}"))
        return int(m.group(1) or m.group(2)) // 1024
    front = pss()
    sh("input keyevent KEYCODE_HOME")
    time.sleep(5)
    pid = sh(f"pidof {PKG}").strip()
    def ticks():
        f = sh(f"cat /proc/{pid}/stat").rsplit(")", 1)[1].split()
        return int(f[11]) + int(f[12])
    a = ticks(); time.sleep(20); b = ticks()
    back = pss()
    assert audible(), "the music stopped"
    cpu = (b - a) / 100 / 20 * 100
    start()
    assert front < 400, f"{front} MB in front"
    return f"memory {front} MB in front, {back} MB in the background; background CPU {cpu:.1f}% of one core while playing"


# sources: search and stream each one, errors, offline, slow network, YouTube

def chip(label):
    """Pick a source filter; the row of chips scrolls sideways."""
    for direction in (1, -1):
        for _ in range(5):
            n = find(label)
            w, _h = size()
            if n and n[2][1] < _h * 0.45 and n[2][2] <= w:
                sh(f"input tap {(n[2][0] + n[2][2]) // 2} {(n[2][1] + n[2][3]) // 2}")
                time.sleep(1.5)
                return
            row = next((m for m in nodes() if m[0] in ("Audius", "Internet Archive", "Wikimedia Commons", "Openverse", "Jamendo", "Lagu populer")), None)
            assert row, "the filters are not on screen"
            y = (row[2][1] + row[2][3]) // 2
            a, b = (0.8, 0.3) if direction > 0 else (0.3, 0.8)
            sh(f"input swipe {int(w * a)} {y} {int(w * b)} {y} 300")
            time.sleep(1)
    raise AssertionError(f"no filter {label}")


def stream(source, query):
    def run():
        search(query)
        chip(source)
        time.sleep(8)
        if find("membatasi permintaan", exact=False) and not find("Pilihan untuk", exact=False):
            shot("limited_" + source.split()[0].lower())
            chip("Semua")
            return SKIP + f"{source} refuses the shared address of this test machine; the app says so"
        row = first_song()
        shot("search_" + source.split()[0].lower())
        old = session()[2]
        tap_song(row)
        end = time.time() + 15
        while session()[2] == old and time.time() < end:
            time.sleep(0.5)
        wait_playing()
        p = session()[1]
        time.sleep(5)
        wait_playing()
        for _ in range(3):
            swipe(-0.25)
        chip("Semua")
        return f"{session()[2][:70]}"
    run.__name__ = "stream_" + source.lower().replace(" ", "_")
    return run


def unified_search():
    search("piano")
    time.sleep(8)
    seen = set()
    for _ in range(5):
        for t, *_ in nodes():
            for s in ("Audius", "Internet Archive", "Wikimedia Commons", "Openverse"):
                if t.endswith("· " + s):
                    seen.add(s)
        swipe()
    shot("search_all")
    for _ in range(8):
        swipe(-0.25)
    assert len(seen) >= 3, f"only {seen}"
    return ", ".join(sorted(seen))


def archive_album():
    tab("Beranda")
    n = scroll_to("Indie Indonesia")[2]
    if n[1] > size()[1] * 0.45:  # the covers below the title must be clear of the dock
        swipe(0.3)
        n = find("Indie Indonesia")[2]
    sh(f"input tap 250 {n[3] + 350}")
    wait("Putar semua", 30)
    time.sleep(3)
    shot("album")
    count = int(re.match(r"(\d+) lagu", find(" lagu · ", exact=False)[0]).group(1))
    tap("Putar semua")
    wait_playing()
    first = session()[2]
    tap("Acak")
    time.sleep(3)
    heard = {session()[2]}
    for _ in range(min(count, 12) - 1):
        media("next")
        time.sleep(2)
        heard.add(session()[2])
    assert len(heard) == min(count, 12), f"shuffle reached {len(heard)} of {count} songs"
    tap("Kembali")
    return f"{first[:60]}; shuffle reached {len(heard)} of {count} songs without a repeat"


def jamendo():
    """With the owner's ID in the app nobody is asked for one and its songs play; without it a wrong ID is explained."""
    tab("Pengaturan")
    if JAMENDO:
        scroll_to("Jamendo")
        swipe(0.2)
        assert not find("Client ID Jamendo"), "users are still asked for an ID"
        return stream("Jamendo", "acoustic")()
    scroll_to("Client ID Jamendo")
    tap("Client ID Jamendo")
    box = next(n for n in nodes() if n[3] == "android.widget.EditText")[2]
    sh(f"input tap {(box[0] + box[2]) // 2} {(box[1] + box[3]) // 2}; input text salah123")
    tap("Simpan")
    search("piano")
    time.sleep(8)
    assert not find("Jamendo: ", exact=False), "one broken source shouts while others have songs"
    chip("Jamendo")
    wait("Jamendo: ", 25, exact=False)
    said = find("Jamendo: ", exact=False)[0]
    shot("source_error")
    chip("Semua")
    scroll_to("Lagu")  # the songs of the other sources, below the popular ones
    return said


def area_shades():
    """Different brightness levels in the player's place; an empty player has one."""
    raw = adb("exec-out", "screencap", binary=True)
    w, h = int.from_bytes(raw[0:4], "little"), int.from_bytes(raw[4:8], "little")
    head = len(raw) - w * h * 4
    top = find("Kecilkan pemutar")[2][3] + 20
    top += w // 6  # the video stands in the middle of the square of the cover
    return len({raw[head + (y * w + x) * 4 + 1] for y in range(top, top + w * 9 // 16 - 40, 6) for x in range(20, w - 20, 6)})


def youtube_asks_first():
    fresh(welcome=True)
    time.sleep(3)
    shot("welcome")
    assert find("Ketentuan") and find("Lanjut tanpa lagu populer"), "the terms are not on the first page"
    tap("Lanjut tanpa lagu populer")
    wait("Trending global", 40)  # sections that arrive later would push the card away
    scroll_to("Jelajahi lagu populer"); tap("Jelajahi lagu populer")
    wait("Setuju dan lanjutkan")
    shot("youtube_consent")
    tap("Setuju dan lanjutkan")
    wait("Pencarian lagu populer belum aktif" if not LIVE else "Trending Indonesia")
    tap("Kembali")
    return "the first page asks; without a yes nothing is loaded from YouTube"


def youtube_live():
    if not LIVE:
        return SKIP + "no KMUSIC_YOUTUBE_KEY in this build"
    fresh()
    notes = []
    wait("Trending Indonesia", 40)
    time.sleep(3)
    shot("youtube_home")
    scroll_to("Jelajahi lagu populer"); tap("Jelajahi lagu populer")
    for _ in range(15):
        if any(re.fullmatch(r"Lagu \d+:\d\d", t) for t, *_ in nodes()):
            break
        time.sleep(2)
    time.sleep(3)
    shot("youtube_trending")
    tap("Kembali")
    # Searches are few per day and shared with the users of the app, so the song itself is opened by its link.
    search("coldplay")
    chip("Lagu populer")
    time.sleep(9)
    shot("youtube_search")
    rows = [n for n in nodes() if re.fullmatch(r"Lagu \d+:\d\d", n[0])]
    spent = find("Pencarian lagu populer kembali", exact=False)  # then the other sources are shown by themselves
    assert rows or spent, "no songs found"
    named = [t or d for t, d, *_ in nodes() if "youtube" in (t + d).lower()]
    assert not named, f"the name still shows: {named}"
    notes.append(f"coldplay: {len(rows)} on screen" if rows else "no searches left today, and the page says so")
    chip("Semua")
    search("https://youtu.be/f4vc35pJPEE")  # Kangen by Dewa, from the record company
    notes.append(song_with_cover(wait("Putar")[2]))
    return "; ".join(notes)


def youtube_own_file():
    """A song of YouTube, and its file on the phone: without tags, and shorter than the video. Its sound has to get into the video by itself."""
    fresh()
    with wave.open("lagu.wav", "wb") as f:
        f.setparams((1, 2, 8000, 0, "NONE", ""))
        f.writeframes(b"".join(struct.pack("<h", int(12000 * math.sin(i / 3))) for i in range(8000)) * 331)  # the video lasts 5:51
    sh("mkdir -p /sdcard/Download")
    adb("push", "lagu.wav", "/sdcard/Download/Dewa_19_-_Kangen.wav", timeout=120)
    sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/Dewa_19_-_Kangen.wav")
    time.sleep(3)
    tab("Koleksi"); tap("File lokal"); tap("Pilih file")
    pick_file("kangen")
    wait("Dewa_19_-_Kangen", 15)
    search("https://youtu.be/f4vc35pJPEE")
    tap("Putar")
    open_player()
    wait("Pakai di Studio"); tap("Pakai di Studio")
    wait("Pratinjau desain Video Lirik", 30)
    tap("Tutup pemutar")
    step("Simpan")
    wait("dengan suara lagunya", 60, exact=False)
    shot("youtube_own_file")
    took = export("Video MP4", 400)
    adb("pull", sorted(saved_files("Video MP4"))[-1], f"{OUT}/own_file.mp4", timeout=120)
    heard = subprocess.run(["ffmpeg", "-i", f"{OUT}/own_file.mp4", "-af", "volumedetect", "-f", "null", "-"], capture_output=True, text=True).stderr
    loud = re.search(r"max_volume: (-?[\d.]+) dB", heard)
    assert loud and float(loud.group(1)) > -20, f"the file is not in the video: {heard[-400:]}"
    return f"the file was found by itself and is heard in the video, made in {took:.0f} s"


def open_player():
    """A free spot: beside the close button of the large card, on the title of the bar."""
    for _ in range(4):  # bar and card change places when YouTube refuses, sometimes between looking and tapping
        shut, after = wait("Tutup pemutar")[2], wait("Berikutnya")[2]
        bar = abs(shut[1] - after[1]) < 60
        sh(f"input tap {shut[0] - (380 if bar else 60)} {(shut[1] + shut[3]) // 2}")
        time.sleep(2)
        if find("Kecilkan pemutar"):
            return
    wait("Kecilkan pemutar")


def song_with_cover(row):
    """The page of a song: cover, lyrics, small bar, and its rhythm in Studio. YouTube may refuse this machine, so the sound is not checked."""
    w, h = size()
    sh(f"input tap {(row[0] + row[2]) // 2} {(row[1] + row[3]) // 2}")
    # YouTube takes this machine for a robot after a moment, and then the cover steps aside. Until then it is there.
    time.sleep(1.4)
    shot("youtube_cover")
    sh("input tap 75 144")
    time.sleep(0.6)
    shot("youtube_cover_bar")
    open_player()
    time.sleep(3)
    shot("youtube_open")
    for _ in range(8):
        if find("Lirik"):
            break
        sh(f"input swipe {w // 2} {int(h * 0.9)} {w // 2} {int(h * 0.62)} 400")
        time.sleep(1)
    sh(f"input swipe {w // 2} {int(h * 0.9)} {w // 2} {int(h * 0.62)} 400")
    for _ in range(20):
        if not find("Mencari lirik"):
            break
        time.sleep(2)
    for _ in range(4):
        if find("Ubah"):
            break
        sh(f"input swipe {w // 2} {int(h * 0.64)} {w // 2} {int(h * 0.74)} 500")
        time.sleep(1)
    shot("youtube_lyrics")
    assert find("Ubah"), "no lyrics were found"
    timed = not find("Cocokkan waktu")
    tap("Kecilkan pemutar")
    time.sleep(1)
    shot("youtube_bar")
    open_player()
    wait("Pakai di Studio"); tap("Pakai di Studio")
    wait("Pratinjau desain Video Lirik", 30)
    tap("Tutup pemutar")
    shot("youtube_studio")
    step("Lagu")
    wait("Lagu dikenali", 40, exact=False)
    # No photo was chosen: cover and lyrics alone make the video. Its sound is a file of the user, and the preview plays the same.
    with wave.open("suarauji.wav", "wb") as f:
        f.setparams((1, 2, 8000, 0, "NONE", ""))
        f.writeframes(b"".join(struct.pack("<h", int(12000 * math.sin(i / 3))) for i in range(8000)) * 360)
    adb("push", "suarauji.wav", "/sdcard/Download/suarauji.wav")
    sh("am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Download/suarauji.wav")
    step("Simpan")
    tap("Video MP4")
    scroll_to("Pilih file lagu"); tap("Pilih file lagu")
    pick_file("suarauji")
    wait("dengan suara lagunya", 40, exact=False)
    shot("youtube_sound")
    for _ in range(8):
        if find("Dengarkan dengan lagunya"):
            break
        swipe(-0.2)
    tap("Dengarkan dengan lagunya")
    time.sleep(4)
    assert session()[0] == 3, "the preview is silent"
    tap("Hentikan lagu")
    export("Video MP4", 400)
    adb("pull", sorted(saved_files("Video MP4"))[-1], f"{OUT}/lyric_video.mp4", timeout=120)
    assert b"mp4a" in open(f"{OUT}/lyric_video.mp4", "rb").read(), "the video has no sound"
    # Any picture will do as the photo; around it the cover of the record has to appear.
    sh("screencap -p /sdcard/Pictures/foto.png; am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/foto.png")
    time.sleep(4)
    kind("Album melayang")
    for _ in range(4):  # the button stands beside the title, above the kinds
        if find("Pilih foto"):
            break
        swipe(-0.3)
    tap("Pilih foto")
    pick_file("foto")
    time.sleep(2)
    shot("youtube_frame")
    tab("Cari")
    return f"lyrics found, {'timed' if timed else 'without times'}; Studio knows the song"


def youtube_foreground_only():
    search("https://youtu.be/aqz-KE-bpKQ")
    tap("Putar")
    time.sleep(1)
    if find("Setuju dan lanjutkan"):
        tap("Setuju dan lanjutkan")
    wait("Buka di sumbernya")
    time.sleep(12)
    shot("youtube")
    assert session()[0] != 3, "our own player kept going under the video"
    w, _ = size()
    box = find("Buka di sumbernya")[2]
    middle = find("Kecilkan pemutar")[2][3] + int(w * 0.46)
    sh(f"input tap {w // 2} {middle}")
    time.sleep(10)
    shot("youtube_playing")
    started = audible()
    shades = area_shades()
    says = [t or d for t, d, b, *_ in nodes() if (t or d) and 150 < b[1] < box[1] and b[3] - b[1] < 700 and t != "YouTube"][:8]
    reports = re.findall(r"YouTube player \w+ -?\d+", adb("logcat", "-d", "-s", "Kmusic"))[-6:]
    assert not [e for e in reports if e.endswith(" 153")], "YouTube does not know who is asking"
    assert shades > 8, f"the player area is blank ({shades} shades)"
    # Small card: stays while moving through the app, and is the same player, not a new one.
    loads = lambda: len(re.findall(r"YouTube page", adb("logcat", "-d", "-s", "Kmusic")))
    before = loads()
    tap("Kecilkan pemutar")
    time.sleep(1)
    for name in ("Koleksi", "Studio", "Beranda"):
        tab(name)
        assert find("Tutup pemutar"), f"the player is gone on {name}"
    time.sleep(2)
    shot("youtube_small")
    assert before == loads() == 1, f"the player was loaded again: {before}, {loads()}"
    open_player()
    sh("input keyevent KEYCODE_HOME")
    time.sleep(3)
    sh("input keyevent KEYCODE_SLEEP")
    time.sleep(3)
    assert not audible(), "the video kept playing with the screen off"
    sh("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard")
    start()
    tap("Kecilkan pemutar"); tap("Tutup pemutar")
    assert not find("Tutup pemutar"), "the player did not close"
    return ("video sound started, stopped with the screen" if started else "player visible, no sound started; silent with the screen off") + f"; on screen: {says}; player: {reports}"


def slow_network():
    adb("emu", "network", "speed", "edge")
    adb("emu", "network", "delay", "edge")
    try:
        search("ambient")
        first_song(70)
        return "results arrive at EDGE speed"
    finally:
        adb("emu", "network", "speed", "full")
        adb("emu", "network", "delay", "none")


def comes_back_online():
    """Opened without a connection, the page must fill itself once there is one."""
    sh("svc wifi disable; svc data disable")
    try:
        time.sleep(4)
        fresh()
        wait("Musik belum bisa dimuat", 30)
    finally:
        sh("svc wifi enable; svc data enable")
    wait(TOP, 75)
    scroll_to("Trending global")
    return "the home page filled itself"


def offline():
    sh("svc wifi disable; svc data disable")
    time.sleep(4)
    try:
        sh(f"am force-stop {PKG}")
        start()
        time.sleep(6)
        shot("offline_home")
        cached = bool(find(TOP))
        search("zzkataunik")
        wait("Tidak ada koneksi internet", 20, exact=False)
        shot("offline_search")
    finally:
        sh("svc wifi enable; svc data enable")
        time.sleep(8)
    tap("Coba lagi", seconds=5)
    return f"message shown; home from cache: {cached}"


# system: island, theme, rotation, settings, local files

def play_something():
    fresh()
    tab("Cari")
    search("lofi")
    tap_song(first_song())
    wait_playing()


def island_window():
    text = sh("dumpsys window windows")
    m = re.search(r"Window #\d+ Window\{[^}]*KmusicIsland\}.*?(?=Window #|\Z)", text, re.S)
    if not m:
        return None
    f = re.search(r"(?:frame=|mFrame=)\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]", m.group(0))
    return tuple(map(int, f.groups())) if f else (0, 0, 0, 0)


def island_permission_is_explained():
    play_something()
    tab("Pengaturan")
    scroll_to("Tampilkan di atas aplikasi lain")
    tap("Tampilkan di atas aplikasi lain")
    wait("Izin tampil di atas aplikasi lain")
    shot("island_explain")
    tap("Nanti saja")
    sh("input keyevent KEYCODE_HOME")
    time.sleep(3)
    assert island_window() is None, "pill without permission"
    state_is(3)
    return "explained first; without permission only the notification stays"


def island_mini_and_expanded():
    ensure_playing()
    tab("Pengaturan")
    scroll_to("Tampilkan di atas aplikasi lain")
    tap("Tampilkan di atas aplikasi lain")
    tap("Buka pengaturan izin")
    time.sleep(2)
    shot("island_permission")
    sh(f"appops set {PKG} SYSTEM_ALERT_WINDOW allow")
    for _ in range(3):
        if PKG in sh("dumpsys activity activities | grep -E 'mResumedActivity|ResumedActivity:'"):
            break
        sh("input keyevent KEYCODE_BACK")
        time.sleep(1.5)
    time.sleep(1)
    sh("input keyevent KEYCODE_HOME")
    time.sleep(3)
    mini = island_window()
    assert mini, "no pill after leaving the app"
    shot("island_mini")
    sh(f"input tap {(mini[0] + mini[2]) // 2} {(mini[1] + mini[3]) // 2}")
    time.sleep(1.5)
    full = island_window()
    shot("island_full")
    assert full[2] - full[0] > (mini[2] - mini[0]) * 1.3, f"did not grow: {mini} {full}"
    before = session()[2]
    y = full[3] - int((full[3] - full[1]) * 0.2)
    w = full[2] - full[0]
    # The four controls are spread evenly over the pill.
    sh(f"input tap {full[0] + int(w * 0.385)} {y}")
    state_is(2)
    shot("island_paused")
    sh(f"input tap {full[0] + int(w * 0.385)} {y}")
    state_is(3)
    sh(f"input tap {full[0] + int(w * 0.62)} {y}")
    time.sleep(4)
    assert session()[2] != before, "next on the pill did nothing"
    time.sleep(8)
    small = island_window()
    assert small[2] - small[0] == mini[2] - mini[0], "did not shrink by itself"
    return f"mini {mini[2] - mini[0]}x{mini[3] - mini[1]} px, expanded {w}x{full[3] - full[1]} px, play, pause and next work"


def island_opens_app_and_hides():
    mini = island_window()
    sh(f"input tap {(mini[0] + mini[2]) // 2} {(mini[1] + mini[3]) // 2}")
    time.sleep(1.5)
    full = island_window()
    sh(f"input tap {full[0] + (full[2] - full[0]) // 3} {full[1] + (full[3] - full[1]) // 4}")
    time.sleep(3)
    assert PKG in sh("dumpsys activity activities | grep -E 'mResumedActivity|ResumedActivity:'"), "tap did not open Kmusic"
    assert island_window() is None, "pill still there inside the app"
    sh("input keyevent KEYCODE_HOME")
    time.sleep(3)
    assert island_window(), "pill did not come back"
    sh("input keyevent KEYCODE_SLEEP")
    time.sleep(3)
    gone = island_window() is None
    sh("input keyevent KEYCODE_WAKEUP; wm dismiss-keyguard")
    time.sleep(3)
    assert gone, "pill kept while the screen is off"
    media("pause")
    time.sleep(24)
    assert island_window() is None, "pill stays long after pausing"
    return "opens the app, hides inside it, with the screen off and 20 s after pausing"


def pixel():
    """Brightness of the page background, left edge at mid height."""
    raw = adb("exec-out", "screencap", binary=True)
    w, h = int.from_bytes(raw[0:4], "little"), int.from_bytes(raw[4:8], "little")
    head = len(raw) - w * h * 4
    i = head + (h // 2 * w + 6) * 4
    return sum(raw[i:i + 3]) // 3


def themes():
    start()
    tab("Pengaturan")
    for _ in range(10):
        swipe(-0.25)
    tap("Terang"); light = pixel(); shot("theme_light")
    tap("Gelap"); dark = pixel(); shot("theme_dark")
    tap("Ikuti sistem")
    sh("cmd uimode night no"); time.sleep(2); sys_light = pixel()
    sh("cmd uimode night yes"); time.sleep(2); sys_dark = pixel()
    assert light > 200 > 60 > dark, (light, dark)
    if SDK >= 29:
        assert sys_light > 200 > 60 > sys_dark, (sys_light, sys_dark)
    sh("cmd uimode night no"); time.sleep(1)
    tab("Beranda"); time.sleep(4); shot("home_light")
    sh("cmd uimode night yes")
    return f"brightness light {light}, dark {dark}, system {sys_light} and {sys_dark}"


def rotation():
    ensure_playing()
    sh("settings put system accelerometer_rotation 0; settings put system user_rotation 1")
    time.sleep(3)
    try:
        for t in ("Beranda", "Cari", "Koleksi", "Studio", "Pengaturan"):
            tab(t)
            time.sleep(1)
            shot("landscape_" + t.lower())
        n = next(x for x in nodes() if x[1] == "Berikutnya")[2]
        sh(f"input tap {n[0] - 300} {(n[1] + n[3]) // 2}")
        wait("Tutup pemutar")
        time.sleep(1)
        shot("landscape_player")
    finally:
        sh("settings put system user_rotation 0")
    time.sleep(3)
    wait("Tutup pemutar")
    tap("Tutup pemutar")
    return "all five tabs and the open player survive turning"


def settings_and_cache():
    tab("Pengaturan")
    scroll_to("Hemat baterai"); tap("Hemat baterai"); time.sleep(1); shot("battery_saver")
    scroll_to("Hapus cache"); before = find("tidak ikut terhapus", exact=False)[0]
    tap("Hapus cache"); time.sleep(3)
    after = find("tidak ikut terhapus", exact=False)[0]
    assert before != after, before
    scroll_to("Kebijakan privasi"); tap("Kebijakan privasi"); wait("Tidak ada data yang kami terima"); tap("Kembali")
    scroll_to("Lisensi sumber terbuka"); tap("Lisensi sumber terbuka"); wait("Apache License 2.0"); tap("Kembali")
    return f"{before.split('. ')[0]} to {after.split('. ')[0]}"


def large_text():
    sh("settings put system font_scale 1.5")
    time.sleep(2)
    start()
    try:
        for t in ("Beranda", "Koleksi", "Pengaturan"):
            tab(t); time.sleep(1.5); shot("font_" + t.lower())
    finally:
        sh("settings put system font_scale 1.0")
        time.sleep(2)


# studio

def saved_files(kind):
    ext, folder = {"Video MP4": ("mp4", "Movies"), "Foto Live": ("MP.jpg", "Pictures")}.get(kind, (kind.lower(), "Pictures"))
    return set(sh(f"ls /sdcard/{folder}/Kmusic/*.{ext} 2>/dev/null").split())


def pick_file(name, attempts=3):
    """The system file or photo picker looks different on every Android version."""
    time.sleep(3)
    shot("picker")
    for _ in range(attempts):
        # Only the file name itself: the button beside it is called "Preview the file ..." and opens another app.
        n = next((m for m in nodes() if name in m[0].lower()), None)
        if n:
            break
        thumb = next((m for m in nodes() if re.search(r"photo taken|foto diambil|image/|\.png|\.jpg", m[1] + m[0], re.I)), None)
        if thumb:
            n = thumb
            break
        if find("Show roots"):  # "Recent" can stay empty; the folder itself never does
            tap("Show roots")
            tap("Downloads", near_bottom=True)
        time.sleep(2)
    assert n, f"picker shows {[t or d for t, d, *_ in nodes()][:30]}"
    b = n[2]
    sh(f"input tap {(b[0] + b[2]) // 2} {(b[1] + b[3]) // 2}")
    time.sleep(2)
    for done in ("Add", "Done", "Open", "Select", "ADD", "OPEN"):
        d = find(done, exact=False) if find("Studio", near_bottom=True) is None and find("Koleksi", near_bottom=True) is None else None
        if d:
            b = d[2]
            sh(f"input tap {(b[0] + b[2]) // 2} {(b[1] + b[3]) // 2}")
            time.sleep(2)
            break


def local_file():
    note = play_file("ketukan.mp3", "Ketukan Uji")
    return note + ("; made louder" if "Louder by" in sh("logcat -d -s Kmusic") else "; not made louder")


def local_ogg():
    """Wikimedia Commons serves Ogg Vorbis; this checks the format without depending on that site."""
    return play_file("nada.ogg", "Nada Ogg")


def play_file(name, title):
    fresh()
    sh("input keyevent KEYCODE_HOME")  # the media scanner needs the processor more than our page does
    sh("mkdir -p /sdcard/Download /sdcard/Pictures")
    adb("push", f"e2e-in/{name}", f"/sdcard/Download/{name}")
    adb("push", "e2e-in/foto.jpg", "/sdcard/Pictures/foto.jpg")
    for f in (f"Download/{name}", "Pictures/foto.jpg"):
        assert "No such" not in sh(f"ls /sdcard/{f} 2>&1"), f"{f} did not arrive"
        sh(f"am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/{f}")
    sh("content call --uri content://media/ --method scan_volume --arg external_primary")
    time.sleep(5)
    start()
    tab("Koleksi"); tap("File lokal"); tap("Pilih file")
    pick_file(name.split(".")[0])
    wait(title, 15)
    shot("local")
    tap("Putar semua")
    wait_playing()
    return session()[2]


def step(name):
    """Opens one tab of the editor; the tabs stand below the preview."""
    for _ in range(24):
        pause = find("Jeda animasi") or find("Putar animasi")
        n = find(name) if pause else None
        if n and n[2][3] < size()[1] * 0.74:
            break
        swipe(0.2 if pause or find("Pratinjau desain", exact=False) else -0.3)
    else:
        raise AssertionError(f"tab {name} not found")
    tap(name)
    time.sleep(1)


def kind(name):
    """What to make stands at the top of the page."""
    for _ in range(14):
        if find(name):
            break
        swipe(-0.3)
    tap(name)
    time.sleep(1)


def show_preview():
    for _ in range(14):
        if find("Jeda animasi") and find("Foto dan lagu"):
            break
        swipe(-0.3)
    time.sleep(1)


def studio_open():
    tab("Studio")
    tap("Foto dan lagu")
    tap("Pilih fotomu")
    pick_file("foto")
    wait("Pratinjau desain", 20, exact=False)
    step("Lagu")
    scroll_to("Pakai yang sedang diputar"); tap("Pakai yang sedang diputar")
    wait("Bergerak mengikuti lagu asli", 40)
    shot("studio_ready")
    return "photo opened, song analysed"


def type_lines(field, *lines):
    tap(field)
    time.sleep(1)
    for i, line in enumerate(lines):
        if i:
            sh("input keyevent KEYCODE_ENTER")
        sh(f"input text '{line.replace(' ', '%s')}'")
    time.sleep(1)


def studio_lyrics():
    step("Lirik")
    scroll_to("Lirik bagian ini")
    type_lines("Lirik bagian ini", "Malam ini kita menyanyi", "Sampai pagi datang")
    hide_keyboard()
    scroll_to("Karaoke"); tap("Karaoke")
    step("Tampilan")
    scroll_to("Hitam putih"); tap("Hitam putih")
    show_preview()
    shot("studio_lyrics")
    export("PNG")
    adb("pull", sorted(saved_files("PNG"))[-1], f"{OUT}/lyrics.png", timeout=120)
    step("Lirik")
    scroll_to("Tampilkan lirik"); tap("Tampilkan lirik")
    assert not find("Karaoke"), "lyrics are off but their styles are still there"
    show_preview()
    shot("studio_without_lyrics")
    step("Tampilan")
    scroll_to("Asli"); tap("Asli")
    return "typed lines are on the picture and can be switched off"


def studio_typing():
    """Nothing typed may get lost, however fast. Digits, because the keyboard corrects words."""
    step("Lirik")
    scroll_to("Lirik bagian ini")
    lines = [f"{i}1234 56789 12345 67890 {i}" for i in range(8)]
    type_lines("Lirik bagian ini", *lines)
    time.sleep(2)
    has = next((n[0] for n in nodes() if n[3] == "android.widget.EditText" and "1234" in n[0]), "")
    shot("studio_typing")
    hide_keyboard()
    want = "\n".join(lines)
    assert has == want, f"{len(has)} of {len(want)} characters arrived: {has!r}"
    return f"{len(want)} characters typed at once, all there"


def studio_lyric_look():
    """Size and colour of the words, counted on the saved picture."""
    def pink():
        export("PNG")
        adb("pull", sorted(saved_files("PNG"))[-1], f"{OUT}/lyric_look.png", timeout=120)
        raw = subprocess.run(["ffmpeg", "-v", "error", "-i", f"{OUT}/lyric_look.png", "-f", "rawvideo", "-pix_fmt", "rgb24", "-"], capture_output=True).stdout
        return sum(1 for r, g, b in zip(raw[::3], raw[1::3], raw[2::3]) if r > 235 and 70 < g < 115 and 115 < b < 160)
    def open_look():
        step("Lirik")
        scroll_to("Per baris"); tap("Per baris")
        scroll_to("Warna lirik")
    open_look()
    white = pink()
    open_look()
    scroll_to("Merah muda"); tap("Merah muda")
    wait("Merah muda, dipilih", 5)
    small = pink()
    open_look()
    for _ in range(6):
        bar = next((n[2] for n in nodes() if n[1] == "Ukuran lirik"), None)
        if bar:
            break
        swipe(-0.15)
    y = (bar[1] + bar[3]) // 2
    sh(f"input swipe {(bar[0] + bar[2]) // 2} {y} {size()[0] - 8} {y} 800")
    time.sleep(1)
    shot("lyric_look_controls")
    large = pink()
    assert small > white + 1_000, f"the words did not take the colour: {white}, {small}"
    assert large > small * 1.3, f"the words did not grow: {small}, {large}"
    return f"pink pixels: {white} in white, {small} in pink, {large} at the largest size"


def studio_typing_many():
    """The first line typed into an empty field, where the page below it changes as well, again and again."""
    tab("Studio")
    scroll_to("Pakai yang sedang diputar"); tap("Pakai yang sedang diputar")
    wait("Pratinjau desain Video Lirik", 30)
    step("Lirik")
    scroll_to("Lirik bagian ini")
    tap("Lirik bagian ini")
    lost = []
    for i in range(30):
        want = f"{i % 10}1234 56789 12345 67890"
        sh(f"input text '{want.replace(' ', '%s')}'")
        time.sleep(0.6)
        has = next((n[0] for n in nodes() if n[3] == "android.widget.EditText"), "")
        if has != want:
            lost.append(has)
        sh("input keycombination 113 29; input keyevent KEYCODE_DEL")  # Ctrl+A
        time.sleep(0.4)
    assert not lost, f"letters lost in {len(lost)} of 30: {lost[:6]}"
    return "typed 30 times, nothing lost"


def studio_typing_again():
    tap("Lirik bagian ini" if find("Lirik bagian ini") else "Lirik")
    sh("input keycombination 113 29; input keyevent KEYCODE_DEL")  # Ctrl+A
    time.sleep(1)
    hide_keyboard()
    return studio_typing()


def templates_1():
    return save_templates(["Spotify Inspired", "Dark Glass", "Neon Music", "Liquid Glass", "Piringan Hitam"])


def templates_2():
    return save_templates(["Retro Music", "Minimalist", "3D Album Frame", "Cinematic Music"])


def studio_song():
    tab("Studio")
    scroll_to("Pakai yang sedang diputar"); tap("Pakai yang sedang diputar")
    wait("Pratinjau desain Video Lirik", 30)
    return "the song alone is enough"


def studio_whole_song():
    """The clip lasts as long as the song, with its sound."""
    step("Lagu")
    scroll_to("Bagian lagu")
    w, _ = size()
    for _ in range(6):
        n = find("Sampai lagu selesai")
        if n and n[2][2] < w:
            break
        y = find("30 detik") or find("15 detik") or find("20 detik")
        sh(f"input swipe {int(w * 0.85)} {(y[2][1] + y[2][3]) // 2} {int(w * 0.35)} {(y[2][1] + y[2][3]) // 2} 700")
        time.sleep(1)
    tap("Sampai lagu selesai")
    wait("sampai 1:00", 10, exact=False)
    # The song is a little over a minute, so the clip began half a minute in; the slider takes it to the front.
    b = wait("Mulai bagian lagu")[2]
    # A drag from the middle: near the edge Android takes the touch for its back gesture.
    y = (b[1] + b[3]) // 2
    sh(f"input swipe {(b[0] + b[2]) // 2} {y} 8 {y} 800")
    time.sleep(10)
    assert any(re.match(r"0:0\d sampai 1:00", n[0]) for n in nodes()), [n[0] for n in nodes()][:30]
    shot("whole_song")
    took = export("Video MP4", 1000)
    adb("pull", sorted(saved_files("Video MP4"))[-1], f"{OUT}/whole.mp4", timeout=120)
    info = json.loads(subprocess.run(["ffprobe", "-v", "error", "-show_entries", "stream=codec_name,duration", "-of", "json", f"{OUT}/whole.mp4"], capture_output=True, text=True).stdout)["streams"]
    long = {s["codec_name"]: float(s["duration"]) for s in info}
    assert 50 < long["h264"] < 61 and abs(long["h264"] - long["aac"]) < 0.5, long
    return f"{long}, made in {took:.0f} s; memory {memory()} MB"


def studio_themes():
    """The lyric video needs no photo; here the song has to bring everything."""
    tab("Studio")
    scroll_to("Pakai yang sedang diputar"); tap("Pakai yang sedang diputar")
    wait("Pratinjau desain Video Lirik", 30)
    scroll_to("Dengarkan dengan lagunya"); tap("Dengarkan dengan lagunya")
    time.sleep(3)
    wait("Hentikan lagu")
    assert session()[0] == 3, "the song does not play along"
    shot("studio_together")
    tap("Hentikan lagu")
    step("Lagu")
    scroll_to("Judul lagu")
    wait("Bergerak mengikuti lagu asli", 40)
    step("Lirik")
    scroll_to("Lirik bagian ini")
    type_lines("Lirik bagian ini", "Malam ini kita menyanyi", "Sampai pagi datang", "Jangan pulang dulu")
    hide_keyboard()
    made = save_templates(["Kartu Lirik"])
    step("Gaya")
    tap("Video Lirik")
    return made + "; " + save_templates(["Senja", "Kaca Bening", "Warna Album", "Hitam Pekat", "Putih Bersih", "Neon", "Kaset Retro", "Merah Muda", "Hutan", "Laut", "Kopi Pagi", "Panggung Merah"], "Tema")


def save_templates(names, head="Bingkai"):
    w, h = size()
    made = 0
    for name in names:
        step("Gaya")
        for _ in range(20):
            n = find(head)
            if n and n[2][3] < h * 0.72:
                break
            swipe(0.2)
        for i in range(24):  # to the end of the row, then back
            n = find(name)
            if n and n[2][0] > 0 and n[2][2] < w:
                break
            y = find(head)[2][3] + 90
            a, b = (0.85, 0.35) if i < 12 else (0.35, 0.85)
            sh(f"input swipe {int(w * a)} {y} {int(w * b)} {y} 700")
            time.sleep(0.8)
        tap(name)
        before = saved_files("PNG")
        export("PNG")
        assert len(saved_files("PNG")) == len(before) + 1, f"{name}: no file"
        made += 1
    os.makedirs(f"{OUT}/png", exist_ok=True)
    adb("pull", "/sdcard/Pictures/Kmusic/.", f"{OUT}/png", timeout=120)
    return f"{made} templates saved as PNG"


def export(kind, seconds=30):
    if not find("Simpan ke galeri"):
        step("Simpan")
    scroll_to("Simpan ke galeri", tries=16)
    before = saved_files(kind)
    tap(kind)
    begin = time.time()
    tap("Simpan ke galeri")
    while time.time() - begin < seconds:
        if len(saved_files(kind)) > len(before):
            time.sleep(1)
            return time.time() - begin
        time.sleep(0.7)
    shot("export_stuck")
    raise AssertionError(f"no {kind} after {seconds} s")


def studio_jpg_and_mp4():
    export("JPG")
    took = export("Video MP4", 400)
    shot("exported")
    path = sorted(saved_files("Video MP4"))[-1]
    adb("pull", path, f"{OUT}/video.mp4", timeout=120)
    info = json.loads(subprocess.run(
        ["ffprobe", "-v", "error", "-count_frames", "-select_streams", "v", "-show_entries", "stream=codec_name,width,height,nb_read_frames,duration", "-of", "json", f"{OUT}/video.mp4"],
        capture_output=True, text=True).stdout)["streams"][0]
    assert info["codec_name"] == "h264" and info["width"] == 1080 and int(info["nb_read_frames"]) >= 440, info
    assert 14.5 < float(info["duration"]) < 15.5, info
    heard = subprocess.run(["ffmpeg", "-i", f"{OUT}/video.mp4", "-af", "volumedetect", "-f", "null", "-"], capture_output=True, text=True).stderr
    loud = re.search(r"max_volume: (-?[\d.]+) dB", heard)
    assert "Audio: aac" in heard and loud and float(loud.group(1)) > -20, f"the song is not in the video: {heard[-600:]}"
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", f"{OUT}/video.mp4", "-vf", "fps=1,scale=240:-1,tile=8x1", "-frames:v", "1", f"{OUT}/video_frames.png"])
    return f"{info['width']}x{info['height']}, {info['nb_read_frames']} frames, {float(info['duration']):.2f} s, sound up to {loud.group(1)} dB, made in {took:.0f} s"


def put_picture(name):
    adb("push", f"e2e-in/{name}", f"/sdcard/Pictures/{name}")
    # The picker shows the newest first and has no names, so this one has to be the newest.
    sh(f"touch /sdcard/Pictures/{name}; am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/{name}")
    time.sleep(3)


def studio_albums():
    """A picture of the user's own in one of the places, in the frame with albums around the photo."""
    put_picture("album1.jpg")
    kind("Album melayang")
    step("Gaya")
    scroll_to("3D Dikelilingi Album"); tap("3D Dikelilingi Album")
    scroll_to("Album 2"); tap("Album 2")
    tap("Unggah foto dari HP")
    pick_file("album1")
    wait("Judul di kartu", 15)
    shot("albums_own")
    tap("Selesai")
    show_preview()
    shot("albums")
    export("PNG")
    adb("pull", sorted(saved_files("PNG"))[-1], f"{OUT}/albums.png", timeout=120)
    return "own picture stands beside the photo"


def memory():
    """Megabytes of the app in front."""
    return int(re.search(r"TOTAL PSS:\s+(\d+)", sh(f"dumpsys meminfo {PKG}")).group(1)) // 1024


def studio_floating():
    """Cards with found albums hang in the photo, and the person in it stands before them."""
    put_picture("orang.png")
    kind("Album melayang")
    tap("Pilih foto")
    pick_file("orang")
    step("Gaya")
    for place, query in (("Album 2", "hindia"), ("Album 3", "feast peradaban"), ("Album 4", "dewa 19")):
        scroll_to(place); tap(place)
        type_lines("Cari lagu atau album", query)
        sh("input keyevent KEYCODE_ENTER")
        time.sleep(1)
        first = None
        for _ in range(20):
            # Below the upload button the answers begin; the first one is enough.
            edge = wait("Unggah foto dari HP")[2][3]
            first = next((n for n in nodes() if n[0] and n[2][1] > edge), None)
            if first:
                break
            time.sleep(1)
        assert first, f"no album for {query}"
        shot("albums_found")
        b = first[2]
        sh(f"input tap {(b[0] + b[2]) // 2} {(b[1] + b[3]) // 2}")
        time.sleep(3)
        assert not find(place), f"{place} is still empty"
    scroll_to("Ikut ketukan lagu"); tap("Ikut ketukan lagu")
    wait("tanpa ketukan", exact=False)
    scroll_to("Orang di depan album")
    wait("Orang di fotomu berdiri", 30, exact=False)
    shot("floating_style")
    show_preview()
    shot("floating")
    # The preview draws all the time; what it takes must not grow.
    used = [memory()]
    for _ in range(3):
        time.sleep(20)
        used.append(memory())
    assert max(used) < 450 and used[-1] - used[0] < 80, f"memory grows: {used} MB"
    export("PNG")
    adb("pull", sorted(saved_files("PNG"))[-1], f"{OUT}/floating_still.png", timeout=120)
    export("Video MP4", 500)
    adb("pull", sorted(saved_files("Video MP4"))[-1], f"{OUT}/floating.mp4", timeout=120)
    return f"three albums found, beat off, person in front, saved as PNG and MP4; memory {used} MB"


def studio_boxes():
    """Boxes can be added, removed, dragged in the preview and dressed differently."""
    step("Gaya")
    scroll_to("Tambah"); tap("Tambah")
    wait("Album 5")
    scroll_to("Hapus kotak"); tap("Hapus kotak")
    assert not find("Album 5"), "the box is still there"
    show_preview()
    shot("boxes_before")
    x1, y1, x2, y2 = wait("Pratinjau desain", exact=False)[2]
    at = lambda x, y: f"{int(x1 + (x2 - x1) * x)} {int(y1 + (y2 - y1) * y)}"
    sh(f"input swipe {at(0.8, 0.36)} {at(0.5, 0.2)} 900")
    time.sleep(1)
    shot("boxes_dragged")
    note = save_templates(["Sampul tebal", "Polaroid", "Kaca", "Piringan hitam", "CD", "Neon"], head="Gaya kotak")
    step("Gaya")
    scroll_to("Melingkar"); tap("Melingkar")
    scroll_to("Rapatkan potongan")
    shot("boxes_person")
    show_preview()
    shot("boxes_ring")
    return note.replace("templates", "box styles")


def studio_live_photo():
    """One file that exiftool, which knows Google's and Samsung's formats, reads as a photo with a video."""
    took = export("Foto Live", 400)
    shot("live")
    path = sorted(saved_files("Foto Live"))[-1]
    adb("pull", path, f"{OUT}/live.MP.jpg", timeout=120)
    tags = subprocess.run(["exiftool", "-a", "-G1", "-s", f"{OUT}/live.MP.jpg"], capture_output=True, text=True).stdout
    with open(f"{OUT}/live_tags.txt", "w") as f:
        f.write(tags)
    length = int(re.search(r"DirectoryItemLength\s*: 0, (\d+)", tags).group(1))
    with open(f"{OUT}/live.MP.jpg", "rb") as f:
        data = f.read()
    with open(f"{OUT}/live.mp4", "wb") as f:
        f.write(data[-length:])
    assert re.search(r"MotionPhoto\s*: 1", tags) and "Samsung" in tags, tags[-1500:]
    info = json.loads(subprocess.run(["ffprobe", "-v", "error", "-show_entries", "stream=codec_name,width,height,duration", "-of", "json", f"{OUT}/live.mp4"], capture_output=True, text=True).stdout)["streams"]
    video = next(s for s in info if s["codec_name"] == "h264")
    assert 9.8 < float(video["duration"]) < 10.2 and video["width"] == 1080, info
    assert any(s["codec_name"] == "aac" for s in info), f"no sound: {info}"
    return f"{len(data) // 1024} KB, {video['width']}x{video['height']}, {float(video['duration']):.1f} s with sound, in {took:.0f} s"


def studio_share():
    scroll_to("Bagikan"); tap("PNG"); tap("Bagikan")
    time.sleep(5)
    shot("share")
    top = sh("dumpsys activity activities | grep -E 'ResumedActivity'")
    assert "Chooser" in top or "Resolver" in top or "intentresolver" in top, top.strip()
    sh("input keyevent KEYCODE_BACK")
    return "system share sheet opens"


GROUPS = {
    "core": [launch_cold, home_sections_have_real_music, play_from_home_and_background, screen_off, notification_controls, audio_focus,
             now_playing_and_queue, lyrics_by_tapping, playlist, restore_after_kill, recents_and_recommendations, memory_and_cpu, rests_when_idle],
    "sources": [launch_cold, archive_album, unified_search, stream("Audius", "lofi"), stream("Internet Archive", "akustik")],
    "faults": [launch_cold, stream("Wikimedia Commons", "gamelan"), stream("Openverse", "piano"), jamendo,
               slow_network, offline, comes_back_online],
    "youtube": [youtube_asks_first, youtube_foreground_only, youtube_live, youtube_own_file],
    "youtube-sound": [youtube_own_file],  # by hand
    "system": [island_permission_is_explained, island_mini_and_expanded, island_opens_app_and_hides, themes, rotation, settings_and_cache, large_text],
    "studio": [local_ogg, local_file, studio_open, studio_lyrics, studio_jpg_and_mp4, studio_albums, studio_share, studio_typing, studio_lyric_look],
    "studio-letters": [local_file, studio_typing_many],  # by hand, to look for lost letters
    "studio-typing": [local_file, studio_open, studio_typing, studio_typing_again, studio_lyric_look, studio_jpg_and_mp4, studio_live_photo],  # only by hand, to look for lost letters
    "studio-1": [local_file, studio_open, templates_1, studio_whole_song],
    "studio-2": [local_file, studio_open, templates_2],
    "studio-3": [local_file, studio_themes],
    "studio-4": [local_file, studio_song, studio_floating, studio_boxes, studio_live_photo],
}

adb("wait-for-device")
adb("logcat", "-G", "16M")
sh("settings put global window_animation_scale 1; settings put system screen_off_timeout 600000; svc power stayon true")
# The emulator's own launcher sometimes freezes, and its dialog swallows taps. A freeze of Kmusic is read from the event log.
sh("settings put global hide_error_dialogs 1")
sh("cmd uimode night yes")
for t in GROUPS[GROUP]:
    test(t)
with open(f"{OUT}/results.json", "w") as f:
    json.dump(dict(group=GROUP, sdk=SDK, results=results), f, indent=1)
failed = [r["test"] for r in results if not r["ok"]]
skipped = [r["test"] for r in results if r["note"].startswith(SKIP)]
print(f"{len(results) - len(failed) - len(skipped)}/{len(results)} passed, {len(skipped)} skipped on Android SDK {SDK}" + (f"; failed: {', '.join(failed)}" if failed else ""))
sys.exit(1 if failed else 0)
