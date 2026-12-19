#!/usr/bin/env python3
"""Stand-ins for Sony's PSN token service, the tracker's Supabase RPCs and a PS5 on the network.
Used only by the emulator end-to-end test. The emulator reaches this host as 10.0.2.2.
Never talks to real Sony or Supabase servers and never sees a real account."""
import base64, json, socket, sys, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from urllib.parse import parse_qs

LOG = open(sys.argv[1] if len(sys.argv) > 1 else "mock-log.jsonl", "a", buffering=1)
FRAMES = sys.argv[2] if len(sys.argv) > 2 else None   # recorded frames the app downloads for the replay test
CLIENT = "ba495a24-818c-472b-b12d-ff231c1b5745:mvaiZkRsAsI1IBkY"
WAKE_CREDENTIAL = str(int("a1b2c3d4", 16))  # what the app must send for the fake registration key
state = {"awake": False, "status_calls": {}, "codes": 0, "approved": False}
lock = threading.Lock()

def log(kind, **kw):
    LOG.write(json.dumps({"t": round(time.time(), 3), "kind": kind, **kw}) + "\n")

class H(BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def send(self, code, body, ctype="application/json"):
        b = body.encode() if isinstance(body, str) else body
        self.send_response(code); self.send_header("Content-Type", ctype); self.send_header("Content-Length", str(len(b))); self.end_headers(); self.wfile.write(b)
    def body(self):
        n = int(self.headers.get("Content-Length") or 0)
        return self.rfile.read(n).decode() if n else ""
    def do_GET(self):
        if self.path == "/__state":
            with lock: return self.send(200, json.dumps({"awake": state["awake"]}))
        if self.path.startswith("/frames/") and FRAMES:
            import os
            names = sorted(n for n in os.listdir(FRAMES) if n.endswith((".png", ".jpg")))
            name = self.path[len("/frames/"):]
            if name == "index.txt": return self.send(200, "\n".join(names), "text/plain")
            if name in names:
                with open(os.path.join(FRAMES, name), "rb") as f: data = f.read()
                self.send_response(200); self.send_header("Content-Type", "image/png"); self.send_header("Content-Length", str(len(data))); self.end_headers()
                self.wfile.write(data); log("frame", name=name); return
        if self.path.startswith("/2.0/oauth/token/"):
            ok = self.path.endswith("/mock-access") and self.headers.get("Authorization") == "Basic " + base64.b64encode(CLIENT.encode()).decode()
            log("psn_userinfo", ok=ok)
            return self.send(200, json.dumps({"user_id": "1234567890123456789"})) if ok else self.send(401, '{"error":"invalid_token"}')
        self.send(404, "{}")
    def do_POST(self):
        b = self.body()
        if self.path == "/__reset":
            with lock: state.update(awake=False, status_calls={}, codes=0, approved=False)
            log("reset"); return self.send(200, "{}")
        if self.path == "/__approve":   # the person opens the link on the phone and approves on the tracker website
            with lock: state["approved"] = True
            log("tracker_approve"); return self.send(200, "{}")
        if self.path == "/2.0/oauth/token":
            q = parse_qs(b)
            code = (q.get("code") or [""])[0]
            auth_ok = self.headers.get("Authorization") == "Basic " + base64.b64encode(CLIENT.encode()).decode()
            ok = auth_ok and code.startswith("MOCK-OK") and (q.get("redirect_uri") or [""])[0] == "https://remoteplay.dl.playstation.net/remoteplay/redirect" and (q.get("grant_type") or [""])[0] == "authorization_code"
            log("psn_token", ok=ok, code=code[:12])
            return self.send(200, '{"access_token":"mock-access","token_type":"bearer"}') if ok else self.send(400, '{"error":"invalid_grant"}')
        if self.path.startswith("/rest/v1/rpc/"):
            fn = self.path.rsplit("/", 1)[1]
            p = json.loads(b or "{}")
            tok = p.get("p_token", "")
            ok_key = self.headers.get("apikey", "").startswith("sb_publishable_")
            if fn == "tv_link_start":
                with lock: state["codes"] += 1; c = "MOCK%04d" % state["codes"]
                log("tracker_link_start", ok=ok_key and len(tok) == 64, code=c); return self.send(200, json.dumps(c))
            if fn == "tv_link_status":
                with lock:
                    n = state["status_calls"].get(tok, 0) + 1; state["status_calls"][tok] = n
                    st = "approved" if state["approved"] else "pending"
                log("tracker_link_status", status=st); return self.send(200, json.dumps(st))
            if fn == "tv_push": log("tracker_push", n=len(p.get("p_events") or [])); return self.send(200, "0")
            if fn == "tv_overview":
                log("tracker_overview")
                return self.send(200, json.dumps([
                    {"id": "missions", "name_en": "Story missions", "name_ar": "مهمات القصة", "required": 60, "current": 21},
                    {"id": "collect", "name_en": "Collectibles", "name_ar": "المقتنيات", "required": 50, "current": 47},
                    {"id": "side", "name_en": "Side activities", "name_ar": "الأنشطة الجانبية", "required": 30, "current": 9}]))
            if fn == "tv_game_totals":
                log("tracker_game_totals", ok=ok_key and len(tok) == 64)
                return self.send(200, json.dumps({"total": 77.4, "total_at": "2026-12-19T10:40:00+00:00", "story": 100}))
            if fn == "tv_heartbeat":
                st = str(p.get("p_status", ""))
                # The PS5's address must never be sent (the mock console is 10.0.2.2).
                log("tracker_heartbeat", ok=ok_key and len(tok) == 64 and "10.0.2.2" not in st and len(st) <= 200, status=st[:60])
                return self.send(200, "true")
            log("tracker_other", fn=fn); return self.send(200, "null")
        self.send(404, "{}")

def ps5():
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM); s.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1); s.bind(("0.0.0.0", 9302))
    while True:
        data, addr = s.recvfrom(2048)
        text = data.decode(errors="replace")
        first = text.split("\n", 1)[0]
        if first.startswith("SRCH"):
            with lock: awake = state["awake"]
            head = "HTTP/1.1 200 Ok" if awake else "HTTP/1.1 620 Server Standby"
            reply = f"{head}\nhost-id:MOCKPS5000001\nhost-type:PS5\nhost-name:MockPS5\nhost-request-port:997\ndevice-discovery-protocol-version:00030010\nsystem-version:09000000\n\n"
            s.sendto(reply.encode(), addr); log("ps5_search", awake=awake)
        elif first.startswith("WAKEUP"):
            fields = dict(l.split(":", 1) for l in text.split("\n")[1:] if ":" in l)
            ok = fields.get("user-credential") == WAKE_CREDENTIAL and fields.get("device-discovery-protocol-version") == "00030010"
            log("ps5_wake", ok=ok)
            if ok:
                def wake_up():
                    time.sleep(4)  # a real PS5 takes a while to leave rest mode
                    with lock: state["awake"] = True
                threading.Thread(target=wake_up, daemon=True).start()

threading.Thread(target=ps5, daemon=True).start()
log("started")
ThreadingHTTPServer(("0.0.0.0", 18080), H).serve_forever()
