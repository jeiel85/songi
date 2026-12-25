"""Plays the fruit vine by touch on a 1080x2400 phone emulator and keeps screenshots.

python tools/play.py <debug apk> <re-signed release apk> <output folder>
The vine is a picture. What happens on it is read from what the debug build writes to the log (tag "songi"): "lay 12.0 340.5 114.20" (where the board's left edge and the vine's top are
on the screen, and how many pixels a fruit is), "cells 0 0120.../.2.." (whether the top row is a short one, then the rows from the top: a figure for each kind, a dot for a free place) and
"sling 2 0 6 130 1" (the fruit on the sling, the one after it, shots left before the vine comes down, score, level) at the start and after every fruit that came to hang,
"shot", "land 5 3 2" (row, column, kind), "pick 4", "fall 2", "lower", "clear", "fill 2", "over 130 1", "swap", "again".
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
    PKG = "com.jeiel85.songi.debug"; WIDE, HIGH = 1080, 2400
    OUT.mkdir(parents=True, exist_ok=True)
    HAPPENED = ("cells", "sling", "shot", "land", "pick", "fall", "lower", "clear", "fill", "over", "swap", "again")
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
            self.q = queue.Queue(); self.all = []; self.lay = None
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
            print("on the screen:", says(xml)[:30], "| saved:", saved(), "| the board lies:", log.lay, "| the log's last words:", [" ".join(w) for w in log.all[-16:]], flush=True)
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
            elif w.startswith(RULES): g["panel"] = "rules"
            elif w.startswith(FIRST): g["hint"] = True
        return g if g["level"] is not None and g["score"] is not None else None
    def saved():
        """What is written down (the debug build only), or None."""
        b = re.search(r'name="best">([^<]*)<', save()); return b[1] if b else None
    def start(fresh=False, extras="--ei seed 7"):
        """Opens the game with a vine, `fresh` with nothing written down at all (the debug build only). Gives the garden as it came up."""
        sh("input keyevent 3"); time.sleep(.6); sh(f"am force-stop {PKG}")
        if fresh: subprocess.run(["adb", "shell", f"run-as {PKG} sh -c 'rm -f shared_prefs/play.xml'"], check=True)
        sh(f"am start -W -n {PKG}/com.jeiel85.songi.ui.MainActivity {extras}"); began = time.time(); g = garden()
        while not g:
            if time.time() - began > 40: check(False, "the garden came up")
            time.sleep(1); g = garden()
        return g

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

    adb("install", "-r", DEBUG); log = Log()
    g = start(fresh=True); shot("1-first"); said = log.wait("sling", 10, 0); check(said is not None and fits(), f"the vine is told, and the board lies on the screen ({log.lay})"); t = Told(said)
    hang = t.board.fruits()
    check(len(hang) == sum(t.board.count(r) for r in range(5)) == 43 and all(r < 5 and 0 <= t.board.cells[r][c] < 3 for r, c in hang) and t.board.shift == 0, f"a first vine: five full rows of three kinds ({len(hang)} fruits)")
    check((g["level"], g["score"], g["now"], g["next"], g["left"]) == (1, 0, t.now, t.next, 6) == (t.level, t.score, t.now, t.next, t.left) and g["panel"] is None and g["hint"] and saved() is None,
          f"level 1, no points, six shots before the vine comes down, the sling as the log has it ({NAMES[t.now]}, then {NAMES[t.next]}), how to play said, nothing written down")

    # The rules open and close; while they are up a finger shoots nothing. Drawn over them it leaves them open; drawn beside them it closes them, as a touch there does
    # (beside them: up along the screen's left side, where the panel does not reach, from the height of the sling's fruit: a way that would shoot if the garden took it).
    left, top, u = log.lay; sy = top + FROM_Y * u
    tap(find("놀이 방법")); check(lambda: (garden() or {}).get("panel") == "rules", "the rules open"); shot("2-rules")
    mark = log.mark(); sh(f"input swipe {WIDE // 2} {HIGH // 2} {WIDE // 2 + 150} {HIGH // 2 - 300} 300"); time.sleep(1.5)
    check(not log.since(mark) and (garden() or {}).get("panel") == "rules", "a finger drawn over the rules shoots nothing, and they stay open")
    mark = log.mark(); sh(f"input swipe 50 {round(sy - 1.2 * u)} 50 {round(sy - 5 * u)} 300"); time.sleep(1.5)
    check(not log.since(mark), "a finger drawn beside the rules shoots nothing"); check(lambda: (lambda g: g is not None and g["panel"] is None)(garden()), "and closes them")
    tap(find("놀이 방법")); check(lambda: (garden() or {}).get("panel") == "rules", "open again"); tap(find("닫기")); check(lambda: (lambda g: g is not None and g["panel"] is None)(garden()), "the button closes them")
    tap(find("놀이 방법")); check(lambda: (garden() or {}).get("panel") == "rules", "opened once more"); sh("input keyevent 4"); check(lambda: (lambda g: g is not None and g["panel"] is None)(garden()), "back closes them")
    tap(find("소리 끄기")); check(lambda: named("소리 켜기"), "the sound can be turned off")

    # A finger lifted lower than the sling shoots nothing; neither does one that the system takes away (going home with the finger down).
    left, top, u = log.lay; sx, sy = left + FROM_X * u, top + FROM_Y * u
    mark = log.mark(); sh(f"input swipe {round(sx)} {round(sy - 1.2 * u)} {round(sx + 2 * u)} {round(sy + .8 * u)} 400"); time.sleep(1.5); check(not log.since(mark), "a finger lifted lower than the sling shoots nothing")
    mark = log.mark(); way, _ = stroke(-0.4); p = subprocess.Popen(["adb", "shell", f"input swipe {way[0]} {way[1]} {way[2]} {way[3]} 6000"]); time.sleep(2); sh("input keyevent 3"); p.wait(timeout=60); time.sleep(1)
    sh(f"am start -W -n {PKG}/com.jeiel85.songi.ui.MainActivity"); time.sleep(1.5)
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
    kept = saved(); check(named("소리 켜기"), "the sound is still off"); tap(find("소리 켜기"))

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
    W0, H0 = WIDE, HIGH
    sh("wm size 720x1280; wm density 320"); time.sleep(2); whole("a small phone", 720, 1280)
    sh("wm size reset; wm density reset; settings put system accelerometer_rotation 0; settings put system user_rotation 1"); time.sleep(3); whole("on its side", H0, W0)
    sh("settings put system user_rotation 0"); time.sleep(3); sh("settings put system font_scale 1.3"); time.sleep(2); whole("large letters", W0, H0)
    sh("settings put system font_scale 1.0"); time.sleep(1); WIDE, HIGH = W0, H0; log.take(); log.lay = None; start(); check(lambda: log.take() or fits(), "upright again, the board lies on the screen"); lay = log.lay

    # The release build says nothing to the log: it opens on a first vine, and a finger drawn up from the sling shoots.
    adb("uninstall", PKG); adb("install", "-r", RELEASE); PKG = "com.jeiel85.songi"
    sh("input keyevent 3"); time.sleep(.6); sh(f"am start -W -n {PKG}/com.jeiel85.songi.ui.MainActivity")
    check(lambda: (lambda g: g is not None and (g["level"], g["score"], g["left"]) == (1, 0, 6) and g["hint"])(garden()), "the release build opens on a first vine", 30)
    mark = log.mark(); log.lay = lay; way, _ = stroke(0.0); sh(f"input swipe {way[0]} {way[1]} {way[2]} {way[3]} 300")
    check(lambda: (lambda g: g is not None and (g["score"] > 0 or g["left"] == 5) and not g["hint"])(garden()), "a shot in the release build picks or is counted as one that picked nothing", 30); shot("9-release")
    check(not log.since(mark), "the release build writes nothing to the log")
    # (Only this app's crashes: another app of the emulator may well have crashed meanwhile.)
    crashes = adb("logcat", "-b", "crash", "-d"); bad = [l for l in crashes.splitlines() if "com.jeiel85.songi" in l]
    check(not bad, f"nothing crashed: {bad[:3]}")
    print("all good", flush=True)
