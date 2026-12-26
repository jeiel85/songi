"""Plays the fruit vine by touch on a 1080x2400 phone emulator and keeps screenshots.

python tools/play.py <debug apk> <re-signed release apk> <output folder>
The vine is a picture. What happens on it is read from what the debug build writes to the log (tag "songi"): "lay 12.0 340.5 114.20" (where the board's left edge and the vine's top are
on the screen, and how many pixels a fruit is), "cells 0 0120.../.2.." (whether the top row is a short one, then the rows from the top: a figure for each kind, a dot for a free place) and
"sling 2 0 6 130 1" (the fruit on the sling, the one after it, shots left before the vine comes down, score, level) at the start and after every fruit that came to hang,
"shot", "land 5 3 2" (row, column, kind), "pick 4", "fall 2", "lower", "clear", "fill 2", "over 130 1", "swap", "again".
Beside the vine it says which screen is up ("screen logo -", "screen title -", "screen title settings", "screen play -"), "leave" when the garden is left for the title,
what the ads do ("ads ready", "ads banner loaded", "ads banner none 3", "ads between loaded", "ads between shown", "ads between closed") and what the shop knows ("shop closed NoPlay").
The debug build is opened in the garden on a vine of its own with --ei seed N (--ei down N for one that hangs low), without ads with --ez ads false,
and with a full-screen ad due after the very first game with --ez eager true. The ads are Google's test ads: whether one comes is up to the emulator's network, so both answers are taken.
The script knows the rules (the part between the two marks below, the same as core/Vine.kt): before a shot it works out where the fruit must come to hang and what must follow,
and holds the log to that. A shot is a finger drawn from over the sling to a point the way the fruit should go, and lifted there.
"""
import math, queue, re, subprocess, sys, threading, time
from pathlib import Path

# --- the rules, as core/Vine.kt has them ---
COLS, DEEP, LIMIT, ROW, ACROSS = 9, 15, 13, .8660254, 9.0
FROM_X, FROM_Y, FLY, TOUCH, LEAN, TICKS, MATCH, BELOW = 4.5, .5 + (13 + 1.3) * .8660254, 17.0, .86, 1.36, 120, 3, 1.5
def kinds(level): return min(3 + level // 2, 6)
def rows(level): return min(5 + (level - 1) // 2, 8)
def allowed(level): return max(4, 6 - (level - 1) // 3)

class Board:
    """What hangs where: `cells[row][column]` is a kind, -1 for a free place, None for one that is not known (a row that has just come down). `shift` is 1 if the top row is a short one."""
    def __init__(self, shift, cells): self.shift = shift; self.cells = cells
    @staticmethod
    def read(shift, lines):
        cells = [[-1] * COLS for _ in range(DEEP)]
        for r, line in enumerate(lines.split("/") if lines else []):
            for c, ch in enumerate(line): cells[r][c] = -1 if ch == "." else int(ch)
        return Board(int(shift), cells)
    def wide(self, r): return (r + self.shift) % 2 == 0
    def count(self, r): return COLS if self.wide(r) else COLS - 1
    def x(self, r, c): return c + (.5 if self.wide(r) else 1.0)
    def y(self, r): return .5 + r * ROW
    def around(self, r, c):
        """The places a place touches: beside it, and two in the row above and two in the row below."""
        out = []
        if c > 0: out.append((r, c - 1))
        if c < self.count(r) - 1: out.append((r, c + 1))
        lo = c - 1 if self.wide(r) else c
        for rr in (r - 1, r + 1):
            if 0 <= rr < DEEP: out += [(rr, k) for k in (lo, lo + 1) if 0 <= k < self.count(rr)]
        return out
    def places(self): return [(r, c) for r in range(DEEP) for c in range(self.count(r))]
    def fruits(self): return [(r, c) for r, c in self.places() if self.cells[r][c] != -1]
    def seat(self, px, py):
        """The free place nearest to a point, of those a fruit can hang in (in the top row, or touching a fruit)."""
        best = None; least = 1e9
        for r, c in self.places():
            if self.cells[r][c] != -1 or not (r == 0 or any(self.cells[rr][cc] != -1 for rr, cc in self.around(r, c))): continue
            d = (self.x(r, c) - px) ** 2 + (self.y(r) - py) ** 2
            if d < least: least = d; best = (r, c)
        return best
    def fly(self, a):
        """Where a fruit shot leaning by `a` from straight up comes to hang, and how often it turned at a wall on the way."""
        a = max(-LEAN, min(LEAN, a)); vx = math.sin(a) * FLY; vy = -math.cos(a) * FLY; px, py = FROM_X, FROM_Y; dt = 1 / TICKS; turns = 0
        hang = {}; lowest = -1
        for r, c in self.fruits(): hang.setdefault(r, []).append((self.x(r, c), self.y(r))); lowest = max(lowest, r)
        for _ in range(60 * TICKS):
            px += vx * dt; py += vy * dt
            if px < .5: px = 1 - px; vx = -vx; turns += 1
            elif px > ACROSS - .5: px = 2 * ACROSS - 1 - px; vx = -vx; turns += 1
            if py <= .5: break
            near = math.floor((py - .5) / ROW + .5)
            if near <= lowest + 1 and any((x - px) ** 2 + (y - py) ** 2 <= TOUCH * TOUCH for r in (near - 1, near, near + 1) for x, y in hang.get(r, ())): break
        return self.seat(px, py), turns
    def together(self, r, c, kind):
        """The fruits of a kind that would hang together with one of that kind in a place, that one included."""
        seen = {(r, c)}; todo = [(r, c)]
        while todo:
            for p in self.around(*todo.pop()):
                if p not in seen and self.cells[p[0]][p[1]] == kind: seen.add(p); todo.append(p)
        return seen
    def after(self, r, c, kind, level, left, score):
        """What follows from a fruit of a kind coming to hang in a place: how many are picked and fall, whether the vine comes down, is cleared or the run ends, and the board, the shots left and the score then."""
        b = Board(self.shift, [row[:] for row in self.cells]); b.cells[r][c] = kind; bunch = b.together(r, c, kind); e = {"pick": 0, "fall": 0, "lower": False}
        if len(bunch) >= MATCH:
            for rr, cc in bunch: b.cells[rr][cc] = -1
            held = {(0, k) for k in range(b.count(0)) if b.cells[0][k] != -1}; todo = list(held)
            while todo:
                for p in b.around(*todo.pop()):
                    if p not in held and b.cells[p[0]][p[1]] != -1: held.add(p); todo.append(p)
            loose = [p for p in b.fruits() if p not in held]
            for rr, cc in loose: b.cells[rr][cc] = -1
            e["pick"] = len(bunch); e["fall"] = len(loose); score += 10 * len(bunch) + 20 * len(loose)
        else:
            left -= 1
            if left == 0:
                # The vine comes down a row: everything hangs a row lower, under a new top row of which nothing is known but that it is full.
                left = allowed(level); e["lower"] = True; b = Board(b.shift ^ 1, [[None] * COLS] + b.cells[:-1])
                for k in range(b.count(0), COLS): b.cells[0][k] = -1
        e["clear"] = not b.fruits(); e["over"] = not e["clear"] and any(r >= LIMIT for r, c in b.fruits())
        if e["clear"]: score += 100 * level
        e.update(board=b, left=left, score=score); return e
    def same(self, other):
        """Whether another board is this one, as far as this one is known."""
        return self.shift == other.shift and all(a is None or a == b for x, y in zip(self.cells, other.cells) for a, b in zip(x, y))
    def shots(self, kind):
        """The shots that can be relied on, with a fruit of a kind: of leans a fiftieth apart, those that come to hang in the same place a hundredth to either side as well.
        Each as (lean, place, turns at the walls, how many of the kind would hang together there). (Where the fruits come to hang is worked out once for a board.)"""
        if not hasattr(self, "lands"): self.lands = {i: self.fly(i * .01) for i in range(-125, 126)}
        return [(i * .01, self.lands[i][0], self.lands[i][1], len(self.together(*self.lands[i][0], kind)))
                for i in range(-124, 125, 2) if self.lands[i][0] is not None and self.lands[i - 1][0] == self.lands[i][0] == self.lands[i + 1][0]]
# --- the end of the rules ---

if __name__ == "__main__":
    DEBUG, RELEASE, OUT = sys.argv[1], sys.argv[2], Path(sys.argv[3])
    PKG = "com.jeiel85.songi.debug"; ACT = "com.jeiel85.songi.ui.MainActivity"; WIDE, HIGH = 1080, 2400
    OUT.mkdir(parents=True, exist_ok=True)
    HAPPENED = ("cells", "sling", "shot", "land", "pick", "fall", "lower", "clear", "fill", "over", "swap", "again")
    BESIDE = ("screen", "leave", "ads", "shop")
    NAMES = ["청포도", "자두", "앵두", "살구", "블루베리", "유자"]
    FIRST, RULES = "누른 채 겨냥하고", "화면을 누른 채 움직여 겨냥하고"

    def adb(*a, raw=False, wait=240):
        # A command the emulator never answers is named at once, instead of holding the whole run until its time is up.
        try: r = subprocess.run(["adb", *a], capture_output=True, check=True, timeout=wait).stdout
        except subprocess.TimeoutExpired: print(f"FAILED adb {' '.join(a)[:90]} gave no answer in {wait} s", flush=True); raise
        return r if raw else r.decode("utf-8", "replace")
    def sh(c): return adb("shell", c)
    def shot(name): (OUT / f"{name}.png").write_bytes(adb("exec-out", "screencap", "-p", raw=True)); print("shot", name, flush=True)
    def save(): return sh(f"run-as {PKG} cat shared_prefs/play.xml 2>/dev/null || true") if PKG.endswith(".debug") else ""

    class Log:
        """What the debug build says as it happens, in the order it was said, and where it last said the board lies."""
        def __init__(self):
            subprocess.run(["adb", "logcat", "-c"], check=False, timeout=60)
            self.p = subprocess.Popen(["adb", "logcat", "-v", "raw", "-s", "songi:D"], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
            self.q = queue.Queue(); self.all = []; self.side = []; self.lay = None
            threading.Thread(target=self.read, daemon=True).start()
        def read(self):
            for line in self.p.stdout: self.q.put(line.decode("utf-8", "replace").split())
        def take(self, wait=0.0):
            """Takes in what was said since the last call; waits up to `wait` seconds for the first of it."""
            got = []
            try:
                got.append(self.q.get(timeout=wait) if wait > 0 else self.q.get_nowait())
                while True: got.append(self.q.get_nowait())
            except queue.Empty: pass
            for w in got:
                if w and w[0] == "lay" and len(w) == 4: self.lay = tuple(float(v) for v in w[1:])
                elif w and w[0] in HAPPENED: self.all.append(w)
                elif w and w[0] in BESIDE: self.side.append(w)
        def mark(self): self.take(); return len(self.all)
        def since(self, mark): self.take(); return self.all[mark:]
        def wait(self, word, seconds, mark, after=None):
            """The words said since a mark, once `word` is among them (after the word `after`, if one is given); waited for up to some seconds. None if it is not said."""
            end = time.time() + seconds
            while True:
                said = self.since(mark); names = [w[0] for w in said]; begin = names.index(after) + 1 if after and after in names else (len(names) if after else 0)
                if word in names[begin:]: return said
                if time.time() >= end: return None
                self.take(.3)
        def note(self): self.take(); return len(self.side)
        def heard(self, words, seconds, since=0):
            """The first line said beside the vine since a mark (see note) that begins with one of these words ("ads banner loaded|ads banner none"); waited for up to some seconds. None if none is said."""
            end = time.time() + seconds
            while True:
                self.take(.3); hit = next((" ".join(w) for w in self.side[since:] if any(" ".join(w).startswith(x) for x in words.split("|"))), None)
                if hit is not None or time.time() >= end: return hit

    def turn(way):
        """Turns the emulator (1: on its side, 0: upright). Now and then it takes no notice: then it is asked again, and that is said."""
        for k in range(6):
            sh(f"settings put system accelerometer_rotation 0; settings put system user_rotation {way}; wm user-rotation lock {way} 2>/dev/null || true"); end = time.time() + 8
            while time.time() < end:
                m = re.search(r"mCurrentRotation=(?:ROTATION_)?(\d+)", sh("dumpsys window displays")); time.sleep(1)
                if m and (int(m[1]) in (1, 90)) == (way == 1): return
            print("the emulator was asked again to turn", flush=True)
    def screen(tries=4):
        xml = sh("uiautomator dump /data/local/tmp/u.xml >/dev/null 2>&1; cat /data/local/tmp/u.xml 2>/dev/null; rm -f /data/local/tmp/u.xml")
        # Another app of the emulator that hangs puts its dialog over the game: it is told to wait. A screen that could not be read is read again.
        m = re.search(r'text="Wait"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
        if m and tries: x0, y0, x1, y1 = map(int, m.groups()); sh(f"input tap {(x0 + x1) // 2} {(y0 + y1) // 2}"); time.sleep(1); return screen(tries - 1)
        if "<node" not in xml and tries: time.sleep(.3); return screen(tries - 1)
        return xml
    def tap(p, rest=.3): sh(f"input tap {int(p[0])} {int(p[1])}"); time.sleep(rest)
    def check(ok, what, seconds=8):
        """ok may be a function: it is then asked again for a few seconds."""
        if callable(ok):
            end = time.time() + seconds; good = ok()
            while not good and time.time() < end: time.sleep(.4); good = ok()
            ok = good
        print("ok" if ok else "FAILED", what, flush=True)
        if not ok:
            shot("failed"); xml = screen(); (OUT / "failed.xml").write_text(xml, "utf-8")
            print("on the screen:", says(xml)[:30], "| saved:", saved(), "| the board lies:", log.lay, "| the log's last words:", [" ".join(w) for w in log.all[-16:]], "| beside:", [" ".join(w) for w in log.side[-10:]], flush=True)
            raise SystemExit(what)
    def nodes(xml):
        out = []
        for n in re.findall(r"<node [^>]*>", xml):
            words = re.search(r'content-desc="([^"]+)"', n) or re.search(r'text="([^"]+)"', n); b = re.search(r'bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', n)
            if words and b: out.append((words[1], tuple(int(v) for v in b.groups())))
        return out
    def says(xml=None): return [w for w, b in nodes(xml or screen())]
    def middle(b): return ((b[0] + b[2]) / 2, (b[1] + b[3]) / 2)
    def find(words, xml=None, starts=False):
        b = next((b for w, b in nodes(xml or screen()) if (w.startswith(words) if starts else w == words)), None)
        return middle(b) if b else None
    def named(words, xml=None, starts=False): return find(words, xml, starts) is not None
    def shown(words, xml=None):
        """Whether these words are on the screen, alone or among others (a row that is read as one says all its words in one breath)."""
        return any(words in w for w in says(xml))
    def garden(xml=None):
        """The garden as a still screen tells it: the level, the score, the fruit on the sling and the one after it (and where that one is to be touched), the shots left before the vine
        comes down, which panel is up, and whether it says how to play. None while it cannot be read."""
        xml = xml or screen(); g = {"xml": xml, "level": None, "score": None, "now": None, "next": None, "left": None, "panel": None, "hint": False}
        for w, b in nodes(xml):
            if (x := re.fullmatch(r"판 (\d+)", w)) and g["level"] is None: g["level"] = int(x[1])
            elif x := re.fullmatch(r"점수 (\d+)점", w): g["score"] = int(x[1])
            elif (x := re.fullmatch(r"열매 덩굴\. 지금 쏠 열매는 (\S+)", w)) and x[1] in NAMES: g["now"] = NAMES.index(x[1])
            elif (x := re.fullmatch(r"다음 열매는 (\S+)", w)) and x[1] in NAMES: g["next"] = NAMES.index(x[1]); g["swap"] = middle(b)
            elif x := re.fullmatch(r"덩굴이 내려오기까지 (\d+)번", w): g["left"] = int(x[1])
            elif w == "다시 하기": g["panel"] = "over"; g["go"] = middle(b)
            elif w == "계속하기": g["panel"] = "pause"
            elif w.startswith(RULES): g["panel"] = "rules"
            elif w.startswith(FIRST): g["hint"] = True
        return g if g["level"] is not None and g["score"] is not None else None
    def saved():
        """What is written down (the debug build only), or None."""
        b = re.search(r'name="best">([^<]*)<', save()); return b[1] if b else None
    def flag(name):
        """A setting as it is written down (the debug build only): True, False, or None if it is not."""
        b = re.search(rf'<boolean name="{name}" value="(true|false)"', save()); return None if b is None else b[1] == "true"
    def start(fresh=False, extras="--ei seed 7", ads=False):
        """Opens the game in the garden, on a vine of its own, `fresh` with nothing written down at all (the debug build only), and without ads unless they are asked for. Gives the garden as it came up."""
        sh("input keyevent 3"); time.sleep(.6); sh(f"am force-stop {PKG}")
        if fresh: subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'rm -f shared_prefs/play.xml'"], check=True)
        sh(f"am start -W -n {PKG}/{ACT} {extras}{'' if ads else ' --ez ads false'}"); began = time.time(); g = garden()
        while not g:
            if time.time() - began > 40: check(False, "the garden came up")
            time.sleep(1); g = garden()
        return g
    MENU = ("송이송이", "놀이 방법", "설정", "만든 이들")
    def title(xml=None):
        """The title as a still screen tells it: where its name and the things of its menu are, by their words. None while it is not up."""
        t = {w: b for w, b in nodes(xml or screen()) if w in MENU + ("게임 시작", "이어 하기", "새로 하기") or w.startswith("최고 ")}
        return t if all(w in t for w in MENU) and ("게임 시작" in t or "이어 하기" in t) else None
    def opened(fresh=False, extras="--ez ads false", what="opened"):
        """Opens the game as a player does: the studio's mark, then the title. Gives the title."""
        sh("input keyevent 3"); time.sleep(.6); sh(f"am force-stop {PKG}")
        if fresh: subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'rm -f shared_prefs/play.xml'"], check=True)
        at = log.note(); sh(f"am start -W -n {PKG}/{ACT} {extras}")
        if PKG.endswith(".debug"): check(log.heard("screen logo", 20, at) is not None and log.heard("screen title -", 20, at) is not None, f"{what}: the studio's mark comes first, then the title")
        check(lambda: title() is not None, f"{what}: the title is up, with its name and its menu", 30); return title()
    def press(words, then, what, seconds=10):
        """Touches something by its words, and waits for what must be said beside the vine."""
        at = log.note(); p = find(words); check(p is not None, f"{what}: '{words}' is on the screen"); tap(p); check(log.heard(then, seconds, at) is not None, f"{what}: {then}")
    def front():
        """Whether the game is the app in front."""
        return PKG + "/" in sh("dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity' | head -3")
    def paused(what):
        """Stops the run for a moment with the button at the top; gives the garden with the pause panel up."""
        tap(find("잠깐 멈춤")); check(lambda: (garden() or {}).get("panel") == "pause", f"{what}: the pause panel is up"); return garden()
    def rules(what):
        """Opens how to play, from the pause panel."""
        paused(what); tap(find("놀이 방법")); check(lambda: (garden() or {}).get("panel") == "rules", f"{what}: how to play is up")

    class Told:
        """The vine as the log last told it, with the sling."""
        def __init__(self, said):
            cells = [w for w in said if w[0] == "cells"][-1]; sling = [w for w in said if w[0] == "sling"][-1]
            self.board = Board.read(cells[1], cells[2] if len(cells) > 2 else ""); self.now, self.next, self.left, self.score, self.level = (int(v) for v in sling[1:6])
    def fits():
        """Whether the board lies on the screen, sling and all."""
        if log.lay is None: return False
        left, top, u = log.lay; return u > 20 and left >= 0 and left + ACROSS * u <= WIDE and top > 0 and top + (FROM_Y + BELOW) * u <= HIGH + 1
    def stroke(a):
        """The finger's way for a shot leaning by about `a`: from over the sling to a point that way, kept on the screen. Gives the way and the lean it really has (pixels are whole)."""
        left, top, u = log.lay; sx, sy = left + FROM_X * u, top + FROM_Y * u
        reach = min(6 * u, (min(sx, WIDE - sx) - 30) / max(abs(math.sin(a)), 1e-6), (sy - 130) / max(math.cos(a), 1e-6))
        ex, ey = round(sx + reach * math.sin(a)), round(sy - reach * math.cos(a))
        return (round(sx), round(sy - 1.2 * u), ex, ey), math.atan2((ex - left) / u - FROM_X, FROM_Y - (ey - top) / u)
    def shoot(t, a, what, ms=300, look=None):
        """A shot leaning by `a`, with the vine as it was last told. Holds what is said to what the rules make of it, and gives the vine as it is told afterwards (None after the last fruit of a run)."""
        way, lean = stroke(a); at, turns = t.board.fly(lean); mark = log.mark()
        if look:
            # (The finger is held a while on its way, for a picture of the aiming.)
            p = subprocess.Popen(["adb", "shell", f"input swipe {way[0]} {way[1]} {way[2]} {way[3]} 3000"]); time.sleep(1.6); shot(look); p.wait(timeout=60)
        else: sh(f"input swipe {way[0]} {way[1]} {way[2]} {way[3]} {ms}")
        said = log.wait("sling", 25, mark, after="land"); check(said is not None, f"{what}: the fruit flies and comes to hang"); names = [w[0] for w in said]
        e = t.board.after(at[0], at[1], t.now, t.level, t.left, t.score)
        want = ["shot", "land"] + ["pick"] * (e["pick"] > 0) + ["fall"] * (e["fall"] > 0) + ["lower"] * e["lower"] + ["clear"] * e["clear"] + ["over"] * e["over"] + ["cells", "sling"]
        check(names == want, f"{what}: what is said is what the rules make of it: {names} (looked for {want})")
        land = next(w for w in said if w[0] == "land"); check(land[1:] == [str(at[0]), str(at[1]), str(t.now)], f"{what}: it comes to hang where it was sent, at {at} after {turns} turns at the walls: {land[1:]}")
        if e["pick"]: check(next(w for w in said if w[0] == "pick")[1] == str(e["pick"]), f"{what}: {e['pick']} of a kind are picked")
        if e["fall"]: check(next(w for w in said if w[0] == "fall")[1] == str(e["fall"]), f"{what}: {e['fall']} that hung on them fall")
        n = Told(said); check(e["board"].same(n.board), f"{what}: the vine is as the rules leave it")
        if e["lower"]: check(all(0 <= v < kinds(t.level) for v in n.board.cells[0][:n.board.count(0)]), f"{what}: the vine came down a row, with a full new row at the top")
        check((n.left, n.score, n.level) == (e["left"], e["score"], t.level), f"{what}: shots left, score and level are {(n.left, n.score, n.level)} (looked for {(e['left'], e['score'], t.level)})")
        if e["over"]: check([w[1:] for w in said if w[0] == "over"] == [[str(e["score"]), str(t.level)]], f"{what}: the run is over with {e['score']}"); return None
        if e["clear"]:
            said = log.wait("sling", 20, mark, after="fill"); check(said is not None and [w[1] for w in said if w[0] == "fill"] == [str(t.level + 1)], f"{what}: the next level's vine comes")
            n = Told(said); hang = n.board.fruits()
            check(len(hang) == sum(n.board.count(r) for r in range(rows(n.level))) and all(r < rows(n.level) and n.board.cells[r][c] < kinds(n.level) for r, c in hang) and n.board.shift == 0, f"{what}: it has {rows(n.level)} full rows of {kinds(n.level)} kinds")
            check((n.left, n.score, n.level) == (allowed(n.level), e["score"], t.level + 1), f"{what}: level {n.level} begins with the score kept"); return n
        have = {n.board.cells[r][c] for r, c in n.board.fruits()}
        check(n.now in have and n.next in have and (n.now == t.next or t.next not in have), f"{what}: the sling holds the fruit that was next ({n.now}, then {n.next}), of kinds that hang on the vine")
        return n
    def best(t, least=False):
        """The shot a careful player would make, as (lean, with the fruits of the sling changed about or not): the one that brings most of a kind together (or, `least`, fewest)."""
        plans = [(a, at, turns, n, other) for other in (False, True) for a, at, turns, n in t.board.shots(t.next if other else t.now)]
        worth = lambda p: (-p[3] if least else (100 + p[3] if p[3] >= MATCH else p[3])) - p[1][0] * .01 - p[4] * .001 - abs(p[0]) * .0001
        return max(plans, key=worth) if plans else None
    def swap(t, what):
        """The fruit after the one on the sling is touched: the two change places."""
        mark = log.mark(); g = garden(); check(g is not None and "swap" in g, f"{what}: the next fruit is on the screen"); tap(g["swap"]); check(log.wait("swap", 5, mark) is not None, f"{what}: touching the next fruit changes the two about")
        check(lambda: (lambda g: g is not None and (g["now"], g["next"]) == (t.next, t.now))(garden()), f"{what}: and the screen says so"); t.now, t.next = t.next, t.now

    sh("settings put secure immersive_mode_confirmations confirmed")  # the system's note about full screens would lie over the ad
    adb("install", "-r", DEBUG); log = Log()
    # Opened as a player opens it: the studio's mark, the title, and the pages of its menu.
    at = log.note(); sh("input keyevent 3"); sh(f"am force-stop {PKG}"); subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'rm -f shared_prefs/play.xml'"], check=True)
    sh(f"am start -n {PKG}/{ACT} --ez ads false"); check(log.heard("screen logo", 20, at) is not None, "opened, the studio's mark is shown"); shot("0-logo")
    check(log.heard("screen title -", 20, at) is not None, "the title follows by itself"); check(lambda: title() is not None, "it has the game's name and its menu", 30); t0 = title(); time.sleep(1.5); shot("0-title")
    check("게임 시작" in t0 and not any(w.startswith("최고") for w in t0), "a first title: 게임 시작, and no best yet")
    check(all(0 <= b[0] < b[2] <= WIDE and 0 <= b[1] < b[3] <= HIGH for b in t0.values()), f"all of it is on the screen ({t0})")
    press("놀이 방법", "screen title how", "how to play"); check(lambda: shown("겨냥하고 쏘기") and shown("다음 판, 그리고 끝") and named("돌아가기"), "its six steps are there"); shot("0-how")
    check(not named("게임 시작"), "under an open page the title is not there to be read or touched")
    at = log.note(); sh("input keyevent 4"); check(log.heard("screen title -", 8, at) is not None and title() is not None, "back closes the page")
    # The settings: sound and shakes are written down; the ads cannot be bought off here (the emulator has no Play to buy from), and that is what is said: nothing is ever shown as bought that was not.
    press("설정", "screen title settings", "the settings"); check(lambda: shown("광고 영구 제거") and named("진동") and named("소리") and named("구매 복원"), "sound, shakes, taking the ads away, the record")
    shut = log.heard("shop closed|shop open|shop owned|shop waiting", 40); check(shut is not None and shut.startswith("shop closed"), f"the shop has asked Play and cannot sell here: {shut}")
    closed = ("이 기기에서는 Play 결제를 쓸 수 없어요.", "아직 판매를 시작하지 않았어요.", "Play 스토어에 닿지 못했어요.")
    check(lambda: any(shown(w) for w in closed), "the settings say why it cannot be bought"); x = screen(); shot("0-settings")
    check(not shown("광고를 지웠어요", x) and not shown("에 사기", x), "nothing is shown as bought, and there is no price to buy at")
    check(flag("sound") is None and flag("feel") is None and flag("noads") is None, "nothing is written down yet")
    tap(find("진동")); check(lambda: flag("feel") is False, "the shakes can be turned off, and that is written down"); tap(find("소리")); check(lambda: flag("sound") is False, "so can the sound")
    tap(find("소리")); check(lambda: flag("sound") is True, "and on again"); tap(find("구매 복원")); time.sleep(2)
    x = screen(); check(any(shown(w, x) for w in closed) and not shown("광고를 지웠어요", x) and flag("noads") is not True, "asking Play again changes nothing: still not bought")
    check(shown("아직 기록이 없어요", x), "there is no record yet")
    # The way to the privacy policy is at the page's foot: it opens the policy on the web, or writes out its address where nothing can open it.
    sh(f"input swipe {WIDE // 2} {int(HIGH * .75)} {WIDE // 2} {int(HIGH * .3)} 400"); time.sleep(1); check(lambda: named("개인정보처리방침"), "the way to the privacy policy is there"); shot("0-settings-policy")
    tap(find("개인정보처리방침")); check(lambda: not front() or shown("songi/privacy.html"), "it goes to the policy")
    if not front(): sh("input keyevent 4")
    check(lambda: front() and named("돌아가기"), "and the settings are still there after it")
    at = log.note(); tap(find("돌아가기")); check(log.heard("screen title -", 8, at) is not None, "the arrow closes the page")
    press("만든 이들", "screen title credits", "the credits"); check(lambda: shown("EL Studio") and shown("Google Mobile Ads SDK"), "who made it, and what it is made with"); shot("0-credits")
    at = log.note(); sh("input keyevent 4"); check(log.heard("screen title -", 8, at) is not None, "back closes it")
    sh("input keyevent 4"); check(lambda: not front(), "back on the title leaves the game")

    # From the title into the garden, and back: a run that is not over is kept, and can be gone on with.
    opened(what="opened again"); mark = log.mark(); press("게임 시작", "screen play -", "게임 시작"); said = log.wait("sling", 10, mark); check(said is not None, "a vine is told"); t = Told(said)
    check(len(t.board.fruits()) == 43 and (t.level, t.score, t.left) == (1, 0, 6), "a first vine of five rows"); check(lambda: log.take() or fits(), "it lies on the screen", 15)
    t = shoot(t, best(t)[0], "a shot before leaving"); check(t is not None, "the run goes on")
    sh("input keyevent 4"); check(lambda: (garden() or {}).get("panel") == "pause", "back stops the run for a moment"); x = screen(); shot("0-pause")
    check(all(named(w, x) for w in ("잠깐 멈춤", "계속하기", "놀이 방법", "소리", "처음 화면으로")), "the pause panel: go on, how to play, sound, to the title")
    mark = log.mark(); sh(f"input swipe {WIDE // 2} {HIGH // 2} {WIDE // 2 + 150} {HIGH // 2 - 300} 300"); time.sleep(1.5); check(not log.since(mark) and (garden() or {}).get("panel") == "pause", "a finger drawn over it shoots nothing")
    tap(find("소리")); check(lambda: flag("sound") is False, "the sound can be turned off from here"); tap(find("소리")); check(lambda: flag("sound") is True, "and on")
    sh("input keyevent 4"); check(lambda: (lambda g: g is not None and g["panel"] is None)(garden()), "back again goes on with the run")
    paused("stopped again"); tap(find("계속하기")); check(lambda: (lambda g: g is not None and g["panel"] is None)(garden()), "so does 계속하기")
    paused("stopped to leave"); press("처음 화면으로", "leave", "처음 화면으로"); check(lambda: title() is not None, "the title is up"); t1 = title(); shot("0-going")
    check("이어 하기" in t1 and "새로 하기" in t1 and "게임 시작" not in t1, "it offers to go on with the run, or to begin a new one")
    mark = log.mark(); press("이어 하기", "screen play -", "이어 하기"); said = log.wait("sling", 10, mark); check(said is not None, "the vine is told again"); n = Told(said)
    check(n.board.same(t.board) and (n.now, n.next, n.left, n.score, n.level) == (t.now, t.next, t.left, t.score, t.level), "it is the run that was left: the same vine, sling and score")
    check(lambda: (lambda g: g is not None and g["panel"] is None and g["score"] == t.score and not g["hint"])(garden()), "and it waits for a shot")
    t = shoot(n, best(n)[0], "a shot after coming back"); check(t is not None, "it is played on")
    paused("stopped to begin anew"); press("처음 화면으로", "leave", "to the title"); check(lambda: title() is not None, "the title")
    mark = log.mark(); press("새로 하기", "screen play -", "새로 하기"); said = log.wait("sling", 10, mark); check(said is not None, "a vine is told"); n = Told(said)
    check(len(n.board.fruits()) == 43 and (n.level, n.score, n.left) == (1, 0, 6), "a new run: five full rows, no points")

    mark = log.mark(); g = start(fresh=True); shot("1-first"); said = log.wait("sling", 10, mark); check(said is not None and fits(), f"the vine is told, and the board lies on the screen ({log.lay})"); t = Told(said)
    hang = t.board.fruits()
    check(len(hang) == sum(t.board.count(r) for r in range(5)) == 43 and all(r < 5 and 0 <= t.board.cells[r][c] < 3 for r, c in hang) and t.board.shift == 0, f"a first vine: five full rows of three kinds ({len(hang)} fruits)")
    check((g["level"], g["score"], g["now"], g["next"], g["left"]) == (1, 0, t.now, t.next, 6) == (t.level, t.score, t.now, t.next, t.left) and g["panel"] is None and g["hint"] and saved() is None,
          f"level 1, no points, six shots before the vine comes down, the sling as the log has it ({NAMES[t.now]}, then {NAMES[t.next]}), how to play said, nothing written down")

    # How to play opens from the pause panel and closes; while it is up a finger shoots nothing. Drawn over it it leaves it open; drawn beside it it closes it, as a touch there does
    # (beside it: up along the screen's left side, where the panel does not reach, from the height of the sling's fruit: a way that would shoot if the garden took it).
    left, top, u = log.lay; sy = top + FROM_Y * u
    rules("how to play"); shot("2-rules")
    mark = log.mark(); sh(f"input swipe {WIDE // 2} {HIGH // 2} {WIDE // 2 + 150} {HIGH // 2 - 300} 300"); time.sleep(1.5)
    check(not log.since(mark) and (garden() or {}).get("panel") == "rules", "a finger drawn over the rules shoots nothing, and they stay open")
    mark = log.mark(); sh(f"input swipe 50 {round(sy - 1.2 * u)} 50 {round(sy - 5 * u)} 300"); time.sleep(1.5)
    check(not log.since(mark), "a finger drawn beside the rules shoots nothing"); check(lambda: (lambda g: g is not None and g["panel"] is None)(garden()), "and closes them")
    rules("open again"); tap(find("닫기")); check(lambda: (lambda g: g is not None and g["panel"] is None)(garden()), "the button closes them")
    rules("opened once more"); sh("input keyevent 4"); check(lambda: (lambda g: g is not None and g["panel"] is None)(garden()), "back closes them")
    paused("for the sound"); tap(find("소리")); check(lambda: flag("sound") is False, "the sound can be turned off"); tap(find("계속하기")); check(lambda: (lambda g: g is not None and g["panel"] is None)(garden()), "and the run gone on with")

    # A finger lifted lower than the sling shoots nothing; neither does one that the system takes away (going home with the finger down).
    left, top, u = log.lay; sx, sy = left + FROM_X * u, top + FROM_Y * u
    mark = log.mark(); sh(f"input swipe {round(sx)} {round(sy - 1.2 * u)} {round(sx + 2 * u)} {round(sy + .8 * u)} 400"); time.sleep(1.5); check(not log.since(mark), "a finger lifted lower than the sling shoots nothing")
    mark = log.mark(); way, _ = stroke(-0.4); p = subprocess.Popen(["adb", "shell", f"input swipe {way[0]} {way[1]} {way[2]} {way[3]} 6000"]); time.sleep(2); sh("input keyevent 3"); p.wait(timeout=60); time.sleep(1)
    sh(f"am start -W -n {PKG}/{ACT} --ei seed 7 --ez ads false"); time.sleep(1.5)
    check(not log.since(mark), "a finger taken away by going home shoots nothing")
    check(lambda: (lambda g: g is not None and (g["level"], g["score"], g["now"], g["next"], g["left"]) == (1, 0, t.now, t.next, 6) and g["hint"])(garden()), "back in front, the vine waits as it was")

    # A first shot, the finger held a while on its way: straight to where most of a kind hang together.
    a, at, turns, n, other = best(t); check(n >= MATCH, f"there is a shot that picks ({n} of a kind at {at})")
    if other: swap(t, "before the first shot")
    t = shoot(t, a, "a first shot", look="3-aiming"); check(t is not None and t.score >= 30, f"it picked: {t.score} points"); shot("4-picked")
    check(lambda: (lambda g: g is not None and (g["score"], g["now"], g["next"], g["left"]) == (t.score, t.now, t.next, t.left) and not g["hint"])(garden()), "the screen has the score and the sling, and no longer says how to play")
    # The two fruits of the sling change places and back.
    was = (t.now, t.next); swap(t, "a change"); swap(t, "and back"); check((t.now, t.next) == was, "twice changed about is as it was")
    # A shot by way of a wall.
    by = [p for p in t.board.shots(t.now) if p[2] >= 1]; check(by, "there is a shot that turns at a wall")
    t = shoot(t, max(by, key=lambda p: p[3] - abs(p[0]) * .01)[0], "by way of a wall"); shot("5-wall")

    # A careful player goes on until the vine is cleared: every shot is held to the rules.
    shots = 2
    while t is not None and t.level == 1 and shots < 45:
        a, at, turns, n, other = best(t)
        if other: swap(t, f"shot {shots + 1}")
        t = shoot(t, a, f"shot {shots + 1}"); shots += 1
    check(t is not None and t.level == 2, f"a careful player clears the first vine (in {shots} shots)"); shot("6-level-2")
    check(lambda: (lambda g: g is not None and (g["level"], g["score"], g["left"]) == (2, t.score, 6))(garden()), f"the screen says level 2 with {t.score} points")

    # A vine that hangs low: a fruit that comes to hang on the line ends the run.
    mark = log.mark(); g = start(extras="--ei seed 7 --ei down 8"); said = log.wait("sling", 10, mark); check(said is not None, "a low vine is told"); t = Told(said)
    check(max(r for r, c in t.board.fruits()) == LIMIT - 1 and t.board.shift == 0 and g["score"] == 0, "a vine that has come down eight rows hangs just over the line")
    shot("7-low"); n = 0
    while t is not None and n < 8: a, at, turns, k, other = best(t, least=True); t = shoot(t, a, f"low, shot {n + 1}"); n += 1
    check(t is None, f"a fruit that comes to hang on the line ends the run (after {n})"); over = [w for w in log.all if w[0] == "over"][-1]; score = int(over[1])
    check(lambda: (garden() or {}).get("panel") == "over", "the end is said"); g = garden(); shot("8-over")
    check(named(f"{score}점", g["xml"]) and named("판 1까지", g["xml"]) and named(f"최고 {score}점", g["xml"]) and not named("새 기록", g["xml"]), f"the panel says {score} points at level 1; a first run beats nothing")
    check(lambda: saved() == f"1;{score};1;1", f"written down: {saved()}")
    mark = log.mark(); way, _ = stroke(0.2); sh(f"input swipe {way[0]} {int(HIGH * .9)} {way[2]} {int(HIGH * .8)} 300"); time.sleep(1.5); check(not log.since(mark) and (garden() or {}).get("panel") == "over", "a finger drawn beside the end panel does nothing: no new run, and the panel stays")
    mark = log.mark(); tap(g["go"]); said = log.wait("sling", 8, mark, after="again"); check(said is not None, "again"); t = Told(said)
    check(len(t.board.fruits()) == 43 and (t.level, t.score, t.left) == (1, 0, 6), "a new vine of five rows, with no points")
    check(lambda: (lambda g: g is not None and g["panel"] is None and (g["level"], g["score"]) == (1, 0) and not g["hint"])(garden()), "it waits, and how to play is no longer said")
    check(flag("sound") is False, "the sound is still off")
    # From a run's end to the title: the best is there. Wiped in the settings, it is gone from the settings and from the title.
    mark = log.mark(); g = start(extras="--ei seed 7 --ei down 8"); said = log.wait("sling", 10, mark); check(said is not None, "a low vine again"); t = Told(said); n = 0
    while t is not None and n < 8: t = shoot(t, best(t, least=True)[0], f"low again, shot {n + 1}"); n += 1
    check(t is None, "it ends"); check(lambda: (garden() or {}).get("panel") == "over", "the end is said"); second = int([w for w in log.all if w[0] == "over"][-1][1]); most = max(score, second)
    check(lambda: saved() == f"1;{most};1;2", f"two runs are written down, and the better of them: {saved()}")
    press("처음 화면으로", "leave", "from the end to the title"); check(lambda: title() is not None, "the title"); t1 = title(); shot("8-title-best")
    check(f"최고 {most}점 · 판 1" in t1 and "게임 시작" in t1 and "이어 하기" not in t1, f"it has the best, and a run that is over is not gone on with ({list(t1)})")
    press("설정", "screen title settings", "the settings"); check(lambda: shown(f"최고 {most}점 · 판 1까지 · 2번 놀았어요"), "the record is in the settings")
    tap(find("기록 지우기")); check(lambda: named("기록을 지울까요?"), "wiping it is asked about first"); tap(find("닫기")); time.sleep(.8); check(saved() == f"1;{most};1;2" and named("기록 지우기"), "닫기 keeps it")
    tap(find("기록 지우기")); check(lambda: named("기록을 지울까요?"), "asked again"); tap(find("지우기")); check(lambda: saved() == "1;0;0;0", f"지우기 wipes it: {saved()}")
    check(lambda: shown("아직 기록이 없어요"), "the settings say there is none"); check(flag("sound") is False, "the settings themselves are kept"); tap(find("소리")); check(lambda: flag("sound") is True, "the sound is turned on again")
    at = log.note(); sh("input keyevent 4"); check(log.heard("screen title -", 8, at) is not None, "back to the title"); check(lambda: (lambda t: t is not None and not any(w.startswith("최고") for w in t))(title()), "the title has no best any more")

    # Other shapes of screen: opened anew in each, the board lies on the screen and a shot comes to hang where it was sent.
    def whole(what, wide, high):
        global WIDE, HIGH
        WIDE, HIGH = wide, high; log.take(); log.lay = None; mark = len(log.all); start()
        # (Turned on its side, the game first comes up upright, as the home screen stands, and is turned a moment later: what counts is where the board lies once it is still.)
        check(lambda: log.take() or fits(), f"{what}: the board lies on the screen ({log.lay})", 15); time.sleep(1.5); log.take(); check(fits(), f"{what}: and stays there ({log.lay})")
        said = log.wait("sling", 10, mark); check(said is not None, f"{what}: the vine is told"); t = Told(said); shot(what.replace(" ", "-"))
        a, at, turns, n, other = best(t)
        if other: swap(t, what)
        t2 = shoot(t, a, what)
        check(lambda: (lambda g: g is not None and t2 is not None and g["score"] == t2.score and g["left"] == t2.left)(garden()), f"{what}: and it is counted")
    def menu(what):
        """The title in this shape of screen: its name and its menu are all on the screen, and nothing lies on anything else."""
        # (Turned on its side, the game first comes up upright and is turned a moment later: what counts is how the title lies once it is still.)
        opened(what=what); end = time.time() + 25; ok = False
        while not ok and time.time() < end:
            t = title(); b = list(t.values()) if t else []
            ok = bool(b) and all(0 <= x0 < x1 <= WIDE and 0 <= y0 < y1 <= HIGH for x0, y0, x1, y1 in b) and not any(p[0] < q[2] and q[0] < p[2] and p[1] < q[3] and q[1] < p[3] for k, p in enumerate(b) for q in b[k + 1:])
            if not ok: time.sleep(1)
        check(ok, f"{what}: the title's name and its menu are all on the screen, and none of it lies on another part ({t})"); time.sleep(1); shot(what.replace(" ", "-") + "-title")
    W0, H0 = WIDE, HIGH
    sh("wm size 720x1280; wm density 320"); time.sleep(2); WIDE, HIGH = 720, 1280; menu("a small phone"); whole("a small phone", 720, 1280)
    sh("wm size reset; wm density reset"); time.sleep(3); start(); turn(1); time.sleep(3); WIDE, HIGH = H0, W0; time.sleep(9); menu("on its side"); whole("on its side", H0, W0)
    turn(0); time.sleep(3); sh("settings put system font_scale 1.3"); time.sleep(2); WIDE, HIGH = W0, H0; time.sleep(9); menu("large letters"); whole("large letters", W0, H0)
    sh("settings put system font_scale 1.0"); time.sleep(1); WIDE, HIGH = W0, H0; log.take(); log.lay = None; start(); check(lambda: log.take() or fits(), "upright again, the board lies on the screen"); lay = log.lay

    # With the ads on (Google's test ads). Whether one comes is up to the emulator's network: both answers are taken, but one has to come, and the game has to go on either way.
    at = log.note(); opened(extras="", what="with ads"); check(log.heard("ads ready", 90, at) is not None, "the ads are started")
    band = log.heard("ads banner loaded|ads banner none", 90, at); check(band is not None, f"the band at the title's foot is answered: {band}"); time.sleep(2); shot("9-ads-title"); print("note", band, flush=True)
    t1 = title(); check(t1 is not None and all(0 <= b[0] < b[2] <= WIDE and 0 <= b[1] < b[3] <= HIGH for b in t1.values()), "the title's menu is all there with the band")
    press("설정", "screen title settings", "the settings with ads"); check(lambda: any(shown(w) for w in closed) and not shown("광고를 지웠어요"), "the ads are not bought off")
    sh("input keyevent 4"); time.sleep(1)
    # A full-screen ad between two games: with --ez eager true one is due after the first game played to its end. It comes when 다시 하기 is touched, and the new run begins when it is closed.
    at = log.note(); mark = log.mark(); g = start(extras="--ei seed 7 --ei down 8 --ez eager true", ads=True); said = log.wait("sling", 10, mark); check(said is not None, "a low vine, with ads"); t = Told(said)
    full = log.heard("ads between loaded|ads between none", 90, at); check(full is not None, f"the full-screen ad is answered: {full}"); print("note", full, flush=True); n = 0
    while t is not None and n < 8: t = shoot(t, best(t, least=True)[0], f"with ads, shot {n + 1}"); n += 1
    check(t is None, "the run ends"); check(lambda: (garden() or {}).get("panel") == "over", "the end is said"); g = garden(); at = log.note(); mark = log.mark(); tap(g["go"])
    # (One that was not ready when asked about may have come meanwhile: what counts is whether one is shown.)
    came = log.heard("ads between shown", 20 if full == "ads between loaded" else 6, at); check(came is not None or full != "ads between loaded", "다시 하기: the ad that was ready is shown first")
    if came:
        time.sleep(3); shot("9-ads-between"); check(not log.since(mark), "no new run begins under it")
        # (A test ad is closed with back; if it is one that cannot be, with its own button.)
        for k in range(8):
            if log.heard("ads between closed", 1, at): break
            sh("input keyevent 4"); time.sleep(3)
            if log.heard("ads between closed", 1, at): break
            p = next((middle(b) for w, b in nodes(screen()) if "close" in w.lower() or "닫기" in w or w == "Got it"), None)
            if p: tap(p, 2)
        check(log.heard("ads between closed", 5, at) is not None, "the ad can be closed")
    said = log.wait("sling", 15, mark, after="again"); check(said is not None, "and the new run begins"); n = Told(said)
    check(len(n.board.fruits()) == 43 and (n.level, n.score, n.left) == (1, 0, 6), "a new vine of five rows, with no points")
    check(lambda: (lambda g: g is not None and g["panel"] is None and (g["level"], g["score"]) == (1, 0))(garden()), "it waits for a shot", 20); check(front(), "the game is in front again")

    # The release build says nothing to the log: it opens on the title (with the ads on, as players have it), 게임 시작 brings a first vine, and a finger drawn up from the sling shoots.
    adb("uninstall", PKG); adb("install", "-r", RELEASE); PKG = "com.jeiel85.songi"; mark = log.mark(); at = log.note()
    opened(what="the release build"); time.sleep(3); shot("9-release-title"); tap(find("게임 시작"))
    check(lambda: (lambda g: g is not None and (g["level"], g["score"], g["left"]) == (1, 0, 6) and g["hint"])(garden()), "게임 시작 in the release build brings a first vine", 30)
    log.lay = lay; way, _ = stroke(0.0); sh(f"input swipe {way[0]} {way[1]} {way[2]} {way[3]} 300")
    check(lambda: (lambda g: g is not None and (g["score"] > 0 or g["left"] == 5) and not g["hint"])(garden()), "a shot in the release build picks or is counted as one that picked nothing", 30); shot("9-release")
    check(not log.since(mark) and log.note() == at, "the release build writes nothing to the log")
    # (Only this app's crashes: another app of the emulator may well have crashed meanwhile.)
    crashes = adb("logcat", "-b", "crash", "-d"); bad = [l for l in crashes.splitlines() if "com.jeiel85.songi" in l]
    check(not bad, f"nothing crashed: {bad[:3]}")
    print("all good", flush=True)
