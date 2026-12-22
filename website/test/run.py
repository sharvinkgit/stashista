"""Tests the link page in the Edge or Chrome of this PC. Needs only Python: python website/test/run.py [folder for screenshots]"""
import base64, functools, http.server, json, pathlib, subprocess, sys, tempfile, threading, zlib

SITE = pathlib.Path(__file__).resolve().parents[1]
GOLDEN = SITE.parent / "core/share/src/test/resources/payload-golden.json"  # the same file the app is tested with
BROWSERS = [
    r"C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe", r"C:\Program Files\Microsoft\Edge\Application\msedge.exe",
    r"C:\Program Files\Google\Chrome\Application\chrome.exe", "/usr/bin/google-chrome",
]
CERTIFICATE = "757e7b5ef80c8e44b730774004cbcbdaa19d8943b426fc32df3b2a11a2dcaace"  # the release key, public by nature


def pack(data):
    raw = data if isinstance(data, bytes) else json.dumps(data, ensure_ascii=False).encode()
    return "1" + base64.urlsafe_b64encode(zlib.compress(raw, 9)).decode().rstrip("=") + "z"


def link(u, **more):
    return pack({"u": u, "k": "w", **more})


def ok(name, payload, host, local=False, title=None):
    return dict(name=name, payload=payload, host=host, local=local, title=title)


def bad(name, payload, error="This link is damaged"):
    return dict(name=name, payload=payload, error=error)


ADDRESS = "This link points to an address"
SCRIPT = "<img src=x onerror=attacked=1><script>attacked=1</script>"
LONG = "W" * 200
CASES = [
    ok("ordinary link", link("https://example.com/shoes?size=8", t="Blue running shoes", d="Light shoes for the road"), "example.com", title="Blue running shoes"),
    ok("script in the title", link("https://example.com/", t=SCRIPT, d=SCRIPT), "example.com", title=SCRIPT),
    ok("long words", link("https://" + "a" * 60 + ".example.com/" + "b" * 900, t=LONG, d=LONG), "a" * 60 + ".example.com", title=LONG),
    ok("look-alike letters", link("https://xn--80ak6aa92e.com/"), "xn--80ak6aa92e.com"),
    *[ok(f"local: {h}", link(f"http://{h}/"), shown, local=True) for h, shown in [
        ("192.168.1.1", "192.168.1.1"), ("localhost:8080", "localhost"), ("0x7f.1", "127.0.0.1"), ("169.254.169.254", "169.254.169.254"),
        ("printer.local", "printer.local"), ("[::1]", "[::1]"), ("[fd00::1]", "[fd00::1]"), ("[::ffff:10.0.0.1]", "[::ffff:a00:1]"),
        ("[2001:db8::1]", "[2001:db8::1]"), ("100.64.0.1", "100.64.0.1"), ("[2::1]", "[2::1]")]],
    *[ok(f"public: {h}", link(f"http://{h}/"), h) for h in ["8.8.8.8", "[2606:4700::1111]", "[2001:4860:4860::8888]", "100.128.0.1", "local.example.com"]],
    *[bad(f"address {u}", link(u), ADDRESS) for u in [
        "javascript:attacked=1", "JaVaScRiPt://example.com/%0Aattacked=1", "data:text/html,x", "file:///c:/x", "intent://x#Intent;end",
        "https://google.com@evil.example/", "https:///google.com@evil.example/", "https:/evil.example", "http://2130706433/",
        "https://exa\u0301mple.com/", "https://example.com\\@evil.example/", "https://example.com./", "blob:https://example.com/x"]],
    bad("nothing after #", ""),
    bad("cut off", link("https://example.com/")[:-9]),
    bad("changed letter", link("https://example.com/")[:12] + "A" + link("https://example.com/")[13:]),
    bad("intent parts in the payload", link("https://example.com/")[:-1] + ";S.x=y;endz"),
    bad("too long", "1" + "A" * 1499 + "z"),
    bad("bomb, 1 MB", pack(b" " * 1_000_000)),
    bad("bomb that starts with a good link", pack(b'{"u":"https://example.com/","k":"w"}' + b" " * 1_000_000)),
    bad("type is a built-in name", pack({"u": "https://example.com/", "k": "constructor"})),
    bad("fields through __proto__", pack({"__proto__": {"u": "https://example.com/", "k": "w"}})),
    bad("repeated key", pack(b'{"u":"https://example.com/","k":"w","\\u0075":"https://evil.example/"}')),
    bad("newer version", "2" + link("https://example.com/")[1:], "This link was made by a newer version"),
]


class Handler(http.server.SimpleHTTPRequestHandler):
    extensions_map = {".html": "text/html", ".js": "text/javascript", ".css": "text/css", ".png": "image/png"}
    seen, result, done = set(), None, threading.Event()

    def do_GET(self):
        Handler.seen.add(self.path)
        if self.path == "/cases.json":
            body = json.dumps({"golden": json.loads(GOLDEN.read_text("utf-8")), "cases": CASES}).encode()
            self.send_response(200)
            self.end_headers()
            self.wfile.write(body)
            return
        if self.path == "/l":
            self.path = "/l.html"  # as GitHub Pages does
        super().do_GET()

    def do_POST(self):
        Handler.result = json.loads(self.rfile.read(int(self.headers["Content-Length"])))
        self.send_response(204)
        self.end_headers()
        Handler.done.set()

    def log_message(self, *_):
        pass


def browser(profile, *arguments):
    exe = next((b for b in BROWSERS if pathlib.Path(b).exists()), None) or sys.exit("No Edge or Chrome found.")
    return subprocess.Popen([
        exe, "--headless=new", f"--user-data-dir={profile}", "--no-first-run", "--disable-gpu", "--disable-extensions",
        "--disable-background-networking", "--host-resolver-rules=MAP * ~NOTFOUND , EXCLUDE 127.0.0.1", *arguments,
    ], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)


def main():
    links = json.loads((SITE / ".well-known/assetlinks.json").read_text())
    target = links[0]["target"]
    assert target["package_name"] == "com.stashista.app"
    assert target["sha256_cert_fingerprints"] == [":".join(CERTIFICATE[i:i + 2] for i in range(0, 64, 2)).upper()]

    server = http.server.ThreadingHTTPServer(("127.0.0.1", 0), functools.partial(Handler, directory=SITE))
    threading.Thread(target=server.serve_forever, daemon=True).start()
    site = f"http://127.0.0.1:{server.server_port}"
    with tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as profile:
        process = browser(profile, f"{site}/test/test.html")
        finished = Handler.done.wait(120)
        process.terminate()
        process.wait()
        if not finished:
            sys.exit("The browser gave no answer in 2 minutes.")
        known = {"/l", "/l.js", "/l.css", "/logo.png", "/test/test.html", "/test/test.js", "/cases.json", "/favicon.ico"}
        failures = Handler.result["failures"] + [f"unexpected request: {p}" for p in Handler.seen - known]
        print(f"{Handler.result['checks']} checks, {len(failures)} failed")
        print("\n".join(failures))

        if len(sys.argv) > 1:
            folder = pathlib.Path(sys.argv[1]).resolve()
            pages = {"link": CASES[0]["payload"], "local": link("http://192.168.1.1/", t="Free gift"), "error": "1broken"}
            for name, payload in pages.items():
                for mode in ("light", "dark"):
                    browser(profile, "--hide-scrollbars", "--window-size=500,700", f"--blink-settings=preferredColorScheme={int(mode == 'light')}",
                            "--virtual-time-budget=3000", f"--screenshot={folder / f'{name}-{mode}.png'}", f"{site}/l#{payload}").wait(60)
    sys.exit(bool(failures))


main()
